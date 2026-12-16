package forge.adventure.world;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.TextureData;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Disposable;
import com.badlogic.gdx.utils.Json;
import forge.Forge;
import forge.adventure.data.*;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestMap;
import forge.adventure.scene.Scene;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.Config;
import forge.adventure.util.Current;
import forge.adventure.util.DungeonRotation;
import forge.adventure.util.EconomyBuildings;
import forge.adventure.util.EditionProgression;
import forge.adventure.util.Paths;
import forge.adventure.util.ResourceSpawns;
import forge.adventure.util.SaveFileContent;
import forge.adventure.util.SaveFileData;
import forge.adventure.util.TerritoryControl;
import forge.adventure.util.TownRestoration;
import forge.gui.GuiBase;
import org.apache.commons.lang3.tuple.Pair;

import java.nio.ByteBuffer;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;

/**
 * Class that will create the world from the configuration
 */
public class World implements Disposable, SaveFileContent {
    private WorldData data;
    private Pixmap biomeImage;
    // PNG form of biomeImage, written to every save as is. Re-encoding the image on each
    // save would make a one-off memory error in it permanent. Null until first encoded.
    private byte[] biomeImagePng;
    private long[][] biomeMap;
    // Round 626: the History replay's record (WorldHistory) - null until the history starts (see ensureHistory()).
    private WorldHistory history;
    public int[][] terrainMap;
    private static final int collisionBit = 0b10000000000000000000000000000000;
    private static final int isStructureBit = 0b01000000000000000000000000000000;
    private static final int terrainMask = collisionBit | isStructureBit;
    private int width;
    private int height;
    private SpritesDataMap mapObjectIds;
    private PointOfInterestMap mapPoiIds;
    private BiomeTexture[] biomeTexture;
    private long seed;
    private final Random random = new Random();
    private boolean worldDataLoaded = false;
    private Texture globalTexture = null;
    private final ArrayList<DrawingInformation> drawingInfoCache = new ArrayList<>(32);

    // Fog of war: explored[x][y] is stored in the same raw/image-space orientation as biomeMap's
    // internal array (matches the unflipped x,y loop used to build biomeImage), so it lines up
    // directly with minimap pixel blocks. Gameplay lookups go through isExploredWorld(x,y), which
    // applies the same y-flip World already uses for getBiome()/isColliding().
    private boolean[][] explored;
    private Pixmap fogOfWarPixmap;
    private Pixmap fogTilePixmap;
    private int visionRadius = 3; // half of the original 6 - items will raise this later
    // FoW Stage 2 (2026-08-11 user spec): once 80% of the map is explored, reveal the rest
    // outright. One-shot, persisted - without this flag, an already-100%-explored save would
    // re-trigger (and re-notify) the check every day forever, since the 80% threshold would keep
    // trivially re-passing. See checkFogOfWarStage2().
    private boolean fogOfWarStage2Revealed = false;
    // Round 249 (the user chose option C): the layout the map icons in biomeImage were baked with. biomeImage is saved
    // with its icons in it, so moving them means repainting the ground under the old ones - migrateMapIconLayout()
    // does that ONCE for a save below MAP_ICON_LAYOUT. 0 = stock, each icon centered on its POI's bottom-left corner
    // (every save before round 249, which has no key); 1 = centered on the POI (PointOfInterest.getCenter()).
    // Round 305: 2 - the same centered layout, re-baked once more because the round-303/305 sheets now carry their
    // minimap swatches (the top-left 4x4 World.createSmallPixmap() reads); round 300's 32 px player ground had none,
    // and the red the minimap is primed with showed through on the player's whole land.
    // Round 306: 3 - the five colours' new 32 px grounds (the user's picks) bring new minimap swatches.
    public static final int MAP_ICON_LAYOUT = 3;
    private int mapIconLayout = MAP_ICON_LAYOUT;
    // Round 293 (user: "The bottom left is creating a 'gap' in the terrain"): the point town territory grew from.
    // 0 = the town's bottom-left corner (every save before round 293, which has no key) - its growth rings left a gap
    // on the lower-left of the centered capture paint, which TerritoryControl.recenterTownTerritories() fills ONCE;
    // 1 = the town's center (PointOfInterest.getCenter()).
    public static final int TOWN_TERRITORY_ANCHOR = 1;
    private int townTerritoryAnchor = TOWN_TERRITORY_ANCHOR;
    // Round 654 (territory is contiguous - claimWastelandRing()): 0 = a save from before, whose colors may hold land
    // on the far side of the barrier; TerritoryControl drops what no longer connects to its owner ONCE, at the next
    // day's expansion (dropDisconnectedTerritory()). A new world never had any.
    public static final int TERRITORY_CONTIGUITY = 654;
    private int territoryContiguity = TERRITORY_CONTIGUITY;

    // Day/night cycle: dayProgress is the fraction of the current day elapsed, in [0,1), where
    // 0 = midnight. It only advances via advanceTime(), which WorldStage calls once per frame
    // while the player is on the overworld and not paused/in a dialog - so the clock freezes
    // whenever the player enters a town or dungeon (MapStage) or the game itself is paused.
    // Moved to the new tuning.json 2026-08-14 (user request) - was a hardcoded static final
    // (10*60f, ~10 real minutes/day). See TuningData.java.
    private static float dayLengthSeconds() {
        return Config.instance().getTuningData().dayLengthSeconds;
    }
    // Day = 6am-6pm, night = 6pm-6am (user spec 2026-08-12, set when the day/night terrain life
    // modifier became the first real consumer of isNight() - was 20f/6f while nothing used it).
    private static final float NIGHT_START_HOUR = 18f;
    private static final float NIGHT_END_HOUR = 6f;
    private float dayProgress = 0.375f; // fresh world starts at 09:00
    private int dayCount = 1;

    // Territory Control (MOD_SCOPE.md #7): each of the 5 AI colors independently counts down to
    // its next attempt to send a mage at a nearby neutral town. Keyed by lowercase color name
    // (matches each color biome's own "name" field, e.g. green.json's "name": "green"). This is
    // just the persisted counter itself - TerritoryControl.java owns the actual 2-5 day random
    // range and what happens when a color's count reaches zero. Absent from the map (rather than
    // eagerly seeded for all 5 up front) means "not yet initialized" - lets a save from before
    // this feature existed load with an empty map instead of needing a version check here.
    private final java.util.Map<String, Integer> colorNextAttackDay = new java.util.HashMap<>();

    public Integer getColorNextAttackDay(String color) {
        return colorNextAttackDay.get(color);
    }

    public void setColorNextAttackDay(String color, int day) {
        colorNextAttackDay.put(color, day);
    }

    // Round 422: the AI's opening wave of attack mages (TerritoryControl.sendOpeningWave) has gone out. False on a new
    // world, true once sent, and true for a save from before the round - a game already under way gets no wave.
    private boolean openingWaveSent = true;

    public boolean isOpeningWaveSent() {
        return openingWaveSent;
    }

    public void setOpeningWaveSent(boolean sent) {
        openingWaveSent = sent;
    }

    // Round 1005: "The War Begins" (util/WarIntro) has been shown in this run. warIntroOldSave: the save was written
    // before the round (no key) and has not been checked yet this load - one holding a town sees the pages on load.
    private boolean warIntroShown = false;
    private boolean warIntroOldSave = false;

    public boolean isWarIntroShown() {
        return warIntroShown;
    }

    public void setWarIntroShown(boolean shown) {
        warIntroShown = shown;
    }

    public boolean isWarIntroOldSave() {
        return warIntroOldSave;
    }

    public void setWarIntroOldSave(boolean oldSave) {
        warIntroOldSave = oldSave;
    }

    // Round 1030: Mirror Gear (util/MirrorGear) - switched on at this run's New Game (Hard and Insane by default), and
    // whether its one-time notice was shown. An older save has neither key: off, and New Game+ keeps the save's choice.
    private boolean mirrorGear = false;
    private boolean mirrorGearNoticeShown = false;

    public boolean isMirrorGear() {
        return mirrorGear;
    }

    public void setMirrorGear(boolean on) {
        mirrorGear = on;
    }

    public boolean isMirrorGearNoticeShown() {
        return mirrorGearNoticeShown;
    }

    public void setMirrorGearNoticeShown(boolean shown) {
        mirrorGearNoticeShown = shown;
    }

    // Round 425: a New Game+ that took its invested resources back - the one-off mages each AI color still owes on
    // TuningData.ngPlusWaveDay (TerritoryControl.sendNewGamePlusWave). 0 = none owed, or already sent. Saved.
    private int ngPlusWaveMages = 0;

    public int getNgPlusWaveMages() {
        return ngPlusWaveMages;
    }

    public void setNgPlusWaveMages(int mages) {
        ngPlusWaveMages = Math.max(0, mages);
    }

    // Territory Control (MOD_SCOPE.md #7) expansion: each color's current territory radius in
    // tiles, grown over time by TerritoryControl.processTerritoryExpansion() via
    // claimWastelandRing() above. Seeded once (to the same starting radius as the initial
    // neutralizeAfterGeneration() sweep) rather than lazily like colorNextAttackDay - there's no
    // "not yet initialized" state to distinguish here, the starting value is always well-defined.
    private final java.util.Map<String, Integer> colorTerritoryRadius = new java.util.HashMap<>();

    public Integer getColorTerritoryRadius(String color) {
        return colorTerritoryRadius.get(color);
    }

    public void setColorTerritoryRadius(String color, int radiusTiles) {
        colorTerritoryRadius.put(color, radiusTiles);
    }

    // World Standings line-chart history (2026-08-15 user request: "line-chart, number of cities
    // by week for the 6 colors... rolling 10 week window"). One snapshot per real week boundary
    // crossed (see recordStandingsHistoryIfNewWeek(), hooked from WorldStage.onActing() the same
    // place EconomyBuildings/TerritoryControl's own processDaysPassed() already runs), trimmed to
    // the newest STANDINGS_HISTORY_WEEKS entries. standingsHistoryWeeks holds the real week number
    // for each entry (not assumed contiguous - if the player fast-forwards past more than one week
    // between ticks, only the week actually reached gets a snapshot; skipped weeks are simply
    // absent rather than backfilled with guessed data) with standingsHistoryCounts's per-row lists
    // kept parallel to it by index.
    public static final int STANDINGS_HISTORY_WEEKS = 10;
    private final java.util.List<Integer> standingsHistoryWeeks = new java.util.ArrayList<>();
    private final java.util.Map<String, java.util.List<Integer>> standingsHistoryCounts = new java.util.HashMap<>();
    private int standingsHistoryLastWeek = -1;

    public java.util.List<Integer> getStandingsHistoryWeeks() {
        return standingsHistoryWeeks;
    }

    public java.util.Map<String, java.util.List<Integer>> getStandingsHistoryCounts() {
        return standingsHistoryCounts;
    }

    /** Called once per real day-advance (see WorldStage.onActing()) - a no-op unless the week
     *  number has actually gone up since the last recorded entry. */
    public void recordStandingsHistoryIfNewWeek(java.util.Map<String, Integer> currentCounts) {
        int week = (dayCount - 1) / 7;
        if (week == standingsHistoryLastWeek)
            return;
        standingsHistoryLastWeek = week;
        standingsHistoryWeeks.add(week);
        for (java.util.Map.Entry<String, Integer> entry : currentCounts.entrySet()) {
            standingsHistoryCounts
                    .computeIfAbsent(entry.getKey(), k -> new java.util.ArrayList<>())
                    .add(entry.getValue());
        }
        while (standingsHistoryWeeks.size() > STANDINGS_HISTORY_WEEKS) {
            standingsHistoryWeeks.remove(0);
            for (java.util.List<Integer> counts : standingsHistoryCounts.values())
                if (!counts.isEmpty())
                    counts.remove(0);
        }
        System.out.println("[TFR-StandingsHistory] recorded week " + week + " snapshot, "
                + standingsHistoryWeeks.size() + "/" + STANDINGS_HISTORY_WEEKS + " weeks in window");
    }

    // Color Defeat (MOD_SCOPE.md #61, user request 2026-08-14): which of the 5 AI colors have had
    // their castle's boss defeated - TerritoryControl.defeatColor() is the only writer (idempotent,
    // checks this set before applying any consequence). A HashSet, not a per-color boolean map,
    // since "absent" and "false" mean the same thing here and there's no third state to track.
    private final java.util.Set<String> defeatedColors = new java.util.HashSet<>();

    public boolean isColorDefeated(String color) {
        return defeatedColors.contains(color);
    }

    public void setColorDefeated(String color) {
        defeatedColors.add(color);
    }

    public int getDefeatedColorCount() {
        return defeatedColors.size();
    }

    // Color Defeat forced-targeting (user spec 2026-08-14): "the next attack from the two colors
    // either side of the defeated player will be 100% probability to be a player town." One-shot
    // per surviving ally, armed by TerritoryControl.defeatColor() and consumed by the next
    // dispatch() call from that color that finds an actual player-owned target to force (a color
    // with no player towns to attack yet keeps its flag armed rather than wasting it on a normal
    // roll - see dispatch()'s own comment).
    private final java.util.Set<String> forcedPlayerTargetPending = new java.util.HashSet<>();

    public boolean hasForcedPlayerTarget(String color) {
        return forcedPlayerTargetPending.contains(color);
    }

    public void armForcedPlayerTarget(String color) {
        forcedPlayerTargetPending.add(color);
    }

    public void clearForcedPlayerTarget(String color) {
        forcedPlayerTargetPending.remove(color);
    }

    // Color Defeat discoverability (2026-08-15 review finding: the only player-facing signal was
    // one overwritable HUD toast at the moment of defeat, and World Standings never marked a
    // defeated color's row any differently from one that simply hasn't expanded yet). Stamped
    // once, at the same moment setColorDefeated() fires - TerritoryControl.defeatColor() is the
    // only writer, same as defeatedColors itself.
    private final java.util.Map<String, Integer> colorDefeatDay = new java.util.HashMap<>();

    /**
     * Per-color lockout on attacking the player's Capitol: color -> the in-game day that color
     * last DISPATCHED a mage at it (user spec 2026-08-31: "The AI can only target the Player's
     * capitol once a week. From each color. So 5 total attacks per week, 1 per AI player... if the
     * capitol is Targeted, regardless if the mage wins, loses, gets killed, the Capitol can't be
     * selected again from that color for at least 7 days").
     * <p>
     * Stamped at DISPATCH, never at resolution - that is what makes "regardless of outcome" true.
     * A mage spawns at its castle and physically walks to the target over several in-game days,
     * and the player can duel it en route without stopping it, so a resolution-time stamp would
     * let a color re-target the Capitol while its first mage was still walking.
     * <p>
     * Lives on World rather than PointOfInterestChanges (which is per-POI, while this is
     * per-COLOR) or AdventurePlayer (which deliberately survives New Game+). Same shape and same
     * save/load/reset treatment as colorDefeatDay above.
     */
    private final java.util.Map<String, Integer> capitolTargetedDay = new java.util.HashMap<>();

    public void setCapitolTargetedDay(String color, int day) {
        capitolTargetedDay.put(color, day);
    }

    public Integer getCapitolTargetedDay(String color) {
        return capitolTargetedDay.get(color);
    }

    // Rally rune (round 122): the ID of the player town the rune last carried the player to, so
    // successive uses cycle through every player town under attack instead of always picking the
    // first (TerritoryControl.nextRallyTarget). Null until the rune is first used; the key is simply
    // absent on older saves. Reset with the rest of the Territory Control state below so a fresh
    // world starts the cycle over.
    private String rallyLastTargetId = null;

    public String getRallyLastTargetId() {
        return rallyLastTargetId;
    }

    public void setRallyLastTargetId(String poiId) {
        rallyLastTargetId = poiId;
    }

    public void setColorDefeatDay(String color, int day) {
        colorDefeatDay.put(color, day);
    }

    public Integer getColorDefeatDay(String color) {
        return colorDefeatDay.get(color);
    }

    // Progressive Set Unlocks (MOD_SCOPE.md #4, editionProgressionEnabled) - which real editions
    // are assigned to each color (+ "neutral") for this save, seeded once by
    // EditionProgression.seedColorShards() during generateNew(). Roaming-monster loot and
    // AI-color-town shops both restrict to a color's shard here; the player's own shops instead
    // use AdventurePlayer.unlockedEditions (grown by research), a separate list entirely.
    private java.util.Map<String, java.util.List<String>> colorEditionShards = new java.util.HashMap<>();

    public java.util.Map<String, java.util.List<String>> getColorEditionShards() {
        return colorEditionShards;
    }

    public void setColorEditionShards(java.util.Map<String, java.util.List<String>> shards) {
        colorEditionShards = shards;
    }

    // Territory Control (MOD_SCOPE.md #7): per-CAPTURED-TOWN territory radius in tiles, keyed by
    // PointOfInterest.getID() - the town-scale analogue of colorTerritoryRadius above. Seeded at
    // RECOLOR_RADIUS when a town is captured (TerritoryControl.onMageArrived() for AI captures,
    // TownRestoration's restore path for the player's), grown daily by
    // TerritoryControl.processTerritoryExpansion() up to TOWN_MAX_TERRITORY_RADIUS (15, per user
    // request 2026-08-08 - "for captured towns, let's have them expand to 15"). A town with no
    // entry never expands - deliberately: world-gen original towns inside a castle's own kept
    // circle were never "captured" and ride their color's castle radius instead. Lazily absent
    // like colorNextAttackDay so saves predating this load as an empty map. NOTE: a captured
    // town's id CHANGES when it's captured again (transformInto() derives getID() from the new
    // data.name), so a recaptured town's old entry simply goes stale/unreachable - harmless, and
    // the new owner seeds a fresh entry at capture.
    private final java.util.Map<String, Integer> townTerritoryRadius = new java.util.HashMap<>();

    public Integer getTownTerritoryRadius(String poiId) {
        return townTerritoryRadius.get(poiId);
    }

    public void setTownTerritoryRadius(String poiId, int radiusTiles) {
        townTerritoryRadius.put(poiId, radiusTiles);
    }

    // Ordinary-town territory growth pacing (2026-08-14 user spec: 1 tile/week, down from the
    // 9-tiles/day rate towns previously shared with AI castles/the Capitol) - a per-day rate can't
    // express "1 tile per 7 days" as a whole number, so this tracks each town's own last-grew day
    // instead (same "accumulate until a threshold, then advance in whole steps" shape as guard
    // salary's lastPaidDay), rather than a fractional accumulator needing its own rounding rules.
    // Same lazy-absent/persistence pattern as townTerritoryRadius above.
    private final java.util.Map<String, Integer> townLastGrowthDay = new java.util.HashMap<>();

    public Integer getTownLastGrowthDay(String poiId) {
        return townLastGrowthDay.get(poiId);
    }

    public void setTownLastGrowthDay(String poiId, int day) {
        townLastGrowthDay.put(poiId, day);
    }

    // Dungeon rotation (MOD_SCOPE.md, user request 2026-08-08): per-POI lifecycle state, all keyed
    // by PointOfInterest.getID() and persisted like the Territory Control maps above. Logic lives
    // in DungeonRotation (util); these are just the timers/counters. poiDespawnDay: the in-game
    // day an eligible, currently-visible dungeon/cave disappears. poiRespawnDay: the day a
    // currently-hidden one reappears. poiFailedAttempts: losses inside a side-quest-targeted
    // dungeon so far (3 strikes and it despawns, per user spec).
    private final java.util.Map<String, Integer> poiDespawnDay = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> poiRespawnDay = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> poiFailedAttempts = new java.util.HashMap<>();
    // Round 128: the in-game day a visible rotatable dungeon was first found stripped of its loot
    // while enemies were still inside - the marker that its despawn timer has already been halved,
    // so walking in and out again cannot halve it repeatedly. Cleared wherever the other poi* entries
    // are (hidePoi, activateFromReserve, a quest force-spawn), so the next incarnation can halve
    // again. Absent on saves predating this round, which simply means "not halved yet".
    private final java.util.Map<String, Integer> poiLootedDay = new java.util.HashMap<>();
    /** Round 257 (user: "Don't de-spawn till all loot is cleared"): POIs the player walked out of with loot still
     *  on the floor, and the day they did. DungeonRotation's day tick refuses to despawn one of these; taking the
     *  last reward releases it. Persisted like poiLootedDay so a hold survives a save. */
    private final java.util.Map<String, Integer> poiLootHeldDay = new java.util.HashMap<>();
    /** Round 299 (user: "Can you check on that" - an emptied boss lair stayed on the map): boss-lair POI id -> how many
     *  times it has been cleared and has vanished. 1+ means every visit since is a RETURN visit, which pays half (see
     *  PlaceRewards). Absent on older saves: "never cleared". */
    private final java.util.Map<String, Integer> lairClearCount = new java.util.HashMap<>();
    /** Round 299: boss-lair POI id -> the day its boss fell in the lair's current incarnation. A lair vanishes only
     *  once this is set AND the player walks out with nothing left - an empty entrance level alone is not a clear. */
    private final java.util.Map<String, Integer> lairBossDownDay = new java.util.HashMap<>();
    /** Round 299 (user: "Any +Life should only be handed out once. Can't farm."): "poiId|life|source" and (boss lairs)
     *  "poiId|item|itemName" -> the day that place paid it (-1 = paid before this round, found on a later visit). A
     *  key here is never paid again, however the enemy that carries it comes back. */
    private final java.util.Map<String, Integer> oncePaidRewards = new java.util.HashMap<>();
    // Round 303: the doodad set a world's doodads were placed from - see rescatterDoodads(). 0 = a save from before.
    // Round 305: 305 - the whirlpools, blue's new rocks and the rebalanced water doodads (a 303 save scatters once more).
    // Round 309: 309 - twice to three times the kinds and pictures on every land, the same coverage (a save scatters again).
    // Round 331: 331 - the growth rings were scattered at 5x the land's density (DOODAD_DENSITY_MULTIPLIER); a save
    // scatters again so its dense bands go.
    // Round 335: 335 - the growth rings were scattered without the noise bands (~85% of tiles); a save re-scatters once.
    public static final int DOODAD_SET = 335;
    private int doodadSet = DOODAD_SET;
    // Round 307 (user: "make the patches larger"): what a world's ground was last laid out and baked from - every
    // biome's patch bands (groundPatchSignature()) and the art its map image is drawn with (groundArtSignature()).
    // migrateGround() compares them with the plane's current data on load. "" = a save from before round 307.
    private String groundPatches = "";
    private String groundArt = "";

    public java.util.Map<String, Integer> getPoiLootHeldDay() {
        return poiLootHeldDay;
    }

    public java.util.Map<String, Integer> getLairClearCount() {
        return lairClearCount;
    }

    public java.util.Map<String, Integer> getLairBossDownDay() {
        return lairBossDownDay;
    }

    public java.util.Map<String, Integer> getOncePaidRewards() {
        return oncePaidRewards;
    }
    // Round 135 (user spec 2026-09-07: "The player can only win 1 arena tournament per week...
    // each of the 5 AI's is its own location and level 1 and level 2 player arenas are their own
    // location. You can enter/try as many as you want, but only allowed to win 1 per location per
    // week. Use the 7,14,21, etc. for weeks."). Key = arena location (POI id plus L1/L2 for the
    // player's two modes), value = the week number (getCurrentDay() / 7) its last tournament win
    // was paid. Persisted like the poi* maps above; absent on older saves, which reads as
    // "never won here".
    private final java.util.Map<String, Integer> arenaWinWeek = new java.util.HashMap<>();
    // Round 728 (the user: "For each arena tournament you've won the previous week, there is a 5% less chance to roll an
    // apprentice opponent in the current week"): the week of each venue's win BEFORE its last one, kept when a new win
    // overwrites arenaWinWeek. A venue pays one win a week (round 135), so the two weeks together hold every win of the
    // last two weeks, and arenaWinsInWeek(last week) counts a venue won again this week. Absent on older saves = empty;
    // their arenaWinWeek still holds last week's wins at venues not yet won again.
    private final java.util.Map<String, Integer> arenaWinWeekPrev = new java.util.HashMap<>();
    // Round 527 (the user: "you can only Win one Inn Tournament per town/Capitol per week. So after a win, no more would be
    // offered till the start of the next week, Day 8, 15, 22, etc."). Key = the Inn's town POI id (its tournament's
    // sourceID), value = the week (getCurrentWeek()) of its last won tournament. Absent on older saves = never won.
    private final java.util.Map<String, Integer> innWinWeek = new java.util.HashMap<>();
    // Round 586 (the user: "the arena roster ... should stay fixed for the day, unless you play in it ... if you play and
    // lose, the roster should reset again for the day"): today's lost brackets by arena building (ArenaScene's venue
    // key), each one re-drawing that building's field (ArenaScene.dailyBracketSeed). Only arenaLossDay's entries are
    // kept; a new day empties it. Absent on older saves = no losses.
    private final java.util.Map<String, Integer> arenaLossesToday = new java.util.HashMap<>();
    private int arenaLossDay = -1;
    // Round 559 (the Capitol Temple): this week's duel wins by enemy color, W U B R G - a two-color enemy adds half to each
    // color, a three-color one a third. templeWeek is the week the tally belongs to (getCurrentWeek()); when a new week
    // starts, the Temple pays out and the tally clears (TempleOfferings.onDaysPassed). Absent on older saves = empty.
    private final float[] templeKills = new float[5];
    private int templeWeek = -1;
    // Round 813 (the Temple's Wrath, util/WrathHunt): the color hunted this week ("red"), the 0-based week it holds for
    // (a hunt from an earlier week has lapsed), and WrathHunt's status (NONE, HUNTING, BEATEN, LOST, NO_HUNTER). Absent on
    // older saves = nobody hunted; a Temple that already stands brings the first hunt at the next week turn.
    private String wrathColor;
    private int wrathWeek = -1;
    private int wrathStatus;
    // Round 814: the Wrath hunter out this week - its enemy ("Name|Tier", EnemyTiers.saveName), the speed snapshot taken
    // when it set out (playerBaseSpeed x the gear, blessing and Swift Feet), and where it stands (world px). "" = none.
    private String wrathEnemy = "";
    private float wrathSpeed, wrathX, wrathY;
    // Round 139 (user spec 2026-09-07: caves host one arena-exclusive champion "maybe not 100%
    // spawn chance, but let's say 25%"). Key = cave POI id, value = the champion's enemy name, or
    // "" for a cave that rolled and came up empty. BOTH outcomes are recorded, which is the whole
    // point of persisting it: without the empty entries a player could walk out and back in until
    // a cave produced a champion, and champions carry their own rewards. Absent on older saves,
    // which simply reads as "this cave has not been rolled yet". A cave that despawns and is
    // replaced returns under a new POI id and rolls again. See CaveChampions.java.
    private final java.util.Map<String, String> caveChampion = new java.util.HashMap<>();
    // Weighted spawn tier system, Layer 3 (2026-08-25 redesign, replacing the original
    // time-decaying suppression-stack system): how many times this exact enemy name has been
    // confirmed-defeated in roaming combat, permanently - never decays over time. Same shape as
    // the poi* maps above (World-level, keyed by a stable string id). Permanence (rather than the
    // old day-based recovery) is required for SpawnTierWeighting.rawSpawnWeight()'s uniform-
    // baseline-halved-per-kill formula to have the property the user specifically asked for:
    // defeat every candidate in a pool an equal number of times and the pool reads as perfectly
    // uniform again, from a stateless recompute rather than a path-dependent redistribution.
    private final java.util.Map<String, Integer> enemyPermanentKillCount = new java.util.HashMap<>();
    // Round 375, the legend table (LegendSpawns): how many times each legend has been sighted this game (catalog name ->
    // count), the day of the last sighting (-1 = none yet) for the cooldown, and whether an older save's counts have
    // been seeded from the win/loss record yet.
    private final java.util.Map<String, Integer> legendSightingCount = new java.util.HashMap<>();
    // Round 377, the dungeon sources (DungeonSources): the day each regular dungeon or cave appeared - its age drives
    // the escalation - and the day its enemies were cleared (a cleared source falls quiet and pays once). Keyed by POI
    // id; both go with the incarnation (DungeonRotation.hidePoi).
    private final java.util.Map<String, Integer> dungeonAppearedDay = new java.util.HashMap<>();
    private final java.util.Map<String, Integer> dungeonClearedDay = new java.util.HashMap<>();
    private int lastLegendSightingDay = -1;
    private boolean legendSightingsSeeded = false;

    public java.util.Map<String, Integer> getPoiDespawnDay() {
        return poiDespawnDay;
    }

    public java.util.Map<String, Integer> getPoiRespawnDay() {
        return poiRespawnDay;
    }

    public java.util.Map<String, Integer> getPoiFailedAttempts() {
        return poiFailedAttempts;
    }

    public java.util.Map<String, Integer> getPoiLootedDay() {
        return poiLootedDay;
    }

    public java.util.Map<String, Integer> getArenaWinWeek() {
        return arenaWinWeek;
    }

    /** Round 728: a tournament won at this venue in this week - the week it replaces is kept as the venue's previous win. */
    public void recordArenaWin(String venue, int week) {
        Integer last = arenaWinWeek.put(venue, week);
        if (last != null && last != week)
            arenaWinWeekPrev.put(venue, last);
    }

    /** Round 728: the arena tournaments won in this week, at every venue - from each venue's last and previous win. */
    public int arenaWinsInWeek(int week) {
        int wins = 0;
        for (java.util.Map.Entry<String, Integer> won : arenaWinWeek.entrySet()) {
            Integer prev = arenaWinWeekPrev.get(won.getKey());
            if ((won.getValue() != null && won.getValue() == week) || (prev != null && prev == week))
                wins++;
        }
        return wins;
    }

    /** Round 527: town POI id -> the week its Inn tournament was last won. */
    public java.util.Map<String, Integer> getInnWinWeek() {
        return innWinWeek;
    }

    /** Round 586: brackets lost today at this arena building. */
    public int getArenaLossesToday(String venue) {
        if (arenaLossDay != getCurrentDay())
            return 0;
        return arenaLossesToday.getOrDefault(venue, 0);
    }

    /** Round 586: a bracket lost at this arena building - its field re-draws for the rest of the day. */
    public int addArenaLoss(String venue) {
        if (arenaLossDay != getCurrentDay()) {
            arenaLossesToday.clear();
            arenaLossDay = getCurrentDay();
        }
        return arenaLossesToday.merge(venue, 1, Integer::sum);
    }

    /** Round 559: this week's duel wins by enemy color, W U B R G (fractions for a multicolor enemy). */
    public float[] getTempleKills() {
        return templeKills;
    }

    /** Round 559: the week the Temple's tally belongs to, -1 before the first count. */
    public int getTempleWeek() {
        return templeWeek;
    }

    public void setTempleWeek(int week) {
        templeWeek = week;
    }

    /** Round 813: the hunted color, or null - WrathHunt.huntedColor() also checks the week. */
    public String getWrathColor() {
        return wrathColor;
    }

    public int getWrathWeek() {
        return wrathWeek;
    }

    public int getWrathStatus() {
        return wrathStatus;
    }

    public void setWrath(String color, int week, int status) {
        wrathColor = color;
        wrathWeek = week;
        wrathStatus = status;
    }

    public void setWrathStatus(int status) {
        wrathStatus = status;
    }

    /** Round 814: the hunter's saved enemy name ("" for none). */
    public String getWrathEnemy() {
        return wrathEnemy;
    }

    public float getWrathSpeed() {
        return wrathSpeed;
    }

    public float getWrathX() {
        return wrathX;
    }

    public float getWrathY() {
        return wrathY;
    }

    public void setWrathHunter(String enemy, float speed) {
        wrathEnemy = enemy == null ? "" : enemy;
        wrathSpeed = speed;
    }

    public void setWrathPosition(float x, float y) {
        wrathX = x;
        wrathY = y;
    }

    /** Round 139: cave POI id -> its rolled champion's name, or "" for "rolled, none". */
    public java.util.Map<String, String> getCaveChampion() {
        return caveChampion;
    }

    /**
     * Round 140 (code review S2-4, user decision 2026-09-07: "Any player town that is captured by
     * AI should be treated exactly as if an AI captures a neutral town. So no
     * building/resource/reputation carry over. And if the player captures it back, it's like a
     * fresh start."). Forgets every id-keyed record this POI leaves behind when a capture re-keys
     * it. Without this the records outlive the POI and come back the moment a revert restores the
     * old name - the resurrection S2-4 described. Several of these maps' own comments already
     * ASSUMED a capture starts from a fresh entry; this makes that true.
     */
    public void purgePoiState(String poiId) {
        if (poiId == null)
            return;
        poiDespawnDay.remove(poiId);
        poiRespawnDay.remove(poiId);
        poiFailedAttempts.remove(poiId);
        poiLootedDay.remove(poiId);
        caveChampion.remove(poiId);
        townTerritoryRadius.remove(poiId);
        // The arena allowance is keyed by POI id plus the arena's mode suffix (round 135).
        arenaWinWeek.remove(poiId);
        arenaWinWeek.remove(poiId + ":L1");
        arenaWinWeek.remove(poiId + ":L2");
        arenaWinWeekPrev.remove(poiId); // round 728
        arenaWinWeekPrev.remove(poiId + ":L1");
        arenaWinWeekPrev.remove(poiId + ":L2");
        innWinWeek.remove(poiId); // round 527
    }

    /**
     * The arena week. Round 287, user: *"Arena reset. Currently at 7, 14, 21. Let's change that to
     * 8, 15, 22, etc. So start of the week."*
     * <p>
     * Round 135 used `day / 7`, which puts the boundary on days 7, 14, 21 - the END of a week that
     * began on day 0. Counting the first week as days 1-7 instead moves it to 8, 15, 22, which is
     * what a person means by "the start of the week".
     * <p>
     * floorDiv, not `/`: Java truncates toward zero, so a day 0 save would land on the same week
     * number as day 1 and the very first reset would go missing. Round 288 made {@link #weekOf} the
     * one definition every weekly clock uses - the arena, shop-restock surcharges, mine payouts,
     * guard wages, the Balance Sheet's projection and the ResourceLedger - and round 290 caught the
     * ledger's day sweep, which round 288 had missed. Nothing computes `day / 7` by hand any more.
     * <p>
     * Existing saves: `arenaWinWeek` stores the week a win happened. A win recorded on a day that
     * changes week number under the new boundary (day 7, 14, 21...) compares unequal to the current
     * week once, so that arena unlocks a day early. One-off, in the player's favor, not worth
     * migrating a save field for.
     */
    public int getCurrentWeek() {
        return weekOf(getCurrentDay());
    }

    /**
     * The week a day falls in. Round 288 made this the SINGLE definition for the whole game.
     * <p>
     * Weeks run days 1-7, 8-14, 15-21 (user, round 287: *"So start of the week"*), so the boundary
     * lands on 8, 15, 22 rather than 7, 14, 21. floorDiv, not `/`: Java truncates toward zero, so a
     * day 0 would otherwise share a week number with day 1 and the first boundary would vanish.
     * <p>
     * Round 287 changed only the arena and left four other clocks computing `day / 7` by hand -
     * shop-restock surcharges, mine payouts, guard salaries and the resource ledger - which would
     * have meant the arena reset on day 8 while wages were drawn on day 7. Round 288 pointed all of
     * them here, on the user's call ("Do the Weekly clock alignment").
     */
    public static int weekOf(int day) {
        return Math.floorDiv(day - 1, 7);
    }

    /**
     * The next weekly boundary STRICTLY after `day` - i.e. the next payday/restock day.
     * <p>
     * Replaces `((day / 7) + 1) * 7`, which was written out separately for mine payouts, guard
     * salaries and the balance-sheet projection. Same shape, new boundary: a mine last paid on day 3
     * next pays on 8 (was 7), one last paid on day 8 next pays on 15.
     */
    public static int nextWeekBoundary(int day) {
        return day + (7 - Math.floorMod(day - 1, 7));
    }

    /**
     * The most recent weekly boundary at or before `day`. Replaces `(day / 7) * 7`, used where a
     * guard returning to service must not be billed for the weeks it stood idle: it is credited as
     * paid up to the current week's start, which is now day 8/15/22 rather than 7/14/21.
     */
    public static int lastWeekBoundary(int day) {
        return day - Math.floorMod(day - 1, 7);
    }

    public java.util.Map<String, Integer> getEnemyPermanentKillCount() {
        return enemyPermanentKillCount;
    }

    public java.util.Map<String, Integer> getLegendSightingCount() {
        return legendSightingCount;
    }

    public java.util.Map<String, Integer> getDungeonAppearedDay() {
        return dungeonAppearedDay;
    }

    public java.util.Map<String, Integer> getDungeonClearedDay() {
        return dungeonClearedDay;
    }

    public int getLastLegendSightingDay() {
        return lastLegendSightingDay;
    }

    public void setLastLegendSightingDay(int day) {
        lastLegendSightingDay = day;
    }

    public boolean isLegendSightingsSeeded() {
        return legendSightingsSeeded;
    }

    public void setLegendSightingsSeeded(boolean seeded) {
        legendSightingsSeeded = seeded;
    }

    // How many rotatable dungeons/caves should be visible at once (pool rotation) - set to
    // 1/POOL_MULTIPLIER of the overprovisioned pool for a new world by
    // DungeonRotation.initializeNewWorld(), or locked to the current visible count on first tick
    // for a save predating the pool. 0 = not yet initialized.
    private int poiActiveTarget = 0;
    // Center Towns (MOD_SCOPE #102): the five star towns' TILE positions, recorded once at world
    // generation and persisted. Position, not POI id, because every capture re-keys the POI
    // (transformInto) - see STAR_TOWNS_RESEARCH.md 1.7. Empty on pre-feature saves = feature inert.
    private final java.util.List<int[]> starTownTiles = new java.util.ArrayList<>();
    public java.util.List<int[]> getStarTownTiles() { return starTownTiles; }
    // Ring Towns (round 99): per (AI color, ring tile) day of the last targeting, persisted with the world.
    private final java.util.Map<String, Integer> ringTargetDays = new java.util.HashMap<>();
    public int ringTargetDay(String color, int tileX, int tileY) {
        Integer d = ringTargetDays.get(color + "|" + tileX + "," + tileY);
        return d == null ? Integer.MIN_VALUE : d;
    }
    public void recordRingTargeted(String color, int tileX, int tileY, int day) {
        ringTargetDays.put(color + "|" + tileX + "," + tileY, day);
    }
    // Round 100 (user spec 2026-09-03): colors whose capital the player has taken (their active-mage cap is
    // halved) and the Ring City tiles the player has visited (+1 max life each while neutral/player-held).
    private final java.util.Set<String> capitolLostColors = new java.util.HashSet<>();
    private final java.util.Set<String> ringVisitedTiles = new java.util.HashSet<>();
    public boolean isCapitolLost(String color) { return color != null && capitolLostColors.contains(color); }
    public void markCapitolLost(String color) { if (color != null) capitolLostColors.add(color); }
    public java.util.Set<String> getCapitolLostColors() { return capitolLostColors; }
    public boolean isRingVisited(int tileX, int tileY) { return ringVisitedTiles.contains(tileX + "," + tileY); }
    public boolean markRingVisited(int tileX, int tileY) { return ringVisitedTiles.add(tileX + "," + tileY); }
    /** Center Towns (MOD_SCOPE #102): ordinary towns (not Spawn, not Orazca, not the star towns themselves) are
     *  kept out of the star's disc - see the placement loop in generateNew(). Round 253: Orazca sits at the exact
     *  centre of that disc, so it has to be exempt from its own rule or it could never place. */
    private static boolean isOrdinaryTownData(PointOfInterestData d) {
        return d != null && "town".equals(d.type) && d.name != null && !"Spawn".equals(d.name)
                && !TownRestoration.ORAZCA_POI_NAME.equals(d.name) && !d.name.startsWith("Waste Town Center");
    }

    // Round 241 (user: "World Gen: Reduce the number of Neutral towns / Ruined towns per difficulty"). The
    // difficulty the NEXT generateNew() builds for. It has to be handed over: both callers generate the world
    // FIRST and only then give the player their difficulty (WorldSave.generateNewWorld() creates the player
    // afterwards, New Game+ calls updateDifficulty() afterwards), so Current.player() still holds the previous
    // game's during generation. Not saved - it only matters while generating. null = cut nothing.
    private String generationDifficulty;
    public void setGenerationDifficulty(String difficultyName) { generationDifficulty = difficultyName; }
    public String getGenerationDifficulty() { return generationDifficulty; }

    /**
     * Round 241: how many fewer of each ordinary wasteland town template to PLACE, keyed "biome/template".
     * The total is the difficulty's Neutral cut + Ruined cut (TuningData.worldGen*TownCutFor): a functioning
     * Neutral town that is cut must not be left behind as one more ruin, so both come off the towns placed,
     * and TownRestoration.seedFunctioningNeutralTowns() then seeds that many fewer Neutral ones.
     * <p>
     * Taken at PLACEMENT rather than by deleting towns afterwards because world-gen lays its roads BETWEEN the towns it placed -
     * a deleted one would leave a road to nowhere. The cost is that the same seed gives a different map on a
     * different difficulty (fewer placements draw fewer random numbers). Only the waste biome's own templates
     * qualify (TownRestoration.isWastelandTown(): inert on a plane without town reconstruction); spread
     * round-robin over them, and none is cut below one.
     */
    private Map<String, Integer> wasteTownPlacementCuts() {
        Map<String, Integer> cuts = new LinkedHashMap<>();
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        int neutralCut = tuning.worldGenNeutralTownCutFor(generationDifficulty);
        int ruinedCut = tuning.worldGenRuinedTownCutFor(generationDifficulty);
        int wanted = neutralCut + ruinedCut;
        if (wanted <= 0) {
            System.out.println("[TFR-WorldGenTowns] difficulty " + generationDifficulty + ": no wasteland towns cut");
            return cuts;
        }
        List<String> keys = new ArrayList<>();
        List<Integer> counts = new ArrayList<>();
        for (BiomeData biome : data.GetBiomes()) {
            for (PointOfInterestData poi : biome.getPointsOfInterest()) {
                if (isOrdinaryTownData(poi) && TownRestoration.isWastelandTown(poi) && poi.count > 1) {
                    keys.add(biome.name + "/" + poi.name);
                    counts.add(poi.count);
                }
            }
        }
        int left = wanted;
        boolean progress = true;
        while (left > 0 && progress) {
            progress = false;
            for (int i = 0; i < keys.size() && left > 0; i++) {
                int already = cuts.getOrDefault(keys.get(i), 0);
                if (counts.get(i) - already > 1) {
                    cuts.put(keys.get(i), already + 1);
                    left--;
                    progress = true;
                }
            }
        }
        System.out.println("[TFR-WorldGenTowns] difficulty " + generationDifficulty + ": placing " + (wanted - left)
                + " fewer wasteland town(s) (" + neutralCut + " functioning Neutral + " + ruinedCut + " ruined"
                + (left > 0 ? "; " + left + " could not be cut - the templates ran out" : "") + ") - " + cuts);
        return cuts;
    }
    private static int starTownExclusionRadius() {
        int r = Config.instance().getTuningData().starTownExclusionRadiusTiles;
        return r > 0 ? r : 24;
    }
    /** Round 98 (user spec 2026-09-03): ordinary towns keep TuningData.townMinSpacingTiles from every town placed so far. */
    private boolean tooCloseToPlacedTown(List<PointOfInterest> placed, double x, double y) {
        int min = Config.instance().getTuningData().townMinSpacingTiles;
        int ringMin = Math.max(min, Config.instance().getTuningData().ringCityTownExclusionTiles); // round 102
        if (min <= 0 && ringMin <= 0)
            return false;
        for (PointOfInterest t : placed) {
            boolean ring = t.getData() != null && t.getData().name != null && t.getData().name.contains(" Town Center");
            int limit = ring ? ringMin : min;
            if (limit > 0 && Math.hypot(x - t.getPosition().x / data.tileSize, y - t.getPosition().y / data.tileSize) < limit)
                return true;
        }
        return false;
    }
    /**
     * Round 99 (user spec 2026-09-03): ids of the towns/capitals reachable by road from the tile
     * (startTileX, startTileY). Flood fill over road-bit tiles (8-neighborhood); a town counts as
     * reached when the flood touches any tile within two tiles of it, and the flood then also continues
     * from the road tiles around that town (world-gen roads may stop at a town's edge). Used by
     * TerritoryControl.connectCapturedTownByRoad to link a new holding to the closest town that is
     * already road-connected to the owner's capital.
     */
    public java.util.Set<String> roadConnectedTownIds(int startTileX, int startTileY) {
        java.util.Set<String> reached = new java.util.HashSet<>();
        long roadBit = roadMask(); // round 346: both road kinds connect
        int w = getWidthInTiles(), h = getHeightInTiles(), ts = getTileSize();
        java.util.Map<Long, PointOfInterest> townAt = new java.util.HashMap<>();
        for (PointOfInterest poi : getAllPointOfInterest()) {
            String type = poi.getData() == null ? null : poi.getData().type;
            if (!"town".equals(type) && !"capital".equals(type))
                continue;
            int tx = (int) (poi.getPosition().x / ts), ty = (int) (poi.getPosition().y / ts);
            townAt.put(((long) tx << 32) | (ty & 0xffffffffL), poi);
        }
        boolean[][] seen = new boolean[w][h];
        java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
        java.util.function.BiConsumer<Integer, Integer> seed = (sx, sy) -> {
            for (int nx = sx - 2; nx <= sx + 2; nx++)
                for (int ny = sy - 2; ny <= sy + 2; ny++)
                    if (nx >= 0 && ny >= 0 && nx < w && ny < h && !seen[nx][ny] && (getBiome(nx, ny) & roadBit) != 0) {
                        seen[nx][ny] = true;
                        queue.add(new int[]{nx, ny});
                    }
        };
        seed.accept(startTileX, startTileY);
        while (!queue.isEmpty()) {
            int[] t = queue.poll();
            for (int nx = t[0] - 2; nx <= t[0] + 2; nx++) {
                for (int ny = t[1] - 2; ny <= t[1] + 2; ny++) {
                    PointOfInterest town = townAt.get(((long) nx << 32) | (ny & 0xffffffffL));
                    if (town != null && reached.add(town.getID()))
                        seed.accept(nx, ny);
                }
            }
            for (int nx = t[0] - 1; nx <= t[0] + 1; nx++)
                for (int ny = t[1] - 1; ny <= t[1] + 1; ny++)
                    if (nx >= 0 && ny >= 0 && nx < w && ny < h && !seen[nx][ny] && (getBiome(nx, ny) & roadBit) != 0) {
                        seen[nx][ny] = true;
                        queue.add(new int[]{nx, ny});
                    }
        }
        return reached;
    }
    /** Round 100: Ring Cities and Spawn are exempt from the world-gen link rules (their star roads are explicit).
     *  Round 253: so is Orazca, the star's hub - the spokes below are its roads. */
    private static boolean isRingOrSpawnTown(PointOfInterest t) {
        PointOfInterestData d = t.getData();
        return d != null && d.name != null && ("Spawn".equals(d.name) || d.name.contains(" Town Center")
                || TownRestoration.ORAZCA_POI_NAME.equals(d.name));
    }
    private static boolean roadLinkFull(List<PointOfInterest> towns, int[] degree, int idx, int maxLinks) {
        return !isRingOrSpawnTown(towns.get(idx)) && degree[idx] >= maxLinks;
    }
    private static void countRoadLink(List<PointOfInterest> towns, int[] degree, boolean[] anyLink, int a, int b) {
        anyLink[a] = true;
        anyLink[b] = true;
        if (!isRingOrSpawnTown(towns.get(a)) && !isRingOrSpawnTown(towns.get(b))) {
            degree[a]++;
            degree[b]++;
        }
    }
    private void recordStarTowns() {
        starTownTiles.clear();
        for (PointOfInterest poi : getAllPointOfInterest()) {
            if (poi.getData() == null || poi.getData().name == null || !poi.getData().name.startsWith("Waste Town Center"))
                continue;
            starTownTiles.add(new int[]{(int) (poi.getPosition().x / getTileSize()), (int) (poi.getPosition().y / getTileSize())});
        }
        System.out.println("[TFR-StarTowns] recorded " + starTownTiles.size() + " Center Town(s) at generation");
    }

    public int getPoiActiveTarget() {
        return poiActiveTarget;
    }

    public void setPoiActiveTarget(int target) {
        poiActiveTarget = target;
    }

    public boolean isDungeonRotationEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.dungeonRotationEnabled;
    }

    // Side-quest timers (user request 2026-08-08, QuestExpiry.java): the in-game day each active
    // quest's 30-day clock started, keyed by String.valueOf(quest.getID()). Kept OUTSIDE
    // AdventureQuestData deliberately - that class is Java-serialized into saves WITHOUT a
    // serialVersionUID, so adding a field there would break every existing save's quest list.
    // Stamped lazily by QuestExpiry's daily tick (a quest first seen by the tick starts its clock
    // then - at most one day of slack, and pre-feature saves' quests get a full fresh window).
    private final java.util.Map<String, Integer> questAcceptedDay = new java.util.HashMap<>();

    public java.util.Map<String, Integer> getQuestAcceptedDay() {
        return questAcceptedDay;
    }

    // Round 367 (the user: "cut the Quest time limit in half ... Only new quests"): each quest's own limit in days,
    // recorded when its clock starts (same key). A quest with no entry started before this round and keeps the old
    // limit (QuestExpiry.LEGACY_SIDE_QUEST_DAYS).
    private final java.util.Map<String, Integer> questDayLimit = new java.util.HashMap<>();

    public java.util.Map<String, Integer> getQuestDayLimit() {
        return questDayLimit;
    }

    // Random resource spawns (MOD_SCOPE.md, user request 2026-08-08): up to
    // ResourceSpawns.MAX_SPAWNS pickups scattered on the overworld, each an int[] of
    // {tileX, tileY, type, value, expiryDay} in world tile space. All spawn/expiry/pickup LOGIC
    // lives in ResourceSpawns (util) - this is just the persisted state, same save/load pattern
    // as the Territory Control maps above. The seeded flag distinguishes "never populated" (seed
    // 20 on first tick) from "legitimately below 20 mid-game" (player picked some up; the daily
    // tick tops the pool back up).
    private final List<int[]> resourceSpawns = new ArrayList<>();
    private boolean resourceSpawnsSeeded = false;
    // Round 336: the Bonfire item's fires - {tileX, tileY, dayBuilt}. A fire keeps the fog lifted BONFIRE_RADIUS tiles
    // around it on the day it is built and one tile less each day after, until nothing is left (isPersistentlyRevealed).
    public static final int BONFIRE_RADIUS = 15;
    private final List<int[]> bonfires = new ArrayList<>();
    private int bonfireStamp = 0; // bumped on every change, so WorldStage rebuilds its fire actors
    // Round 340: the Yin-Yang rune's other half - the tile it lies on, or null. Set by one use, the next use brings
    // the player here and picks it up (ConsoleCommandInterpreter "yinyang"). Saved as yinYangAnchor.
    private int[] yinYangAnchor;
    // Round 478: the lost-treasure hunts - one int[] per region, laid out by util/TreasureHunt's H_* indexes (target,
    // map crop, fragments, found, the region's obelisk). Saved as treasureHunts; treasureVersion 0 = never seeded, so
    // the first world-map tick seeds them - old saves included. The stamp tells WorldStage to rebuild its actors.
    private final List<int[]> treasureHunts = new ArrayList<>();
    private final List<int[]> treasureHoles = new ArrayList<>(); // {tileX, tileY, day, look, hunt} - dig holes (round 480: kept until the hunt's treasure is found)
    private int treasureVersion = 0;
    private int treasureStamp = 0;

    public List<int[]> getTreasureHunts() {
        return treasureHunts;
    }

    public List<int[]> getTreasureHoles() {
        return treasureHoles;
    }

    public int getTreasureVersion() {
        return treasureVersion;
    }

    public void setTreasureVersion(int version) {
        treasureVersion = version;
    }

    public int getTreasureStamp() {
        return treasureStamp;
    }

    public void bumpTreasureStamp() {
        treasureStamp++;
    }

    // Round 484 - towns being pillaged (util/TownPillage): town POI id -> {start day, raiders beaten, raiders at once,
    // reminder given 0/1}, and the week of the last weekly roll (-1 = none yet). Saved; old saves read without them.
    private final java.util.HashMap<String, int[]> pillages = new java.util.HashMap<>();
    private int pillageWeek = -1;

    public java.util.HashMap<String, int[]> getPillages() {
        return pillages;
    }

    public int getPillageWeek() {
        return pillageWeek;
    }

    public void setPillageWeek(int week) {
        pillageWeek = week;
    }

    /** Round 478: the minimap image WITHOUT the fog of war (getBiomeImage() returns the fogged copy when fog is on) - the
     *  treasure map shows land the player has never seen. Read-only for callers. */
    public Pixmap getCleanBiomeImage() {
        return biomeImage;
    }
    // Round 346: PlayerRoads.NETWORK_VERSION once the Capitol's road network was laid in this world (saved as
    // playerRoadsBuilt); 0 = never, and a save with a Capitol lays it on load.
    private int playerRoadsBuilt;

    public int getPlayerRoadsBuilt() {
        return playerRoadsBuilt;
    }

    public void setPlayerRoadsBuilt(int version) {
        playerRoadsBuilt = version;
    }
    // Round 351: RoadNetwork.VERSION this world's roads follow (saved as roadsNormalized); 0 = laid before the rules,
    // and RoadNetwork.migrateOnLoad() normalizes such a save once.
    private int roadsNormalized;

    public int getRoadsNormalized() {
        return roadsNormalized;
    }

    // Round 394: DungeonRotation.BALANCE_VERSION this world's dungeon mix follows (saved as rotationBalanced); 0 = a save
    // from before the per-kind balance - DungeonRotation.balanceOnLoad() balances it once.
    private int rotationBalanced;

    public int getRotationBalanced() {
        return rotationBalanced;
    }

    public void setRotationBalanced(int version) {
        rotationBalanced = version;
    }

    public void setRoadsNormalized(int version) {
        roadsNormalized = version;
    }

    // Round 370: the plaza layout this world's plazas follow (saved as plazaLayout); below PlayerRoads.PLAZA_LAYOUT a
    // save's plazas are laid again, centred, once on load. A new world lays them centred from the start.
    private int plazaLayout = forge.adventure.util.PlayerRoads.PLAZA_LAYOUT;

    public int getPlazaLayout() {
        return plazaLayout;
    }

    public void setPlazaLayout(int layout) {
        plazaLayout = layout;
    }
    private int yinYangStamp = 0;

    public int[] getYinYangAnchor() {
        return yinYangAnchor;
    }

    public int getYinYangStamp() {
        return yinYangStamp;
    }

    public void setYinYangAnchor(int[] tile) {
        yinYangAnchor = tile;
        yinYangStamp++;
    }

    /** A walkable tile at or next to the anchor - the anchor itself, else the nearest free neighbor within 2 tiles,
     *  else null (a growth ring can have grown a tree over the half since it was set down). */
    public int[] yinYangLanding() {
        if (yinYangAnchor == null)
            return null;
        int ts = getTileSize();
        for (int ring = 0; ring <= 2; ring++)
            for (int dx = -ring; dx <= ring; dx++)
                for (int dy = -ring; dy <= ring; dy++) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != ring)
                        continue;
                    int tx = yinYangAnchor[0] + dx, ty = yinYangAnchor[1] + dy;
                    if (tx < 0 || ty < 0 || tx >= width || ty >= height)
                        continue;
                    if (!collidingTile(new Rectangle(tx * ts + 2, ty * ts + 2, ts - 4, ts - 4)))
                        return new int[]{tx, ty};
                }
        return null;
    }

    public List<int[]> getBonfires() {
        return bonfires;
    }

    public int getBonfireStamp() {
        return bonfireStamp;
    }

    /** Round 336: the tiles a fire still lights today - BONFIRE_RADIUS the day it was built, one less each day after. */
    public int bonfireRadius(int[] fire) {
        return Math.max(0, BONFIRE_RADIUS - (getCurrentDay() - fire[2]));
    }

    public int[] addBonfire(int tileX, int tileY) {
        int[] fire = {tileX, tileY, getCurrentDay()};
        bonfires.add(fire);
        bonfireStamp++;
        return fire;
    }

    /** A fire still burning within `within` tiles of the tile, or null. */
    public int[] liveBonfireNear(int tileX, int tileY, int within) {
        for (int[] fire : bonfires) {
            int dx = fire[0] - tileX, dy = fire[1] - tileY;
            if (bonfireRadius(fire) > 0 && dx * dx + dy * dy <= within * within)
                return fire;
        }
        return null;
    }

    /** Drops the fires that have burnt out; returns them. */
    public List<int[]> removeDeadBonfires() {
        List<int[]> dead = new ArrayList<>();
        for (int[] fire : bonfires)
            if (bonfireRadius(fire) <= 0)
                dead.add(fire);
        if (!dead.isEmpty()) {
            bonfires.removeAll(dead);
            bonfireStamp++;
        }
        return dead;
    }
    /** Round 256: has this save had its settlements swept of obstacles? Worlds generated before round 256 get
     *  the sweep once, at load. */
    // Round 256: the one-time obstacle sweep around settlements. Round 336: an int - the sweep set this save has had;
    // a save below OBSTACLE_SWEEP sweeps again on load (every place with a map now, and after every growth ring -
    // see clearObstaclesAroundPlaces()). Older saves hold 1 (round 256's boolean) and so sweep once more.
    public static final int OBSTACLE_SWEEP = 336;
    private int obstacleSweep = 0;
    /** Round 294 (the barrier): the tiles world generation walled off - the land outside the six decorated circles.
     *  Its own layer, [x][rawY] like terrainMap, rather than a spare terrainMap bit, so nothing that decodes a
     *  terrain value has to know about it. Null for a world made before round 294. See computeBarrier(). */
    private boolean[][] barrierMap;
    private int barrierTileCount;
    private int barrierVersion;

    public List<int[]> getResourceSpawns() {
        return resourceSpawns;
    }

    public boolean isResourceSpawnsSeeded() {
        return resourceSpawnsSeeded;
    }

    public void setResourceSpawnsSeeded(boolean seeded) {
        resourceSpawnsSeeded = seeded;
    }

    public Random getRandom() {
        return random;
    }

    static public int highestBiome(long biome) {
        return (int) (Math.log(Long.highestOneBit(biome)) / Math.log(2));
    }

    public boolean collidingTile(Rectangle boundingRect) {

        int xLeft = (int) boundingRect.getX() / getTileSize();
        int yTop = (int) boundingRect.getY() / getTileSize();
        int xRight = (int) ((boundingRect.getX() + boundingRect.getWidth()) / getTileSize());
        int yBottom = (int) ((boundingRect.getY() + boundingRect.getHeight()) / getTileSize());

        if (isColliding(xLeft, yTop))
            return true;
        if (isColliding(xLeft, yBottom))
            return true;
        if (isColliding(xRight, yBottom))
            return true;
        if (isColliding(xRight, yTop))
            return true;

        return false;
    }

    public void loadWorldData() {
        if (worldDataLoaded)
            return;

        FileHandle handle = Config.instance().getFile(Paths.WORLD);
        String rawJson = handle.readString();
        this.data = (new Json()).fromJson(WorldData.class, rawJson);
        biomeTexture = new BiomeTexture[data.GetBiomes().size() + 2]; // round 346: + the player road above the old road

        int biomeIndex = 0;
        for (BiomeData biome : data.GetBiomes()) {

            biomeTexture[biomeIndex] = new BiomeTexture(biome, getTerrainTileSize()); // round 300: 2x terrain
            biomeIndex++;
        }
        biomeTexture[biomeIndex] = new BiomeTexture(data.roadTileset, getTerrainTileSize());
        // Round 346: the player road - the cobbles laid between the Capitol and the player's towns (PlayerRoads) - is
        // its own layer one bit above the old road, drawn and joined up by the same rule; a plane without the tileset
        // draws it as the old road.
        biomeTexture[biomeIndex + 1] = new BiomeTexture(data.playerRoadTileset != null ? data.playerRoadTileset
                : data.roadTileset, getTerrainTileSize());
        barrierTextures = loadBarrierTextures(); // round 294
        worldDataLoaded = true;
    }

    @Override
    public void load(SaveFileData saveFileData) {

        if (biomeImage != null) {
            biomeImage.dispose();
            biomeImage = null;
        }

        loadWorldData();

        // World is a process-lifetime singleton (WorldSave.currentSave), reused across every
        // save load/new game within one app run - reset here for the same reason generateNew()
        // resets dayCount/colorTerritoryRadius/structureSwapCache below (adversarial review
        // 2026-08-13: this lazy cache was left out of both reset points, so loading a second,
        // different-land save in the same session kept computing the fully-explored percentage
        // against the FIRST save's land-tile count).
        cachedLandTileTotal = -1;
        // Round 272: same reasoning for the terrain-decoding caches - a second save loaded in one app
        // run is a different world, with its castles somewhere else (see holdsWasteSpaceValue()).
        castleKeepTiles = null;
        cachedWasteBiomeIndex = -2;
        drawableTerrainIndexCache.clear();

        biomeImage = saveFileData.readPixmap("biomeImage");
        biomeImagePng = saveFileData.get("biomeImage");
        biomeMap = (long[][]) saveFileData.readObject("biomeMap");
        terrainMap = (int[][]) saveFileData.readObject("terrainMap");


        width = saveFileData.readInt("width");
        height = saveFileData.readInt("height");
        mapObjectIds = new SpritesDataMap(getChunkSize(), this.data.tileSize, this.data.width / getChunkSize());
        mapObjectIds.load(saveFileData.readSubData("mapObjectIds"));
        mapPoiIds = new PointOfInterestMap(getChunkSize(), this.data.tileSize, this.data.width / getChunkSize(), this.data.height / getChunkSize());
        mapPoiIds.load(saveFileData.readSubData("mapPoiIds"));
        long seedBefore = seed;
        seed = saveFileData.readLong("seed");
        if (seed != seedBefore) // round 906: a reload of the same world keeps its patterns (seconds of background work)
            resetSeedCaches();
        loadBarrier(saveFileData); // round 294
        // Engine merge 12.16 (upstream #13350): WorldSave replaces the whole world when load throws, so a failure here
        // must not escape. Off on TFR's plane (keepWorldPlacesOnLoad, see placeMissingPointsOfInterest).
        try {
            if (placeMissingPointsOfInterest())
                rebuildBiomeImage();
        } catch (Exception e) {
            e.printStackTrace();
        }

        Object exploredObj = saveFileData.readObject("explored");
        if (exploredObj instanceof boolean[][] && ((boolean[][]) exploredObj).length == width) {
            explored = (boolean[][]) exploredObj;
        } else {
            // Save predates fog of war (or dimensions don't match) - default to fully revealed
            // rather than retroactively fogging a save that was made without this feature.
            explored = new boolean[width][height];
            for (boolean[] row : explored) Arrays.fill(row, true);
        }
        rebuildFogOfWarPixmap();

        // Saves predating the day/night cycle simply don't have these keys - readFloat/readInt
        // default to 0, so fall back to the same fresh-world start used by the field initializers.
        dayProgress = saveFileData.containsKey("dayProgress") ? saveFileData.readFloat("dayProgress") : 0.375f;
        dayCount = saveFileData.containsKey("dayCount") ? saveFileData.readInt("dayCount") : 1;
        fogOfWarStage2Revealed = saveFileData.containsKey("fogOfWarStage2Revealed") && saveFileData.readBool("fogOfWarStage2Revealed");
        mapIconLayout = saveFileData.containsKey("mapIconLayout") ? saveFileData.readInt("mapIconLayout") : 0; // round 249
        townTerritoryAnchor = saveFileData.containsKey("townTerritoryAnchor") ? saveFileData.readInt("townTerritoryAnchor") : 0; // round 293
        territoryContiguity = saveFileData.containsKey("territoryContiguity") ? saveFileData.readInt("territoryContiguity") : 0; // round 654

        colorNextAttackDay.clear();
        if (saveFileData.containsKey("colorNextAttackDay")) {
            //noinspection unchecked
            colorNextAttackDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("colorNextAttackDay"));
        }
        openingWaveSent = !saveFileData.containsKey("openingWaveSent") || saveFileData.readBool("openingWaveSent"); // round 422
        ngPlusWaveMages = saveFileData.containsKey("ngPlusWaveMages") ? saveFileData.readInt("ngPlusWaveMages") : 0; // round 425
        boolean[] warIntro = forge.adventure.util.WarIntro.readState(saveFileData); // round 1005
        warIntroShown = warIntro[0];
        warIntroOldSave = warIntro[1];
        mirrorGear = saveFileData.containsKey(forge.adventure.util.MirrorGear.KEY)
                && saveFileData.readBool(forge.adventure.util.MirrorGear.KEY); // round 1030: an older save is off
        mirrorGearNoticeShown = saveFileData.containsKey(forge.adventure.util.MirrorGear.NOTICE_KEY)
                && saveFileData.readBool(forge.adventure.util.MirrorGear.NOTICE_KEY);
        forge.adventure.util.Ironman.read(saveFileData); // round 1113: an Iron-man run's keys, absent = a normal game

        colorTerritoryRadius.clear();
        if (saveFileData.containsKey("colorTerritoryRadius")) {
            //noinspection unchecked
            colorTerritoryRadius.putAll((java.util.Map<String, Integer>) saveFileData.readObject("colorTerritoryRadius"));
        }

        defeatedColors.clear();
        if (saveFileData.containsKey("defeatedColors")) {
            //noinspection unchecked
            defeatedColors.addAll((java.util.Set<String>) saveFileData.readObject("defeatedColors"));
        }

        forcedPlayerTargetPending.clear();
        if (saveFileData.containsKey("forcedPlayerTargetPending")) {
            //noinspection unchecked
            forcedPlayerTargetPending.addAll((java.util.Set<String>) saveFileData.readObject("forcedPlayerTargetPending"));
        }

        colorDefeatDay.clear();
        if (saveFileData.containsKey("colorDefeatDay")) {
            //noinspection unchecked
            colorDefeatDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("colorDefeatDay"));
        }

        // Absent key = empty map = no color on cooldown, which is the correct migration for a save
        // written before this existed.
        capitolTargetedDay.clear();
        if (saveFileData.containsKey("capitolTargetedDay")) {
            //noinspection unchecked
            capitolTargetedDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("capitolTargetedDay"));
        }
        rallyLastTargetId = saveFileData.containsKey("rallyLastTargetId") ? saveFileData.readString("rallyLastTargetId") : null;

        townTerritoryRadius.clear();
        if (saveFileData.containsKey("townTerritoryRadius")) {
            //noinspection unchecked
            townTerritoryRadius.putAll((java.util.Map<String, Integer>) saveFileData.readObject("townTerritoryRadius"));
        }

        townLastGrowthDay.clear();
        if (saveFileData.containsKey("townLastGrowthDay")) {
            //noinspection unchecked
            townLastGrowthDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("townLastGrowthDay"));
        }

        colorEditionShards.clear();
        if (saveFileData.containsKey("colorEditionShards")) {
            //noinspection unchecked
            colorEditionShards.putAll((java.util.Map<String, java.util.List<String>>) saveFileData.readObject("colorEditionShards"));
        }

        // Round 626: the History replay's record. A save without one starts it in WorldSave's load, once
        // pointOfInterestChanges (whose restored flags make a town the player's) has loaded too.
        history = null;
        if (saveFileData.containsKey("replayHistory")) {
            try {
                history = WorldHistory.fromBytes((byte[]) saveFileData.readObject("replayHistory"));
            } catch (Exception e) {
                System.err.println("[TFR-History] the saved history could not be read (" + e + ") - it starts again today");
            }
        }

        standingsHistoryWeeks.clear();
        standingsHistoryCounts.clear();
        standingsHistoryLastWeek = -1;
        if (saveFileData.containsKey("standingsHistoryWeeks")) {
            //noinspection unchecked
            standingsHistoryWeeks.addAll((java.util.List<Integer>) saveFileData.readObject("standingsHistoryWeeks"));
            //noinspection unchecked
            standingsHistoryCounts.putAll((java.util.Map<String, java.util.List<Integer>>) saveFileData.readObject("standingsHistoryCounts"));
            if (!standingsHistoryWeeks.isEmpty())
                standingsHistoryLastWeek = standingsHistoryWeeks.get(standingsHistoryWeeks.size() - 1);
        }

        resourceSpawns.clear();
        if (saveFileData.containsKey("resourceSpawns")) {
            //noinspection unchecked
            resourceSpawns.addAll((List<int[]>) saveFileData.readObject("resourceSpawns"));
        }
        resourceSpawnsSeeded = saveFileData.containsKey("resourceSpawnsSeeded") && saveFileData.readInt("resourceSpawnsSeeded") != 0;
        yinYangAnchor = saveFileData.containsKey("yinYangAnchor") ? (int[]) saveFileData.readObject("yinYangAnchor") : null; // round 340
        yinYangStamp++;
        treasureHunts.clear(); // round 478
        if (saveFileData.containsKey("treasureHunts")) {
            //noinspection unchecked
            treasureHunts.addAll((List<int[]>) saveFileData.readObject("treasureHunts"));
        }
        treasureVersion = saveFileData.containsKey("treasureVersion") ? saveFileData.readInt("treasureVersion") : 0;
        treasureHoles.clear();
        if (saveFileData.containsKey("treasureHoles")) {
            //noinspection unchecked
            treasureHoles.addAll((List<int[]>) saveFileData.readObject("treasureHoles"));
        }
        treasureStamp++;
        pillages.clear(); // round 484
        if (saveFileData.containsKey("pillages")) {
            //noinspection unchecked
            pillages.putAll((java.util.Map<String, int[]>) saveFileData.readObject("pillages"));
        }
        pillageWeek = saveFileData.containsKey("pillageWeek") ? saveFileData.readInt("pillageWeek") : -1;
        bonfires.clear(); // round 336
        if (saveFileData.containsKey("bonfires")) {
            //noinspection unchecked
            bonfires.addAll((List<int[]>) saveFileData.readObject("bonfires"));
        }
        bonfireStamp++;
        obstacleSweep = saveFileData.containsKey("obstaclesSwept") ? saveFileData.readInt("obstaclesSwept") : 0;
        playerRoadsBuilt = saveFileData.containsKey("playerRoadsBuilt") ? saveFileData.readInt("playerRoadsBuilt") : 0; // round 346
        roadsNormalized = saveFileData.containsKey("roadsNormalized") ? saveFileData.readInt("roadsNormalized") : 0; // round 351
        rotationBalanced = saveFileData.containsKey("rotationBalanced") ? saveFileData.readInt("rotationBalanced") : 0; // round 394
        plazaLayout = saveFileData.containsKey("plazaLayout") ? saveFileData.readInt("plazaLayout") : 0; // round 370
        ResourceSpawns.forceResync(); // actors on WorldStage must rebuild from this loaded state

        poiDespawnDay.clear();
        if (saveFileData.containsKey("poiDespawnDay")) {
            //noinspection unchecked
            poiDespawnDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("poiDespawnDay"));
        }
        poiRespawnDay.clear();
        if (saveFileData.containsKey("poiRespawnDay")) {
            //noinspection unchecked
            poiRespawnDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("poiRespawnDay"));
        }
        poiFailedAttempts.clear();
        if (saveFileData.containsKey("poiFailedAttempts")) {
            //noinspection unchecked
            poiFailedAttempts.putAll((java.util.Map<String, Integer>) saveFileData.readObject("poiFailedAttempts"));
        }
        poiLootedDay.clear();
        if (saveFileData.containsKey("poiLootedDay")) {
            //noinspection unchecked
            poiLootedDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("poiLootedDay"));
        }
        poiLootHeldDay.clear(); // round 257
        if (saveFileData.containsKey("poiLootHeldDay")) {
            //noinspection unchecked
            poiLootHeldDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("poiLootHeldDay"));
        }
        lairClearCount.clear(); // round 299
        if (saveFileData.containsKey("lairClearCount")) {
            //noinspection unchecked
            lairClearCount.putAll((java.util.Map<String, Integer>) saveFileData.readObject("lairClearCount"));
        }
        lairBossDownDay.clear(); // round 299
        if (saveFileData.containsKey("lairBossDownDay")) {
            //noinspection unchecked
            lairBossDownDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("lairBossDownDay"));
        }
        oncePaidRewards.clear(); // round 299
        if (saveFileData.containsKey("oncePaidRewards")) {
            //noinspection unchecked
            oncePaidRewards.putAll((java.util.Map<String, Integer>) saveFileData.readObject("oncePaidRewards"));
        }
        // Round 303: an older save's doodads are placed again on the first chunk drawn - see rescatterDoodads().
        doodadSet = saveFileData.containsKey("doodadSet") ? saveFileData.readInt("doodadSet") : 0;
        // Round 307: the patch bands and ground art this save was laid out and baked from - see migrateGround().
        String savedPatches = saveFileData.readString("groundPatches"), savedArt = saveFileData.readString("groundArt");
        groundPatches = savedPatches != null ? savedPatches : "";
        groundArt = savedArt != null ? savedArt : "";
        arenaWinWeek.clear();
        if (saveFileData.containsKey("arenaWinWeek")) {
            //noinspection unchecked
            arenaWinWeek.putAll((java.util.Map<String, Integer>) saveFileData.readObject("arenaWinWeek"));
        }
        arenaWinWeekPrev.clear(); // round 728
        if (saveFileData.containsKey("arenaWinWeekPrev")) {
            //noinspection unchecked
            arenaWinWeekPrev.putAll((java.util.Map<String, Integer>) saveFileData.readObject("arenaWinWeekPrev"));
        }
        innWinWeek.clear(); // round 527
        if (saveFileData.containsKey("innWinWeek")) {
            //noinspection unchecked
            innWinWeek.putAll((java.util.Map<String, Integer>) saveFileData.readObject("innWinWeek"));
        }
        arenaLossesToday.clear(); // round 586
        if (saveFileData.containsKey("arenaLossesToday")) {
            //noinspection unchecked
            arenaLossesToday.putAll((java.util.Map<String, Integer>) saveFileData.readObject("arenaLossesToday"));
        }
        arenaLossDay = saveFileData.containsKey("arenaLossDay") ? saveFileData.readInt("arenaLossDay") : -1;
        java.util.Arrays.fill(templeKills, 0f); // round 559
        if (saveFileData.containsKey("templeKills")) {
            float[] saved = (float[]) saveFileData.readObject("templeKills");
            System.arraycopy(saved, 0, templeKills, 0, Math.min(templeKills.length, saved.length));
        }
        templeWeek = saveFileData.containsKey("templeWeek") ? saveFileData.readInt("templeWeek") : -1;
        String wrath = saveFileData.containsKey("wrathColor") ? saveFileData.readString("wrathColor") : null; // round 813
        wrathColor = wrath == null || wrath.isEmpty() ? null : wrath;
        wrathWeek = saveFileData.containsKey("wrathWeek") ? saveFileData.readInt("wrathWeek") : -1;
        wrathStatus = saveFileData.containsKey("wrathStatus") ? saveFileData.readInt("wrathStatus") : 0;
        String hunter = saveFileData.containsKey("wrathEnemy") ? saveFileData.readString("wrathEnemy") : null; // round 814
        wrathEnemy = hunter == null ? "" : hunter;
        wrathSpeed = saveFileData.containsKey("wrathSpeed") ? saveFileData.readFloat("wrathSpeed") : 0f;
        wrathX = saveFileData.containsKey("wrathX") ? saveFileData.readFloat("wrathX") : 0f;
        wrathY = saveFileData.containsKey("wrathY") ? saveFileData.readFloat("wrathY") : 0f;
        caveChampion.clear();
        if (saveFileData.containsKey("caveChampion")) {
            //noinspection unchecked
            caveChampion.putAll((java.util.Map<String, String>) saveFileData.readObject("caveChampion"));
        }
        enemyPermanentKillCount.clear();
        if (saveFileData.containsKey("enemyPermanentKillCount")) {
            //noinspection unchecked
            enemyPermanentKillCount.putAll((java.util.Map<String, Integer>) saveFileData.readObject("enemyPermanentKillCount"));
        }
        // Round 375: absent on an older save - the counts start empty and LegendSpawns seeds them once.
        legendSightingCount.clear();
        if (saveFileData.containsKey("legendSightingCount")) {
            //noinspection unchecked
            legendSightingCount.putAll((java.util.Map<String, Integer>) saveFileData.readObject("legendSightingCount"));
        }
        lastLegendSightingDay = saveFileData.containsKey("lastLegendSightingDay") ? saveFileData.readInt("lastLegendSightingDay") : -1;
        // Round 377: absent on an older save - an active dungeon's age starts the day it is first found near the player.
        dungeonAppearedDay.clear();
        if (saveFileData.containsKey("dungeonAppearedDay")) {
            //noinspection unchecked
            dungeonAppearedDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("dungeonAppearedDay"));
        }
        dungeonClearedDay.clear();
        if (saveFileData.containsKey("dungeonClearedDay")) {
            //noinspection unchecked
            dungeonClearedDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("dungeonClearedDay"));
        }
        legendSightingsSeeded = saveFileData.containsKey("legendSightingsSeeded") && saveFileData.readBool("legendSightingsSeeded");
        poiActiveTarget = saveFileData.containsKey("poiActiveTarget") ? saveFileData.readInt("poiActiveTarget") : 0;
        capitolLostColors.clear();
        if (saveFileData.containsKey("capitolLostColors"))
            for (String c : saveFileData.readString("capitolLostColors").split(";"))
                if (!c.trim().isEmpty())
                    capitolLostColors.add(c.trim());
        ringVisitedTiles.clear();
        if (saveFileData.containsKey("ringVisitedTiles"))
            for (String t : saveFileData.readString("ringVisitedTiles").split(";"))
                if (!t.trim().isEmpty())
                    ringVisitedTiles.add(t.trim());
        ringTargetDays.clear();
        if (saveFileData.containsKey("ringTargetDays")) {
            for (String entry : saveFileData.readString("ringTargetDays").split(";")) {
                int eq = entry.lastIndexOf('=');
                if (eq > 0)
                    try { ringTargetDays.put(entry.substring(0, eq), Integer.parseInt(entry.substring(eq + 1).trim())); }
                    catch (NumberFormatException ignored) { }
            }
        }
        starTownTiles.clear();
        if (saveFileData.containsKey("starTownTiles")) {
            for (String pair : saveFileData.readString("starTownTiles").split(";")) {
                String[] xy = pair.split(",");
                if (xy.length == 2)
                    try { starTownTiles.add(new int[]{Integer.parseInt(xy[0].trim()), Integer.parseInt(xy[1].trim())}); }
                    catch (NumberFormatException ignored) { }
            }
        }
        questAcceptedDay.clear();
        if (saveFileData.containsKey("questAcceptedDay")) {
            //noinspection unchecked
            questAcceptedDay.putAll((java.util.Map<String, Integer>) saveFileData.readObject("questAcceptedDay"));
        }
        questDayLimit.clear();
        if (saveFileData.containsKey("questDayLimit")) { // round 367
            //noinspection unchecked
            questDayLimit.putAll((java.util.Map<String, Integer>) saveFileData.readObject("questDayLimit"));
        }
        // rebuildPlayerTownVision() is deliberately NOT called here: WorldSave.load() loads this
        // World BEFORE pointOfInterestChanges, and the rebuild reads town-ownership flags from
        // pointOfInterestChanges - calling it now would cache the PREVIOUS session's ownership.
        // WorldSave.load() calls it once both halves are loaded.

        // Repair generic "Waste Town ..." display names left behind by the name-pool drain bug
        // (see BiomeData.getNewTownName()); no-ops on stock planes and on already-repaired saves.
        TownRestoration.migrateGenericTownNames(this);
        // Repair any color missing its capital (worlds generated before the placement
        // safeguards); idempotent, inert unless territoryControlEnabled.
        TerritoryControl.repairMissingCapitals(this);
        // Round 256: the obstacle sweep is a generation step, so a world made before it keeps whatever rocks and
        // dead trees landed inside a settlement's icon - which is what the user was looking at. Run it once here
        // and remember, the same shape as round 249's one-time map-icon re-bake. A swept world finds nothing.
        if (obstacleSweep < OBSTACLE_SWEEP) {
            obstacleSweep = OBSTACLE_SWEEP;
            clearObstaclesAroundPlaces(null, null, true);
        }
        sealSea("on load"); // round 690: worlds made before it walked on the sea in places
    }

    @Override
    public SaveFileData save() {

        SaveFileData data = new SaveFileData();

        byte[] png = getBiomeImagePng();
        if (png != null)
            data.put("biomeImage", png);
        data.storeObject("biomeMap", biomeMap);
        data.storeObject("terrainMap", terrainMap);
        data.store("width", width);
        data.store("height", height);
        data.store("mapObjectIds", mapObjectIds.save());
        data.store("mapPoiIds", mapPoiIds.save());
        data.store("seed", seed);
        data.storeObject("explored", explored);
        data.store("dayProgress", dayProgress);
        data.store("dayCount", dayCount);
        data.store("fogOfWarStage2Revealed", fogOfWarStage2Revealed);
        data.store("mapIconLayout", mapIconLayout); // round 249
        data.store("townTerritoryAnchor", townTerritoryAnchor); // round 293
        data.store("territoryContiguity", territoryContiguity); // round 654
        data.storeObject("colorTerritoryRadius", colorTerritoryRadius);
        data.storeObject("defeatedColors", defeatedColors);
        data.storeObject("forcedPlayerTargetPending", forcedPlayerTargetPending);
        data.storeObject("colorDefeatDay", colorDefeatDay);
        data.storeObject("capitolTargetedDay", capitolTargetedDay);
        if (rallyLastTargetId != null)
            data.store("rallyLastTargetId", rallyLastTargetId);
        data.storeObject("townTerritoryRadius", townTerritoryRadius);
        data.storeObject("townLastGrowthDay", townLastGrowthDay);
        data.storeObject("colorEditionShards", colorEditionShards);
        data.storeObject("standingsHistoryWeeks", new ArrayList<>(standingsHistoryWeeks));
        data.storeObject("standingsHistoryCounts", standingsHistoryCounts);
        data.storeObject("resourceSpawns", new ArrayList<>(resourceSpawns));
        data.storeObject("bonfires", new ArrayList<>(bonfires)); // round 336
        if (yinYangAnchor != null) // round 340
            data.storeObject("yinYangAnchor", yinYangAnchor);
        data.store("resourceSpawnsSeeded", resourceSpawnsSeeded ? 1 : 0);
        data.storeObject("treasureHunts", new ArrayList<>(treasureHunts)); // round 478
        data.storeObject("treasureHoles", new ArrayList<>(treasureHoles));
        data.store("treasureVersion", treasureVersion);
        data.storeObject("pillages", new java.util.HashMap<>(pillages)); // round 484
        data.store("pillageWeek", pillageWeek);
        data.store("obstaclesSwept", obstacleSweep);
        data.store("playerRoadsBuilt", playerRoadsBuilt); // round 346
        data.store("roadsNormalized", roadsNormalized); // round 351
        data.store("rotationBalanced", rotationBalanced); // round 394
        data.store("plazaLayout", plazaLayout); // round 370
        saveBarrier(data); // round 294
        data.storeObject("poiDespawnDay", poiDespawnDay);
        data.storeObject("poiRespawnDay", poiRespawnDay);
        data.storeObject("poiFailedAttempts", poiFailedAttempts);
        data.storeObject("poiLootedDay", poiLootedDay);
        data.storeObject("poiLootHeldDay", poiLootHeldDay); // round 257
        data.storeObject("lairClearCount", lairClearCount); // round 299
        data.storeObject("lairBossDownDay", lairBossDownDay); // round 299
        data.storeObject("oncePaidRewards", oncePaidRewards); // round 299
        data.store("doodadSet", doodadSet); // round 303
        data.store("groundPatches", groundPatches); // round 307
        data.store("groundArt", groundArt);
        data.storeObject("arenaWinWeek", arenaWinWeek);
        data.storeObject("arenaWinWeekPrev", new java.util.HashMap<>(arenaWinWeekPrev)); // round 728
        data.storeObject("innWinWeek", innWinWeek); // round 527
        data.storeObject("arenaLossesToday", new java.util.HashMap<>(arenaLossesToday)); // round 586
        data.store("arenaLossDay", arenaLossDay);
        data.storeObject("templeKills", templeKills.clone()); // round 559
        data.store("templeWeek", templeWeek);
        data.store("wrathColor", wrathColor == null ? "" : wrathColor); // round 813
        data.store("wrathWeek", wrathWeek);
        data.store("wrathStatus", wrathStatus);
        data.store("wrathEnemy", wrathEnemy); // round 814
        data.store("wrathSpeed", wrathSpeed);
        data.store("wrathX", wrathX);
        data.store("wrathY", wrathY);
        data.storeObject("caveChampion", caveChampion);
        data.storeObject("enemyPermanentKillCount", enemyPermanentKillCount);
        data.storeObject("legendSightingCount", legendSightingCount); // round 375
        data.store("lastLegendSightingDay", lastLegendSightingDay);
        data.store("legendSightingsSeeded", legendSightingsSeeded);
        data.storeObject("dungeonAppearedDay", dungeonAppearedDay); // round 377
        data.storeObject("dungeonClearedDay", dungeonClearedDay);
        data.store("poiActiveTarget", poiActiveTarget);
        StringBuilder star = new StringBuilder();
        for (int[] t : starTownTiles)
            star.append(star.length() == 0 ? "" : ";").append(t[0]).append(',').append(t[1]);
        data.store("starTownTiles", star.toString());
        StringBuilder ring = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> re : ringTargetDays.entrySet())
            ring.append(ring.length() == 0 ? "" : ";").append(re.getKey()).append('=').append(re.getValue());
        data.store("ringTargetDays", ring.toString());
        data.store("capitolLostColors", String.join(";", capitolLostColors));
        data.store("ringVisitedTiles", String.join(";", ringVisitedTiles));
        data.storeObject("questAcceptedDay", questAcceptedDay);
        data.storeObject("questDayLimit", questDayLimit); // round 367
        data.storeObject("colorNextAttackDay", colorNextAttackDay);
        data.store("openingWaveSent", openingWaveSent); // round 422
        data.store("ngPlusWaveMages", ngPlusWaveMages); // round 425
        forge.adventure.util.WarIntro.store(data, warIntroShown); // round 1005; round 1041 adds WarIntro.RETRIED_KEY
        data.store(forge.adventure.util.MirrorGear.KEY, mirrorGear); // round 1030
        data.store(forge.adventure.util.MirrorGear.NOTICE_KEY, mirrorGearNoticeShown);
        forge.adventure.util.Ironman.store(data); // round 1113: only an Iron-man run writes its keys
        if (history != null) { // round 626
            try {
                byte[] blob = history.toBytes();
                data.storeObject("replayHistory", blob);
                System.out.println("[TFR-History] saved: days " + history.startDay + "-" + history.lastDay() + ", "
                        + blob.length / 1024 + " KB");
            } catch (java.io.IOException e) {
                System.err.println("[TFR-History] not saved: " + e);
            }
        }
        return data;
    }


    public BiomeSpriteData getObject(int id) {
        return mapObjectIds.get(id);
    }

    private static class DrawingInformation {

        private int neighbors;
        private final BiomeTexture regions;
        private final int terrain;
        // Round 331: the biome layer this entry belongs to, and whether it is that layer's picture for the tile's own
        // terrain index (the one drawableTerrainIndex() chose) rather than ground under it or an overlay patch - the
        // world outline (outlineStructures()) draws its border only around those.
        private final int layer;
        private final boolean tileTerrain;

        public DrawingInformation(int neighbors, BiomeTexture regions, int terrain) {
            this(neighbors, regions, terrain, -1, false);
        }

        public DrawingInformation(int neighbors, BiomeTexture regions, int terrain, int layer, boolean tileTerrain) {
            this.neighbors = neighbors;
            this.regions = regions;
            this.terrain = terrain;
            this.layer = layer;
            this.tileTerrain = tileTerrain;
        }

        public void draw(Pixmap drawingPixmap) {
            regions.drawPixmapOn(terrain, neighbors, drawingPixmap);
        }
    }

    /**
     * Returns a pixmap the CALLER OWNS and must dispose() once it has been drawn (round 123 review S2-2).
     * Before this round the method mixed fresh pixmaps with shared ones (the fog tile, the map-edge tile), so
     * callers could dispose nothing and every tile ever composited - a chunk build, the fog-of-war repatch
     * around the player on every tile stepped, each discovery flash - leaked ~1 KB of native memory (plus a
     * second copy for hazed tiles). libGDX Pixmaps have no finalizer, so this only ever grew.
     */
    public Pixmap getBiomeSprite(int x, int y) {
        if (x < 0 || y <= 0 || x >= width || y > height) {
            return new Pixmap(getTerrainTileSize(), getTerrainTileSize(), Pixmap.Format.RGBA8888);
        }
        if (!isExploredWorld(x, y))
            return copyTile(getFogTile());
        Pixmap real = generateBiomeSprite(x, y);
        if (isFogOfWarEnabled() && !isCurrentlyVisible(x, y)) {
            Pixmap hazed = hazeTile(real);
            real.dispose();
            return hazed;
        }
        return real;
    }

    // A fresh, caller-owned copy of a shared tile (the fog tile, the map-edge tiles) - see getBiomeSprite().
    private static Pixmap copyTile(Pixmap shared) {
        Pixmap copy = new Pixmap(shared.getWidth(), shared.getHeight(), Pixmap.Format.RGBA8888);
        copy.setBlending(Pixmap.Blending.None);
        copy.drawPixmap(shared, 0, 0);
        copy.setBlending(Pixmap.Blending.SourceOver);
        return copy;
    }

    // The tile's true appearance, ignoring fog entirely - callers go through getBiomeSprite(),
    // which decides whether to show this, a hazed copy of it (known but not currently visible),
    // or the black fog tile (never explored).
    private Pixmap generateBiomeSprite(int x, int y) {
        long biomeIndex = getBiome(x, y);
        int biomeTerrain = getTerrainIndex(x, y);
        // Round 294: a barrier tile draws its layers as plain ground and the barrier's own sheet on top (end of this
        // method) - the user: "I want to change the 'Mountain' images, can you separate that in it's own sheet".
        boolean highResBarrier = BarrierMountains.isAvailable(); // round 296
        boolean barrier = (barrierTextures.length > 0 || highResBarrier) && isBarrierTile(x, y);
        if (barrier)
            biomeTerrain = 0;
        // Round 289: a FRESH pixmap per call, not upstream's shared `globalTileDrawing`.
        //
        // The 09.22 refactor made this method composite into one reused static pixmap and return it. That
        // contract is the opposite of this plane's: getBiomeSprite() above documents its result as
        // CALLER-OWNED (round 123 review S2-2, a real native-memory leak), its fog path does
        // hazeTile(real) then real.dispose(), and both WorldBackground callers dispose what they get -
        // the chunk build and the per-tile fog repatch. Under upstream's contract every one of those
        // would dispose the one shared pixmap and take the whole terrain down with it. The reusable
        // DrawingInformation list IS taken (see below): it never escapes this method, so it is free.
        Pixmap drawingPixmap = new Pixmap(getTerrainTileSize(), getTerrainTileSize(), Pixmap.Format.RGBA8888); // round 300

        if (x <= 0 || y <= 1 || x >= width - 1 || y >= height)//edge
        {
            for (int i = 0; i < biomeTexture.length; i++) {
                if ((biomeIndex & 1L << i) == 0) continue;
                // Round 123 review S2-2: draw the shared edge tile into the fresh pixmap allocated above (which
                // was leaked here before) so every return of this method is caller-owned, like getBiomeSprite() says.
                drawingPixmap.setBlending(Pixmap.Blending.None);
                drawingPixmap.drawPixmap(biomeTexture[i].getPixmap(biomeTerrain), 0, 0);
                drawingPixmap.setBlending(Pixmap.Blending.SourceOver);
                return drawingPixmap;
            }
        }

        // Round 331: the layer walk moved to collectDrawingInfo(), which the structure outline below runs for the
        // neighboring tiles as well - see outlinedMask(). Same entries, same order, same skip rule as before.
        int firstDrawn = collectDrawingInfo(x, y, biomeIndex, biomeTerrain, barrier);
        for (int k = firstDrawn; k < drawingInfoCache.size(); k++)
            drawingInfoCache.get(k).draw(drawingPixmap);
        outlineStructures(x, y, drawingPixmap); // round 331: the 1-px border around listed structures
        if (barrier) {
            int barrierNeighbors = 0;
            int bitIndex = 8;
            for (int ny = 1; ny > -2; ny--) {
                for (int nx = -1; nx < 2; nx++) {
                    if (isBarrierTile(x + nx, y + ny))
                        barrierNeighbors |= 1 << bitIndex;
                    bitIndex--;
                }
            }
            if (highResBarrier) {
                // Round 296: the mountains themselves are drawn over the terrain at the art's own resolution
                // (BarrierMountains, from WorldBackground). The tile keeps its ground - darkened to the art's shadow
                // tone where barrier surrounds it, so whatever shows between the peaks reads as valley, while the
                // range's edge stays on ordinary ground and keeps the peaks' own outline.
                if (barrierNeighbors == 0b111_111_111) {
                    com.badlogic.gdx.graphics.Color floor = new com.badlogic.gdx.graphics.Color();
                    com.badlogic.gdx.graphics.Color.rgba8888ToColor(floor, BarrierMountains.floorColor());
                    drawingPixmap.setColor(floor.r, floor.g, floor.b, 0.85f);
                    drawingPixmap.fillRectangle(0, 0, drawingPixmap.getWidth(), drawingPixmap.getHeight());
                }
            } else {
                barrierTextures[barrierVariant(x, y)].drawPixmapOn(0, barrierNeighbors, drawingPixmap);
            }
        }

        return drawingPixmap;
    }

    /**
     * Round 331: the entries tile (x, y) draws, in drawing order, into drawingInfoCache - the layer walk
     * generateBiomeSprite() always ran inline, moved out so outlinedMask() can ask the same question about a
     * neighboring tile. Returns the index of the first entry to draw: everything before the last entry with a full
     * neighborhood is hidden under it, and a tile with no full entry draws its first entry as a full one.
     */
    private int collectDrawingInfo(int x, int y, long biomeIndex, int biomeTerrain, boolean barrier) {
        drawingInfoCache.clear();

        for (int i = 0; i < biomeTexture.length; i++) {
            if ((biomeIndex & 1L << i) == 0) continue;
            BiomeTexture regions = biomeTexture[i];

            int neighbors = 0b000_000_000;
            int bitIndex = 8;
            for (int ny = 1; ny > -2; ny--) {
                for (int nx = -1; nx < 2; nx++) {
                    if ((getBiome(x + nx, y + ny) & 1L << i) != 0 && ((biomeTerrain == getTerrainIndex(x + nx, y + ny)
                            && !isBarrierTile(x + nx, y + ny)) || biomeTerrain == 0)) // round 294: nothing joins the barrier
                        neighbors |= (1 << bitIndex);
                    bitIndex--;
                }
            }
            // Round 528: the tile's own picture for its terrain (the structure or terrain image drawn on top).
            int drawable = drawableTerrainIndex(i, biomeTerrain, biomeIndex, x, y);
            // Round 528 (the user: "when there are large areas with Terrain Structures, the map creates these black
            // spots"): a fully surrounded structure tile skipped the ground under it - fine for a solid forest, but the
            // vine and dead-tree sheets are plants on see-through tiles, and their gaps drew black. The ground goes under
            // any tile whose picture is not opaque (BiomeTexture.isCenterOpaque).
            if (biomeTerrain != 0 && (neighbors != 0b111_111_111 || !regions.isCenterOpaque(drawable))) {
                bitIndex = 8;
                int baseNeighbors = 0;
                for (int ny = 1; ny > -2; ny--) {
                    for (int nx = -1; nx < 2; nx++) {
                        if ((getBiome(x + nx, y + ny) & (1L << i)) != 0)
                            baseNeighbors |= (1 << bitIndex);
                        bitIndex--;
                    }
                }
                drawingInfoCache.add(new DrawingInformation(baseNeighbors, regions, 0));
            }
            // Round 236: an index this layer has no picture for is drawn as the layer's own equivalent -
            // see drawableTerrainIndex(). The neighbor mask above was built on the raw index on purpose:
            // adjacent tiles of one wasteland structure must still join up as one formation.
            //
            // Round 289: the list is upstream's reused `drawingInfoCache` rather than a fresh ArrayList per
            // call - safe to take, since it is cleared on entry and never escapes this method.
            drawingInfoCache.add(new DrawingInformation(neighbors, regions, drawable, i, biomeTerrain != 0));
            // Round 300: this biome's draw-time overlay patches, over its plain ground - see overlayAt().
            if (biomeTerrain == 0 && !barrier && i < data.GetBiomes().size()) {
                BiomeTerrainData[] overlays = data.GetBiomes().get(i).overlays;
                if (overlays != null) {
                    for (int k = 0; k < overlays.length; k++) {
                        int image = regions.overlayImage(k);
                        if (image < 0 || !overlayAt(i, k, overlays[k], x, y))
                            continue;
                        int overlayNeighbors = 0;
                        int bit = 8;
                        for (int ny = 1; ny > -2; ny--) {
                            for (int nx = -1; nx < 2; nx++) {
                                if (overlayAt(i, k, overlays[k], x + nx, y + ny))
                                    overlayNeighbors |= 1 << bit;
                                bit--;
                            }
                        }
                        drawingInfoCache.add(new DrawingInformation(overlayNeighbors, regions, image));
                    }
                }
            }
        }

        int lastFullNeighbour = -1;
        int counter = 0;
        for (DrawingInformation info : drawingInfoCache) {
            // Round 528: only an opaque full tile hides the layers under it - see isCenterOpaque().
            if (info.neighbors == 0b111_111_111 && info.regions.isCenterOpaque(info.terrain)) lastFullNeighbour = counter;
            counter++;
        }
        if (lastFullNeighbour < 0 && !drawingInfoCache.isEmpty()) {
            int under = landUnderlay(x, y, biomeIndex);
            if (under >= 0) {
                drawingInfoCache.removeIf(info -> info.regions == biomeTexture[0]);
                drawingInfoCache.add(0, new DrawingInformation(0b111_111_111, biomeTexture[under], 0));
                return 0;
            }
            drawingInfoCache.get(0).neighbors = 0b111_111_111;
        }
        return Math.max(0, lastFullNeighbour);
    }

    // Round 388 (the user, with a screenshot of the Blue land beside the Wasteland: "their terrain seems to have a
    // 'water' looking edge"): a tile with no fully covered layer had its FIRST layer promoted to full - and on a
    // land tile that still carries the world-gen ocean bit, that is the sea. Along a land-to-land seam (a territory
    // edge, a captured town's disc, Pass B's cut-back) the land's soft edge rim then showed a line of water. The sea
    // stays the fallback only where the tile really touches open water (a coast); between two lands the ground of the
    // land next door goes under the rim instead, so the seam blends like stock world-gen boundaries do.
    private int seaSeamTiles;

    /** The land to draw under tile (x, y)'s edge rim, or -1 to keep the old fallback (a coast, or an ocean tile). */
    private int landUnderlay(int x, int y, long bits) {
        long roads = roadMask();
        if ((bits & 1L) == 0)
            return -1;   // no sea bit on this tile - the old fallback promotes a land layer already
        int own = highestBiome(bits & ~roads);
        if (own <= 0)
            return -1;   // the tile is sea
        int[] votes = new int[biomeTexture.length];
        for (int ny = -1; ny <= 1; ny++) {
            for (int nx = -1; nx <= 1; nx++) {
                if (nx == 0 && ny == 0)
                    continue;
                long nb = getBiome(x + nx, y + ny) & ~roads;
                int top = nb == 0 ? 0 : highestBiome(nb);
                if (top <= 0)
                    return -1;   // open water beside it: a coast keeps the sea under its rim
                if (top != own && top < votes.length)
                    votes[top]++;
            }
        }
        int best = own;
        for (int i = 1; i < votes.length; i++)
            if (votes[i] > 0 && (best == own || votes[i] > votes[best]))
                best = i;
        if (seaSeamTiles++ < 3 || seaSeamTiles % 2000 == 0)
            System.out.println("[TFR-SeaSeam] land seam tile (" + x + "," + y + ") of " + data.GetBiomes().get(own).name
                    + ": " + data.GetBiomes().get(best).name + " ground under the edge instead of the sea (" + seaSeamTiles
                    + " tiles so far)");
        return best;
    }

    // Round 331 (the user, after v1.14: "add a black 1pix border around all collision objects on the main map.
    // It's hard to see and I'm bumping into things"): every structure a biome's structures[].mappingInfo[] marks
    // "collision": true draws with a 1-px black border around its shape on the overworld - trees, rocks, water,
    // mountains, craters, cacti, all of them - so a border means "blocked", beside the walkable doodads that have
    // none (round 328's rule). Round 328 baked tree4's border into its picture, which only works for a grid
    // structure (one picture per tile): an AREA structure is stitched from quarter tiles in the world, and a baked
    // border breaks at the seams (stray dashes). So the border is drawn here, around the STITCHED shape, once the
    // tile's layers are composited: every fully transparent pixel of the structure layer with an opaque (alpha >=
    // 128) structure pixel beside it - in this tile, or across the edge in the next one - turns black. That is the
    // rule of dev-tools/world-art/outline_preview.py (export.outline()), whose picture the user approved for the
    // hills. A mapping opts out or in with "outline": false / true (BiomeStructureDataMapping.outline).
    //
    // Masks built while a tile batch is open (WorldBackground.draw() opens one per frame) are kept until it closes,
    // so a chunk build - 900 tiles, each asking for its own mask and its four neighbors' - builds each mask once.
    private boolean tileBatch;
    private final Map<Long, Pixmap> batchMasks = new HashMap<>();
    private final Set<Integer> outlineLoggedLayers = new HashSet<>();
    private boolean outlineLogged;

    /** Round 331: keep the structure-border masks of every tile baked until endTileBatch(). */
    public void beginTileBatch() {
        tileBatch = true;
    }

    public void endTileBatch() {
        tileBatch = false;
        for (Pixmap mask : batchMasks.values())
            if (mask != null)
                mask.dispose();
        batchMasks.clear();
    }

    /** Round 331: does this layer draw a bordered structure at `drawnIndex` (its own numbering)? */
    private boolean isOutlinedStructure(int layer, int drawnIndex) {
        List<BiomeData> biomes = data.GetBiomes();
        if (drawnIndex <= 0 || layer < 0 || layer >= biomes.size())
            return false;
        BiomeData biome = biomes.get(layer);
        if (outlineLoggedLayers.add(layer))
            logOutlineConfig(biome);
        BiomeStructureData.BiomeStructureDataMapping mapping = mappingAt(biome, drawnIndex);
        return mapping != null && isOutlined(mapping);
    }

    private static boolean isOutlined(BiomeStructureData.BiomeStructureDataMapping mapping) {
        return mapping.outline != null ? mapping.outline : mapping.collision;
    }

    private static void logOutlineConfig(BiomeData biome) {
        StringBuilder bordered = new StringBuilder();
        StringBuilder plain = new StringBuilder();
        if (biome.structures != null)
            for (BiomeStructureData structure : biome.structures)
                for (BiomeStructureData.BiomeStructureDataMapping mapping : structure.mappingInfo) {
                    StringBuilder to = isOutlined(mapping) ? bordered : plain;
                    to.append(to.length() == 0 ? "" : ", ").append(mapping.name);
                }
        System.out.println("[TFR-Outline] " + biome.name + " land: bordered structures [" + bordered + "]"
                + (plain.length() == 0 ? "" : ", without a border [" + plain + "]"));
    }

    /** Round 331: the bordered structure picture(s) tile (x, y) draws, alone on a transparent tile - null when it
     *  draws none (most tiles: one terrain-index read). Hand it back with releaseMask(). */
    private Pixmap outlinedMask(int x, int y) {
        if (!tileBatch)
            return buildOutlinedMask(x, y);
        long key = ((long) x << 32) | (y & 0xffffffffL);
        if (batchMasks.containsKey(key))
            return batchMasks.get(key);
        Pixmap mask = buildOutlinedMask(x, y);
        batchMasks.put(key, mask);
        return mask;
    }

    private void releaseMask(Pixmap mask) {
        if (mask != null && !tileBatch)
            mask.dispose();
    }

    private Pixmap buildOutlinedMask(int x, int y) {
        if (x <= 0 || y <= 1 || x >= width - 1 || y >= height)
            return null; // an edge tile draws plain ground - generateBiomeSprite()
        int biomeTerrain = getTerrainIndex(x, y);
        if (biomeTerrain <= 0 || isBarrierTile(x, y))
            return null; // plain ground, or the barrier (ground under its own sheet - rounds 294/296)
        int first = collectDrawingInfo(x, y, getBiome(x, y), biomeTerrain, false);
        Pixmap mask = null;
        for (int k = first; k < drawingInfoCache.size(); k++) {
            DrawingInformation info = drawingInfoCache.get(k);
            if (!info.tileTerrain || !isOutlinedStructure(info.layer, info.terrain))
                continue;
            if (mask == null)
                mask = new Pixmap(getTerrainTileSize(), getTerrainTileSize(), Pixmap.Format.RGBA8888);
            info.draw(mask);
        }
        return mask;
    }

    /** Round 331: the 1-px black border on tile (x, y) - around its own bordered structures, and around the
     *  neighbors' where their shapes reach this tile's edge. Nothing to do for most tiles. */
    private void outlineStructures(int x, int y, Pixmap tile) {
        Pixmap self = outlinedMask(x, y);
        Pixmap left = outlinedMask(x - 1, y);
        Pixmap right = outlinedMask(x + 1, y);
        Pixmap above = outlinedMask(x, y + 1); // world y grows upward; row 0 of a tile's pixmap is its top
        Pixmap below = outlinedMask(x, y - 1);
        if (self != null || left != null || right != null || above != null || below != null) {
            int size = tile.getWidth();
            ByteBuffer out = tile.getPixels();
            ByteBuffer s = self == null ? null : self.getPixels();
            ByteBuffer l = left == null ? null : left.getPixels();
            ByteBuffer r = right == null ? null : right.getPixels();
            ByteBuffer a = above == null ? null : above.getPixels();
            ByteBuffer b = below == null ? null : below.getPixels();
            int drawn = 0;
            for (int py = 0; py < size; py++) {
                for (int px = 0; px < size; px++) {
                    if (alphaAt(s, size, px, py) != 0)
                        continue; // only a fully transparent pixel takes the border (export.outline())
                    boolean beside = (px > 0 ? opaqueAt(s, size, px - 1, py) : opaqueAt(l, size, size - 1, py))
                            || (px < size - 1 ? opaqueAt(s, size, px + 1, py) : opaqueAt(r, size, 0, py))
                            || (py > 0 ? opaqueAt(s, size, px, py - 1) : opaqueAt(a, size, px, size - 1))
                            || (py < size - 1 ? opaqueAt(s, size, px, py + 1) : opaqueAt(b, size, px, 0));
                    if (!beside)
                        continue;
                    int o = (py * size + px) * 4;
                    out.put(o, (byte) 0).put(o + 1, (byte) 0).put(o + 2, (byte) 0).put(o + 3, (byte) 0xff);
                    drawn++;
                }
            }
            if (drawn > 0 && !outlineLogged) {
                outlineLogged = true;
                System.out.println("[TFR-Outline] first bordered tile (" + x + "," + y + "): " + drawn + " px of "
                        + size + "x" + size);
            }
        }
        releaseMask(self);
        releaseMask(left);
        releaseMask(right);
        releaseMask(above);
        releaseMask(below);
    }

    private static int alphaAt(ByteBuffer pixels, int size, int px, int py) {
        return pixels == null ? 0 : pixels.get((py * size + px) * 4 + 3) & 0xff;
    }

    private static boolean opaqueAt(ByteBuffer pixels, int size, int px, int py) {
        return alphaAt(pixels, size, px, py) >= 128;
    }

    // Round 236 (user, standing on open grass in Green land: "There is something preventing me from moving
    // to the right ... But the map looks perfectly normal", then "I've found this several places on the
    // Green Biome").
    //
    // Land a color claims from the wasteland is written in the WASTELAND's index space - claimWastelandRing()
    // and generateNew()'s Pass B both place colorless "redirect" structures, whose indices run 3..16 (two sets
    // of seven). The claiming color's layer then paints its own ground over the wasteland layer (it is the
    // last layer with a full neighborhood, so everything beneath it is skipped) and draws the structure from
    // its OWN BiomeTexture - which holds pictures only for its own terrain[] and structures[]: green 3..13,
    // red 3..13, white 3..12, blue and black 3..15. BiomeTexture.drawPixmapOn() silently returns for an index
    // past the end, so a wasteland tree4 / rock / mountain (14 / 15 / 16) on green land drew NOTHING while its
    // collision bit went on blocking the player. The user's day-14 save held 614 such tiles (white 137, blue
    // 61, black 65, red 195, green 156), and every daily expansion added more. The minimap never had this:
    // it decodes claimed tiles with the colorless tables (see claimWastelandRing()).
    //
    // Fixed at DRAW time: an index the layer cannot draw is read as a wasteland structure and drawn as the
    // layer's own structure of the same name, else of the same category, else its rock - the very ladder
    // pickReplacement() uses for repaints, but taking the FIRST candidate so a tile always draws the same.
    // Nothing is written back, so saves, collision and the minimap are untouched, and a save that already
    // holds these tiles is fixed the moment its chunks are redrawn. Indices the layer CAN draw are left
    // exactly as they have always looked.
    private final Map<Long, Integer> drawableTerrainIndexCache = new ConcurrentHashMap<>();

    private int drawableTerrainIndex(int biomeLayer, int terrainIndex, long tileBiomes, int worldX, int worldY) {
        List<BiomeData> biomes = data.GetBiomes();
        if (terrainIndex <= 0 || biomeLayer < 0 || biomeLayer >= biomes.size())
            return terrainIndex; // plain ground, or the road layer (the texture after the last biome)
        BiomeData layerBiome = biomes.get(biomeLayer);
        // Round 257 (user: "Round 236's terrain look-alike: - Can we fix this"). Round 236 remapped only the
        // indices this layer has NO picture for, and said the in-range case was a design question: a claimed
        // wasteland crater (index 3) drew as the claiming colour's own index 3, which for green is water - a tile
        // that reads as one thing and is another. The tile itself settles it: biomeMap is a bitmask and claiming
        // ORs the colour's bit in, so land taken from the wasteland still carries the WASTE bit under the colour
        // it was claimed by. When it does, the index is in wasteland numbering whatever its size, so map it by
        // name like any out-of-range one. Land the colour generated itself has no waste bit and is left alone.
        //
        // Round 272: the waste bit alone was the wrong test - Pass A's OR means a colour's own world-gen
        // land can carry it too, and inside the castle keep Pass B wrote that land with the colour's OWN
        // tables. Remapping those by wasteland name turned white's plateau into a rock. holdsWasteSpaceValue()
        // is the positional version of the same question; see it for the four writers it has to separate.
        boolean claimedFromWasteland = holdsWasteSpaceValue(biomeLayer, worldX, worldY, tileBiomes);
        if (!claimedFromWasteland && terrainIndex <= highestOwnTerrainIndex(layerBiome))
            return terrainIndex;
        // Round 238: a layer with no structures of its own (the ocean/base layer under a multi-bit tile) has
        // nothing to map an index to and never drew structures in the first place - the wasteland layer above
        // it does. Round 236's first log in play reported eleven of these as "stays invisible", which was
        // wrong as well as noisy.
        if (layerBiome.structures == null || layerBiome.structures.length == 0)
            return terrainIndex;
        long key = ((long) biomeLayer << 32) | terrainIndex;
        Integer cached = drawableTerrainIndexCache.get(key);
        if (cached != null)
            return cached;
        int drawn = terrainIndex;
        String drawnName = null;
        String wasteName = null;
        BiomeData waste = null;
        for (BiomeData b : biomes) {
            if ("waste".equalsIgnoreCase(b.name)) {
                waste = b;
                break;
            }
        }
        if (waste != null && waste != layerBiome)
            wasteName = structureNameAt(waste, terrainIndex);
        if (wasteName != null) {
            List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> pool = candidatesByName(layerBiome, wasteName);
            if (pool.isEmpty() && STRUCTURE_CATEGORY.get(wasteName) != null)
                pool = candidatesForCategory(layerBiome, STRUCTURE_CATEGORY.get(wasteName));
            if (pool.isEmpty())
                pool = candidatesForCategory(layerBiome, UNIVERSAL_FALLBACK_CATEGORY);
            if (!pool.isEmpty()) {
                drawn = pool.get(0).getLeft();
                drawnName = pool.get(0).getRight().name;
            }
        }
        drawableTerrainIndexCache.put(key, drawn);
        // Round 302: this line used to go out for every index decoded here, and read "nothing to draw it as, it
        // stays invisible" whenever the index came back unchanged - which is also what a match at the SAME index
        // does (player.json's two structure sets are laid out exactly like the wasteland's) and what a wasteland
        // ground patch does (1..terrain.length has no structure name; it draws as this biome's own patch). The
        // user's day-11 log held 40 of those, read as invisible walls on the player's land. Now only a real remap
        // (a different picture) or a real miss is reported.
        int highest = highestOwnTerrainIndex(layerBiome);
        if (drawnName != null) {
            if (!drawnName.equals(structureNameAt(layerBiome, terrainIndex)))
                System.out.println("[TFR-Terrain] " + layerBiome.name + " land: wasteland structure " + terrainIndex
                        + " (" + wasteName + ") is drawn as this biome's index " + drawn + " (" + drawnName + ")");
        } else if (wasteName != null || terrainIndex > highest) {
            System.out.println("[TFR-Terrain] " + layerBiome.name + " land: wasteland index " + terrainIndex
                    + (wasteName != null ? " (" + wasteName + ")" : "") + " has no match in this biome's set (1.."
                    + highest + ") - " + (terrainIndex <= highest ? "drawn as this biome's own index " + terrainIndex
                    : "nothing to draw it as, it stays invisible"));
        }
        return drawn;
    }

    /** Round 257: is this tile wasteland that `biomeLayer` claimed? True when the tile carries the waste
     *  biome's bit as well as this layer's, and this layer is not the wasteland itself. Round 272: says
     *  only that the bits look like a claim - {@link #holdsWasteSpaceValue} is what decides the index
     *  space, because a colour's own world-gen land can carry these same bits. */
    private boolean isClaimedWasteland(int biomeLayer, long tileBiomes) {
        if (tileBiomes == 0)
            return false;
        int waste = wasteBiomeIndex();
        return waste >= 0 && waste != biomeLayer && (tileBiomes & (1L << waste)) != 0;
    }

    // Round 272: cached, because the two per-tile decoders below run over all 490,000 tiles and both used
    // to walk the biome list by name to find the wasteland. Cleared with the other per-world caches.
    private int cachedWasteBiomeIndex = -2; // -2 = not looked up yet, -1 = this plane has no wasteland

    private int wasteBiomeIndex() {
        if (cachedWasteBiomeIndex == -2) {
            cachedWasteBiomeIndex = -1;
            List<BiomeData> biomes = data.GetBiomes();
            for (int i = 0; i < biomes.size(); i++)
                if ("waste".equalsIgnoreCase(biomes.get(i).name)) {
                    cachedWasteBiomeIndex = i;
                    break;
                }
        }
        return cachedWasteBiomeIndex;
    }

    /** The plane's colourless/wasteland biome, or null on a plane without one (every stock plane). */
    private BiomeData wasteBiome() {
        int waste = wasteBiomeIndex();
        return waste < 0 ? null : data.GetBiomes().get(waste);
    }

    /**
     * Round 272: which index space is this tile's `terrainMap` value written in - the WASTELAND's, or the
     * owning biome's own? Nothing in the save records it, so every consumer has to derive it, and for two
     * rounds they derived it differently. This is the one derivation; everything that decodes a terrain
     * value asks here.
     * <p>
     * Round 257 answered "does the tile carry the waste bit as well as its owner's?" and round 266 shared
     * that answer with the full minimap re-bake. The trace this round put through all three claim paths
     * (see MOD_CHANGELOG.md) says the bit alone is not enough, because four writers produce a dual-bit
     * tile and they do not agree:
     * <ul>
     * <li>{@link #claimWastelandRing} (daily expansion) writes the value natively in colourless space and
     *     ORs the colour's bit over the waste bit - wasteland space, the case round 257 was built for.</li>
     * <li>{@link #generateNew}'s Pass B: Pass A's claim loop ORs every qualifying biome's bit, so a tile
     *     inside BOTH the wasteland's disc and a colour's is dual-bit from birth, and Pass B then writes it
     *     with the COLOUR's own tables inside `CASTLE_KEEP_RADIUS_TILES` of that colour's castle and with
     *     the colourless redirect outside it. Same bits, two spaces, split by that radius - which is why
     *     this test is positional. Measured in the user's saves 1-3: five tight 43x43 discs, one per
     *     colour (white 666 tiles, 88 of them structures), all of them colour space.</li>
     * <li>{@link #repaintBiomeAroundTown} drops the waste bit for an AI colour (its translated value is in
     *     the colour's own space, correctly decoded by the owner) and keeps it for the player, where round
     *     272 also stops translating - so a dual-bit player tile is always wasteland space.</li>
     * <li>{@link #neutralizeTerritoryOutsideRadius} leaves a waste-OWNED tile, never a dual-bit one.</li>
     * </ul>
     * The castle test is Pass B's own, verbatim: same `getPosition()` anchor, same radius, same raw-y
     * flip, so the two cannot disagree about a tile. No castle to test against (the player, the wasteland
     * itself, or a colour whose castle has fallen) means wasteland space, which is what every runtime
     * writer produces.
     */
    private boolean holdsWasteSpaceValue(int biomeLayer, int worldX, int worldY, long tileBiomes) {
        if (!isClaimedWasteland(biomeLayer, tileBiomes))
            return false;
        int[] castle = castleKeepTile(biomeLayer);
        if (castle == null)
            return true;
        int dx = worldX - castle[0], dy = worldY - castle[1];
        int keep = TerritoryControl.CASTLE_KEEP_RADIUS_TILES;
        return dx * dx + dy * dy > keep * keep;
    }

    // The tile position of each biome's own castle, the anchor holdsWasteSpaceValue() needs. Built once
    // per loaded world rather than per tile: findCastle() is a full POI scan and the callers run it over
    // all 490,000 tiles. Reset with the rest of the per-world caches in generateNew() and load().
    // A castle that falls mid-session leaves a stale entry here, which cannot matter: defeatColor()
    // sweeps that colour's ownership bit off every tile it held, so isClaimedWasteland() above says no
    // before the anchor is ever consulted.
    private int[][] castleKeepTiles;

    private int[] castleKeepTile(int biomeIndex) {
        if (castleKeepTiles == null) {
            List<BiomeData> biomes = data.GetBiomes();
            int[][] built = new int[biomes.size()][];
            StringBuilder found = new StringBuilder();
            for (int i = 0; i < biomes.size(); i++) {
                PointOfInterest castle = TerritoryControl.findCastle(this, biomes.get(i).name);
                if (castle == null)
                    continue;
                built[i] = new int[] {(int) (castle.getPosition().x / data.tileSize),
                                      (int) (castle.getPosition().y / data.tileSize)};
                found.append(found.length() == 0 ? "" : ", ").append(biomes.get(i).name)
                        .append(" (").append(built[i][0]).append(",").append(built[i][1]).append(")");
            }
            castleKeepTiles = built;
            System.out.println("[TFR-Terrain] castle keeps anchored for terrain decoding: "
                    + (found.length() == 0 ? "none found" : found.toString()));
        }
        return biomeIndex >= 0 && biomeIndex < castleKeepTiles.length ? castleKeepTiles[biomeIndex] : null;
    }

    /** Round 236: the last index a biome's own BiomeTexture has a picture for - ground is 0, then terrain[],
     *  then every structures[].mappingInfo[] in order (the numbering generateNew() assigns). */
    private static int highestOwnTerrainIndex(BiomeData biome) {
        int highest = biome.terrain != null ? biome.terrain.length : 0;
        if (biome.structures != null)
            for (BiomeStructureData structure : biome.structures)
                highest += structure.mappingInfo.length;
        return highest;
    }

    /** Round 302: the structure name at `index` in a biome's own numbering, or null for ground (0), a ground patch
     *  (1..terrain.length) or an index past its sets. */
    private static String structureNameAt(BiomeData biome, int index) {
        BiomeStructureData.BiomeStructureDataMapping mapping = mappingAt(biome, index);
        return mapping == null ? null : mapping.name;
    }

    /** Round 331: the mapping (name, color, collision, outline) at `index` in a biome's own numbering, or null -
     *  structureNameAt()'s walk. */
    private static BiomeStructureData.BiomeStructureDataMapping mappingAt(BiomeData biome, int index) {
        if (biome.structures == null)
            return null;
        int counter = 1 + (biome.terrain != null ? biome.terrain.length : 0);
        for (BiomeStructureData structure : biome.structures) {
            int offset = index - counter;
            if (offset >= 0 && offset < structure.mappingInfo.length)
                return structure.mappingInfo[offset];
            counter += structure.mappingInfo.length;
        }
        return null;
    }

    public int getTerrainIndex(int x, int y) {
        try {
            return terrainMap[x][height - y - 1] & ~terrainMask;
        } catch (ArrayIndexOutOfBoundsException e) {
            return 0;
        }
    }

    // Round 346: two kinds of road share the tile map - the old road (the bit above every biome, laid by world-gen and
    // by every color's captures) and the player road one bit above it (PlayerRoads). roadMask() is "any road" for
    // every ownership mask and skip rule; the drawing loop needs nothing, biomeTexture has a picture per bit.
    public long roadBit() {
        return 1L << data.GetBiomes().size();
    }

    public long playerRoadBit() {
        return 1L << (data.GetBiomes().size() + 1);
    }

    public long roadMask() {
        return roadBit() | playerRoadBit();
    }

    /** The layer index a tile's highestBiome() answers on a player road. */
    public int playerRoadIndex() {
        return data.GetBiomes().size() + 1;
    }

    public boolean isPlayerRoadTile(int x, int y) {
        return (getBiome(x, y) & playerRoadBit()) != 0;
    }

    public long getBiomeMapXY(int x, int y) {
        try {
            return biomeMap[x][height - y - 1] & ~roadMask(); // round 346: neither road kind is an owner
        } catch (ArrayIndexOutOfBoundsException e) {
            return biomeMap[biomeMap.length - 1][biomeMap[biomeMap.length - 1].length - 1];
        }
    }

    public boolean isStructure(int x, int y) {
        try {
            return (terrainMap[x][height - y - 1] & ~isStructureBit) != 0;
        } catch (ArrayIndexOutOfBoundsException e) {
            return false;
        }
    }

    public long getBiome(int x, int y) {
        try {
            return biomeMap[x][height - y - 1];
        } catch (ArrayIndexOutOfBoundsException e) {
            return biomeMap[biomeMap.length - 1][biomeMap[biomeMap.length - 1].length - 1];
        }
    }

    public boolean isColliding(int x, int y) {
        try {
            return (terrainMap[x][height - y - 1] & collisionBit) != 0;
        } catch (ArrayIndexOutOfBoundsException e) {
            return true;
        }
    }

    /** Round 626: WorldHistory reads the biome map directly (one pass over every tile a day). */
    long[][] biomeMapForHistory() {
        return biomeMap;
    }

    /** Round 626: the History replay's record, or null on a plane without Territory Control. */
    public WorldHistory getHistory() {
        return history;
    }

    /** Round 626: starts the replay history today when there is none yet - a new world, New Game+, or a save from
     *  before the replay existed. Inert on a plane without Territory Control. */
    public void ensureHistory() {
        if (history == null && isTerritoryControlEnabled() && biomeMap != null)
            history = WorldHistory.start(this, getCurrentDay());
    }

    /** Round 626: the day-end entry - what changed since the last record, as day {@code day}. */
    public void recordHistory(int day) {
        ensureHistory();
        if (history != null)
            history.record(this, day);
    }

    public WorldData getData() {
        return data;
    }

    // Placement priority for generateNew()'s POI loop: lower places earlier. Essentials (one-of
    // buildings the world is broken without) get first pick of the map, towns next (capitals are
    // promoted from them - see TerritoryControl.ensureCapital()), the bulk (5x-overprovisioned
    // rotatable dungeons included) last.
    private static int poiPlacementPriority(PointOfInterestData poi) {
        if (isEssentialPoi(poi))
            return 0;
        if (poi.type != null && poi.type.equals("town"))
            return 1;
        return 2;
    }

    // A POI the world must not generate without: castles/capitals (Territory Control anchors -
    // a color with no castle never expands or attacks; ensureCapital() needs the capital data),
    // Spawn, and story/quest-scripted locations. Used both for placement ordering and for the
    // no-silent-drop rerun below.
    private static boolean isEssentialPoi(PointOfInterestData poi) {
        if (poi.type != null && (poi.type.equals("castle") || poi.type.equals("capital")))
            return true;
        if (poi.name != null && (poi.name.equals("Spawn") || poi.name.startsWith("Quest_")))
            return true;
        if (poi.questTags != null)
            for (String tag : poi.questTags)
                if ("Story".equals(tag))
                    return true;
        return false;
    }

    /**
     * Round 254 (user: "Is there anyway to make sure there are no collision terrain in a small circle around this
     * ruin?"), widened in round 255 ("Is it possible to apply this to all towns/capitols and AI castles?").
     * generateNew() already clears the map centre before placement and three tiles around every POI, but the
     * biome's own structures are stamped BEFORE that centre clear, and a structure that lands on a settlement
     * puts colliding tiles back around the places the player walks to most. This runs after placement, on each
     * site's CENTRE tile (a town's art is 48x48 or 64x64, so its position corner is up to two tiles off centre),
     * and reports the lot in one line.
     */
    // ------------------------------------------------------------------------------------------------------------
    // Round 294: THE BARRIER. User: "Would it be possible to fill these Barren areas full of Mountains/Obstacles, to
    // make it impassable." - "Unless you can fly." Then their own definition, taken as-is: "create a 'Barrier' Layer
    // that will fill all land, then have the 'Wasteland' circle and the 5 AI Pentagon area, erase the Barrier layer
    // where it overlaps. This will then leave the Barrier, where the current Barren area is on the map." Their answers
    // to the questions it raised: it stays through territory expansion, no roads through it, the flight-landing
    // loophole is closed (WorldStage.setDownOffBarrier()), no places in it, a mage's target distance goes around it
    // (BarrierPaths), new worlds only.

    /** Round 294: the barrier's own sheet (plane folder first, then common) - see loadBarrierTextures(). */
    private static final String BARRIER_ATLAS = "world/structures/barrier_structures.atlas";
    private BiomeTexture[] barrierTextures = new BiomeTexture[0];

    /**
     * The barrier's art, from its own sheet so it can be redrawn without touching the wasteland's mountains (user:
     * "I want to change the 'Mountain' images, can you separate that in it's own sheet so I can tweak?"). Region
     * "barrier" is a 48x64 autotile laid out like every structure's (3 x 4 tiles of 16: the two top-left tiles and
     * the inner-corner tile, then the 3x3 of edges around the center); "barrier_2" to "barrier_9", where present, are
     * variants mixed tile by tile. No sheet: the barrier draws as the wasteland mountain it is stamped as.
     */
    private BiomeTexture[] loadBarrierTextures() {
        List<BiomeTexture> variants = new ArrayList<>();
        try {
            FileHandle sheet = Config.instance().getFile(BARRIER_ATLAS);
            if (sheet != null && sheet.exists()) {
                TextureAtlas atlas = Config.instance().getAtlas(BARRIER_ATLAS);
                for (int v = 1; v <= 9; v++) {
                    String region = v == 1 ? "barrier" : "barrier_" + v;
                    if (atlas.findRegion(region) == null)
                        continue;
                    BiomeData art = new BiomeData();
                    art.tilesetAtlas = BARRIER_ATLAS;
                    art.tilesetName = region;
                    variants.add(new BiomeTexture(art, getTerrainTileSize())); // round 300
                }
            }
        } catch (Exception e) {
            System.err.println("[TFR-Barrier] could not load " + BARRIER_ATLAS + ": " + e);
        }
        System.out.println("[TFR-Barrier] sheet " + BARRIER_ATLAS + ": " + variants.size() + " variant(s)");
        return variants.toArray(new BiomeTexture[0]);
    }

    /** Which variant a barrier tile draws - fixed per tile, so the map never reshuffles. */
    private int barrierVariant(int x, int y) {
        if (barrierTextures.length <= 1)
            return 0;
        return Math.floorMod(x * 73856093 ^ y * 19349663, barrierTextures.length);
    }

    /** How far the barrier's edge wanders in and out of each circle, in tiles - a ridge, not a compass arc. */
    private static final float BARRIER_EDGE_JITTER = 4f;
    /** No place's footprint comes closer to the barrier than this: room for its cleared ground and its road. */
    private static final int BARRIER_PLACE_CLEARANCE = 5;

    public boolean hasBarrier() {
        return barrierTileCount > 0;
    }

    /** Bumped whenever the barrier layer is replaced (a load, a new world) - BarrierPaths caches against it. */
    public int getBarrierVersion() {
        return barrierVersion;
    }

    /** World tile coordinates, y up - the same convention as isColliding(x, y). */
    public boolean isBarrierTile(int x, int y) {
        return isBarrierRaw(x, height - y - 1);
    }

    /** Round 635: the History map's mountain ranges - a barrier tile by its row from the top (biomeMap's layout). */
    public boolean isBarrierRow(int x, int row) {
        return isBarrierRaw(x, row);
    }

    private boolean isBarrierRaw(int x, int rawY) {
        return barrierMap != null && x >= 0 && rawY >= 0 && x < width && rawY < height && barrierMap[x][rawY];
    }

    /** Round 690: the land layers whose whole ground collides - the ocean (base.json "collision": true) - as a bit mask
     *  over world.json's biome order. Ocean's bit is set on every tile, so "has an owner besides the road bits" is no
     *  test for water; the owner is the highest bit. */
    private long seaBiomeMask() {
        long mask = 0L;
        List<BiomeData> biomes = data.GetBiomes();
        for (int i = 0; i < biomes.size() && i < 62; i++)
            if (biomes.get(i).collision)
                mask |= 1L << i;
        return mask;
    }

    /** Round 690: is this raw tile sea - its owner, road bits aside, a biome that collides as a whole? */
    private boolean isWaterRaw(int x, int rawY) {
        if (biomeMap == null || data == null || x < 0 || rawY < 0 || x >= width || rawY >= height)
            return false;
        long own = biomeMap[x][rawY] & ~roadMask();
        return own != 0L && (Long.highestOneBit(own) & seaBiomeMask()) != 0L;
    }

    /**
     * Round 690 (a read-only save census: 301 walkable ocean tiles in the user's slot-1 save). Every tile whose owner is
     * the sea collides again, unless a road is drawn on it - a road over an inlet is a causeway the player can see, and
     * RoadNetwork's rules read those tiles as road. The leak came from writers that zero a tile's terrain without asking
     * what it is: world generation's path from each place to its nearest town, the obstacle sweep round coastal towns
     * and the ground cleared under new places. They now leave the sea alone; this repairs the worlds made before, and
     * runs on every load (one pass over the map, a few ms) so a writer missed here shows up as a [TFR-Water] line.
     * Returns the tiles sealed.
     */
    private int sealSea(String when) {
        if (biomeMap == null || terrainMap == null || data == null)
            return 0;
        long seaMask = seaBiomeMask(), roads = roadMask();
        if (seaMask == 0L)
            return 0;
        int sealed = 0;
        for (int x = 0; x < width; x++) {
            for (int rawY = 0; rawY < height; rawY++) {
                long bits = biomeMap[x][rawY];
                long own = bits & ~roads;
                if (own == 0L || (Long.highestOneBit(own) & seaMask) == 0L || (bits & roads) != 0L)
                    continue;
                if ((terrainMap[x][rawY] & collisionBit) != 0 || isBarrierRaw(x, rawY))
                    continue;
                terrainMap[x][rawY] |= collisionBit;
                sealed++;
            }
        }
        if (sealed > 0)
            System.out.println("[TFR-Water] " + when + ": " + sealed + " walkable sea tile(s) made solid again");
        return sealed;
    }

    /** Does a world-pixel rectangle touch the barrier? Its four corners - the same test collidingTile() makes. */
    public boolean rectOnBarrier(Rectangle rect) {
        if (barrierMap == null)
            return false;
        int ts = getTileSize();
        int xLeft = (int) rect.getX() / ts;
        int yTop = (int) rect.getY() / ts;
        int xRight = (int) ((rect.getX() + rect.getWidth()) / ts);
        int yBottom = (int) ((rect.getY() + rect.getHeight()) / ts);
        return isBarrierTile(xLeft, yTop) || isBarrierTile(xLeft, yBottom) || isBarrierTile(xRight, yBottom)
                || isBarrierTile(xRight, yTop);
    }

    /** A straight line between two world tiles (y up), both ends included, stepping one axis at a time like the road
     *  pass does (so it cannot slip diagonally between two barrier tiles): does it touch the barrier? */
    public boolean barrierBetween(int x0, int y0, int x1, int y1) {
        if (barrierMap == null)
            return false;
        int dx = Math.abs(x1 - x0);
        int dy = Math.abs(y1 - y0);
        int sx = x0 < x1 ? 1 : -1;
        int sy = y0 < y1 ? 1 : -1;
        int err = dx - dy;
        for (int step = 0; step <= dx + dy + 1; step++) {
            if (isBarrierTile(x0, y0))
                return true;
            if (x0 == x1 && y0 == y1)
                return false;
            int e2 = 2 * err;
            if (e2 > -dy) {
                err -= dy;
                x0 += sx;
            } else if (e2 < dx) {
                err += dx;
                y0 += sy;
            }
        }
        return false;
    }

    /** The road pass's own line between two places - the same end points (getTilePosition()) and the same raw row
     *  (height - y: one row below the tile the end points name) - so "would this road cross the barrier" is asked
     *  of exactly the tiles the road would be drawn on. */
    public boolean roadLineCrossesBarrier(PointOfInterest a, PointOfInterest b) {
        if (barrierMap == null)
            return false;
        Vector2 pa = a.getTilePosition(data.tileSize);
        Vector2 pb = b.getTilePosition(data.tileSize);
        return barrierBetween((int) pa.x, (int) pa.y - 1, (int) pb.x, (int) pb.y - 1);
    }

    /** Would a place whose bottom-left tile is (x, y) - world tiles, y up, a footprint of up to 4x4 - come within
     *  BARRIER_PLACE_CLEARANCE tiles of the barrier? */
    private boolean barrierNearPlace(int x, int y) {
        if (barrierMap == null)
            return false;
        for (int tx = x - BARRIER_PLACE_CLEARANCE; tx <= x + 3 + BARRIER_PLACE_CLEARANCE; tx++)
            for (int ty = y - BARRIER_PLACE_CLEARANCE; ty <= y + 3 + BARRIER_PLACE_CLEARANCE; ty++)
                if (isBarrierTile(tx, ty))
                    return true;
        return false;
    }

    /**
     * World generation, right after the biome claims: the barrier is all LAND (anything above the base/water layer)
     * outside every decorated circle - each biome's structure boxes, centered and sized exactly as Pass B places them
     * (the wasteland's at the map's center, the five colors' at their start points) - each circle shrunk by
     * TuningData.worldBarrierMarginTiles so two circles that nearly touch still leave a wall about twice that thick,
     * and its edge jittered by the world's own noise. Water is never walled. Territory Control planes only.
     */
    private void computeBarrier(OpenSimplexNoise noise) {
        barrierMap = null;
        barrierTileCount = 0;
        barrierVersion++;
        int margin = Config.instance().getTuningData().worldBarrierMarginTiles;
        if (margin < 0 || !isTerritoryControlEnabled())
            return;
        List<BiomeData> biomes = data.GetBiomes();
        int baseIndex = 0;
        for (int i = 0; i < biomes.size(); i++)
            if ("base".equalsIgnoreCase(biomes.get(i).name)) {
                baseIndex = i;
                break;
            }
        List<float[]> circles = new ArrayList<>();
        StringBuilder circleNames = new StringBuilder();
        for (BiomeData biome : biomes) {
            if (biome.structures == null || biome.width <= 0 || biome.height <= 0
                    || "base".equalsIgnoreCase(biome.name) || "player".equalsIgnoreCase(biome.name))
                continue;
            int biomeWidth = (int) Math.round(biome.width * (double) width);
            int biomeHeight = (int) Math.round(biome.height * (double) height);
            int biomeXStart = (int) Math.round(biome.startPointX * (double) width);
            int biomeYStart = (int) Math.round(biome.startPointY * (double) height);
            float widest = 0f;
            for (BiomeStructureData structure : biome.structures) {
                float cx = biomeXStart - biomeWidth / 2f + structure.x * biomeWidth;
                float cy = biomeYStart - biomeHeight / 2f + structure.y * biomeHeight;
                float r = Math.min(structure.width * biomeWidth, structure.height * biomeHeight) / 2f;
                widest = Math.max(widest, r);
                if (r - margin > 0)
                    circles.add(new float[]{cx, cy, r - margin});
            }
            circleNames.append(circleNames.length() > 0 ? ", " : "").append(biome.name).append(' ')
                    .append(Math.round(widest));
        }
        if (circles.isEmpty())
            return;
        long baseBit = 1L << baseIndex;
        boolean[][] map = new boolean[width][height];
        int land = 0;
        int walled = 0;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if ((biomeMap[x][y] & ~baseBit) == 0L)
                    continue; // water - the base layer alone - is never walled
                land++;
                float jitter = (float) noise.eval(x * 0.07, y * 0.07) * BARRIER_EDGE_JITTER;
                boolean inside = false;
                for (float[] circle : circles) {
                    float r = circle[2] + jitter;
                    float ddx = x - circle[0];
                    float ddy = y - circle[1];
                    if (r > 0 && ddx * ddx + ddy * ddy <= r * r) {
                        inside = true;
                        break;
                    }
                }
                if (!inside) {
                    map[x][y] = true;
                    walled++;
                }
            }
        }
        barrierMap = map;
        barrierTileCount = walled;
        System.out.println("[TFR-Barrier] " + walled + " of " + land + " land tile(s) walled off ("
                + Math.round(1000.0 * walled / Math.max(1, land)) / 10.0 + "%) - land outside the decorated circles ("
                + circleNames + " tiles), each shrunk " + margin + " tile(s), edge +/-" + (int) BARRIER_EDGE_JITTER);
    }

    /** After Pass B: every barrier tile becomes the wasteland's own mountain - in wasteland index space, which is how
     *  a claimed tile is read (holdsWasteSpaceValue()), so it stays a mountain whoever comes to own it - and always
     *  collides, whatever the model says about mountains. */
    private void stampBarrier() {
        if (barrierTileCount == 0)
            return;
        int mountain = barrierTerrainValue();
        if (mountain < 0) {
            System.err.println("[TFR-Barrier] the wasteland has no 'mountain' structure - no barrier for this world");
            barrierMap = null;
            barrierTileCount = 0;
            barrierVersion++;
            return;
        }
        int value = mountain | collisionBit | isStructureBit;
        for (int x = 0; x < width; x++)
            for (int y = 0; y < height; y++)
                if (barrierMap[x][y])
                    terrainMap[x][y] = value;
        System.out.println("[TFR-Barrier] " + barrierTileCount + " tile(s) stamped as the wasteland's mountain (index "
                + mountain + ", always colliding)");
    }

    /** The wasteland's "mountain" in its own index space: 1 + its terrain count, then each structure's objects in
     *  order - the numbering Pass B writes. -1 if the plane's wasteland has none. */
    private int barrierTerrainValue() {
        BiomeData waste = null;
        for (BiomeData biome : data.GetBiomes())
            if ("waste".equalsIgnoreCase(biome.name)) {
                waste = biome;
                break;
            }
        if (waste == null || waste.structures == null)
            return -1;
        int index = 1 + (waste.terrain == null ? 0 : waste.terrain.length);
        for (BiomeStructureData structure : waste.structures) {
            if (structure.mappingInfo == null)
                continue;
            for (int i = 0; i < structure.mappingInfo.length; i++)
                if ("mountain".equals(structure.mappingInfo[i].name))
                    return index + i;
            index += structure.mappingInfo.length;
        }
        return -1;
    }

    private void loadBarrier(SaveFileData saveFileData) {
        barrierMap = null;
        barrierTileCount = 0;
        barrierVersion++;
        if (!saveFileData.containsKey("barrierMap"))
            return; // a world made before round 294, or without a barrier
        long[] bits = (long[]) saveFileData.readObject("barrierMap");
        if (bits == null)
            return;
        java.util.BitSet set = java.util.BitSet.valueOf(bits);
        boolean[][] map = new boolean[width][height];
        int count = 0;
        for (int i = set.nextSetBit(0); i >= 0; i = set.nextSetBit(i + 1)) {
            int x = i / height;
            if (x >= width)
                break;
            map[x][i % height] = true;
            count++;
        }
        if (count > 0) {
            barrierMap = map;
            barrierTileCount = count;
        }
    }

    private void saveBarrier(SaveFileData saveData) {
        if (barrierMap == null || barrierTileCount == 0)
            return;
        java.util.BitSet set = new java.util.BitSet(width * height);
        for (int x = 0; x < width; x++)
            for (int y = 0; y < height; y++)
                if (barrierMap[x][y])
                    set.set(x * height + y);
        saveData.storeObject("barrierMap", set.toLongArray());
    }

    /** Round 256's sweep, widened in round 336 (VeggieShark on Discord, v1.14: "rocks and trees can spawn under the
     *  locations on the world map... the hitbox of an obstacle prevents entering a town and is invisible"): every
     *  place with a map is swept - towns, capitals and castles with round 256's margin, caves, dungeons and lairs with
     *  one tile - and the sweep runs again after every growth ring, which re-rolls structures on the tiles it claims
     *  (claimWastelandRing) where round 256's one-time pass never looked. onlyNear: sweep just the places whose square
     *  touches one of these tiles; cleared: the tiles emptied, for the caller's repaint; log: say so even when nothing
     *  was found. Returns the count removed. */
    private int clearObstaclesAroundPlaces(Set<Long> onlyNear, Set<Long> cleared, boolean log) {
        if (mapPoiIds == null)
            return 0;
        int sites = 0;
        int removed = 0;
        for (PointOfInterest poi : getAllPointOfInterest()) {
            PointOfInterestData poiData = poi.getData();
            if (poiData == null || poiData.type == null)
                continue;
            boolean settlement = poiData.type.equals("town") || poiData.type.equals("capital") || poiData.type.equals("castle");
            if (!settlement && (poiData.map == null || poiData.map.isEmpty()))
                continue;
            int tileX = (int) (poi.getCenter().x / data.tileSize);
            int tileY = (int) (poi.getCenter().y / data.tileSize);
            int tiles = clearTilesFor(poi, poiData) - (settlement ? 0 : CLEAR_MARGIN_TILES - 1);
            if (onlyNear != null && !squareTouches(tileX, tileY, tiles, onlyNear))
                continue;
            sites++;
            removed += clearObstacles(tileX, tileY, tiles, cleared);
        }
        if (log || removed > 0)
            System.out.println("[TFR-ClearGround] " + sites + " place(s) swept (a settlement's icon plus " + CLEAR_MARGIN_TILES
                    + ", another place's plus 1, " + ORAZCA_CLEAR_TILES + " around Orazca) - " + removed
                    + " colliding obstacle(s) removed" + (onlyNear != null ? " after a growth ring" : ""));
        return removed;
    }

    private boolean squareTouches(int centerX, int centerY, int tiles, Set<Long> set) {
        for (int dx = -tiles; dx <= tiles; dx++)
            for (int dy = -tiles; dy <= tiles; dy++)
                if (set.contains(packTile(centerX + dx, centerY + dy)))
                    return true;
        return false;
    }

    /** Round 256, the user's "just the stuff that basically falls within the town icon radius": half the POI's
     *  own sprite in tiles, plus a margin. Orazca - the one place every run begins at - gets its own wider sweep. */
    private int clearTilesFor(PointOfInterest poi, PointOfInterestData poiData) {
        if (TownRestoration.ORAZCA_POI_NAME.equals(poiData.name))
            return ORAZCA_CLEAR_TILES;
        int widest = poi.getSprite() == null ? data.tileSize
                : (int) Math.max(poi.getSprite().getRegionWidth(), poi.getSprite().getRegionHeight());
        return (int) Math.ceil(widest / (double) data.tileSize / 2d) + CLEAR_MARGIN_TILES;
    }

    /** Removes obstacles - and only obstacles - from a square of tiles: a cell is zeroed when it carries a
     *  collision or structure bit, which is the same test the road pass uses to cut a path through terrain.
     *  Plain ground, roads and the settlement's own tiles are left exactly as they are. Returns the count. */
    private int clearObstacles(int x, int y, int tiles, Set<Long> cleared) {
        int removed = 0;
        for (int dx = -tiles; dx <= tiles; dx++) {
            for (int dy = -tiles; dy <= tiles; dy++) {
                try {
                    int rawY = height - 1 - (y + dy);
                    if ((terrainMap[x + dx][rawY] & (collisionBit | isStructureBit)) != 0
                            && !isBarrierRaw(x + dx, rawY) // round 294: the barrier is not an obstacle to sweep
                            && !isWaterRaw(x + dx, rawY)) { // round 690: nor is the sea round a coastal town
                        terrainMap[x + dx][rawY] = 0;
                        removed++;
                        if (cleared != null)
                            cleared.add(packTile(x + dx, y + dy));
                    }
                } catch (ArrayIndexOutOfBoundsException ignored) {
                }
            }
        }
        return removed;
    }

    /** Round 254: how far around Orazca the ground is guaranteed walkable; rounds 255-256: and around every other
     *  town, capital and castle, sized to each one's icon plus this margin. */
    private static final int ORAZCA_CLEAR_TILES = 6;
    private static final int CLEAR_MARGIN_TILES = 2;

    // Engine merge 12.16: upstream #13350 places, on load, the listed points of interest an older world has none of.
    // Off on a plane with keepWorldPlacesOnLoad (TFR): its generation leaves places out on purpose - round 668's
    // appearsAtLevel legend dungeons, DungeonRotation's reserve and rotationGroup kinds, places retired by a quest flag.
    /** A random position for the point of interest in world units, or null if it falls outside the biome. */
    private Vector2 randomPositionInBiome(BiomeData biome, int biomeIndex, PointOfInterestData poi, Random random) {
        float radius = (float) Math.sqrt(((random.nextDouble()) / 2 * poi.radiusFactor));
        float theta = (float) (random.nextDouble() * 2 * Math.PI);
        float x = (float) (radius * Math.cos(theta));
        x *= (biome.width * width / 2);
        x += (biome.startPointX * width);
        float y = (float) (radius * Math.sin(theta));
        y *= (biome.height * height / 2);
        y += (height - (biome.startPointY * height));

        y += (poi.offsetY * (biome.height * height));
        x += (poi.offsetX * (biome.width * width));

        if ((int) x < 0 || (int) y <= 0 || (int) y >= height || (int) x >= width || biomeIndex != highestBiome(getBiome((int) x, (int) y)))
            return null;
        return new Vector2(x * data.tileSize, y * data.tileSize);
    }

    private static boolean isTown(PointOfInterestData poi) {
        return poi.type != null && (poi.type.equals("town") || poi.type.equals("capital"));
    }

    private void nameTown(PointOfInterest town, BiomeData biome) {
        if (town.hasDisplayName())
            return;
        PointOfInterestData poi = town.getData();
        if (poi.displayName == null || poi.displayName.isEmpty())
            town.setDisplayName(biome.getNewTownName());
        else
            town.setDisplayName(poi.getDisplayName());
    }

    private void clearCollisionOnPath(PointOfInterest from, PointOfInterest to) {
        int startX = (int) from.getTilePosition(data.tileSize).x;
        int startY = (int) from.getTilePosition(data.tileSize).y;
        int x1 = (int) to.getTilePosition(data.tileSize).x;
        int y1 = (int) to.getTilePosition(data.tileSize).y;
        int dx = Math.abs(x1 - startX);
        int dy = Math.abs(y1 - startY);
        int sx = startX < x1 ? 1 : -1;
        int sy = startY < y1 ? 1 : -1;
        int err = dx - dy;
        int e2;
        for (int i = 0; i < 1000; i++) {
            if (startX < 0 || startY <= 0 || startX >= width || startY > height) continue;
            if ((terrainMap[startX][height - startY] & collisionBit) != 0)//clear terrain if it has collision
                terrainMap[startX][height - startY] = 0;

            if (startX == x1 && startY == y1)
                break;
            e2 = 2 * err;
            if (e2 > -dy) {
                err = err - dy;
                startX = startX + sx;
            } else if (e2 < dx) {
                err = err + dx;
                startY = startY + sy;
            }
        }
    }

    /** Places the listed points of interest that this world has none of. */
    private boolean placeMissingPointsOfInterest() {
        if (Config.instance().getConfigData().keepWorldPlacesOnLoad)
            return false;
        Set<String> existingNames = new HashSet<>();
        List<Rectangle> occupied = new ArrayList<>();
        List<PointOfInterest> towns = new ArrayList<>();
        for (PointOfInterest poi : mapPoiIds.getAllPointOfInterest()) {
            existingNames.add(poi.getData().name);
            occupied.add(occupiedArea(poi.getPosition().x, poi.getPosition().y));
            if (isTown(poi.getData()))
                towns.add(poi);
        }
        // The saved towns never drew their names from these lists, so a new town could repeat one
        List<String> townNames = new ArrayList<>();
        for (PointOfInterest town : towns)
            townNames.add(town.getEnglishDisplayName());
        for (BiomeData biome : data.GetBiomes())
            biome.getUnusedTownNames().removeAll(townNames);

        List<PointOfInterest> placed = new ArrayList<>();
        int biomeIndex = -1;
        for (BiomeData biome : data.GetBiomes()) {
            biomeIndex++;
            for (PointOfInterestData poi : biome.getPointsOfInterest()) {
                if (existingNames.contains(poi.name))
                    continue;
                // Seeded from the world, so loading the same save again places it in the same spot
                Random random = new Random(seed + 31L * poi.name.hashCode() + biomeIndex);
                for (int i = 0; i < poi.count; i++) {
                    PointOfInterest newPoint = placePointOfInterest(biome, biomeIndex, poi, random, occupied);
                    if (newPoint == null) {
                        System.err.println("Can not place new POI " + poi.name + " in an existing world");
                        break;
                    }
                    if (isTown(poi)) {
                        nameTown(newPoint, biome);
                        towns.add(newPoint);
                    }
                    placed.add(newPoint);
                }
            }
        }

        for (PointOfInterest newPoint : placed) {
            towns.stream().filter(town -> town != newPoint)
                    .min(Comparator.comparingDouble(town -> town.getPosition().dst(newPoint.getPosition())))
                    .ifPresent(town -> clearCollisionOnPath(newPoint, town));
        }
        return !placed.isEmpty();
    }

    private PointOfInterest placePointOfInterest(BiomeData biome, int biomeIndex, PointOfInterestData poi, Random random, List<Rectangle> occupied) {
        // Gives up instead of rerunning all placement as generation does, because the save fixes where the others are
        for (int attempt = 0; attempt < 500; attempt++) {
            Vector2 position = randomPositionInBiome(biome, biomeIndex, poi, random);
            if (position == null || occupied.stream().anyMatch(area -> area.contains(position)))
                continue;
            PointOfInterest newPoint = new PointOfInterest(poi, position, random);
            if (!mapPoiIds.add(newPoint))
                continue;
            occupied.add(occupiedArea(position.x, position.y));
            clearTerrain((int) (position.x / data.tileSize), (int) (position.y / data.tileSize), 3);
            return newPoint;
        }
        return null;
    }

    private Rectangle occupiedArea(float x, float y) {
        return new Rectangle(x - data.tileSize * 4, y - data.tileSize * 4, data.tileSize * 8, data.tileSize * 8);
    }

    private void clearTerrain(int x, int y, int size) {

        for (int xclear = -size; xclear < size; xclear++)
            for (int yclear = -size; yclear < size; yclear++) {
                try {
                    int rawY = height - 1 - (y + yclear);
                    if (!isBarrierRaw(x + xclear, rawY) && !isWaterRaw(x + xclear, rawY)) // rounds 294, 690
                        terrainMap[x + xclear][rawY] = 0;
                } catch (ArrayIndexOutOfBoundsException ignored) {}
            }
    }

    private long measureGenerationTime(String msg, long lastTime) {
        long currentTime = System.currentTimeMillis();
        System.out.println(msg + " :\t\t" + ((currentTime - lastTime) / 1000f) + " s");
        return currentTime;
    }

    public boolean generateNew(long seed) {
        forge.adventure.util.StallWatch.beginNewGame(); // TFR round 1122: [TFR-Stall]'s New Game allowance, to the first frame drawn
        try {
            if (GuiBase.isMobile())
                GuiBase.getInterface().preventSystemSleep(true);
            final long[] currentTime = {System.currentTimeMillis()};
            long startTime = System.currentTimeMillis();

            loadWorldData();
//////////////////
///////// initialize
//////////////////

            if (seed == 0) {
                seed = random.nextLong();
            }
            this.seed = seed;
            random.setSeed(seed);
            OpenSimplexNoise noise = new OpenSimplexNoise(seed);

            float noiseZoom = data.noiseZoomBiome;
            width = data.width;
            height = data.height;
            //save at all data
            biomeMap = new long[width][height];
            terrainMap = new int[width][height];
            explored = new boolean[width][height]; // brand new world: nothing explored yet
            cachedLandTileTotal = -1; // new seed -> different land/ocean split, see load()'s own comment
            structureSwapCache = null; // don't inherit a previous game's random structure picks
            resetSeedCaches(); // same reasoning - a new seed needs fresh patterns and noise
            castleKeepTiles = null;   // round 272: a new world puts the castles somewhere else
            cachedWasteBiomeIndex = -2; // ... and a different plane may not have a wasteland at all
            drawableTerrainIndexCache.clear(); // keyed by (layer, index), both plane-specific
            // WorldSave.currentSave (and this World instance with it) is a singleton constructed
            // once per app run, not recreated per game - starting a new game without restarting the
            // app reuses the SAME World object, so anything only ever reset inside load() (never
            // here) silently carries over from whatever the previous game session left it at. Real,
            // reported bug: a fresh game started on day 31 because the previous save had reached day
            // 31 before the player returned to the main menu and started over. colorTerritoryRadius
            // is just as load-bearing to reset - a stale, much-larger-than-CASTLE_KEEP_RADIUS_TILES
            // value there would make the very first daily expansion tick claim a huge annulus in one
            // shot instead of growing gradually from the real starting radius.
            dayProgress = 0.375f; // fresh world starts at 09:00, same default load() falls back to
            dayCount = 1;
            colorNextAttackDay.clear();
            openingWaveSent = false; // round 422: a new world - the AI's opening wave goes out on the first world-map frame
            ngPlusWaveMages = 0; // round 425: New Game+ sets it after generateNew when the invested resources came back
            warIntroShown = false; // round 1005: a new run waits for its first attack (New Game+ carries it, SaveLoadScene)
            warIntroOldSave = false;
            // Round 1030: the New Game screen's Mirror Gear choice; round 1051: New Game+'s (the save's on the same difficulty,
            // the New Game screen's default on a changed one; MirrorGear.newGamePlus).
            mirrorGear = forge.adventure.util.MirrorGear.takePendingNewGame(mirrorGear);
            mirrorGearNoticeShown = false;
            forge.adventure.util.Ironman.onNewWorld(); // round 1113: the New Game (or New Game+) screen's Iron-man choice
            colorTerritoryRadius.clear();
            defeatedColors.clear();
            forcedPlayerTargetPending.clear();
            colorDefeatDay.clear();
            capitolTargetedDay.clear();
            rallyLastTargetId = null;
            townTerritoryRadius.clear();
            townLastGrowthDay.clear();
            colorEditionShards.clear(); // fresh world re-shards editions in generateNew(), not a stale split
            standingsHistoryWeeks.clear();
            standingsHistoryCounts.clear();
            standingsHistoryLastWeek = -1; // fresh world has no history yet, same reasoning as above
            history = null; // round 626: WorldSave.generateNewWorld() starts a new world's replay history
            playerTownVisionAreas.clear(); // fresh world, no owned towns yet
            resourceSpawns.clear();
            resourceSpawnsSeeded = false; // fresh world reseeds its 20 on the first tick
            treasureHunts.clear(); // round 478: a new world (New Game+ too) seeds six new hunts on its first tick
            treasureHoles.clear();
            treasureVersion = 0;
            treasureStamp++;
            // Round 932 (Fable P2-18): World is one per app run, and these were reset only by a load, so a New Game or
            // New Game+ in the same run kept the last world's fires and the rune's other half (and saved them).
            bonfires.clear();
            bonfireStamp++;
            yinYangAnchor = null;
            yinYangStamp++;
            pillages.clear(); // round 484: a new world starts with no town under raid
            pillageWeek = -1;
            // 2026-09-02 review finding: the one-shot full-map reveal flag survived into a New Game
            // or New Game+ started from a finished run, so the reveal could never fire again.
            fogOfWarStage2Revealed = false;
            mapIconLayout = MAP_ICON_LAYOUT; // round 249: the post-sweep redrawAllPoiMarkers() bakes this world's icons centered
            townTerritoryAnchor = TOWN_TERRITORY_ANCHOR; // round 293: a new world's towns only ever grow from their center
            territoryContiguity = TERRITORY_CONTIGUITY; // round 654: a new world's territory only ever grows contiguously
            ResourceSpawns.forceResync();
            poiDespawnDay.clear();
            poiRespawnDay.clear();
            poiFailedAttempts.clear();
            poiLootedDay.clear();
            poiLootHeldDay.clear(); // round 257
            lairClearCount.clear(); // round 299 - a new world's lairs are all first visits
            lairBossDownDay.clear();
            oncePaidRewards.clear();
            doodadSet = DOODAD_SET; // round 303 - a new world's doodads come from the current lists
            groundPatches = groundPatchSignature(); // round 307 - and its ground from the current bands and art
            groundArt = groundArtSignature();
            arenaWinWeek.clear(); // round 135
            arenaWinWeekPrev.clear(); // round 728
            innWinWeek.clear(); // round 527
            arenaLossesToday.clear(); // round 586
            arenaLossDay = -1;
            java.util.Arrays.fill(templeKills, 0f); // round 559
            templeWeek = -1;
            setWrath(null, -1, 0); // round 813: a new world (New Game+ included) hunts nobody
            setWrathHunter("", 0f); // round 814
            caveChampion.clear(); // round 139 - a new world's caves must roll their own champions
            // Weighted spawn tier system, Layer 3 (2026-08-23, redesigned 2026-08-25) - must be
            // cleared here same as the poi* maps above: New Game+ reuses this exact World instance
            // and calls generateNew() in place rather than constructing a fresh one, so without
            // this an enemy's permanent kill count from the PREVIOUS playthrough would silently
            // carry into the new one.
            enemyPermanentKillCount.clear();
            legendSightingCount.clear(); // round 375 - a new world meets its legends afresh
            lastLegendSightingDay = -1;
            legendSightingsSeeded = true; // nothing to seed: the win/loss record is the new run's too
            dungeonAppearedDay.clear(); // round 377 - DungeonRotation.initializeNewWorld() dates the first ones
            dungeonClearedDay.clear();
            poiActiveTarget = 0; // initializeNewWorld() sets it once the pool is placed
            starTownTiles.clear();
            ringTargetDays.clear();
            capitolLostColors.clear();
            ringVisitedTiles.clear();
            questAcceptedDay.clear();
            questDayLimit.clear();

            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    biomeMap[x][y] = 0;
                    terrainMap[x][y] = 0;
                }
            }

            final int[] biomeIndex = {-1};
            currentTime[0] = measureGenerationTime("loading data", currentTime[0]);
            Map<BiomeStructureData, BiomeStructure> structureDataMap = new ConcurrentHashMap<>();

//////////////////
///////// calculation structure position with wavefunctioncollapse
//////////////////
            List<CompletableFuture<Long>> futures = new ArrayList<>();
            for (BiomeData biome : data.GetBiomes()) {
                if (biome.structures != null) {
                    int biomeWidth = (int) Math.round(biome.width * (double) width);
                    int biomeHeight = (int) Math.round(biome.height * (double) height);
                    for (BiomeStructureData data : biome.structures) {
                        long localSeed = seed;
                        futures.add(CompletableFuture.supplyAsync(()-> {
                            long threadStartTime = System.currentTimeMillis();
                            BiomeStructure structure = new BiomeStructure(data, localSeed, biomeWidth, biomeHeight);
                            try {
                                structure.initialize();
                            } catch (Exception ex) {
                                // Below, the main thread busy-waits on structureDataMap.containsKey(data)
                                // for every structure - if initialize() throws before the put() that used
                                // to be the only one, that key never appears and world-gen hangs forever
                                // instead of failing loudly. Hit for real by Territory Control's shrunk
                                // castle territories (MOD_SCOPE.md #7): a small enough biome region can
                                // make BiomeStructure.initialize() carve out a WFC chunk smaller than the
                                // pattern size, which throws inside OverlappingModel.graphics(). Still
                                // register the (partially-initialized, harmless) structure so the wait
                                // below can proceed - this biome's decorative structures just come out
                                // sparse/incomplete rather than hanging the whole game.
                                ex.printStackTrace();
                            }
                            structureDataMap.put(data, structure);
                            return measureGenerationTime("wavefunctioncollapse " + data.sourcePath, threadStartTime);
                        }));
                    }
                }
            }
            CompletableFuture<?>[] futuresArray = futures.toArray(new CompletableFuture<?>[0]);
            CompletableFuture.allOf(futuresArray).join();
            futures.clear();

            // Generate-as-wasteland redesign v2 (MOD_SCOPE.md #7, spatially-aware placement -
            // replaces the previous round's whole-biome content swap, see MOD_CHANGELOG.md for why:
            // that swap made the swept-away area genuinely wasteland-native, but meant the *kept*
            // circle around each castle also generated using wasteland's content, needing a
            // post-hoc reconstruction that could only sample a small window of a WFC pattern and
            // came out visibly less dense than real, natively-generated territory). Pass B below
            // (after POI placement, once real castle positions are known) redirects any AI-color
            // tile outside that color's real castle radius to a per-color clone of colorless's own
            // structures[], content-identical but sized to that color's own biome width/height (not
            // colorless's - querying colorless's own, differently-scaled pattern instead would leave
            // roughly the outer 50 tiles of each color's territory with zero structures, verified
            // during planning). Building that clone used to happen right here, inline, into a local
            // map - now shared with claimWastelandRing() (daily territory expansion, MOD_SCOPE.md #7
            // follow-up: expansion had this exact same reskin-density limitation, never fixed when
            // Pass B first fixed it for the initial circle) via buildColorlessRedirectStructuresBlocking(),
            // which lazily builds and caches the same thing on a persistent field instead.

//////////////////
///////// calculation each biome position based on noise and radius
//////////////////
            for (BiomeData biome : data.GetBiomes()) {

                biomeIndex[0]++;
                int biomeXStart = (int) Math.round(biome.startPointX * (double) width);
                int biomeYStart = (int) Math.round(biome.startPointY * (double) height);
                int biomeWidth = (int) Math.round(biome.width * (double) width);
                int biomeHeight = (int) Math.round(biome.height * (double) height);

                int beginX = Math.max(biomeXStart - biomeWidth / 2, 0);
                int beginY = Math.max(biomeYStart - biomeHeight / 2, 0);
                int endX = Math.min(biomeXStart + biomeWidth / 2, width);
                int endY = Math.min(biomeYStart + biomeHeight / 2, height);
                if (biome.width == 1.0 && biome.height == 1.0) {
                    beginX = 0;
                    beginY = 0;
                    endX = width;
                    endY = height;
                }
                for (int x = beginX; x < endX; x++) {
                    for (int y = beginY; y < endY; y++) {
                        //value 0-1 based on noise
                        float noiseValue = ((float) noise.eval(x / (float) width * noiseZoom, y / (float) height * noiseZoom) + 1) / 2f;
                        noiseValue *= biome.noiseWeight;
                        //value 0-1 based on dist to origin
                        float distanceValue = ((float) Math.sqrt((x - biomeXStart) * (x - biomeXStart) + (y - biomeYStart) * (y - biomeYStart))) / (Math.max(biomeWidth, biomeHeight) / 2f);
                        distanceValue *= biome.distWeight;
                        if (noiseValue + distanceValue < 1.0 || biome.invertHeight && (1 - noiseValue) + distanceValue < 1.0) {
                            biomeMap[x][y] |= (1L << biomeIndex[0]);
                        }
                    }
                }
            }
            currentTime[0] = measureGenerationTime("biome claims", currentTime[0]);
            // Round 294: where the barrier goes is known now, before any place is put down - see computeBarrier().
            computeBarrier(noise);

//////////////////
///////// set poi placement
//////////////////
            List<PointOfInterest> towns = new ArrayList<>();
            List<PointOfInterest> notTowns = new ArrayList<>();
            List<Rectangle> otherPoints = new ArrayList<>();

            TextureAtlas mapMarker = Config.instance().getAtlas(Paths.MAP_MARKER);
            TextureData texture = mapMarker.getTextures().first().getTextureData();
            if (!texture.isPrepared())
                texture.prepare();
            Pixmap mapMarkerPixmap = texture.consumePixmap();
            clearTerrain((int) (data.width * data.playerStartPosX), (int) (data.height * data.playerStartPosY), 10);
            //otherPoints.add(new Rectangle(((float) data.width * data.playerStartPosX * (float) data.tileSize) - data.tileSize * 3, ((float) data.height * data.playerStartPosY * data.tileSize) - data.tileSize * 3, data.tileSize * 6, data.tileSize * 6));
            boolean running = true;
            final Map<String, Integer> wasteTownCuts = wasteTownPlacementCuts(); // round 241: fewer towns on the harder difficulties
            // Rerun budget for the essential-POI no-silent-drop check below - array so the
            // count survives the labeled `continue here` restarts.
            final int[] essentialPlacementReruns = {0};
            // [TFR-PoiPlacement] diagnostic counters (2026-08-24 user request: "create a log entry
            // and see if/how many times we hit the 500-attempt failure. Or even how high that
            // goes" - ahead of a possible town-only exclusion-zone change, to have a real baseline
            // for how crowded placement already is). totalRegenRestarts persists across every
            // `continue here` full-pass restart (both the collision path and the essential-POI
            // path below); the other three reset at the top of each pass so the summary logged
            // after the loop reflects only the pass that actually finished.
            final int[] totalRegenRestarts = {0};
            final int[] maxAttemptsSeen = {0};
            final int[] highAttemptPlacements = {0};
            final int[] totalPlacements = {0};
            final int HIGH_ATTEMPT_THRESHOLD = 50;
            final int[] barrierRejected = {0}; // round 294: attempts the barrier turned away
            // Round 253: does this plane put Orazca at the centre of the star? (See the "Spawn" case below.)
            final boolean orazcaHoldsTheCentre =
                    PointOfInterestData.getPointOfInterest(TownRestoration.ORAZCA_POI_NAME) != null;
            here:
            while (running) {
                mapPoiIds = new PointOfInterestMap(getChunkSize(), data.tileSize, data.width / getChunkSize(), data.height / getChunkSize());
                maxAttemptsSeen[0] = 0;
                highAttemptPlacements[0] = 0;
                totalPlacements[0] = 0;
                int biomeIndex2 = -1;
                running = false;
                for (BiomeData biome : data.GetBiomes()) {
                    biomeIndex2++;
                    // Essentials place FIRST while the map is still empty (2026-08-08, after a
                    // generated world came out missing White's Capital and the Emrakul castle):
                    // with pool rotation overprovisioning dungeons 5x, placement runs crowded, and
                    // a one-of POI whose 500 attempts all landed on occupied/wrong-biome spots was
                    // silently dropped (see the not-placed check after the attempt loop below).
                    // Order: castles/capitals/Spawn/story-quest POIs, then towns, then the rest.
                    List<PointOfInterestData> orderedPois = new ArrayList<>(biome.getPointsOfInterest());
                    orderedPois.sort(Comparator.comparingInt(World::poiPlacementPriority));
                    for (PointOfInterestData poi : orderedPois) {
                        // Dungeon rotation pool (MOD_SCOPE.md #15, user redesign): rotatable
                        // dungeons/caves are overprovisioned POOL_MULTIPLIER-fold at placement;
                        // DungeonRotation.initializeNewWorld() (called right after this loop)
                        // hides all but 1/POOL_MULTIPLIER of them, and rotation later swaps
                        // despawned ones for reserve locations - dungeons genuinely move around
                        // the map instead of returning in place. Non-rotatable POIs and planes
                        // without the flag place exactly as stock.
                        int placeCount = poi.count;
                        Integer wasteTownCut = wasteTownCuts.get(biome.name + "/" + poi.name); // round 241
                        if (wasteTownCut != null)
                            placeCount = Math.max(0, placeCount - wasteTownCut);
                        if (isDungeonRotationEnabled() && DungeonRotation.isRotatableData(poi))
                            placeCount *= DungeonRotation.POOL_MULTIPLIER;
                        for (int i = 0; i < placeCount; i++) {
                            boolean placedThisInstance = false;
                            for (int counter = 0; counter < 500; counter++)//tries 500 times to find a free point
                            {
                                float radius = (float) Math.sqrt(((random.nextDouble()) / 2 * poi.radiusFactor));
                                float theta = (float) (random.nextDouble() * 2 * Math.PI);
                                float x = (float) (radius * Math.cos(theta));
                                x *= (biome.width * width / 2);
                                x += (biome.startPointX * width);
                                float y = (float) (radius * Math.sin(theta));
                                y *= (biome.height * height / 2);
                                y += (height - (biome.startPointY * height));

                                y += (poi.offsetY * (biome.height * height));
                                x += (poi.offsetX * (biome.width * width));

                                if ((int) x < 0 || (int) y <= 0 || (int) y >= height || (int) x >= width || biomeIndex2 != highestBiome(getBiome((int) x, (int) y))) {
                                    continue;
                                }
                                // Round 294 (user: "Let's not have any POI in the Barriers"): nor close enough that
                                // its footprint, its cleared ground or its road would reach in.
                                if (barrierNearPlace((int) x, (int) y)) {
                                    barrierRejected[0]++;
                                    continue;
                                }
                                // Center Towns (MOD_SCOPE #102, user spec 2026-09-03): no other town inside the star's disc
                                if (isOrdinaryTownData(poi) && Math.hypot(x - width / 2.0, y - height / 2.0) < starTownExclusionRadius()) {
                                    continue;
                                }
                                // Round 98: ordinary towns keep townMinSpacingTiles from every town already placed
                                if (isOrdinaryTownData(poi) && tooCloseToPlacedTown(towns, x, y)) {
                                    continue;
                                }

                                x *= data.tileSize;
                                y *= data.tileSize;

                                boolean breakNextLoop = false;
                                for (Rectangle rect : otherPoints) {
                                    if (rect.contains(x, y)) {
                                        breakNextLoop = true;
                                        break;
                                    }
                                }
                                if (breakNextLoop) {
                                    boolean foundSolution = false;
                                    boolean noSolution = false;
                                    breakNextLoop = false;
                                    for (int xi = -1; xi < 2 && !foundSolution; xi++) {
                                        for (int yi = -1; yi < 2 && !foundSolution; yi++) {
                                            for (Rectangle rect : otherPoints) {
                                                if (rect.contains(x + xi * data.tileSize, y + yi * data.tileSize)) {
                                                    noSolution = true;
                                                    break;
                                                }
                                            }
                                            if (!noSolution) {
                                                foundSolution = true;
                                                x = x + xi * data.tileSize;
                                                y = y + yi * data.tileSize;


                                            }
                                        }
                                    }
                                    if (!foundSolution) {
                                        if (counter == 499) {
                                            totalRegenRestarts[0]++;
                                            System.err.print("[TFR-PoiPlacement] Can not place POI " + poi.name
                                                    + "...Rerunning.. (full-pass restart #" + totalRegenRestarts[0] + ")\n");
                                            running = true;
                                            towns.clear();
                                            notTowns.clear();
                                            otherPoints.clear();
                                            clearTerrain((int) (data.width * data.playerStartPosX), (int) (data.height * data.playerStartPosY), 10);
                                            storedInfo.clear();
                                            // The discarded pass consumed town names it never kept -
                                            // without this reset, enough reruns drain the pool dry and
                                            // every later town silently falls back to its template's
                                            // generic name ("Waste Town Generic"). Root cause of the
                                            // 2026-08-08 duplicate-town-names report; reruns got
                                            // frequent once pool rotation raised placement density.
                                            for (BiomeData biomeToReset : data.GetBiomes())
                                                biomeToReset.resetTownNamePool();
                                            continue here;
                                        }
                                        continue;
                                    }
                                }
                                otherPoints.add(new Rectangle(x - data.tileSize * 4, y - data.tileSize * 4, data.tileSize * 8, data.tileSize * 8));
                                PointOfInterest newPoint = new PointOfInterest(poi, new Vector2(x, y), random);
                                clearTerrain((int) (x / data.tileSize), (int) (y / data.tileSize), 3);
                                mapPoiIds.add(newPoint);

                                TextureAtlas.AtlasRegion marker = mapMarker.findRegion(mapMarkerKey(poi));

                                if (marker != null) {
                                    int xInPixels = (int) ((x / data.tileSize) * data.miniMapTileSize);
                                    int yInPixels = (int) ((height - (y / data.tileSize)) * data.miniMapTileSize);
                                    xInPixels -= (marker.getRegionWidth() / 2);
                                    yInPixels -= (marker.getRegionHeight() / 2);
                                    drawPixmapLater(mapMarkerPixmap, marker.getRegionX(), marker.getRegionY(),
                                            marker.getRegionWidth(), marker.getRegionHeight(), xInPixels, yInPixels, marker.getRegionWidth(), marker.getRegionHeight());
                                }


                                if (poi.type != null && (poi.type.equals("town") || poi.type.equals("capital"))) {
                                    if (!newPoint.hasDisplayName()) {
                                        if (poi.displayName == null || poi.displayName.isEmpty()) {
                                            newPoint.setDisplayName(biome.getNewTownName());
                                        } else {
                                            newPoint.setDisplayName(poi.getDisplayName());
                                        }
                                    }
                                    // Round 253 (user, watching the agent game: "I don't want the camp fire at all.
                                    // The ruin should be dead center of the map, no fire"): where Orazca holds the
                                    // centre, the spawn cave is not a place on the map. It still opens every new game
                                    // - WorldStage.enterSpawnPOI() finds it by name and loadPOI() ignores getActive()
                                    // - but inactive hides it everywhere the flag is honored (overworld sprite, world
                                    // map and minimap markers, entry collision, quest targets), and keeping it out of
                                    // `towns` stops the road pass drawing a stub to a cave nobody can see. Guarded on
                                    // Orazca existing: "Spawn" is also the start POI of Shandalar Old Border, Realm of
                                    // Legends and Crystal Kingdoms, where it is an ordinary visible location.
                                    if (orazcaHoldsTheCentre && "Spawn".equals(poi.name)) {
                                        newPoint.setActive(false);
                                    } else {
                                        towns.add(newPoint);
                                    }
                                } else {
                                    notTowns.add(newPoint);
                                }
                                placedThisInstance = true;
                                // [TFR-PoiPlacement] - see the counter declarations above `here:`.
                                int attemptsUsed = counter + 1;
                                totalPlacements[0]++;
                                if (attemptsUsed > maxAttemptsSeen[0])
                                    maxAttemptsSeen[0] = attemptsUsed;
                                if (attemptsUsed > HIGH_ATTEMPT_THRESHOLD)
                                    highAttemptPlacements[0]++;
                                break;
                            }
                            // No-silent-drop check (2026-08-08): the attempt loop can also exhaust
                            // through the out-of-bounds/wrong-biome `continue` above, which never
                            // reaches the counter==499 rerun branch - a generated world shipped
                            // MISSING White's Capital and the Emrakul castle this way. An essential
                            // POI that failed all 500 attempts restarts placement like the
                            // collision path does (bounded by essentialPlacementReruns so a
                            // genuinely impossible layout can't hang world-gen forever); a
                            // non-essential drop is at least logged now instead of vanishing.
                            if (!placedThisInstance) {
                                if (isEssentialPoi(poi) && essentialPlacementReruns[0] < 10) {
                                    essentialPlacementReruns[0]++;
                                    totalRegenRestarts[0]++;
                                    System.err.print("[TFR-PoiPlacement] Essential POI " + poi.name + " could not be placed (attempt "
                                            + essentialPlacementReruns[0] + "/10)...Rerunning.. (full-pass restart #" + totalRegenRestarts[0] + ")\n");
                                    running = true;
                                    towns.clear();
                                    notTowns.clear();
                                    otherPoints.clear();
                                    clearTerrain((int) (data.width * data.playerStartPosX), (int) (data.height * data.playerStartPosY), 10);
                                    storedInfo.clear();
                                    for (BiomeData biomeToReset : data.GetBiomes())
                                        biomeToReset.resetTownNamePool();
                                    continue here;
                                }
                                System.err.print("[TFR-PoiPlacement] " + (isEssentialPoi(poi) ? "CRITICAL: essential " : "")
                                        + "POI " + poi.name + " instance " + (i + 1) + "/" + placeCount
                                        + " not placed after 500 attempts, skipping\n");
                            }
                        }
                    }
                }
            }
            // [TFR-PoiPlacement] summary for the pass that actually completed (see the counter
            // declarations above `here:`) - answers "how many times did we hit the 500-attempt
            // failure, and how high does it go" in one greppable line per world generation,
            // rather than needing to count individual failure/rerun lines by hand.
            System.out.println("[TFR-PoiPlacement] summary: " + totalPlacements[0] + " POI(s) placed, max attempts used="
                    + maxAttemptsSeen[0] + "/500, placements needing >" + HIGH_ATTEMPT_THRESHOLD + " attempts="
                    + highAttemptPlacements[0] + ", full-pass restarts=" + totalRegenRestarts[0]
                    + (hasBarrier() ? ", attempts turned away by the barrier=" + barrierRejected[0] : ""));
            currentTime[0] = measureGenerationTime("poi placement", currentTime[0]);

            // Hide the reserve 4/5 of the rotation pool BEFORE anything bakes markers or picks
            // quest targets - see the placement loop's POOL_MULTIPLIER comment above.
            recordStarTowns(); // Center Towns (MOD_SCOPE #102): positions are final once placement is done
            DungeonRotation.initializeNewWorld(this);

//////////////////
///////// assign terrain/structure content per tile (Territory Control: spatially-aware, #7)
//////////////////
            // Every color's real castle position is now known (POI placement above just finished),
            // so this pass never has to predict where a castle will land - see MOD_CHANGELOG.md for
            // why prediction was tried and rejected during planning (predicted vs. actual castle
            // position diverge by a real, non-negligible amount - a mismatched ring where content
            // and ownership disagree is a rendering bug, not just a style issue, since rendering
            // interprets terrainMap's raw index using whichever biome's BiomeTexture the tile's
            // biomeMap bit currently names, and BiomeTexture is frozen per-biome at
            // loadWorldData() time). This is the terrain/structure half of what generateNew()'s
            // earlier biome-claim loop used to do in one pass - split so this half could move here.
            BiomeData colorlessBiomeRef = null;
            for (BiomeData b : data.GetBiomes())
                if ("waste".equalsIgnoreCase(b.name)) { colorlessBiomeRef = b; break; }

            biomeIndex[0] = -1;
            for (BiomeData biome : data.GetBiomes()) {
                biomeIndex[0]++;
                int biomeXStart = (int) Math.round(biome.startPointX * (double) width);
                int biomeYStart = (int) Math.round(biome.startPointY * (double) height);
                int biomeWidth = (int) Math.round(biome.width * (double) width);
                int biomeHeight = (int) Math.round(biome.height * (double) height);

                int beginX = Math.max(biomeXStart - biomeWidth / 2, 0);
                int beginY = Math.max(biomeYStart - biomeHeight / 2, 0);
                int endX = Math.min(biomeXStart + biomeWidth / 2, width);
                int endY = Math.min(biomeYStart + biomeHeight / 2, height);
                if (biome.width == 1.0 && biome.height == 1.0) {
                    beginX = 0;
                    beginY = 0;
                    endX = width;
                    endY = height;
                }

                // Only set (non-null) for one of the 5 AI colors, with Territory Control enabled -
                // everyone else (base/ocean, colorless, player, or any AI color when the feature is
                // off) computes exactly as before, unconditionally using their own real content.
                BiomeStructureData[] redirectStructures = buildColorlessRedirectStructuresBlocking(biome.name);
                PointOfInterest realCastle = redirectStructures != null ? TerritoryControl.findCastle(this, biome.name) : null;
                int castleTileX = 0, castleTileY = 0;
                if (realCastle != null) {
                    castleTileX = (int) (realCastle.getPosition().x / data.tileSize);
                    castleTileY = (int) (realCastle.getPosition().y / data.tileSize);
                }
                int keepRadiusSq = TerritoryControl.CASTLE_KEEP_RADIUS_TILES * TerritoryControl.CASTLE_KEEP_RADIUS_TILES;
                int scannedTiles = 0, redirectedTiles = 0;

                for (int x = beginX; x < endX; x++) {
                    for (int y = beginY; y < endY; y++) {
                        if (highestBiome(biomeMap[x][y]) != biomeIndex[0])
                            continue; // some other, higher-priority biome also claimed this tile - its own pass handles it
                        scannedTiles++;

                        BiomeTerrainData[] terrainSource = biome.terrain;
                        BiomeStructureData[] structuresSource = biome.structures;
                        boolean usingRedirect = false;
                        if (realCastle != null) {
                            // x needs no flip (matches getBiome()'s own convention); y does - this
                            // loop's y is the same raw array space getBiome(wx,wy)=biomeMap[wx]
                            // [height-wy-1] reads from, so height-y-1 recovers the "world tile" y
                            // that realCastle.getPosition() (a world/pixel position) is already in,
                            // once divided by tileSize - same conversion neutralizeTerritoryOutsideRadius()
                            // and claimWastelandRing() already use, just in the opposite direction.
                            int dx = x - castleTileX;
                            int dy = (height - y - 1) - castleTileY;
                            if (dx * dx + dy * dy > keepRadiusSq) {
                                terrainSource = colorlessBiomeRef.terrain;
                                structuresSource = redirectStructures;
                                usingRedirect = true;
                                redirectedTiles++;
                            }
                        }

                        int terrainCounter = 1;
                        terrainMap[x][y] = 0;
                        if (terrainSource != null) {
                            for (BiomeTerrainData terrain : terrainSource) {
                                float terrainNoise = ((float) noise.eval(x / (float) width * (noiseZoom * terrain.resolution), y / (float) height * (noiseZoom * terrain.resolution)) + 1) / 2;
                                if (terrainNoise >= terrain.min && terrainNoise <= terrain.max) {
                                    terrainMap[x][y] = terrainCounter;
                                }
                                terrainCounter++;
                            }
                        }
                        if (biome.collision)
                            terrainMap[x][y] |= collisionBit;
                        if (structuresSource != null) {
                            for (BiomeStructureData structureData : structuresSource) {
                                BiomeStructure structure;
                                if (usingRedirect) {
                                    // Built synchronously by buildColorlessRedirectStructuresBlocking()
                                    // (already cached by the time Pass B reaches here in practice,
                                    // since it's called once per biome right above, before this
                                    // per-tile loop starts) - no async future to wait on, unlike a
                                    // biome's own real structures[] below.
                                    structure = getOrBuildNativePattern(structureData, biomeWidth, biomeHeight);
                                } else {
                                    while (!structureDataMap.containsKey(structureData)) {
                                        try {
                                            Thread.sleep(10);
                                        } catch (InterruptedException e) {
                                            throw new RuntimeException(e);
                                        }
                                    }
                                    structure = structureDataMap.get(structureData);
                                }
                                int structureXStart = x - (biomeXStart - biomeWidth / 2) - (int) ((structureData.x * biomeWidth) - (structureData.width * biomeWidth / 2));
                                int structureYStart = y - (biomeYStart - biomeHeight / 2) - (int) ((structureData.y * biomeHeight) - (structureData.height * biomeHeight / 2));

                                int structureIndex = structure.objectID(structureXStart, structureYStart);
                                if (structureIndex >= 0) {
                                    terrainMap[x][y] = terrainCounter + structureIndex;
                                    if (structure.collision(structureXStart, structureYStart))
                                        terrainMap[x][y] |= collisionBit;
                                    terrainMap[x][y] |= isStructureBit;
                                }

                                terrainCounter += structure.structureObjectCount();
                            }
                        }
                    }
                }

                if (redirectStructures != null)
                    System.out.println("[TerritoryControl] " + biome.name + ": placement - castle "
                            + (realCastle != null ? ("at (" + castleTileX + "," + castleTileY + ")") : "not found, real content used everywhere")
                            + ", " + (scannedTiles - redirectedTiles) + "/" + scannedTiles + " claimed tiles kept real content");
            }
            currentTime[0] = measureGenerationTime("territory control placement", currentTime[0]);
            stampBarrier(); // round 294: after Pass B, which would otherwise write its content over the barrier
            int barrierRoadLinksDropped = 0; // round 294: world-gen road links the barrier stopped

//////////////////
///////// sort towns and build roads in between
//////////////////
            List<Pair<PointOfInterest, PointOfInterest>> allSortedTowns = new ArrayList<>();

            // Round 99 (user spec 2026-09-03): back to the nearest-neighbor network (the round-98 per-color
            // trees drew 49 edges per color - far too many roads at the start), thinned by
            // TuningData.initialTownRoadSkipFraction. Roads then grow with the game: every capture, AI or
            // player, links the new town to the closest town already road-connected to that owner's
            // capital (TerritoryControl.connectCapturedTownByRoad). The star's explicit edges never skip.
            float roadSkip = Config.instance().getTuningData().initialTownRoadSkipFraction;
            int skippedRoadSources = 0;
            int worldGenChainedLinks = 0; // round 351b: links that went to a direct town instead of past one
            HashSet<Long> usedEdges = new HashSet<>();
            int[] roadDegree = new int[towns.size()]; // round 100: links per town; edges touching a Ring City or Spawn count for nobody
            boolean[] anyRoadLink = new boolean[towns.size()];
            int maxLinks = Config.instance().getTuningData().townMaxRoadLinks;
            if (maxLinks <= 0)
                maxLinks = 5;//edge is first 32 bits id of first id and last 32 bits id of second
            for (int i = 0; i < towns.size() - 1; i++) {

                PointOfInterest current = towns.get(i);
                if (roadLinkFull(towns, roadDegree, i, maxLinks))
                    continue; // round 100: this town already has its maximum links
                if (roadSkip > 0f && random.nextFloat() < roadSkip) {
                    skippedRoadSources++;
                    continue; // round 99: fewer world-gen roads
                }
                // Round 351b (the user: "There were two roads, one leading from Shiv (Red Ring City) to two nearby towns. I
                // think it should have been 1 to one town and from that town to the next"): the nearest town a DIRECT road
                // reaches (RoadNetwork.worldGenDirect - no town it may link to lies between them) that has room for a link;
                // else the nearest direct one even when full - the links cap yields to the chain; else the nearest with
                // room, the old rule. Skipping full towns used to send a road past a full neighbor to the town beyond it.
                List<Integer> nearestFirst = new ArrayList<>();
                for (int j = 0; j < towns.size(); j++) {
                    if (i == j || usedEdges.contains((long) i | ((long) j << 32)))
                        continue;
                    if (!forge.adventure.util.RoadNetwork.worldGenLinkAllowed(current, towns.get(j)))
                        continue; // round 351: the star's own pass lays its roads - the wheel and nothing else
                    if (current.getPosition().dst(towns.get(j).getPosition()) > data.maxRoadDistance)
                        continue;
                    nearestFirst.add(j);
                }
                nearestFirst.sort(java.util.Comparator.comparingDouble(j -> current.getPosition().dst(towns.get(j).getPosition())));
                int directRoom = -1, directFull = -1, room = -1, room2 = -1;
                for (int j : nearestFirst) {
                    if (roadLineCrossesBarrier(current, towns.get(j))) { // round 294: no road through the barrier
                        barrierRoadLinksDropped++;
                        continue;
                    }
                    boolean full = roadLinkFull(towns, roadDegree, j, maxLinks);
                    if (!full) {
                        if (room < 0)
                            room = j;
                        else if (room2 < 0)
                            room2 = j;
                    }
                    if (directRoom < 0 && forge.adventure.util.RoadNetwork.worldGenDirect(towns, current, towns.get(j))) {
                        if (!full)
                            directRoom = j;
                        else if (directFull < 0)
                            directFull = j;
                    }
                    if (directRoom >= 0 && room2 >= 0)
                        break;
                }
                int smallestIndex = directRoom >= 0 ? directRoom : directFull >= 0 ? directFull : room;
                int secondSmallestIndex = smallestIndex == room ? room2 : room;
                if (smallestIndex >= 0 && smallestIndex != room)
                    worldGenChainedLinks++;
                if (smallestIndex < 0)
                    continue;
                usedEdges.add((long) i | ((long) smallestIndex << 32));
                usedEdges.add((long) i << 32 | ((long) smallestIndex));
                allSortedTowns.add(Pair.of(current, towns.get(smallestIndex)));
                countRoadLink(towns, roadDegree, anyRoadLink, i, smallestIndex);

                if (secondSmallestIndex < 0)
                    continue;
                usedEdges.add((long) i | ((long) secondSmallestIndex << 32));
                usedEdges.add((long) i << 32 | ((long) secondSmallestIndex));
                //allSortedTowns.add(Pair.of(current, towns.get(secondSmallestIndex)));
            }
            // Round 100 (user spec 2026-09-03): every town starts with at least one link. A town left
            // without one (skipped source and nobody's nearest) joins its nearest town that still has
            // room - any distance. Ring Cities and Spawn are exempt (the star's own roads cover them).
            int rescuedTowns = 0;
            for (int i = 0; i < towns.size(); i++) {
                if (anyRoadLink[i] || isRingOrSpawnTown(towns.get(i)))
                    continue;
                // Round 351b: the same preference as the pass above - the nearest direct town with room, then the nearest
                // direct one even when full, then the nearest with room.
                PointOfInterest lone = towns.get(i);
                List<Integer> nearestFirst = new ArrayList<>();
                for (int j = 0; j < towns.size(); j++) {
                    if (i == j)
                        continue;
                    if (!forge.adventure.util.RoadNetwork.worldGenLinkAllowed(lone, towns.get(j)))
                        continue; // round 351: never into the wheel's middle
                    nearestFirst.add(j);
                }
                nearestFirst.sort(java.util.Comparator.comparingDouble(j -> lone.getPosition().dst(towns.get(j).getPosition())));
                int directRoom = -1, directFull = -1, room = -1;
                for (int j : nearestFirst) {
                    if (roadLineCrossesBarrier(lone, towns.get(j))) { // round 294
                        barrierRoadLinksDropped++;
                        continue;
                    }
                    boolean full = roadLinkFull(towns, roadDegree, j, maxLinks);
                    if (!full && room < 0)
                        room = j;
                    if (forge.adventure.util.RoadNetwork.worldGenDirect(towns, lone, towns.get(j))) {
                        if (!full) {
                            directRoom = j;
                            break;
                        }
                        if (directFull < 0)
                            directFull = j;
                    }
                }
                int nearest = directRoom >= 0 ? directRoom : directFull >= 0 ? directFull : room;
                if (nearest >= 0 && nearest != room)
                    worldGenChainedLinks++;
                if (nearest < 0)
                    continue;
                usedEdges.add((long) i | ((long) nearest << 32));
                usedEdges.add((long) i << 32 | ((long) nearest));
                allSortedTowns.add(Pair.of(towns.get(i), towns.get(nearest)));
                countRoadLink(towns, roadDegree, anyRoadLink, i, nearest);
                rescuedTowns++;
            }
            // Center Towns (MOD_SCOPE #102): a road from the star's centre straight to each star town, drawn
            // by the same pass as every other town road - the star's spokes. Round 253 (user: "Where the camp-fire
            // is currently, should be a town ruin ... So it's the center of the world!"): the hub is Orazca, the
            // ruin the player restores first and crowns later; the spawn cave still sits a few tiles off it and
            // keeps its campfire, and stands in as the hub for any plane whose data has no Orazca.
            PointOfInterest hub = null, campfire = null;
            List<PointOfInterest> starTowns = new ArrayList<>();
            for (PointOfInterest t : towns) {
                if (t.getData() == null || t.getData().name == null)
                    continue;
                if (TownRestoration.ORAZCA_POI_NAME.equals(t.getData().name))
                    hub = t;
                else if ("Spawn".equals(t.getData().name))
                    campfire = t;
                else if (t.getData().name.startsWith("Waste Town Center"))
                    starTowns.add(t);
            }
            if (hub == null)
                hub = campfire;
            if (hub != null)
                for (PointOfInterest st : starTowns) {
                    if (roadLineCrossesBarrier(hub, st)) { // round 294 - the star sits in the central circle, so never
                        barrierRoadLinksDropped++;
                        continue;
                    }
                    allSortedTowns.add(Pair.of(hub, st));
                }
            // Round 351: the campfire beside Orazca gets one road, to Orazca. The nearest-neighbor pass used to link it to
            // the Ring Cities as well - a second set of spokes a few tiles off the first.
            if (hub != null && campfire != null && hub != campfire && !roadLineCrossesBarrier(hub, campfire))
                allSortedTowns.add(Pair.of(hub, campfire));
            // ... and the rim. Round 347 (user: "Connect them in a ring. Green to Red and White, etc. Then to
            // the center city. So it will look like a wheel with spokes vs. Star"): NEIGHBOURS only.
            //
            // The original rule joined every Center Town to every other - ten edges for five towns. Five of
            // those ten are the pentagon; the other five are the long diagonals, and it is the diagonals
            // cutting across the middle that drew a pentagram. Dropping them leaves a rim of five, which with
            // the five spokes laid just above reads as a wheel: hub, spokes, rim.
            //
            // "Adjacent" has to mean adjacent ON THE MAP, so the towns are ordered by bearing around the hub
            // before they are joined - list order is placement order and says nothing about where they sit.
            // Falls back to the towns' own centroid when a plane has no Orazca and no Spawn to be the hub.
            if (starTowns.size() > 2) {
                float cx, cy;
                if (hub != null) {
                    cx = hub.getPosition().x;
                    cy = hub.getPosition().y;
                } else {
                    cx = 0f;
                    cy = 0f;
                    for (PointOfInterest st : starTowns) {
                        cx += st.getPosition().x;
                        cy += st.getPosition().y;
                    }
                    cx /= starTowns.size();
                    cy /= starTowns.size();
                }
                final float hx = cx, hy = cy;
                List<PointOfInterest> rim = new ArrayList<>(starTowns);
                rim.sort(java.util.Comparator.comparingDouble(
                        t -> Math.atan2(t.getPosition().y - hy, t.getPosition().x - hx)));
                for (int a = 0; a < rim.size(); a++) {
                    PointOfInterest from = rim.get(a), to = rim.get((a + 1) % rim.size());
                    if (roadLineCrossesBarrier(from, to)) { // round 294
                        barrierRoadLinksDropped++;
                        continue;
                    }
                    allSortedTowns.add(Pair.of(from, to));
                }
                System.out.println("[TFR-Roads] the star's rim: " + rim.size()
                        + " neighbor edge(s) (a wheel - was every pair, which drew a pentagram)");
            } else {
                for (int a = 0; a < starTowns.size(); a++)
                    for (int b = a + 1; b < starTowns.size(); b++) {
                        if (roadLineCrossesBarrier(starTowns.get(a), starTowns.get(b))) { // round 294
                            barrierRoadLinksDropped++;
                            continue;
                        }
                        allSortedTowns.add(Pair.of(starTowns.get(a), starTowns.get(b)));
                    }
            }
            // Round 351: each pair of towns once, walked from the same end (RoadNetwork.canonicalFirst). The spokes named
            // pairs the nearest-neighbor pass already had, and the walk from A to B is a different staircase from the walk
            // from B to A - two of them side by side read as a doubled road.
            int repeatedRoadLinks = allSortedTowns.size();
            List<Pair<PointOfInterest, PointOfInterest>> uniqueRoadLinks =
                    forge.adventure.util.RoadNetwork.uniqueCanonicalPairs(allSortedTowns, data.tileSize);
            allSortedTowns.clear();
            allSortedTowns.addAll(uniqueRoadLinks);
            repeatedRoadLinks -= allSortedTowns.size();
            // Round 392: a town outside the star gets one road into it, to its nearest Ring City.
            int extraStarRoads = forge.adventure.util.RoadNetwork.oneRoadIntoStar(allSortedTowns);
            System.out.println("[TFR-Roads] world-gen town roads: " + extraStarRoads
                    + " extra road(s) into the star dropped - one per town outside it (round 392)");
            System.out.println("[TFR-Roads] world-gen town roads: " + repeatedRoadLinks + " pair(s) named twice drawn once");
            System.out.println("[TFR-Roads] world-gen town roads: " + allSortedTowns.size() + " edge(s) including the star's, "
                    + skippedRoadSources + " nearest-neighbor source(s) skipped (fraction " + roadSkip + "), "
                    + rescuedTowns + " unlinked town(s) rescued, max " + maxLinks + " links per town; " + worldGenChainedLinks
                    + " link(s) went to the nearest direct town instead of past it (round 351b)");
            if (hasBarrier())
                System.out.println("[TFR-Barrier] world-gen roads: " + barrierRoadLinksDropped
                        + " candidate link(s) passed over - each would have crossed the barrier");
            List<Pair<PointOfInterest, PointOfInterest>> allPOIPathsToNextTown = new ArrayList<>();
            for (int i = 0; i < notTowns.size() - 1; i++) {

                PointOfInterest poi = notTowns.get(i);
                int smallestIndex = -1;
                float smallestDistance = Float.MAX_VALUE;
                for (int j = 0; j < towns.size(); j++) {

                    float dist = poi.getPosition().dst(towns.get(j).getPosition());
                    if (dist < smallestDistance && roadLineCrossesBarrier(poi, towns.get(j)))
                        continue; // round 294: its cleared path would cut through the barrier - the next town then
                    if (dist < smallestDistance) {
                        smallestDistance = dist;
                        smallestIndex = j;

                    }
                }
                if (smallestIndex < 0)
                    continue;
                allPOIPathsToNextTown.add(Pair.of(poi, towns.get(smallestIndex)));
            }
            biomeIndex[0]++;

            //reset terrain path to the next town
            for (Pair<PointOfInterest, PointOfInterest> poiToTown : allPOIPathsToNextTown) {
                futures.add(CompletableFuture.supplyAsync(()-> {
                    int startX = (int) poiToTown.getKey().getTilePosition(data.tileSize).x;
                    int startY = (int) poiToTown.getKey().getTilePosition(data.tileSize).y;
                    int x1 = (int) poiToTown.getValue().getTilePosition(data.tileSize).x;
                    int y1 = (int) poiToTown.getValue().getTilePosition(data.tileSize).y;
                    int dx = Math.abs(x1 - startX);
                    int dy = Math.abs(y1 - startY);
                    int sx = startX < x1 ? 1 : -1;
                    int sy = startY < y1 ? 1 : -1;
                    int err = dx - dy;
                    int e2;
                    for (int i = 0; i < 1000; i++) {
                        if (startX < 0 || startY <= 0 || startX >= width || startY > height) continue;
                        if ((terrainMap[startX][height - startY] & collisionBit) != 0//clear terrain if it has collision
                                && !isBarrierRaw(startX, height - startY) // round 294: never through the barrier
                                && !isWaterRaw(startX, height - startY)) // round 690: nor across the sea (no road shows it)
                            terrainMap[startX][height - startY] = 0;

                        if (startX == x1 && startY == y1)
                            break;
                        e2 = 2 * err;
                        if (e2 > -dy) {
                            err = err - dy;
                            startX = startX + sx;
                        } else if (e2 < dx) {
                            err = err + dx;
                            startY = startY + sy;
                        }
                    }
                    return 0L;
                }).exceptionally(ex -> {
                    ex.printStackTrace();
                    return 0L;
                }));
            }
            futuresArray = futures.toArray(new CompletableFuture<?>[0]);
            CompletableFuture.allOf(futuresArray).join();
            futures.clear();
            for (Pair<PointOfInterest, PointOfInterest> townPair : allSortedTowns) {
                futures.add(CompletableFuture.supplyAsync(()-> {
                    int startX = (int) townPair.getKey().getTilePosition(data.tileSize).x;
                    int startY = (int) townPair.getKey().getTilePosition(data.tileSize).y;
                    int x1 = (int) townPair.getValue().getTilePosition(data.tileSize).x;
                    int y1 = (int) townPair.getValue().getTilePosition(data.tileSize).y;
                    for (int x = startX - 1; x < startX + 2; x++) {
                        for (int y = startY - 1; y < startY + 2; y++) {
                            if (x < 0 || y < 0 || x >= width || y >= height) continue;
                            biomeMap[x][height - y - 1] |= (1L << biomeIndex[0]);
                            terrainMap[x][height - y - 1] = 0;
                        }
                    }
                    int dx = Math.abs(x1 - startX);
                    int dy = Math.abs(y1 - startY);
                    int sx = startX < x1 ? 1 : -1;
                    int sy = startY < y1 ? 1 : -1;
                    int err = dx - dy;
                    int e2;
                    for (int i = 0; i < 1000; i++) {
                        if (startX < 0 || startY <= 0 || startX >= width || startY > height) continue;
                        biomeMap[startX][height - startY] |= (1L << biomeIndex[0]);
                        terrainMap[startX][height - startY] = 0;

                        if (startX == x1 && startY == y1)
                            break;
                        e2 = 2 * err;
                        if (e2 > -dy) {
                            err = err - dy;
                            startX = startX + sx;
                        } else if (e2 < dx) {
                            err = err + dx;
                            startY = startY + sy;
                        }
                    }
                    return 0L;
                }).exceptionally(ex -> {
                    ex.printStackTrace();
                    return 0L;
                }));
            }
            futuresArray = futures.toArray(new CompletableFuture<?>[0]);
            CompletableFuture.allOf(futuresArray).join();
            futures.clear();
            currentTime[0] = measureGenerationTime("roads", currentTime[0]);
            forge.adventure.util.RoadNetwork.joinCorners(this, null); // round 365: two lines crossing at a corner
            roadsNormalized = forge.adventure.util.RoadNetwork.VERSION; // round 351: laid by the current rules
            plazaLayout = forge.adventure.util.PlayerRoads.PLAZA_LAYOUT; // round 370

//////////////////
///////// draw mini map
//////////////////

            Pixmap pix = new Pixmap(width * data.miniMapTileSize, height * data.miniMapTileSize, Pixmap.Format.RGBA8888);
            pix.setColor(1, 0, 0, 1);
            pix.fill();
            // Round 272: this was the THIRD copy of "what does a minimap tile look like" (stock's own,
            // written before any of the index-space rules existed) and the one every new world's map is
            // baked from. It decoded every tile against highestBiome(), which is right for a colour's own
            // world-gen land and wrong for the colourless-redirect land outside each castle keep - and it
            // disagreed with the re-bake either way, which is what made the specks appear only after a
            // dungeon rotation forced one. One function now: drawMinimapTile() asks the tile itself.
            for (int x = 0; x < width; x++)
                for (int y = 0; y < height; y++)
                    drawMinimapTile(pix, x, y);
            for (Map.Entry<String, Pair<Pixmap, HashMap<String, Pixmap>>> entry : pixmapHash.entrySet()) {
                try {
                    entry.getValue().getLeft().dispose();
                } catch (Exception e) {
                    //e.printStackTrace();
                }
                for (Map.Entry<String, Pixmap> pairEntry : entry.getValue().getRight().entrySet()) {
                    try {
                        pairEntry.getValue().dispose();
                    } catch (Exception e) {
                        //e.printStackTrace();
                    }
                }
            }
            pixmapHash.clear();
            try {
                drawPixmapNow(pix);
            } catch (Exception e) {
                //e.printStackTrace();
            }
            currentTime[0] = measureGenerationTime("mini map", currentTime[0]);


//////////////////
///////// distribute small rocks and trees across the map
//////////////////
            mapObjectIds = new SpritesDataMap(getChunkSize(), data.tileSize, data.width / getChunkSize());
            // Round 303: the loop that stood here, moved to placeAllDoodads() (the one-time re-scatter runs it too).
            // Plain ground draws from `random` exactly as it did; water doodads from their own stream.
            placeAllDoodads(mapObjectIds, noise, noiseZoom, random, new Random(seed ^ STRUCTURE_DOODAD_SALT));
            doodadSet = DOODAD_SET;
            mapMarkerPixmap.dispose();
            Pixmap previousBiomeImage = biomeImage; // round 123 review S2-1: a second game in one session leaked the first world's 31 MB image
            biomeImage = pix;
            if (previousBiomeImage != null && previousBiomeImage != pix)
                previousBiomeImage.dispose();
            rebuildFogOfWarPixmap();
            biomeImagePng = null; // engine merge 12.09 (upstream 71f1d262212)
            measureGenerationTime("sprites", currentTime[0]);
            // Territory Control (MOD_SCOPE.md #7), opt-in via territoryControlEnabled - runs after
            // everything else above has finished with every color's normal, full-size territory,
            // then sweeps each color down to a small area around its own castle. See
            // TerritoryControl.neutralizeAfterGeneration()'s own doc comment for why this replaced
            // shrinking each color's world-gen territory directly.
            if (isTerritoryControlEnabled()) {
                TerritoryControl.neutralizeAfterGeneration(this);
                // Functioning Neutral Towns (2026-08-24 user spec) - runs right after the
                // territory-control sweep above so the pool of neutral ("Waste Town") POIs is
                // final, including any AI-color towns just converted back to neutral by that
                // sweep. See TownRestoration.seedFunctioningNeutralTowns()'s own doc comment for
                // why this is a separate flag from TOWN_RESTORED_FLAG (that flag also means
                // "player-owned" everywhere TerritoryControl checks ownership).
                // MUST run before the minimap bake below (2026-08-25 bug fix - user report: "The
                // Neutral towns still have ruin icons on the Mini-map"): redrawAllPoiMarkers()
                // rasterizes each town's ruined/restored icon into biomeImage ONCE here at
                // world-gen and never again on its own, reading TownRestoration.isNeutralSeeded()
                // to decide. Seeding used to run AFTER this bake, so isNeutralSeeded() saw no
                // flag yet for any town and every one of the 20 seeded-functioning towns got
                // permanently baked in with ruin art - correct on the main map (which re-checks
                // live every frame) but wrong on the minimap forever after.
                if (isFunctioningNeutralTownsEnabled())
                    TownRestoration.seedFunctioningNeutralTowns(this);
                // Round 399: each color's castle joined by road to its capital's net (RoadNetwork rule 5) - here, not in
                // the road pass: the sweep above moves most capitals (a town near the castle promoted, the old one
                // turned Waste Town), so only now is the capital the castle should reach the one that stays. Before
                // the re-bake below, which draws the new road onto the minimap.
                forge.adventure.util.RoadNetwork.layCastleRoads(this);
                // Round 414: rule 6 for a new world - every town's road ends under its art, no dead end below it.
                forge.adventure.util.RoadNetwork.tidyAllTownEnds(this, null);
                // Round 427: rule 7 - a pocket of ground two roads close in on every side is paved, not left as a loop.
                forge.adventure.util.RoadNetwork.fillRoadHoles(this, null, null);
                // neutralizeTerritoryOutsideRadius() (called above) already repaints the minimap
                // pixel for every tile it individually reassigns, which should already be complete
                // - but a full re-bake from biomeMap/terrainMap's now-final state is a stronger
                // guarantee than trusting every incremental repaint path to have covered everything
                // correctly, and it's cheap (the original bake measured ~0.1s for a full map).
                // Requested directly ("is there a way to re-initial it after everything is done")
                // after a report that the minimap didn't look right post-sweep.
                rebakeMinimapAfterTerritoryControl();
                // The sweep above repaints biomeImage directly, which can partially paint over a
                // nearby POI's marker icon - markers were only ever baked in once, by the ordinary
                // placement loop above, before this sweep existed to run afterward. Redraw them all
                // on top so none end up clipped (reported as "town icons look cut" on the minimap).
                // Must run after the re-bake above, not before - a bake only draws ground, so it
                // would otherwise erase these markers right back out again.
                redrawAllPoiMarkers();
            } else if (isFunctioningNeutralTownsEnabled()) {
                // Territory Control off: no minimap bake happens above for this to race against,
                // so the original standalone call is still correct here.
                TownRestoration.seedFunctioningNeutralTowns(this);
            }
            // Progressive Set Unlocks (MOD_SCOPE.md #4): one-time per new game, splits every real
            // edition into 6 shards (5 colors + neutral) - see EditionProgression's own doc
            // comment for why this runs here (world's own seeded Random, reproducible from seed).
            if (isEditionProgressionEnabled())
                EditionProgression.seedColorShards(this);
            // Round 256: LAST, deliberately. Rounds 254-255 ran this right after POI placement, which is before
            // generateNew() stamps each biome's own structures and before the road pass - so every obstacle it
            // cleared was stamped straight back, and it honestly reported "0 colliding tile(s) removed" while a
            // boulder sat against Orazca's gate. Nothing writes terrainMap after this point.
            clearObstaclesAroundPlaces(null, null, true);
            obstacleSweep = OBSTACLE_SWEEP; // round 256: generation did it, load need not repeat it
            sealSea("new world"); // round 690: the writers above leave the sea alone; 0 here, or a [TFR-Water] line
            System.out.println("Generating world took :\t\t" + ((System.currentTimeMillis() - startTime) / 1000f) + " s");
            WorldStage.getInstance().clearCache();
        } catch (Exception e) {
            e.printStackTrace();
            return false;
        } finally {
            // Round 934 (Fable P3-27): in a finally, so a generation that fails or returns early lets the phone sleep too.
            if (GuiBase.isMobile())
                GuiBase.getInterface().preventSystemSleep(false);
        }
        return true;
    }

    // Temple-icon minimap bug (2026-08-13) - "Story"-tagged unique landmark POIs (Tarnation,
    // Wizard Palace, Squirrel Farm, Gitrog Bog, Church of Valgavoth, Kenrith's Court, Eldrazi
    // Prison) all use type="castle" for its real gameplay side effects (wider vision radius,
    // castle music track - see TownRestoration/ColorReputation), but map_marker.atlas's "castle"
    // region is a small grey chapel-shaped icon that reads as a temple, so every one of these
    // genuinely-different locations baked the identical marker onto the minimap. Two prior
    // rounds (2026-08-11) only patched each POI's overworld sprite and never this lookup. Per
    // user decision, Story POIs key off the existing "dungeon" marker instead (no new art) while
    // `type` itself stays "castle" so the vision-radius/music behavior is untouched.
    //
    // Narrowed (adversarial review, 2026-08-13) - an earlier version of this fix keyed off the
    // "Story" tag alone, which also carries "Story" and is type="castle"/"cave"/"town" for OTHER
    // reasons: the player's own starting town "Spawn" (type="town"), 9 cave-type Story POIs
    // (Omenport, Three Tree City, the 5 Classroom POIs, etc.), and the 5 Chapter-1-Boss castles
    // (Black/Blue/Green/Red/White Castle, additionally tagged "Boss"/"Chapter1Boss") - none of
    // those were the reported bug (they either weren't castle-typed at all, or are meaningful
    // bosses that should keep their larger, more prominent 32x32 castle icon). Only remap when
    // the POI is BOTH type="castle" AND not one of those boss dungeons.
    private static String mapMarkerKey(PointOfInterestData data) {
        if (data == null)
            return null;
        // Legendary endgame POIs (2026-08-21, v1.00 feedback "Tier 1" - generalized same day
        // from the original Eldrazi Prison name-check, 4th user report on its icon): everything
        // tagged "Legendary" (the 8 Realm of Legends-ported dungeons + Eldrazi Prison) gets the
        // red triple-skull minimap glyph. The minimap and world map use entirely separate art
        // (marker atlas vs POI sprite), which is why sprite changes alone never fixed this.
        if (data.questTags != null) {
            for (String tag : data.questTags) {
                if ("Legendary".equals(tag))
                    return "sidebosshard";
            }
        }
        if ("castle".equals(data.type) && data.questTags != null) {
            boolean isStory = false;
            boolean isBoss = false;
            for (String tag : data.questTags) {
                if ("Story".equals(tag))
                    isStory = true;
                else if ("Boss".equals(tag))
                    isBoss = true;
            }
            if (isStory && !isBoss)
                return "dungeon";
        }
        return data.type;
    }

    // Territory Control (MOD_SCOPE.md #7) only - see generateNew()'s call site. Mirrors the
    // marker-drawing block inside the normal POI-placement loop above (same region lookup/offset
    // math), but draws directly onto biomeImage instead of queuing through drawPixmapLater() -
    // that queue was already flushed and cleared earlier in generateNew(), so it can't be reused
    // here, and a second, immediate draw is simpler anyway for a one-time post-sweep touch-up.
    private void redrawAllPoiMarkers() {
        redrawPoiMarkers(Integer.MIN_VALUE, Integer.MIN_VALUE, Integer.MAX_VALUE, Integer.MAX_VALUE);
    }

    // Per-call pixmap cache (2026-08-26 perf fix, the day-end freeze's biggest single cost):
    // consumePixmap() on a FileTextureData re-decodes the ENTIRE backing atlas PNG from disk
    // every call - and the 2026-08-25 town-icon generalization below made this method call it
    // once PER TOWN (hundreds of towns), and claimWastelandRing() called this method once per
    // owner per day (6x). Hundreds of full PNG decodes x6, synchronously on the render thread,
    // every single day-rollover. Each distinct atlas texture is now decoded at most ONCE per
    // call, shared by every marker drawn from it, and disposed together at the end.
    private static Pixmap markerPixmapFor(Map<Texture, Pixmap> cache, Texture texture) {
        Pixmap cached = cache.get(texture);
        if (cached != null)
            return cached;
        TextureData textureData = texture.getTextureData();
        if (!textureData.isPrepared())
            textureData.prepare();
        Pixmap fresh = textureData.consumePixmap();
        cache.put(texture, fresh);
        return fresh;
    }

    /** Rect-scoped marker redraw (2026-08-26 perf fix, companion to the pixmap cache above):
     *  claimWastelandRing() only needs to restore markers its own minimap tile repaints could
     *  have clipped - i.e. towns inside that day's claimed ring band - not all 2000+ POIs on the
     *  map. Bounds are inclusive WORLD-TILE coords (same unflipped wy space the claim loop
     *  tracks); pass Integer.MIN/MAX halves for the full-map redraw every other caller wants. */
    private void redrawPoiMarkers(int minTileX, int minTileY, int maxTileX, int maxTileY) {
        TextureAtlas mapMarker = Config.instance().getAtlas(Paths.MAP_MARKER);
        Map<Texture, Pixmap> pixmapCache = new HashMap<>();
        Pixmap mapMarkerPixmap = markerPixmapFor(pixmapCache, mapMarker.getTextures().first());
        int mm = data.miniMapTileSize;
        // Grainy town/Capitol icons fixed (2026-08-25 user report): every scaled drawPixmap below
        // (Capitol 64->32, town 48->16/23) was downscaling with Pixmap's default nearest-neighbor
        // sampling - the .atlas "filter: Nearest,Nearest" line only governs GL texture sampling,
        // it has no effect on this CPU-side Pixmap blit. BiLinear smooths the downscale instead;
        // restored to NearestNeighbour (libGDX's own default, and what every other biomeImage
        // draw elsewhere - crisp pixel-art terrain tiles - implicitly relies on) at the end of
        // this method so nothing else drawing onto this same Pixmap is affected.
        biomeImage.setFilter(Pixmap.Filter.BiLinear);
        for (PointOfInterest poi : getAllPointOfInterest()) {
            // Despawned/hidden POIs (dungeon rotation, quest-flag gates) get no minimap marker -
            // without this, a vanished dungeon kept its baked icon until the next full rebake.
            if (!poi.getActive())
                continue;
            // Round 249 (the user chose option C): each icon is centered on its POI - the middle of the footprint the
            // overworld draws it in and checks for fog (MapSprite.draw()) - not on its bottom-left corner, stock's
            // placement, which hung half an icon off the town's lower-left side over ground the player could explore
            // while the town itself was still in fog. MapViewScene centers its labels, markers and lines on this point.
            Vector2 anchor = poi.getCenter();
            int poiTileX = (int) (anchor.x / data.tileSize);
            int poiTileY = (int) (anchor.y / data.tileSize);
            if (poiTileX < minTileX || poiTileX > maxTileX || poiTileY < minTileY || poiTileY > maxTileY)
                continue; // outside the caller's dirty rect - marker untouched, nothing to restore
            // Player Capitol (user request 2026-08-13): its minimap marker is a scaled-down copy
            // of its OWN 64x64 overworld sprite ("Orazca", player_capitol.atlas) instead of the
            // generic 32x32 "capital" glyph - drawn at 32x32 so it exactly covers the old baked
            // glyph's footprint on existing saves (biomeImage is persisted with markers baked in;
            // a smaller icon would leave stale edge pixels). The Capitol only ever exists via
            // transformInto() at upgrade time (count 0 in points_of_interest.json), and every
            // runtime redraw path funnels through this method, so no world-gen-side change is
            // needed.
            if (TownRestoration.CAPITOL_POI_NAME.equals(poi.getData().name) && poi.getSprite() != null) {
                com.badlogic.gdx.graphics.g2d.TextureRegion capSprite = poi.getSprite();
                Pixmap capPixmap = markerPixmapFor(pixmapCache, capSprite.getTexture());
                int dstSize = 32;
                int cx = (int) ((anchor.x / data.tileSize) * mm) - dstSize / 2;
                int cy = (int) ((height - (anchor.y / data.tileSize)) * mm) - dstSize / 2;
                biomeImage.drawPixmap(capPixmap, capSprite.getRegionX(), capSprite.getRegionY(),
                        capSprite.getRegionWidth(), capSprite.getRegionHeight(), cx, cy, dstSize, dstSize);
                refreshFogForMarkerRect(cx, cy, dstSize, dstSize);
                continue;
            }
            // Starting Portal / "Spawn" (2026-08-25 user report: on the minimap this reads as an
            // ordinary town - it's type="town" so mapMarkerKey() falls through to the same
            // generic "town" hut glyph every other town uses). Reuses its own already-distinct
            // overworld campfire sprite (buildings.atlas "Spawn" region, 16x16 - the same native
            // size as the generic marker, so no scaling is needed) instead of the shared marker
            // atlas, same idea as the Capitol special case above.
            if (poi.getData().name != null && poi.getData().name.contains(" Town Center") && poi.getSprite() != null) {
                // Center Towns (MOD_SCOPE #102): their own castle art on the minimap, at the capital glyph's 32x32
                com.badlogic.gdx.graphics.g2d.TextureRegion starSprite = poi.getSprite();
                Pixmap starPixmap = markerPixmapFor(pixmapCache, starSprite.getTexture());
                int starSize = 32;
                int sx = (int) ((anchor.x / data.tileSize) * mm) - starSize / 2;
                int sy = (int) ((height - (anchor.y / data.tileSize)) * mm) - starSize / 2;
                biomeImage.drawPixmap(starPixmap, starSprite.getRegionX(), starSprite.getRegionY(),
                        starSprite.getRegionWidth(), starSprite.getRegionHeight(), sx, sy, starSize, starSize);
                refreshFogForMarkerRect(sx, sy, starSize, starSize);
                continue;
            }
            if ("Spawn".equals(poi.getData().name) && poi.getSprite() != null) {
                com.badlogic.gdx.graphics.g2d.TextureRegion spawnSprite = poi.getSprite();
                Pixmap spawnPixmap = markerPixmapFor(pixmapCache, spawnSprite.getTexture());
                int sx = (int) ((anchor.x / data.tileSize) * mm) - spawnSprite.getRegionWidth() / 2;
                int sy = (int) ((height - (anchor.y / data.tileSize)) * mm) - spawnSprite.getRegionHeight() / 2;
                biomeImage.drawPixmap(spawnPixmap, spawnSprite.getRegionX(), spawnSprite.getRegionY(),
                        spawnSprite.getRegionWidth(), spawnSprite.getRegionHeight(), sx, sy,
                        spawnSprite.getRegionWidth(), spawnSprite.getRegionHeight());
                refreshFogForMarkerRect(sx, sy, spawnSprite.getRegionWidth(), spawnSprite.getRegionHeight());
                continue;
            }
            // Generalized town icon (2026-08-25 user spec: "use the broken/ruin icons for ruined
            // cities and the normal fixed icons for existing neutral towns that are fine. Same
            // for the 5 AI colors. Create mini-map icons for their color towns.") - every
            // town-type POI already resolves its own correct overworld sprite via the same
            // broken/player-town/default priority PointOfInterestMapSprite.draw() uses: ruined ->
            // one of 16 broken-art variants, player-restored -> the dedicated PlayerTown art,
            // otherwise each color's own existing ForestTown/IslandTown/MountainTown/PlainsTown/
            // SwampTown/WasteTown sprite. Drawing THAT instead of the shared generic "town" hut
            // glyph needs no new art for the 5 AI colors at all - just reusing what the main map
            // already shows. Player Capitol/Spawn keep their own dedicated special cases above
            // (distinct POI names, not handled via type here).
            // Pre-seeded functioning neutral towns use the original base-game "town" hut glyph
            // (2026-08-26 user request with screenshot: "use the Original Town icons, from base
            // game for the Neutral towns that are restored from the start" - the downscaled
            // WasteTown building art kept reading as "ruined" on the minimap no matter how it
            // was filtered/sized). Drawn at 20x20, not the glyph's native 16x16, so it exactly
            // covers the 20x20 WasteTown footprint the previous build baked into existing saves'
            // persisted biomeImage (same stale-edge-pixels reasoning as the Capitol's own 32x32
            // comment above).
            boolean neutralSeeded = "town".equals(poi.getData().type)
                    && TownRestoration.isNeutralSeededTown(WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID()));
            if (neutralSeeded) {
                TextureAtlas.AtlasRegion hutGlyph = mapMarker.findRegion("town");
                if (hutGlyph != null) {
                    int dstSize = 20;
                    int hx = (int) ((anchor.x / data.tileSize) * mm) - dstSize / 2;
                    int hy = (int) ((height - (anchor.y / data.tileSize)) * mm) - dstSize / 2;
                    biomeImage.drawPixmap(mapMarkerPixmap, hutGlyph.getRegionX(), hutGlyph.getRegionY(),
                            hutGlyph.getRegionWidth(), hutGlyph.getRegionHeight(), hx, hy, dstSize, dstSize);
                    refreshFogForMarkerRect(hx, hy, dstSize, dstSize);
                    continue;
                }
                // glyph missing from the atlas for some reason - fall through to mapMarkerKey below
            }
            if (!neutralSeeded && "town".equals(poi.getData().type) && poi.getSprite() != null) {
                com.badlogic.gdx.graphics.g2d.TextureRegion brokenTexture = TownRestoration.getBrokenTownSprite(poi);
                com.badlogic.gdx.graphics.g2d.TextureRegion townTexture = brokenTexture;
                if (townTexture == null)
                    townTexture = TownRestoration.getPlayerTownSprite(poi);
                if (townTexture == null)
                    townTexture = poi.getSprite();
                Pixmap townPixmap = markerPixmapFor(pixmapCache, townTexture.getTexture());
                // Base footprint 16->20 (2026-08-25 user request: "maybe slightly bigger" to help
                // with graininess, alongside the BiLinear downscale set above) - not the town
                // sprite's own much-larger native size, so restored/AI-color towns still don't
                // dwarf every other minimap icon; ruined keeps the existing ~15% bump on top
                // (2026-08-15 user request: "they look small next to the fixed/repaired towns").
                int dstSize = brokenTexture != null ? Math.round(20 * 1.15f) : 20;
                int tx = (int) ((anchor.x / data.tileSize) * mm) - dstSize / 2;
                int ty = (int) ((height - (anchor.y / data.tileSize)) * mm) - dstSize / 2;
                biomeImage.drawPixmap(townPixmap, townTexture.getRegionX(), townTexture.getRegionY(),
                        townTexture.getRegionWidth(), townTexture.getRegionHeight(), tx, ty, dstSize, dstSize);
                refreshFogForMarkerRect(tx, ty, dstSize, dstSize);
                continue;
            }
            TextureAtlas.AtlasRegion marker = mapMarker.findRegion(mapMarkerKey(poi.getData()));
            if (marker == null)
                continue;
            // This fallback draws non-town markers (dungeons, castles, etc.) at native size, plus
            // the pre-seeded functioning neutral towns routed here deliberately (see above).
            int xInPixels = (int) ((anchor.x / data.tileSize) * mm);
            int yInPixels = (int) ((height - (anchor.y / data.tileSize)) * mm);
            xInPixels -= marker.getRegionWidth() / 2;
            yInPixels -= marker.getRegionHeight() / 2;
            biomeImage.drawPixmap(mapMarkerPixmap, marker.getRegionX(), marker.getRegionY(),
                    marker.getRegionWidth(), marker.getRegionHeight(), xInPixels, yInPixels,
                    marker.getRegionWidth(), marker.getRegionHeight());
            refreshFogForMarkerRect(xInPixels, yInPixels, marker.getRegionWidth(), marker.getRegionHeight());
        }
        for (Pixmap cached : pixmapCache.values())
            cached.dispose();
        // Restore the default filter - every OTHER biomeImage draw elsewhere (crisp pixel-art
        // terrain tiles) implicitly relies on NearestNeighbour and never sets it explicitly.
        biomeImage.setFilter(Pixmap.Filter.NearestNeighbour);
    }

    /** Fog-of-war companion to the marker draws above (2026-08-15 bug fix: "town icon missing" /
     *  "icons cut off by terrain growth") - redrawAllPoiMarkers() only ever painted markers onto
     *  biomeImage, never onto fogOfWarPixmap, which World.getBiomeImage() actually returns (and
     *  every on-screen minimap reads from) whenever fog of war is enabled - the exact same
     *  "fog overlay holds tile COPIES, not a live view of biomeImage" mechanism already root-
     *  caused and fixed once for refreshWorldMapMarkers() (see that method's own
     *  rebuildFogOfWarPixmap() call), but never carried over to this method's own two call sites
     *  (repaintBiomeAroundTown() at town capture, claimWastelandRing() on daily growth) - a player's
     *  own town marker could go missing (fog copied the marker-less tile moments before this method
     *  finally drew it) or a nearby town's marker could look "cut off" (only the tiles inside that
     *  day's newly-claimed ring got re-copied into the fog pixmap, stranding the rest of a marker
     *  that spans multiple tiles). Converts the just-drawn marker's PIXEL rect back to tile indices
     *  and re-syncs just those cells - cheap (a handful of tiles per marker) and safe unconditionally:
     *  updateFogOfWarPixmap() itself no-ops without a live fogOfWarPixmap/biomeImage, and correctly
     *  re-paints solid black rather than the marker for any tile not yet in explored[][]. */
    private void refreshFogForMarkerRect(int pixelX, int pixelY, int pixelW, int pixelH) {
        if (fogOfWarPixmap == null || data == null)
            return;
        int mm = data.miniMapTileSize;
        int tx0 = Math.max(0, pixelX / mm);
        int ty0 = Math.max(0, pixelY / mm);
        int tx1 = Math.min(width - 1, (pixelX + pixelW - 1) / mm);
        int ty1 = Math.min(height - 1, (pixelY + pixelH - 1) / mm);
        for (int tx = tx0; tx <= tx1; tx++)
            for (int ty = ty0; ty <= ty1; ty++)
                updateFogOfWarPixmap(tx, ty);
    }

    // Territory Control (MOD_SCOPE.md #7) only - see generateNew()'s call site, right after
    // neutralizeAfterGeneration(). Re-derives the minimap Pixmap from biomeMap/terrainMap's current
    // (now-final) state, the same computation the original bake earlier in generateNew() already
    // did - kept as a separate method rather than refactoring that original call site to share this
    // one, specifically to avoid disturbing its proven sequencing: biomeImage there is deliberately
    // assigned *after* the doodad-placement pass, not immediately after baking, and
    // rebuildFogOfWarPixmap() (called right after) reads biomeImage's dimensions directly - a subtle
    // ordering dependency not worth risking a second time this session for what's otherwise a
    // straightforward, self-contained re-bake. Explicitly sets biomeImage itself (unlike the
    // original inline bake, which relies on that later, separate assignment) - needed here since
    // there's no such later assignment to fall back on for this call.
    // Full minimap refresh for runtime POI hide/show (dungeon rotation): a POI's marker is BAKED
    // pixels, so hiding one requires repainting the ground over its icon - the ground rebake
    // below does that wholesale, then the marker pass re-draws only still-active POIs (see the
    // getActive() filter in redrawAllPoiMarkers()). Rare-event cost (a handful of despawns/
    // respawns per in-game day at most), and the bake itself measures ~0.1s.
    /**
     * Places a brand-new POI at a free walkable tile within [minTiles, maxTiles] of centerPos
     * (world/pixel coordinates), registers it, and repaints the minimap. Returns the new POI or
     * null when no free spot was found. Built for TerritoryControl.ensureCapital()'s fallback
     * (2026-08-08: a world generated with NO town inside White's keep radius, so promotion had
     * nothing to promote and the color simply had no capital) - but written generically.
     */
    public PointOfInterest addPointOfInterestNear(PointOfInterestData poiData, Vector2 centerPos, int minTiles, int maxTiles) {
        if (poiData == null || mapPoiIds == null)
            return null;
        int centerTileX = (int) (centerPos.x / data.tileSize);
        int centerTileY = (int) (centerPos.y / data.tileSize);
        for (int attempt = 0; attempt < 300; attempt++) {
            int wx = centerTileX - maxTiles + random.nextInt(maxTiles * 2 + 1);
            int wy = centerTileY - maxTiles + random.nextInt(maxTiles * 2 + 1);
            int dx = wx - centerTileX, dy = wy - centerTileY;
            int distSq = dx * dx + dy * dy;
            if (distSq < minTiles * minTiles || distSq > maxTiles * maxTiles)
                continue;
            if (wx < 2 || wy < 2 || wx >= width - 2 || wy >= height - 2)
                continue;
            if (barrierNearPlace(wx, wy))
                continue; // round 294
            if (isWaterRaw(wx, height - 1 - wy))
                continue; // round 690: never out at sea
            boolean tooClose = false;
            for (PointOfInterest other : getAllPointOfInterest()) {
                int px = (int) (other.getPosition().x / data.tileSize);
                int py = (int) (other.getPosition().y / data.tileSize);
                if (Math.abs(px - wx) <= 5 && Math.abs(py - wy) <= 5) {
                    tooClose = true;
                    break;
                }
            }
            if (tooClose)
                continue;
            PointOfInterest newPoint = new PointOfInterest(poiData, new Vector2(wx * data.tileSize, wy * data.tileSize), random);
            clearTerrain(wx, wy, 3);
            mapPoiIds.add(newPoint);
            refreshWorldMapMarkers();
            System.out.println("[World] placed " + poiData.name + " at tile " + wx + "," + wy
                    + " (" + (int) Math.sqrt(distSq) + " tiles from requested center)");
            return newPoint;
        }
        System.out.println("[World] no free spot for " + poiData.name + " within " + maxTiles + " tiles");
        return null;
    }

    /**
     * Round 668: places a brand-new POI in one land, the way world generation would - a point inside that biome's
     * ellipse (minRadius..maxRadius of its half-size from its start point) whose highest biome is that land, clear of the
     * barrier and of every other place - at least keepAwayTiles from each point in keepAway. Registers it, clears its
     * ground and repaints the minimap; the caller refreshes the overworld chunk. Null when no spot was found.
     * LevelPlaces' places (PointOfInterestData.appearsAtLevel) come this way.
     */
    public PointOfInterest addPointOfInterestInBiome(PointOfInterestData poiData, String biomeName, float minRadius,
                                                     float maxRadius, List<Vector2> keepAway, int keepAwayTiles) {
        int biomeIndex = biomeIndexForPlace(poiData, biomeName);
        if (biomeIndex < 0)
            return null;
        BiomeData biome = data.GetBiomes().get(biomeIndex);
        for (int attempt = 0; attempt < 3000; attempt++) {
            double radius = minRadius + random.nextDouble() * (maxRadius - minRadius);
            double theta = random.nextDouble() * 2 * Math.PI;
            int wx = (int) (radius * Math.cos(theta) * biome.width * width / 2 + biome.startPointX * width);
            int wy = (int) (radius * Math.sin(theta) * biome.height * height / 2 + (height - biome.startPointY * height));
            if (freeSpotInBiome(wx, wy, biomeIndex, keepAway, keepAwayTiles))
                return placeNewPoint(poiData, wx, wy, " in " + biomeName + " (attempt " + (attempt + 1) + ")");
        }
        System.out.println("[World] no free spot for " + poiData.name + " in " + biomeName);
        return null;
    }

    /**
     * Round 716: addPointOfInterestInBiome's spot, but within [minTiles, maxTiles] of centerPos (world/pixel coordinates)
     * instead of inside the biome's ellipse. A fallen color's level places come this way, into the wasteland round its
     * castle - its own land is waste now (TerritoryControl.defeatColor), so no tile of it is that color any more.
     */
    public PointOfInterest addPointOfInterestInBiomeNear(PointOfInterestData poiData, String biomeName, Vector2 centerPos,
                                                         int minTiles, int maxTiles, List<Vector2> keepAway, int keepAwayTiles) {
        int biomeIndex = biomeIndexForPlace(poiData, biomeName);
        if (biomeIndex < 0 || centerPos == null)
            return null;
        int centerTileX = (int) (centerPos.x / data.tileSize);
        int centerTileY = (int) (centerPos.y / data.tileSize);
        for (int attempt = 0; attempt < 3000; attempt++) {
            double radius = minTiles + random.nextDouble() * (maxTiles - minTiles);
            double theta = random.nextDouble() * 2 * Math.PI;
            int wx = centerTileX + (int) Math.round(radius * Math.cos(theta));
            int wy = centerTileY + (int) Math.round(radius * Math.sin(theta));
            if (freeSpotInBiome(wx, wy, biomeIndex, keepAway, keepAwayTiles))
                return placeNewPoint(poiData, wx, wy, " in " + biomeName + ", "
                        + Math.round(Math.hypot(wx - centerTileX, wy - centerTileY))
                        + " tiles from tile " + centerTileX + "," + centerTileY + " (attempt " + (attempt + 1) + ")");
        }
        System.out.println("[World] no free spot for " + poiData.name + " in " + biomeName + " within " + maxTiles
                + " tiles of tile " + centerTileX + "," + centerTileY);
        return null;
    }

    /** The two addPointOfInterestInBiome* methods: the biome's index, or -1 (logged) when there is no such land. */
    private int biomeIndexForPlace(PointOfInterestData poiData, String biomeName) {
        if (poiData == null || mapPoiIds == null || biomeName == null)
            return -1;
        List<BiomeData> biomes = data.GetBiomes();
        for (int i = 0; i < biomes.size(); i++) {
            if (biomeName.equals(biomes.get(i).name))
                return i;
        }
        System.out.println("[World] no land called " + biomeName + " for " + poiData.name);
        return -1;
    }

    /** Can a new place stand on tile wx,wy: on the map, that land its highest biome, off the barrier, clear of places. */
    private boolean freeSpotInBiome(int wx, int wy, int biomeIndex, List<Vector2> keepAway, int keepAwayTiles) {
        if (wx < 2 || wy < 2 || wx >= width - 2 || wy >= height - 2)
            return false;
        if (biomeIndex != highestBiome(getBiome(wx, wy)))
            return false;
        if (barrierNearPlace(wx, wy))
            return false;
        // About world generation's own spacing (a place's box), not addPointOfInterestNear's 5: the wasteland holds
        // the rotation's hidden reserve dungeons too, and a 13x13 box round each left no room at all (the agent
        // game, day 271: two of three places found no spot in 6,000 tries). A hidden one may come back - 3 tiles.
        for (PointOfInterest other : getAllPointOfInterest()) {
            int px = (int) (other.getPosition().x / data.tileSize);
            int py = (int) (other.getPosition().y / data.tileSize);
            int clear = other.getActive() ? 4 : 3;
            if (Math.abs(px - wx) <= clear && Math.abs(py - wy) <= clear)
                return false;
        }
        if (keepAway != null) {
            for (Vector2 p : keepAway) {
                float dx = p.x / data.tileSize - wx, dy = p.y / data.tileSize - wy;
                if (dx * dx + dy * dy < (float) keepAwayTiles * keepAwayTiles)
                    return false;
            }
        }
        return true;
    }

    private PointOfInterest placeNewPoint(PointOfInterestData poiData, int wx, int wy, String logDetail) {
        PointOfInterest newPoint = new PointOfInterest(poiData, new Vector2(wx * data.tileSize, wy * data.tileSize), random);
        clearTerrain(wx, wy, 3);
        mapPoiIds.add(newPoint);
        refreshWorldMapMarkers();
        System.out.println("[World] placed " + poiData.name + " at tile " + wx + "," + wy + logDetail);
        return newPoint;
    }

    /**
     * Round 250: the map-image rectangle {x, y, w, h} (image pixels, y down) that redrawPoiMarkers() draws this POI's
     * icon into, or null when it draws none. The same branches and sizes as that method - keep the two in step.
     */
    public int[] mapIconPixelRect(PointOfInterest poi) {
        if (poi == null || !poi.getActive() || data == null)
            return null;
        String name = poi.getData().name;
        String type = poi.getData().type;
        int w, h;
        if (TownRestoration.CAPITOL_POI_NAME.equals(name) && poi.getSprite() != null) {
            w = h = 32;
        } else if (name != null && name.contains(" Town Center") && poi.getSprite() != null) {
            w = h = 32;
        } else if ("Spawn".equals(name) && poi.getSprite() != null) {
            w = poi.getSprite().getRegionWidth();
            h = poi.getSprite().getRegionHeight();
        } else {
            TextureAtlas mapMarker = Config.instance().getAtlas(Paths.MAP_MARKER);
            boolean neutralSeeded = "town".equals(type)
                    && TownRestoration.isNeutralSeededTown(WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID()));
            if (neutralSeeded && mapMarker.findRegion("town") != null) {
                w = h = 20;
            } else if (!neutralSeeded && "town".equals(type) && poi.getSprite() != null) {
                w = h = TownRestoration.getBrokenTownSprite(poi) != null ? Math.round(20 * 1.15f) : 20;
            } else {
                TextureAtlas.AtlasRegion marker = mapMarker.findRegion(mapMarkerKey(poi.getData()));
                if (marker == null)
                    return null;
                w = marker.getRegionWidth();
                h = marker.getRegionHeight();
            }
        }
        int mm = data.miniMapTileSize;
        Vector2 anchor = poi.getCenter();
        return new int[]{(int) ((anchor.x / data.tileSize) * mm) - w / 2,
                (int) ((height - (anchor.y / data.tileSize)) * mm) - h / 2, w, h};
    }

    /**
     * Round 250 (the user's option A, "discovery follows the icon"): when a tile under this POI's map icon is explored
     * but the POI's own center tile is not - the map shows part of its icon while the overworld (MapSprite.draw(), which
     * keys on the center tile) still hides the place - every tile under the icon is explored, so the whole icon shows
     * on the map and the place appears, dimmed, on the overworld at the same moment. Deliberately NOT the discovery
     * burst: a burst uncovers part of the neighbors' icons, which would set off theirs in turn and open the fog in
     * chains; this uncovers only the icon's own 4-8 tiles, and the burst still waits for the player to come close.
     * Returns the number of tiles it explored (0 = nothing to do).
     */
    public int revealWithItsIcon(PointOfInterest poi, BiConsumer<Integer, Integer> onTileRevealed) {
        if (!isFogOfWarEnabled() || explored == null || poi == null || !poi.getActive())
            return 0;
        Vector2 center = poi.getCenter();
        if (isExploredWorld((int) (center.x / data.tileSize), (int) (center.y / data.tileSize)))
            return 0;
        int[] icon = mapIconPixelRect(poi);
        if (icon == null)
            return 0;
        int mm = data.miniMapTileSize;
        int x0 = Math.max(0, icon[0] / mm), x1 = Math.min(width - 1, (icon[0] + icon[2] - 1) / mm);
        int rawY0 = Math.max(0, icon[1] / mm), rawY1 = Math.min(height - 1, (icon[1] + icon[3] - 1) / mm);
        boolean partlyShown = false;
        for (int x = x0; x <= x1 && !partlyShown; x++)
            for (int rawY = rawY0; rawY <= rawY1; rawY++)
                if (explored[x][rawY]) {
                    partlyShown = true;
                    break;
                }
        if (!partlyShown)
            return 0;
        int revealed = 0;
        for (int x = x0; x <= x1; x++)
            for (int rawY = rawY0; rawY <= rawY1; rawY++) {
                if (explored[x][rawY])
                    continue;
                explored[x][rawY] = true;
                updateFogOfWarPixmap(x, rawY);
                if (onTileRevealed != null)
                    onTileRevealed.accept(x, height - rawY - 1);
                revealed++;
            }
        System.out.println("[TFR-IconReveal] " + poi.getData().name + " (" + poi.getData().type + ") appears with its map icon: "
                + revealed + " tile(s) under the icon uncovered - part of the icon was showing, the place was not");
        return revealed;
    }

    public void refreshWorldMapMarkers() {
        if (biomeImage == null)
            return;
        rebakeMinimapAfterTerritoryControl();
        redrawAllPoiMarkers();
        // The fog overlay is a separate pixmap holding COPIES of biomeImage tiles - with fog of
        // war on it's what the minimap actually displays, so without this the fresh markers only
        // ever landed in the hidden biomeImage (user-reported: the Capitol's new castle icon
        // showed without fog of war but not with it). No-ops when fog of war is off.
        rebuildFogOfWarPixmap();
    }

    /**
     * Round 249: a save whose map image still has its icons where round 248 and earlier baked them (centered on each
     * POI's bottom-left corner) gets ONE re-bake - the ground re-derived from biomeMap/terrainMap, then every icon
     * drawn centered - the same two steps refreshWorldMapMarkers() runs on every dungeon rotation in play. Called by
     * WorldSave.load() once pointOfInterestChanges has loaded (a town's icon follows its ruined/restored state) and
     * before it rebuilds the fog overlay from the image. Territory Control planes only: a stock plane never re-bakes
     * its map, so it keeps stock's layout.
     */
    public void migrateMapIconLayout() {
        if (mapIconLayout >= MAP_ICON_LAYOUT || biomeImage == null || !isTerritoryControlEnabled())
            return;
        long started = System.nanoTime();
        rebakeMinimapAfterTerritoryControl();
        redrawAllPoiMarkers();
        System.out.println("[TFR-MapIcons] map image re-baked with every icon centered on its point of interest (layout "
                + mapIconLayout + " -> " + MAP_ICON_LAYOUT + ", " + (System.nanoTime() - started) / 1_000_000 + " ms)");
        mapIconLayout = MAP_ICON_LAYOUT;
    }

    /**
     * Round 307: the ground can change in the plane's data alone - a biome's patch bands (the user: "make the patches
     * larger") or a land's ground art (dev-tools/world-art/ground_options/set_ground.py; the user: "I might want to
     * switch some out") - and every save follows on its next load. Called by WorldSave.load() just before
     * migrateMapIconLayout(). New bands lay the patches out again (repatchGround()); new bands or new art re-bake the
     * map image, the ground from biomeMap/terrainMap and then every icon - everything migrateMapIconLayout() would
     * bake, so it has nothing left to do. Territory Control planes only, like it.
     */
    public void migrateGround() {
        if (!isTerritoryControlEnabled() || biomeMap == null || terrainMap == null)
            return;
        String patches = groundPatchSignature(), art = groundArtSignature();
        if (patches.equals(groundPatches) && art.equals(groundArt))
            return;
        long started = System.nanoTime();
        String why = groundPatches.isEmpty() ? "a save from before round 307" : "the plane's ground changed";
        String laid = patches.equals(groundPatches) ? "patches as they were"
                : repatchGround() + " tile(s) laid out again with the current patch bands";
        if (biomeImage != null) {
            rebakeMinimapAfterTerritoryControl();
            redrawAllPoiMarkers();
            mapIconLayout = MAP_ICON_LAYOUT; // that bake drew every icon the current way
        }
        groundPatches = patches;
        groundArt = art;
        System.out.println("[TFR-Ground] " + why + ": " + laid + ", " + (biomeImage != null ? "map image re-baked"
                : "no map image to re-bake") + " (" + (System.nanoTime() - started) / 1_000_000 + " ms)");
    }

    /**
     * Round 307: lays the ground patches out again - generateNew()'s own formula (the world seed's noise, each band of
     * terrain[], the last band that holds the tile wins) over plain ground only. A structure, the ocean, a road and the
     * barrier keep what they have, and so does a value past its biome's patches. A tile holding wasteland numbering
     * (holdsWasteSpaceValue()) takes the wasteland's bands, the way it was written. Returns the tiles that changed.
     */
    private int repatchGround() {
        List<BiomeData> biomes = data.GetBiomes();
        long roadBit = roadMask(); // round 346: either road kind keeps its ground
        BiomeData waste = wasteBiome();
        OpenSimplexNoise noise = new OpenSimplexNoise(seed);
        float noiseZoom = data.noiseZoomBiome;
        int changed = 0;
        for (int x = 0; x < width; x++) {
            for (int rawY = 0; rawY < height; rawY++) {
                long bits = biomeMap[x][rawY];
                int value = terrainMap[x][rawY];
                if (bits == 0 || (bits & roadBit) != 0 || (value & terrainMask) != 0 || isBarrierRaw(x, rawY))
                    continue;
                int layer = highestBiome(bits);
                BiomeData biome = biomes.get(layer);
                BiomeTerrainData[] bands = waste != null && holdsWasteSpaceValue(layer, x, height - rawY - 1, bits)
                        ? waste.terrain : biome.terrain;
                if (biome.collision || bands == null || value > bands.length)
                    continue;
                int fresh = 0, counter = 1;
                for (BiomeTerrainData band : bands) {
                    float n = ((float) noise.eval(x / (float) width * (noiseZoom * band.resolution),
                            rawY / (float) height * (noiseZoom * band.resolution)) + 1) / 2;
                    if (n >= band.min && n <= band.max)
                        fresh = counter;
                    counter++;
                }
                if (fresh != value) {
                    terrainMap[x][rawY] = fresh;
                    changed++;
                }
            }
        }
        return changed;
    }

    /** Round 307: every biome's patch bands, in order - what repatchGround() lays out. */
    private String groundPatchSignature() {
        StringBuilder sig = new StringBuilder();
        for (BiomeData biome : data.GetBiomes()) {
            sig.append(biome.name).append(':');
            if (biome.terrain != null)
                for (BiomeTerrainData band : biome.terrain)
                    sig.append(band.min).append(',').append(band.max).append(',').append(band.resolution).append(';');
            sig.append(' ');
        }
        return sig.toString();
    }

    /** Round 307: a checksum of what the map image is drawn from - each biome's tileset and structure sheets (the
     *  .atlas files and the pictures they name), its tile names and its overlay bands. */
    private String groundArtSignature() {
        java.util.zip.CRC32 crc = new java.util.zip.CRC32();
        Set<String> atlases = new LinkedHashSet<>();
        for (BiomeData biome : data.GetBiomes()) {
            atlases.add(biome.tilesetAtlas);
            StringBuilder names = new StringBuilder().append(biome.tilesetName).append(';');
            if (biome.terrain != null)
                for (BiomeTerrainData band : biome.terrain)
                    names.append(band.spriteName).append(';');
            if (biome.overlays != null)
                for (BiomeTerrainData band : biome.overlays)
                    names.append(band.spriteName).append(',').append(band.min).append(',').append(band.max)
                            .append(',').append(band.resolution).append(';');
            if (biome.structures != null)
                for (BiomeStructureData structure : biome.structures)
                    atlases.add(structure.structureAtlasPath);
            crc.update(names.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        }
        for (String path : atlases) {
            FileHandle atlas = path == null ? null : Config.instance().getFile(path);
            if (atlas == null || !atlas.exists())
                continue;
            byte[] text = atlas.readBytes();
            crc.update(text);
            for (String line : new String(text, java.nio.charset.StandardCharsets.UTF_8).split("\n")) {
                String page = line.trim();
                if (page.endsWith(".png") && atlas.sibling(page).exists())
                    crc.update(atlas.sibling(page).readBytes());
            }
        }
        return Long.toHexString(crc.getValue());
    }

    /** Round 293: does this save still carry the gaps its towns' corner-anchored growth left? */
    public boolean townTerritoriesNeedRecenter() {
        return townTerritoryAnchor < TOWN_TERRITORY_ANCHOR && isTerritoryControlEnabled();
    }

    public void markTownTerritoriesRecentered() {
        townTerritoryAnchor = TOWN_TERRITORY_ANCHOR;
    }

    /** Round 654: does this save still hold territory claimed across the barrier before claims became contiguous? */
    public boolean territoryNeedsContiguity() {
        return territoryContiguity < TERRITORY_CONTIGUITY && isTerritoryControlEnabled();
    }

    public void markTerritoryContiguous() {
        territoryContiguity = TERRITORY_CONTIGUITY;
    }

    /**
     * Round 654: the one-time repair for saves from before contiguous claims (claimWastelandRing()). For every owner with
     * at least one pull source, the land it holds is flooded 4 ways from the tiles around its sources (its castle keep,
     * its towns' discs); whatever the flood does not reach - land it took on the far side of a mountain range, or any
     * other piece cut off from all of its places - goes back to wasteland, for the ring of whoever reaches it now. An
     * owner with no source keeps everything (nothing to measure from). Ground: a tile expansion claimed already holds
     * wasteland content under the color (the colorless bit underneath - claimOneTile()), so only its owner bit goes; a
     * tile still painted the color's own way gets plain wasteland ground. Returns the tiles dropped per owner.
     */
    public Map<String, Integer> dropDisconnectedTerritory(Map<String, List<float[]>> sources,
                                                          BiConsumer<Integer, Integer> onTileRepainted,
                                                          BiConsumer<Integer, Integer> onChunkNeedsReload) {
        Map<String, Integer> dropped = new java.util.LinkedHashMap<>();
        if (data == null || biomeMap == null || terrainMap == null || sources == null)
            return dropped;
        List<BiomeData> biomes = data.GetBiomes();
        int colorlessIndex = -1;
        Map<String, Integer> indexOf = new HashMap<>();
        for (int i = 0; i < biomes.size(); i++) {
            String name = biomes.get(i).name;
            if ("waste".equalsIgnoreCase(name))
                colorlessIndex = i;
            if (name != null)
                indexOf.put(name.toLowerCase(), i);
        }
        if (colorlessIndex < 0)
            return dropped;
        BiomeData colorless = biomes.get(colorlessIndex);
        long roadBit = roadMask();
        Set<Long> touched = new HashSet<>();
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (Map.Entry<String, List<float[]>> entry : sources.entrySet()) {
            Integer owner = indexOf.get(entry.getKey().toLowerCase());
            List<float[]> list = entry.getValue();
            if (owner == null || list == null || list.isEmpty())
                continue;
            boolean[][] reached = new boolean[width][height];
            java.util.ArrayDeque<int[]> queue = new java.util.ArrayDeque<>();
            for (float[] source : list) {
                int sx = (int) source[0], sy = (int) source[1];
                int seed = Math.max(2, (int) Math.ceil(source[3]));
                for (int x = Math.max(0, sx - seed); x <= Math.min(width - 1, sx + seed); x++)
                    for (int y = Math.max(0, sy - seed); y <= Math.min(height - 1, sy + seed); y++) {
                        if (reached[x][y] || (x - sx) * (x - sx) + (y - sy) * (y - sy) > seed * seed)
                            continue;
                        if (highestBiome(getBiome(x, y) & ~roadBit) != owner)
                            continue;
                        reached[x][y] = true;
                        queue.add(new int[]{x, y});
                    }
            }
            while (!queue.isEmpty()) {
                int[] t = queue.poll();
                for (int[] step : FOUR_WAYS) {
                    int nx = t[0] + step[0], ny = t[1] + step[1];
                    if (nx < 0 || ny < 0 || nx >= width || ny >= height || reached[nx][ny])
                        continue;
                    if (highestBiome(getBiome(nx, ny) & ~roadBit) != owner)
                        continue;
                    reached[nx][ny] = true;
                    queue.add(new int[]{nx, ny});
                }
            }
            int count = 0;
            for (int x = 0; x < width; x++) {
                for (int y = 0; y < height; y++) {
                    if (reached[x][y])
                        continue;
                    long bits = getBiome(x, y);
                    if (highestBiome(bits & ~roadBit) != owner)
                        continue;
                    int rawY = height - y - 1;
                    boolean road = (bits & roadBit) != 0;
                    boolean wasteUnderneath = (bits & (1L << colorlessIndex)) != 0;
                    biomeMap[x][rawY] = (biomeMap[x][rawY] & ~(1L << owner)) | (1L << colorlessIndex);
                    if (!road && !wasteUnderneath) {
                        // still the color's own ground: plain wasteland ground, the same terrain noise a claim uses
                        int terrainCounter = 1;
                        terrainMap[x][rawY] = 0;
                        if (colorless.terrain != null) {
                            for (BiomeTerrainData terrain : colorless.terrain) {
                                float noise = ((float) getTerritoryNoise().eval(x / (float) width * (data.noiseZoomBiome * terrain.resolution), rawY / (float) height * (data.noiseZoomBiome * terrain.resolution)) + 1) / 2;
                                if (noise >= terrain.min && noise <= terrain.max)
                                    terrainMap[x][rawY] = terrainCounter;
                                terrainCounter++;
                            }
                        }
                        if (colorless.collision)
                            terrainMap[x][rawY] |= collisionBit;
                    }
                    if (!road)
                        redrawMinimapTile(x, rawY);
                    updateFogOfWarPixmap(x, rawY);
                    touched.add(packTile(x, y));
                    minX = Math.min(minX, x); maxX = Math.max(maxX, x);
                    minY = Math.min(minY, y); maxY = Math.max(maxY, y);
                    count++;
                }
            }
            if (count > 0)
                dropped.put(entry.getKey(), count);
        }
        if (onTileRepainted != null && !touched.isEmpty()) {
            Set<Long> repaint = new HashSet<>();
            for (long packed : touched) {
                int tx = (int) (packed >> 32), ty = (int) packed;
                for (int ox = -1; ox <= 1; ox++)
                    for (int oy = -1; oy <= 1; oy++)
                        repaint.add(packTile(tx + ox, ty + oy));
            }
            for (long packed : repaint)
                onTileRepainted.accept((int) (packed >> 32), (int) packed);
        }
        if (biomeImage != null && minX <= maxX)
            redrawPoiMarkers(minX - 5, minY - 5, maxX + 5, maxY + 5);
        if (onChunkNeedsReload != null && minX <= maxX) {
            int chunkSize = getChunkSize();
            for (int cx = Math.floorDiv(minX, chunkSize); cx <= Math.floorDiv(maxX, chunkSize); cx++)
                for (int cy = Math.floorDiv(minY, chunkSize); cy <= Math.floorDiv(maxY, chunkSize); cy++)
                    onChunkNeedsReload.accept(cx, cy);
        }
        System.out.println("[TFR-Contiguity] territory cut off from its owner's places, back to wasteland: "
                + (dropped.isEmpty() ? "none" : dropped.toString()));
        return dropped;
    }

    private void rebakeMinimapAfterTerritoryControl() {
        Pixmap pix = new Pixmap(width * data.miniMapTileSize, height * data.miniMapTileSize, Pixmap.Format.RGBA8888);
        pix.setColor(1, 0, 0, 1);
        pix.fill();
        // Round 266 (user: "Go ahead and fix the rim specks"). This loop used to be its own copy of
        // the per-tile drawing code and decoded every tile against highestBiome() - so a tile claimed
        // from the wasteland, whose terrainMap value is in WASTELAND index space but whose highest bit
        // is now the claiming COLOUR, drew the wrong structure pixel or none. redrawMinimapTile() was
        // taught that in round 257 and this copy never was, which is why the rim of every AI colour
        // looked right while you played and changed the moment a dungeon rotation forced a re-bake.
        //
        // Round 272 finished the job. Round 266 left the DERIVATION here, and it derived the wrong
        // answer for the tiles that actually produced the specks: every dual-bit tile inside a castle
        // keep, which world-gen wrote in the colour's own space. drawMinimapTile() asks the tile now,
        // so this loop only counts what it decided.
        int claimedFromWaste = 0, insideAKeep = 0;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int layer = highestBiome(biomeMap[x][y]);
                if (layer < data.GetBiomes().size() && isClaimedWasteland(layer, biomeMap[x][y])) {
                    if (holdsWasteSpaceValue(layer, x, height - y - 1, biomeMap[x][y]))
                        claimedFromWaste++;
                    else
                        insideAKeep++;
                }
                drawMinimapTile(pix, x, y);
            }
        }
        System.out.println("[TFR-Minimap] full re-bake: " + insideAKeep
                + " dual-bit tile(s) decoded in their own color's space (inside a castle keep - round 272), "
                + claimedFromWaste
                + " tile(s) decoded in wasteland space (land an AI color claimed by expansion)");
        for (Map.Entry<String, Pair<Pixmap, HashMap<String, Pixmap>>> entry : pixmapHash.entrySet()) {
            try {
                entry.getValue().getLeft().dispose();
            } catch (Exception e) {
                //e.printStackTrace();
            }
            for (Map.Entry<String, Pixmap> pairEntry : entry.getValue().getRight().entrySet()) {
                try {
                    pairEntry.getValue().dispose();
                } catch (Exception e) {
                    //e.printStackTrace();
                }
            }
        }
        pixmapHash.clear();
        // Round 123 review S2-1: every re-bake (dungeon rotation batches, guard-level refreshes, captures)
        // replaced the 2800x2800 image without disposing the previous one - ~31 MB of native memory per
        // bake, invisible to the Java heap. GameHUD/MapViewScene textures were uploaded from the old image
        // already and never read it again, so disposing it here is safe.
        Pixmap previousBiomeImage = biomeImage;
        biomeImage = pix;
        if (previousBiomeImage != null && previousBiomeImage != pix)
            previousBiomeImage.dispose();
        try {
            drawPixmapNow(pix);
        } catch (Exception e) {
            //e.printStackTrace();
        }
    }

    // Per-tile version of rebakeMinimapAfterTerritoryControl()'s bake logic, for the three live
    // repaint paths (repaintBiomeAroundTown/neutralizeTerritoryOutsideRadius/claimWastelandRing).
    // Those used to stamp a flat index-0 base pixel per touched tile, wiping whatever detail the
    // minimap had there - terrain variants, structure pixels (mappingInfo), and the road overlay -
    // which is exactly the reported "the spread wipes out the mini-map's details as it grows"
    // (the game map itself was always fine; only this baked Pixmap was losing content). The full
    // post-sweep rebake already fixed this for world-gen time; this fixes it for every live
    // repaint since, by drawing the tile's REAL current content instead of a flat stamp. Reads
    // biomeMap/terrainMap directly, so callers must update those first, then call this.
    /** Round 347: the player road's minimap pixel - a dark brown, so the Capitol's network reads as a road
     *  against every biome's ground. Explicit rather than sampled from the art: player_road.png's top-left
     *  swatch is transparent, which is what drew the wrong color before (see drawMinimapTile). */
    private static final com.badlogic.gdx.graphics.Color PLAYER_ROAD_MINIMAP_COLOR =
            new com.badlogic.gdx.graphics.Color(0x5c3a1eff);

    private void redrawMinimapTile(int x, int rawY) {
        if (biomeImage == null)
            return;
        drawMinimapTile(biomeImage, x, rawY);
    }

    /**
     * Draw one tile of the minimap into {@code target} - the ONE place that decides what a tile looks
     * like (round 266, finished in round 272).
     * <p>
     * There used to be three near-identical copies of this rule: this one, the loop inside
     * {@link #rebakeMinimapAfterTerritoryControl()}, and world-gen's own first bake in
     * {@link #generateNew}. Only this one learned round 257's rule about claimed wasteland, so the live
     * repaint and the full re-bake disagreed about the rim tiles of every AI colour's territory - the
     * reported specks. All three call this now.
     * <p>
     * Round 266 had the caller pass the decode biome. Round 272 removed that parameter: the caller could
     * pass the wrong one (and the re-bake did, for every tile inside a castle keep), while the tile
     * itself knows the answer through {@link #holdsWasteSpaceValue}. A tile's look is now a pure
     * function of the tile.
     * <p>
     * Why the decode biome matters at all: an expansion-claimed tile's value is written in colourless
     * index space (colourless's terrain table plus the colourless-clone redirect structures) while
     * highestBiome() names the claiming COLOUR, whose real structures[] tables are differently sized for
     * every AI colour (white 3+7 entries against colourless's 7+7). Decoding a colourless-space value
     * against the colour's table draws the wrong structure pixel for most values and none at all past
     * the colour's shorter table - the "flat minimap where it spreads" symptom.
     * <p>
     * The ground pixel always comes from the biome that OWNS the tile, so claimed land keeps reading as
     * its owner's colour; only the structure lookup switches tables.
     */
    private void drawMinimapTile(Pixmap target, int x, int rawY) {
        int mm = data.miniMapTileSize;
        if (BarrierMountains.isAvailable() && isBarrierRaw(x, rawY)) {
            // Round 296: the full-resolution mountains' average colour.
            com.badlogic.gdx.graphics.Color art = new com.badlogic.gdx.graphics.Color();
            com.badlogic.gdx.graphics.Color.rgba8888ToColor(art, BarrierMountains.minimapColor());
            target.setColor(art);
            target.fillRectangle(x * mm, rawY * mm, mm, mm);
            return;
        }
        if (barrierTextures.length > 0 && isBarrierRaw(x, rawY) && wasteBiome() != null) {
            // Round 294: ground, then the barrier sheet's own minimap pixels - the top-left of its "barrier" region,
            // the same corner every structure's minimap pixel comes from.
            target.drawPixmap(createSmallPixmap(wasteBiome().tilesetAtlas, wasteBiome().tilesetName, 0), x * mm, rawY * mm);
            target.drawPixmap(createSmallPixmap(BARRIER_ATLAS, "barrier", 0), x * mm, rawY * mm);
            return;
        }
        if ((biomeMap[x][rawY] & playerRoadBit()) != 0 && data.playerRoadTileset != null) { // round 346
            // Round 347 (user: "For the new roads on the mini-map, can we make it dark brown, not red").
            //
            // This used to read the top-left miniMapTileSize square of the player-road atlas, the way every
            // other tile here takes its minimap swatch. That square is FULLY TRANSPARENT in
            // player_road.png - all sixteen pixels of the 4x4 are (0,0,0,0) - so the drawPixmap laid down
            // nothing at all and this branch returned before any ground was drawn. The tile therefore kept
            // whatever the pixmap already held: on a re-bake, the color of whatever was there before. That
            // is the "red" - a neighboring biome's pixel showing through a road that never painted itself.
            // (World.java's own note at the top of this class records the same missing-swatch trap for
            // round 300's 32 px player ground.)
            //
            // An explicit fill fixes the color and the hole at once, and cannot drift if the art is redrawn.
            target.setColor(PLAYER_ROAD_MINIMAP_COLOR);
            target.fillRectangle(x * mm, rawY * mm, mm, mm);
            return;
        }
        if (highestBiome(biomeMap[x][rawY]) >= data.GetBiomes().size()) {
            target.drawPixmap(createSmallPixmap(data.roadTileset.tilesetAtlas, data.roadTileset.tilesetName, 0), x * mm, rawY * mm);
            return;
        }
        int owner = highestBiome(biomeMap[x][rawY]);
        BiomeData biome = data.GetBiomes().get(owner);
        BiomeData decode = holdsWasteSpaceValue(owner, x, height - rawY - 1, biomeMap[x][rawY])
                ? wasteBiome() : biome;
        if (decode == null)
            decode = biome;
        int terrainLength = decode.terrain == null ? 0 : decode.terrain.length;
        int terrainIndex = terrainMap[x][rawY] & ~terrainMask;
        if (terrainIndex > terrainLength) {
            target.drawPixmap(createSmallPixmap(biome.tilesetAtlas, biome.tilesetName, 0), x * mm, rawY * mm);
            terrainIndex -= terrainLength;
            terrainIndex--;
            if (decode.structures != null) {
                for (BiomeStructureData structData : decode.structures) {
                    if (terrainIndex >= structData.mappingInfo.length) {
                        terrainIndex -= structData.mappingInfo.length;
                        continue;
                    }
                    target.drawPixmap(createSmallPixmap(structData.structureAtlasPath, structData.mappingInfo[terrainIndex].name, 0), x * mm, rawY * mm);
                    break;
                }
            }
        } else {
            target.drawPixmap(createSmallPixmap(biome.tilesetAtlas, biome.tilesetName, terrainIndex), x * mm, rawY * mm);
        }
    }

    /**
     * Redraws the mini map from the saved biome, terrain and point of interest data,
     * replacing a damaged image stored in a save file.
     */
    // Engine merge 12.09: upstream #13231's console "rebuild minimap" goes through TFR's own full re-bake (round 272's
    // per-tile rules, the place icons and the fog copy), not upstream's terrain-only drawing, which TFR's worlds never use.
    public void rebuildBiomeImage() {
        refreshWorldMapMarkers();
        biomeImagePng = null;
    }

    /** A copy of the mini map with the markers of the given points of interest in grey; the caller disposes it. */
    public Pixmap getBiomeImageWithGreyMarkers(List<PointOfInterest> pois, float brightness) {
        Pixmap pix = new Pixmap(biomeImage.getWidth(), biomeImage.getHeight(), biomeImage.getFormat());
        pix.setBlending(Pixmap.Blending.None);
        pix.drawPixmap(biomeImage, 0, 0);
        TextureAtlas mapMarker = Config.instance().getAtlas(Paths.MAP_MARKER);
        TextureData texture = mapMarker.getTextures().first().getTextureData();
        if (!texture.isPrepared())
            texture.prepare();
        Pixmap mapMarkerPixmap = texture.consumePixmap();
        com.badlogic.gdx.graphics.Color color = new com.badlogic.gdx.graphics.Color();
        for (PointOfInterest poi : pois) {
            TextureAtlas.AtlasRegion marker = mapMarker.findRegion(poi.getData().type);
            if (marker == null)
                continue;
            int x = markerX(poi, marker), y = markerY(poi, marker);
            for (int dy = 0; dy < marker.getRegionHeight(); dy++) {
                for (int dx = 0; dx < marker.getRegionWidth(); dx++) {
                    if ((mapMarkerPixmap.getPixel(marker.getRegionX() + dx, marker.getRegionY() + dy) & 0xff) == 0)
                        continue;
                    com.badlogic.gdx.graphics.Color.rgba8888ToColor(color, pix.getPixel(x + dx, y + dy));
                    float grey = (0.299f * color.r + 0.587f * color.g + 0.114f * color.b) * brightness;
                    pix.drawPixel(x + dx, y + dy, com.badlogic.gdx.graphics.Color.rgba8888(grey, grey, grey, color.a));
                }
            }
        }
        mapMarkerPixmap.dispose();
        return pix;
    }

    private int markerX(PointOfInterest poi, TextureAtlas.AtlasRegion marker) {
        return (int) ((poi.getPosition().x / data.tileSize) * data.miniMapTileSize) - marker.getRegionWidth() / 2;
    }

    private int markerY(PointOfInterest poi, TextureAtlas.AtlasRegion marker) {
        return (int) ((height - (poi.getPosition().y / data.tileSize)) * data.miniMapTileSize) - marker.getRegionHeight() / 2;
    }

    // Engine merge 12.09: upstream 71f1d262212 writes the PNG read at load to every save. TFR repaints this image in place
    // (territory, captures, place icons, rotations), so a kept PNG would save a stale map: the image is encoded afresh at
    // every save, as before the merge.
    private byte[] getBiomeImagePng() {
        biomeImagePng = null;
        if (biomeImagePng == null) {
            SaveFileData encoded = new SaveFileData();
            encoded.store("biomeImage", biomeImage);
            biomeImagePng = encoded.get("biomeImage");
        }
        return biomeImagePng;
    }

    HashMap<String, Pair<Pixmap, HashMap<String, Pixmap>>> pixmapHash = new HashMap<>();

    private Pixmap createSmallPixmap(String tilesetName, String key, int i) {

        if (i > 2) i = 2;
        String tileSetNameWithIndex;
        if (i == 0)
            tileSetNameWithIndex = (key);
        else
            tileSetNameWithIndex = (key + "_" + i);
        if (!pixmapHash.containsKey(tilesetName)) {
            TextureAtlas.AtlasRegion region;
            TextureAtlas atlas = Config.instance().getAtlas(tilesetName);
            region = atlas.findRegion(tileSetNameWithIndex);
            TextureData data = region.getTexture().getTextureData();
            if (!data.isPrepared()) {
                data.prepare();
            }
            pixmapHash.put(tilesetName, Pair.of(data.consumePixmap(), new HashMap<>()));
        }
        Pair<Pixmap, HashMap<String, Pixmap>> pair = pixmapHash.get(tilesetName);
        if (!pair.getRight().containsKey(tileSetNameWithIndex)) {
            TextureAtlas atlas = Config.instance().getAtlas(tilesetName);
            TextureAtlas.AtlasRegion region = atlas.findRegion(tileSetNameWithIndex);
            int tileSize = data.tileSize;
            Pixmap smallPixmap = new Pixmap(data.miniMapTileSize, data.miniMapTileSize, Pixmap.Format.RGBA8888);
            smallPixmap.setColor(0, 0, 0, 0);
            smallPixmap.fill();
            smallPixmap.drawPixmap(pair.getLeft(), 0, 0, region.getRegionX(), region.getRegionY(), data.miniMapTileSize, data.miniMapTileSize);
            pair.getRight().put(tileSetNameWithIndex, smallPixmap);
        }
        return pair.getRight().get(tileSetNameWithIndex);

    }

    static class DrawInfo {
        Pixmap mapMarkerPixmap;
        int regionX;
        int regionY;
        int regionWidth;
        int regionHeight;
        int x;
        int y;
        int regionWidth1;
        int regionHeight1;
    }

    final Array<DrawInfo> storedInfo = new Array<>();

    private void drawPixmapLater(Pixmap mapMarkerPixmap, int regionX, int regionY, int regionWidth, int regionHeight, int x, int y, int regionWidth1, int regionHeight1) {
        DrawInfo info = new DrawInfo();
        info.mapMarkerPixmap = mapMarkerPixmap;
        info.regionX = regionX;
        info.regionY = regionY;
        info.regionWidth = regionWidth;
        info.regionHeight = regionHeight;
        info.x = x;
        info.y = y;
        info.regionWidth1 = regionWidth1;
        info.regionHeight1 = regionHeight1;
        storedInfo.add(info);
    }

    private void drawPixmapNow(Pixmap map) {
        for (DrawInfo info : storedInfo)
            map.drawPixmap(info.mapMarkerPixmap, info.regionX, info.regionY, info.regionWidth, info.regionHeight, info.x, info.y, info.regionWidth1, info.regionHeight1);
        storedInfo.clear();
    }

    public int getWidthInTiles() {
        return width;
    }

    public int getHeightInTiles() {
        return height;
    }

    public int getWidthInPixels() {
        return width * data.tileSize;
    }

    public int getHeightInPixels() {
        return height * data.tileSize;
    }

    public int getWidthInChunks() {
        return width / getChunkSize();
    }

    public int getHeightInChunks() {
        return height / getChunkSize();
    }

    public int getTileSize() {
        return data.tileSize;
    }

    /**
     * Round 300 (user: "do the 2x renderer"): texels per tile on every terrain pixmap - the biome sheets, the tile canvas
     * generateBiomeSprite() composes on, the fog tile and WorldBackground's chunk textures - which is getTileSize() x
     * config.json's terrainScale (ConfigData.terrainScale, 1..4). Positions, collision and everything else stay in
     * getTileSize() units; only the ground's texel density changes.
     */
    public int getTerrainTileSize() {
        forge.adventure.data.ConfigData config = Config.instance().getConfigData();
        int scale = config == null ? 1 : Math.max(1, Math.min(4, config.terrainScale));
        return data.tileSize * scale;
    }

    public Pixmap getBiomeImage() {
        if (!isFogOfWarEnabled())
            return biomeImage;
        return fogOfWarPixmap != null ? fogOfWarPixmap : biomeImage;
    }

    // Fog of war needs both: the plane opts in via config.json ("fogOfWarEnabled": true, so this
    // never affects Shandalar or any other existing plane), AND the player has turned it on in
    // Settings (SettingData.fogOfWarEnabled, defaulting off). It's a Settings toggle rather than
    // an in-game HUD toggle because flipping it live mid-session didn't cleanly reset the
    // Known/Visible rendering state - Settings changes take effect from the next world load.
    public boolean isFogOfWarEnabled() { // public since round 124: WorldBackground.pulseVision() and the torch pulse command gate on it
        ConfigData configData = Config.instance().getConfigData();
        SettingData settingData = Config.instance().getSettingData();
        return configData != null && configData.fogOfWarEnabled
                && settingData != null && settingData.fogOfWarEnabled;
    }

    // Terrain Switch-Out (MOD_SCOPE.md #7, redesigned 2026-08-05): when a repaint changes which
    // biome owns a tile, translates whatever structure (mountain/rock/tree/water - anything from
    // that biome's own WFC-placed structures[], see world/biomes/*.json) or plain terrain-variant
    // ground texture was there into the new biome's own equivalent, instead of deleting it (which
    // is what made repainted territory look flat next to freshly-generated ground - see
    // MOD_CHANGELOG.md). Every biome's structures[].mappingInfo[].name already shares a mostly-
    // overlapping vocabulary ("tree"/"tree2"/"rock"/"mountain"/"water"/etc - the atlas region a
    // structure renders with IS this name, see BiomeTexture.generate()) - STRUCTURE_CATEGORY groups
    // the handful of biome-specific names (white's "mesa"/"plateau" are still mountain-like, etc)
    // so a biome missing the literal name (e.g. Blue has no literal "mountain") still gets a
    // thematically close swap instead of losing the feature. "rock" exists in every one of today's
    // 6 core biomes (verified by reading all 6 world/biomes/*.json files), so it's used as the
    // universal last-resort tier below.
    private static final Map<String, String> STRUCTURE_CATEGORY = new HashMap<>();
    static {
        for (String n : new String[]{"tree", "tree2", "tree3", "tree4", "tree5", "dead_tree", "dead_tree2", "dead_tree3", "pineapple"})
            STRUCTURE_CATEGORY.put(n, "TREE");
        for (String n : new String[]{"rock", "rock2", "rock3", "rock4", "crater", "hole"})
            STRUCTURE_CATEGORY.put(n, "ROCK");
        for (String n : new String[]{"mountain", "mesa", "plateau"})
            STRUCTURE_CATEGORY.put(n, "MOUNTAIN");
        STRUCTURE_CATEGORY.put("water", "WATER");
        for (String n : new String[]{"vine", "plant", "bush", "cactus", "cactus2", "cactus3"})
            STRUCTURE_CATEGORY.put(n, "FLORA");
        for (String n : new String[]{"lava", "muck", "dune", "dune2"})
            STRUCTURE_CATEGORY.put(n, "HAZARD");
    }
    private static final String UNIVERSAL_FALLBACK_CATEGORY = "ROCK";

    // [oldBiomeIndex][newBiomeIndex][oldRawIndex] -> translated, fully-encoded terrainMap value
    // (payload + collisionBit/isStructureBit already applied), or null meaning "leave this tile
    // alone" (only reachable if newBiome has zero structures at all - today just the not-yet-
    // built-out `player` placeholder biome, not currently reachable by any repaint call site).
    // Indexed by data.GetBiomes()'s stable list order, the same ints the 3 repaint methods below
    // already resolve (colorIndex/colorlessIndex/biomeIndex). Reset whenever generateNew() freshly
    // allocates biomeMap/terrainMap so a new game doesn't inherit a previous game's random picks.
    private Integer[][][] structureSwapCache;

    // Every (rawIndex, mapping) pair in biome whose structures[].mappingInfo[].name equals `name`.
    // rawIndex is the same base-1-relative index generateNew() assigns (terrain.length, then each
    // structures[] entry's mappingInfo.length, in array order - most biomes have two structures[]
    // entries, only green has one, so this walks the full list rather than assuming one).
    private static List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> candidatesByName(BiomeData biome, String name) {
        List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> result = new ArrayList<>();
        if (biome.structures == null)
            return result;
        int counter = 1 + (biome.terrain != null ? biome.terrain.length : 0);
        for (BiomeStructureData structure : biome.structures) {
            for (int i = 0; i < structure.mappingInfo.length; i++) {
                if (name.equals(structure.mappingInfo[i].name))
                    result.add(Pair.of(counter + i, structure.mappingInfo[i]));
            }
            counter += structure.mappingInfo.length;
        }
        return result;
    }

    // Same as candidatesByName(), matching by STRUCTURE_CATEGORY instead of the literal name.
    private static List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> candidatesForCategory(BiomeData biome, String category) {
        List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> result = new ArrayList<>();
        if (biome.structures == null)
            return result;
        int counter = 1 + (biome.terrain != null ? biome.terrain.length : 0);
        for (BiomeStructureData structure : biome.structures) {
            for (int i = 0; i < structure.mappingInfo.length; i++) {
                if (category.equals(STRUCTURE_CATEGORY.get(structure.mappingInfo[i].name)))
                    result.add(Pair.of(counter + i, structure.mappingInfo[i]));
            }
            counter += structure.mappingInfo.length;
        }
        return result;
    }

    // Exact name match, then thematic category, then the universal ROCK fallback - see
    // STRUCTURE_CATEGORY's comment for why ROCK never bottoms out for any of today's real biomes.
    // Returns null only when newBiome has no structures of any kind (today: just `player.json`).
    private Integer pickReplacement(BiomeStructureData.BiomeStructureDataMapping oldMapping, BiomeData newBiome) {
        List<Pair<Integer, BiomeStructureData.BiomeStructureDataMapping>> pool = candidatesByName(newBiome, oldMapping.name);
        if (pool.isEmpty()) {
            String category = STRUCTURE_CATEGORY.get(oldMapping.name);
            if (category != null)
                pool = candidatesForCategory(newBiome, category);
        }
        if (pool.isEmpty())
            pool = candidatesForCategory(newBiome, UNIVERSAL_FALLBACK_CATEGORY);
        if (pool.isEmpty())
            return null;
        Pair<Integer, BiomeStructureData.BiomeStructureDataMapping> chosen = pool.get(random.nextInt(pool.size()));
        int encoded = chosen.getLeft() | isStructureBit;
        if (chosen.getRight().collision)
            encoded |= collisionBit;
        return encoded;
    }

    // Builds the full oldBiome->newBiome translation table (see structureSwapCache's comment for
    // the encoding). Index 0 (plain ground) and plain terrain-variant indices carry over unchanged
    // (every one of today's 6 core biomes has exactly 2 terrain[] entries) except for newBiome's
    // own biome-wide collision flag, mirroring generateNew()'s own
    // "if (biome.collision) terrainMap[x][y] |= collisionBit;".
    private Integer[] buildStructureSwapTable(BiomeData oldBiome, BiomeData newBiome) {
        int oldTerrainCount = oldBiome.terrain != null ? oldBiome.terrain.length : 0;
        int newTerrainCount = newBiome.terrain != null ? newBiome.terrain.length : 0;
        int oldMax = 1 + oldTerrainCount;
        if (oldBiome.structures != null)
            for (BiomeStructureData structure : oldBiome.structures)
                oldMax += structure.mappingInfo.length;

        Integer[] table = new Integer[oldMax];
        int newBiomeCollision = newBiome.collision ? collisionBit : 0;
        table[0] = newBiomeCollision;
        for (int i = 1; i <= oldTerrainCount; i++)
            table[i] = (i <= newTerrainCount) ? (i | newBiomeCollision) : newBiomeCollision;

        if (oldBiome.structures != null) {
            int counter = 1 + oldTerrainCount;
            for (BiomeStructureData structure : oldBiome.structures) {
                for (int i = 0; i < structure.mappingInfo.length; i++)
                    table[counter + i] = pickReplacement(structure.mappingInfo[i], newBiome);
                counter += structure.mappingInfo.length;
            }
        }
        return table;
    }

    private Integer[] getStructureSwapTable(int oldBiomeIndex, int newBiomeIndex) {
        List<BiomeData> biomes = data.GetBiomes();
        if (structureSwapCache == null || structureSwapCache.length != biomes.size())
            structureSwapCache = new Integer[biomes.size()][biomes.size()][];
        if (structureSwapCache[oldBiomeIndex][newBiomeIndex] == null)
            structureSwapCache[oldBiomeIndex][newBiomeIndex] = buildStructureSwapTable(biomes.get(oldBiomeIndex), biomes.get(newBiomeIndex));
        return structureSwapCache[oldBiomeIndex][newBiomeIndex];
    }

    // Translates a tile's current encoded terrainMap value from oldBiomeIndex's index space to
    // newBiomeIndex's, used by all 3 repaint methods below in place of the old "just zero it"
    // behavior. Short-circuits unchanged if oldBiomeIndex is out of range (defensive) or equals
    // newBiomeIndex (repainting an already-target-color tile - avoids gratuitously reshuffling an
    // already-correct tile's structure choice). Returns null to mean "leave this tile's
    // terrainMap/biomeMap completely untouched" - callers must check for null before writing either.
    private Integer translateStructure(int oldBiomeIndex, int newBiomeIndex, int oldEncodedValue) {
        List<BiomeData> biomes = data.GetBiomes();
        if (oldBiomeIndex < 0 || oldBiomeIndex >= biomes.size() || oldBiomeIndex == newBiomeIndex)
            return oldEncodedValue;
        int oldRaw = oldEncodedValue & ~terrainMask;
        Integer[] table = getStructureSwapTable(oldBiomeIndex, newBiomeIndex);
        if (oldRaw < 0 || oldRaw >= table.length)
            return 0;
        return table[oldRaw];
    }

    // The WFC pattern cache built by generateNew()'s own structure-position loop
    // (structureDataMap, a Map<BiomeStructureData, BiomeStructure>) is keyed by *object identity*,
    // not by biome or content - that loop (and the similar per-color redirect-pattern precompute in
    // generateNew() itself, Territory Control #7) builds one BiomeStructure per (biome, structures[]
    // entry) pair, sized to *that biome's own* width/height, and stores it under the
    // BiomeStructureData object as the key. Sharing colorless's own BiomeStructureData objects
    // directly across multiple colors (a plain reference, like terrain/spriteNames can safely be -
    // neither is cached by identity) would mean every color sharing them, plus colorless itself,
    // racing to store multiple differently-sized BiomeStructure patterns under the same map keys,
    // with whichever finishes last silently winning for every other biome's per-tile lookups too -
    // a real, verified bug caught during this feature's first playtest, when a whole-biome content
    // swap did exactly that (structures came out visibly missing inside every color's claimed
    // circle - see MOD_CHANGELOG.md), not a hypothetical. Cloning gives every color its own distinct
    // BiomeStructureData objects (same content, different identity) via the existing
    // BiomeStructureData(BiomeStructureData) copy constructor, so each gets its own correctly-sized
    // WFC pattern instead of colliding with anyone else's.
    private static BiomeStructureData[] cloneStructures(BiomeStructureData[] source) {
        if (source == null)
            return null;
        BiomeStructureData[] clone = new BiomeStructureData[source.length];
        for (int i = 0; i < source.length; i++)
            clone[i] = new BiomeStructureData(source[i]);
        return clone;
    }

    // Lazily-built, persistent cache of a real biome's own native WFC structure pattern - separate
    // from generateNew()'s own structureDataMap, which is a LOCAL variable scoped to that one
    // method call and unreachable from anywhere else. claimWastelandRing() (daily territory
    // expansion, called repeatedly during actual gameplay, long after generateNew() has returned -
    // MOD_SCOPE.md #7) needs the same kind of native, full-scale pattern generateNew()'s own
    // placement pass already builds for every color's real structures[], but has no way to reach
    // it, so this builds (and remembers) one on first need instead. Built lazily rather than
    // eagerly during generateNew() specifically so this also works for a game LOADED from a save,
    // not just a freshly-generated one - loading never calls generateNew() at all, so anything only
    // populated there would silently be empty for a loaded game, exactly the situation that
    // surfaced this gap in the first place. ConcurrentHashMap, not a plain HashMap - a background
    // build (see getColorlessRedirectStructuresIfReady() below) can run concurrently with another
    // color's own background build, both touching this same map.
    private final Map<BiomeStructureData, BiomeStructure> nativeStructurePatternCache = new ConcurrentHashMap<>();

    private BiomeStructure getOrBuildNativePattern(BiomeStructureData structureData, int biomeWidth, int biomeHeight) {
        BiomeStructure cached = nativeStructurePatternCache.get(structureData);
        if (cached != null)
            return cached;
        BiomeStructure structure = new BiomeStructure(structureData, seed, biomeWidth, biomeHeight);
        try {
            structure.initialize();
        } catch (Exception ex) {
            ex.printStackTrace();
        }
        // Round 934 (Fable P3-23, Android memory): the per-tile Color map is the editor's (StructureEditor builds its own);
        // nothing in the game reads it after initialize(), and the cache kept about 13 MB of it for the whole session.
        structure.image = null;
        nativeStructurePatternCache.putIfAbsent(structureData, structure);
        return nativeStructurePatternCache.get(structureData);
    }

    // Same reasoning as nativeStructurePatternCache above: generateNew()'s own OpenSimplexNoise
    // instance is a LOCAL variable there, unreachable from claimWastelandRing() - lazily built once
    // (from the same seed field generateNew() itself uses) and reused for the rest of this game
    // session rather than constructed fresh per call, matching how the rest of this codebase always
    // treats noise as one shared instance for the whole map, never per-tile or per-call.
    private OpenSimplexNoise territoryNoise;

    // Round 300: the noise BiomeData.overlays are placed by - its own seed, so overlay patches fall independently of
    // the generation-time terrain[] patches.
    private OpenSimplexNoise overlayNoise;

    // Round 906 (Fable P3-13): which seed's caches are current. A background build that started under an older value
    // throws its result away (buildColorlessRedirectStructuresBlocking), so a load cannot be handed the last world's.
    private volatile int seedCacheGeneration;

    /** Round 906: everything built from the seed. generateNew() cleared the patterns and nothing cleared the noise, so a
     *  second save loaded in one app run drew its overlay patches and territory growth from the first save's seed. */
    private void resetSeedCaches() {
        territoryNoise = null;
        overlayNoise = null;
        nativeStructurePatternCache.clear();
        synchronized (colorlessRedirectStructureCache) {
            seedCacheGeneration++;
            colorlessRedirectStructureCache.clear();
        }
        System.out.println("[TFR-WorldCache] seed caches reset for seed " + seed + " (generation " + seedCacheGeneration + ")");
    }

    private OpenSimplexNoise getOverlayNoise() {
        if (overlayNoise == null)
            overlayNoise = new OpenSimplexNoise(seed ^ 0x0e71a4c3L);
        return overlayNoise;
    }

    /**
     * Round 300 (user: tile 4 of the new green art "as a third patch"): whether overlay k of biome layer `layer` covers
     * world tile (x, y) - that biome's plain ground only (terrain index 0, not barrier) where the overlay's own noise
     * falls inside its band. Worked out at draw time and never stored; see BiomeData.overlays for why.
     */
    private boolean overlayAt(int layer, int k, BiomeTerrainData overlay, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height)
            return false;
        if ((getBiome(x, y) & (1L << layer)) == 0 || getTerrainIndex(x, y) != 0 || isBarrierTile(x, y))
            return false;
        float zoom = data.noiseZoomBiome * (overlay.resolution > 0 ? overlay.resolution : 1f);
        float n = ((float) getOverlayNoise().eval(x / (float) width * zoom + k * 31.7f, y / (float) height * zoom) + 1) / 2;
        return n >= overlay.min && n <= overlay.max;
    }

    private OpenSimplexNoise getTerritoryNoise() {
        if (territoryNoise == null)
            territoryNoise = new OpenSimplexNoise(seed);
        return territoryNoise;
    }

    // Lazily-built, persistent version of generateNew()'s own colorlessRedirectStructures (a
    // per-color clone of colorless's structures[], used by Pass B for any AI-color tile outside
    // that color's real castle radius) - same unreachability problem as the two caches above, same
    // fix. Shared by generateNew()'s Pass B AND claimWastelandRing() (daily territory expansion) so
    // the two can never independently drift on what "outside-radius content" means for a color -
    // daily expansion claims tiles that start out wasteland, so it always needs this redirect
    // content, never a color's real structures[] (see claimWastelandRing()'s own comment). Both this
    // and nativeStructurePatternCache are ConcurrentHashMaps, not plain HashMaps, because a cold
    // build can now run on a background thread (see getColorlessRedirectStructuresIfReady() below) -
    // up to 5 colors' worth of builds can be in flight at once, all touching these same two maps.
    private final Map<String, BiomeStructureData[]> colorlessRedirectStructureCache = new ConcurrentHashMap<>();
    // Tracks which colors currently have a background build running, so a burst of same-day calls
    // (processTerritoryExpansion() loops over all 5 colors every time the day counter advances)
    // doesn't kick off 5 redundant builds racing each other for the same color.
    private final Set<String> colorlessRedirectStructureBuildInFlight = ConcurrentHashMap.newKeySet();

    // The colors whose expansion claims carry colorless-redirect structure content: the 5 AI
    // colors AND "player" (town expansion, added 2026-08-08 - without it, player growth rings were
    // permanently bare ground with a forever-false "still building" log, found by the pre-commit
    // review).
    private boolean isClaimingColor(String color) {
        if ("player".equalsIgnoreCase(color))
            return true;
        for (String c : TerritoryControl.COLORS)
            if (c.equalsIgnoreCase(color))
                return true;
        return false;
    }

    // Blocking - only safe to call from somewhere that's already expected to take a while and isn't
    // running mid-gameplay, i.e. generateNew()'s Pass B (which has its own loading screen). Building
    // a fresh WFC pattern (BiomeStructure.initialize()) is a genuinely heavy computation - measured
    // in the low seconds per color during world-gen, where every other real structure pattern is
    // ALSO being built at the same time via parallel futures with the player already expecting to
    // wait. See getColorlessRedirectStructuresIfReady() for the non-blocking version gameplay-time
    // callers (claimWastelandRing()) must use instead - calling this one from the game's main/render
    // thread mid-play is exactly what caused a real, reported freeze (see MOD_CHANGELOG.md).
    private BiomeStructureData[] buildColorlessRedirectStructuresBlocking(String color) {
        if (!isTerritoryControlEnabled() || !isClaimingColor(color))
            return null;
        BiomeStructureData[] cached = colorlessRedirectStructureCache.get(color);
        if (cached != null)
            return cached;
        int generation = seedCacheGeneration; // round 906

        BiomeData colorlessBiomeRef = null;
        for (BiomeData b : data.GetBiomes())
            if ("waste".equalsIgnoreCase(b.name)) { colorlessBiomeRef = b; break; }
        if (colorlessBiomeRef == null || colorlessBiomeRef.structures == null)
            return null;
        // "player" builds at COLORLESS's own extent, not the player biome's - player claims (town
        // expansion) happen in the central waste region, which colorless's extent covers; the
        // player biome's own small spawn-centered extent wouldn't, and a pattern queried outside
        // its build extent yields no structures. claimWastelandRing() uses the matching geometry
        // for its position formula (see its playerClaim handling).
        BiomeData scaleBiome = "player".equalsIgnoreCase(color) ? colorlessBiomeRef : null;
        if (scaleBiome == null) {
            for (BiomeData b : data.GetBiomes())
                if (color.equalsIgnoreCase(b.name)) { scaleBiome = b; break; }
        }
        if (scaleBiome == null)
            return null;

        int scaleWidth = (int) Math.round(scaleBiome.width * (double) width);
        int scaleHeight = (int) Math.round(scaleBiome.height * (double) height);
        BiomeStructureData[] clone = cloneStructures(colorlessBiomeRef.structures);
        for (BiomeStructureData structureData : clone)
            getOrBuildNativePattern(structureData, scaleWidth, scaleHeight);
        synchronized (colorlessRedirectStructureCache) {
            if (generation != seedCacheGeneration) {
                System.out.println("[TFR-WorldCache] " + color + " pattern from the last world dropped");
                return null;
            }
            colorlessRedirectStructureCache.putIfAbsent(color, clone);
        }
        return colorlessRedirectStructureCache.get(color);
    }

    // Non-blocking - the only safe way for gameplay-time code (claimWastelandRing(), called from the
    // main/render thread whenever the in-game day counter advances) to get this. Returns the cached
    // result immediately if already built (the common case - after the very first use per color per
    // game session, every later call is an instant cache hit). If not yet built, kicks off (or lets
    // an already-running) background build proceed and returns null immediately rather than waiting
    // - the caller is expected to treat null as "not ready yet, try again later" (see
    // claimWastelandRing()'s own handling), never to block on it itself.
    private BiomeStructureData[] getColorlessRedirectStructuresIfReady(String color) {
        if (!isTerritoryControlEnabled() || !isClaimingColor(color))
            return null;
        BiomeStructureData[] cached = colorlessRedirectStructureCache.get(color);
        if (cached != null)
            return cached;
        if (colorlessRedirectStructureBuildInFlight.add(color)) {
            CompletableFuture.runAsync(() -> {
                try {
                    int generation;
                    do { // round 906: a load during the build threw its result away - build for the new world
                        generation = seedCacheGeneration;
                        buildColorlessRedirectStructuresBlocking(color);
                    } while (generation != seedCacheGeneration);
                } finally {
                    colorlessRedirectStructureBuildInFlight.remove(color);
                }
            });
        }
        return null;
    }

    // Called once, right after a save finishes loading (WorldSave.load()) - generateNew() never
    // runs for a loaded save, so without this, the very first color to need its redirect-structure
    // pattern during actual gameplay would be the one paying the (background, non-blocking, but
    // still real) cost of building it. Kicking all 5 off immediately, in parallel, in the background,
    // gives them a head start before the player has had time to advance a single in-game day - purely
    // an optimization, not required for correctness (getColorlessRedirectStructuresIfReady() already
    // handles "not ready yet" safely on its own either way).
    public void prewarmTerritoryControlCaches() {
        if (!isTerritoryControlEnabled())
            return;
        for (String color : TerritoryControl.COLORS)
            getColorlessRedirectStructuresIfReady(color);
        // Round 293: the player's too. It was left out, so the first day after every launch claimed the player's new
        // ground bare - "player: redirect structure pattern still building" and "0 with a structure" in the log,
        // 157 tiles of the Capitol's re-contest in the user's session - and claimed ground is never re-derived.
        getColorlessRedirectStructuresIfReady("player");
    }

    /**
     * Round 293: is this owner's claim pattern built? False starts the build in the background (if it is not
     * already running) - the same non-blocking lookup claimWastelandRing() makes.
     */
    public boolean isTerritoryPatternReady(String owner) {
        return getColorlessRedirectStructuresIfReady(owner) != null;
    }

    /**
     * Repaints a circular area of terrain around a point to a named biome (e.g. "green") - used
     * live, mid-game, for an individual mage-captured town (see TerritoryControl.onMageArrived()).
     * Known, deliberate simplifications (see MOD_CHANGELOG.md):
     * - Hard replace, no autotile blending - generateBiomeSprite() blends multiple biome bits
     *   together for smooth edges, but this just overwrites biomeMap's bits outright, so the
     *   boundary of the recolored patch will look like a hard-edged block, not a natural
     *   transition. The real version needs the pre-split-zone approach described in #7.
     * - Clears any road bit the tile had, and doesn't avoid the town's own footprint - the whole
     *   radius, including under the town itself, gets recolored uniformly.
     * - Regenerates scattered decoration doodads (mapObjectIds) using the target biome's own
     *   spriteNames/density - see regenerateDoodadsInRadius(). Structures (mountains/rocks/trees/
     *   water) are reskinned to the new biome's closest equivalent in place, via
     *   translateStructure() above, rather than regenerated from scratch - see its own comment for
     *   why (structure placement is anchored to a biome's absolute map position, which has no
     *   well-defined answer for an arbitrary repainted patch elsewhere on the map).
     *
     * onChunkNeedsReload is called once per chunk overlapping the radius, separately from
     * onTileRepainted (which fires per-tile, for the ground texture patch) - doodad Actors are
     * cached per-chunk and only refresh on a full chunk reload, not a per-tile patch.
     */
    /**
     * Draws a road along a chain of POI waypoints, live, mid-game (Territory Control follow-up,
     * user spec 2026-08-09: a freshly-captured town gets a road to its color's nearest holding,
     * routed through whatever towns lie between - see TerritoryControl.connectCapturedTownByRoad()).
     * Each consecutive waypoint pair gets the exact same Bresenham line + biomeMap roadBit +
     * terrainMap=0 treatment as generateNew()'s own road pass, INCLUDING its [x][height - y] raw
     * index convention (one off from the height-y-1 convention the repaint methods use) - so a
     * runtime road overlaps pixel-for-pixel with the generated road network at shared towns.
     * Already-road tiles are skipped (no redundant redraws), which makes re-running a path over
     * existing roads nearly free. Doodads happening to sit on a new road tile are left alone
     * (structures clear via terrainMap=0; a stray bush on the roadside is acceptable).
     * Returns the number of tiles actually converted to road.
     */
    public int buildRoad(List<PointOfInterest> waypoints, BiConsumer<Integer, Integer> onTileRepainted) {
        return layRoad(waypoints, onTileRepainted, false);
    }

    /**
     * Round 346: the player road along the waypoints (PlayerRoads) - the same walk as buildRoad(), the tiles taking
     * the player road bit; an old road under it is paved over (its bit cleared, counted in lastRoadPavedOver()). An
     * old road laid later (buildRoad) leaves a player road tile alone.
     */
    public int buildPlayerRoad(List<PointOfInterest> waypoints, BiConsumer<Integer, Integer> onTileRepainted) {
        return layRoad(waypoints, onTileRepainted, true);
    }

    // Round 351: RoadNetwork works tile by tile on the two road layers, in the road pass's raw index (rawY = height -
    // tileY - see layRoad()).
    public static final int ROAD_NONE = 0, ROAD_OLD = 1, ROAD_PLAYER = 2;

    /** The road on a tile - ROAD_NONE, ROAD_OLD or ROAD_PLAYER (a player road wins) - or -1 off the map. */
    public int roadKindRaw(int x, int rawY) {
        if (biomeMap == null || x < 0 || rawY < 0 || x >= width || rawY >= height)
            return -1;
        long bits = biomeMap[x][rawY];
        if ((bits & playerRoadBit()) != 0)
            return ROAD_PLAYER;
        return (bits & roadBit()) != 0 ? ROAD_OLD : ROAD_NONE;
    }

    /**
     * Round 351: one kind of road on a tile, or none - the per-tile write layRoad() makes (a road clears the tile's
     * terrain structure; lifting one leaves the ground as it is). Returns whether the tile changed; a changed tile joins
     * `touched` for repaintRoadTiles().
     */
    public boolean setRoadKindRaw(int x, int rawY, int kind, java.util.Set<Long> touched) {
        if (roadKindRaw(x, rawY) < 0 || terrainMap == null)
            return false;
        long bits = biomeMap[x][rawY];
        long next = bits & ~roadMask();
        if (kind == ROAD_OLD)
            next |= roadBit();
        else if (kind == ROAD_PLAYER)
            next |= playerRoadBit();
        if (next == bits && (kind == ROAD_NONE || terrainMap[x][rawY] == 0))
            return false;
        biomeMap[x][rawY] = next;
        if (kind != ROAD_NONE)
            terrainMap[x][rawY] = 0;
        redrawMinimapTile(x, rawY);
        updateFogOfWarPixmap(x, rawY);
        if (touched != null)
            touched.add((long) x << 32 | (rawY & 0xffffffffL));
        return true;
    }

    /** Round 351: the chunk-texture patches for the tiles setRoadKindRaw() changed, and the 2-tile ring around each. */
    public void repaintRoadTiles(java.util.Set<Long> touched, BiConsumer<Integer, Integer> onTileRepainted) {
        repaintAroundRoadTiles(touched, onTileRepainted);
    }

    /** Round 365: can a road be laid on this raw tile - on the map, land (a biome bit besides the road bits), and not
     *  the barrier? RoadNetwork.joinCorners() fills a corner only where this holds. */
    public boolean canJoinRoadRaw(int x, int rawY) {
        if (roadKindRaw(x, rawY) < 0)
            return false;
        return (biomeMap[x][rawY] & ~roadMask()) != 0 && !isWaterRaw(x, rawY) && !isBarrierRaw(x, rawY); // 690: the sea
    }

    private int lastRoadPavedOver;

    /** The old road tiles the last buildPlayerRoad() paved over. */
    public int lastRoadPavedOver() {
        return lastRoadPavedOver;
    }

    /**
     * Round 346c (the user: "make it so the town/cap sits on a patch, just a tile or two bigger than the town icon"),
     * 346d ("a little too big, make it at least 2 tiles smaller for cap and probably 3 for towns"): a square of
     * `sizeTiles` x `sizeTiles` player road centred on the place's icon - a cobble plaza the road autotile draws with
     * rounded corners (the Capitol's icon is 64 px = 4 tiles, a wasteland town's 48 px = 3; settings.json
     * playerRoadPlazaCapitol / playerRoadPlazaTown say how big). The same per-tile write as buildPlayerRoad() (an
     * old road under it is paved over, terrain cleared); the barrier and water are left alone. Returns the tiles
     * newly paved.
     */
    /** Round 370: the bottom-left world tile (x, y up) of `place`'s plaza of this size - the square centred as near its
     *  place's centre as whole tiles allow. PointOfInterestMapSprite draws the Capitol's and a restored town's art on
     *  this square's centre (PlayerRoads.plazaCenter), so the two always line up. */
    /** Round 370b: settings.json playerRoadPlazaTopCut - rows left off the top of a plaza, never the whole square. */
    public static int plazaTopCut(int sizeTiles) {
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        int cut = tuning == null ? 0 : tuning.playerRoadPlazaTopCut;
        return Math.max(0, Math.min(cut, sizeTiles - 1));
    }

    public int[] plazaOrigin(PointOfInterest place, int sizeTiles) {
        com.badlogic.gdx.math.Vector2 center = place.getCenter();
        int ts = data.tileSize;
        return new int[]{(int) Math.floor(center.x / ts - sizeTiles / 2.0 + 0.5),
                (int) Math.floor(center.y / ts - sizeTiles / 2.0 + 0.5)};
    }

    public int stampPlayerRoadPatch(PointOfInterest place, int sizeTiles, BiConsumer<Integer, Integer> onTileRepainted) {
        if (data == null || biomeMap == null || terrainMap == null || place == null || sizeTiles <= 0)
            return 0;
        int[] origin = plazaOrigin(place, sizeTiles);
        int tx0 = origin[0], tx1 = tx0 + sizeTiles - 1;
        int ty0 = origin[1], ty1 = ty0 + sizeTiles - 1 - plazaTopCut(sizeTiles); // round 370b: rows off the top
        long roadBit = roadBit(), playerRoadBit = playerRoadBit(), roadMask = roadMask();
        java.util.HashSet<Long> touched = new java.util.HashSet<>();
        int paved = 0, pavedOver = 0;
        for (int tx = tx0; tx <= tx1; tx++) {
            for (int ty = ty0; ty <= ty1; ty++) {
                if (tx < 0 || ty < 0 || tx >= width || ty >= height)
                    continue;
                // Round 370 (the user's plaza shots: a thick bottom edge on every one, the spire over the top): the
                // road pass's raw index (height - ty) draws a tile one row SOUTH of ty - the renderer reads
                // height - ty - 1 - so every plaza sat a tile low. The plaza is a square around its place, not a
                // line meeting a road end, so it takes the renderer's row.
                int rawY = height - ty - 1;
                long bits = biomeMap[tx][rawY];
                if ((bits & ~roadMask) == 0L || isWaterRaw(tx, rawY) || isBarrierRaw(tx, rawY))
                    continue; // water and the barrier stay (round 690: ocean's bit is on every tile - ask the owner)
                if ((bits & playerRoadBit) != 0 && terrainMap[tx][rawY] == 0)
                    continue;
                if ((bits & roadBit) != 0)
                    pavedOver++;
                biomeMap[tx][rawY] = (bits & ~roadBit) | playerRoadBit;
                terrainMap[tx][rawY] = 0;
                redrawMinimapTile(tx, rawY);
                updateFogOfWarPixmap(tx, rawY);
                touched.add((long) tx << 32 | (rawY & 0xffffffffL));
                paved++;
            }
        }
        lastRoadPavedOver = pavedOver;
        repaintAroundRoadTiles(touched, onTileRepainted);
        if (paved > 0)
            redrawMapIcon(place); // round 369: the plaza's minimap pixels had painted over the place's own icon
        return paved;
    }

    /** Round 369 (the user's minimap shots: "the new plazas are ... on top of the town icons"). A road or plaza tile
     *  repaints its minimap pixel, and a place's icon is baked into the same image - so the icon goes back on top.
     *  The image is saved with the icons baked in, so PlayerRoads calls this on every load too. */
    public void redrawMapIcon(PointOfInterest place) {
        if (biomeImage == null || place == null)
            return;
        Vector2 c = place.getCenter();
        int tx = (int) (c.x / data.tileSize), ty = (int) (c.y / data.tileSize);
        redrawPoiMarkers(tx, ty, tx, ty);
    }

    /** The chunk-texture patches for a set of changed road tiles and the 2-tile ring around each. */
    private void repaintAroundRoadTiles(java.util.Set<Long> touched, BiConsumer<Integer, Integer> onTileRepainted) {
        if (onTileRepainted == null || touched.isEmpty())
            return;
        java.util.HashSet<Long> refreshed = new java.util.HashSet<>();
        for (long key : touched) {
            int tx = (int) (key >> 32);
            int rawY = (int) (key & 0xffffffffL);
            int wy = height - rawY - 1;
            for (int nx = tx - 2; nx <= tx + 2; nx++) {
                if (nx < 0 || nx >= width)
                    continue;
                for (int ny = wy - 2; ny <= wy + 2; ny++) {
                    if (ny < 0 || ny >= height)
                        continue;
                    if (refreshed.add((long) nx << 32 | (ny & 0xffffffffL)))
                        onTileRepainted.accept(nx, ny);
                }
            }
        }
        reloadDoodadChunks(touched); // round 368
    }

    private int layRoad(List<PointOfInterest> waypoints, BiConsumer<Integer, Integer> onTileRepainted, boolean playerRoad) {
        if (data == null || biomeMap == null || terrainMap == null || waypoints == null || waypoints.size() < 2)
            return 0;
        long roadBit = roadBit();
        long playerRoadBit = playerRoadBit();
        long roadMask = roadMask();
        int pavedOver = 0, keptPlayerRoad = 0;
        java.util.HashSet<Long> touched = new java.util.HashSet<>();
        for (int seg = 0; seg + 1 < waypoints.size(); seg++) {
            if (roadLineCrossesBarrier(waypoints.get(seg), waypoints.get(seg + 1))) {
                // Round 294: no road through the barrier. connectCapturedTownByRoad() already routes around it; this
                // catches any other caller.
                System.out.println("[TFR-Barrier] road " + waypoints.get(seg).getDisplayName() + " -> "
                        + waypoints.get(seg + 1).getDisplayName() + " not built: it would cross the barrier");
                continue;
            }
            int startX = (int) waypoints.get(seg).getTilePosition(data.tileSize).x;
            int startY = (int) waypoints.get(seg).getTilePosition(data.tileSize).y;
            int x1 = (int) waypoints.get(seg + 1).getTilePosition(data.tileSize).x;
            int y1 = (int) waypoints.get(seg + 1).getTilePosition(data.tileSize).y;
            if (!forge.adventure.util.RoadNetwork.canonicalFirst(startX, startY, x1, y1)) {
                // Round 351: a pair is always walked from the same end - world-gen's and every later road's staircase
                // between two towns are then the same tiles, never two side by side.
                int swapX = startX, swapY = startY;
                startX = x1;
                startY = y1;
                x1 = swapX;
                y1 = swapY;
            }
            int dx = Math.abs(x1 - startX);
            int dy = Math.abs(y1 - startY);
            int sx = startX < x1 ? 1 : -1;
            int sy = startY < y1 ? 1 : -1;
            int err = dx - dy;
            int e2;
            for (int i = 0; i < 1000; i++) {
                if (!(startX < 0 || startY <= 0 || startX >= width || startY > height)) {
                    int rawY = height - startY;
                    long bits = biomeMap[startX][rawY];
                    // Round 346/346d (the user: "the AI also builds road, let's ensure their roads don't replace any
                    // player roads"): an old road - an AI capture's, or the player's own before the Capitol - leaves a
                    // player road tile exactly as it is, bits and terrain both; a player road paves the old one over.
                    if (!playerRoad && (bits & playerRoadBit) != 0) {
                        keptPlayerRoad++;
                    } else {
                    boolean wanted = playerRoad ? (bits & playerRoadBit) == 0 : (bits & roadMask) == 0;
                    if (wanted || terrainMap[startX][rawY] != 0) {
                        if (playerRoad) {
                            if ((bits & roadBit) != 0)
                                pavedOver++;
                            biomeMap[startX][rawY] = (bits & ~roadBit) | playerRoadBit;
                        } else {
                            biomeMap[startX][rawY] |= roadBit;
                        }
                        terrainMap[startX][rawY] = 0;
                        redrawMinimapTile(startX, rawY);
                        updateFogOfWarPixmap(startX, rawY);
                        touched.add((long) startX << 32 | (rawY & 0xffffffffL));
                    }
                    }
                }
                if (startX == x1 && startY == y1)
                    break;
                e2 = 2 * err;
                if (e2 > -dy) {
                    err = err - dy;
                    startX = startX + sx;
                } else if (e2 < dx) {
                    err = err + dx;
                    startY = startY + sy;
                }
            }
        }
        lastRoadPavedOver = pavedOver; // round 346
        if (keptPlayerRoad > 0)
            System.out.println("[TFR-Roads] an old road crossed " + keptPlayerRoad + " player road tile(s) and left them as they were");
        // Round 414: the new road's ends run up under its towns and a dead end below one goes (RoadNetwork rule 6).
        forge.adventure.util.RoadNetwork.tidyTownEnds(this, waypoints, touched);
        // Round 427: rule 7 around the new road - a pocket of ground it closed in with another road is paved.
        forge.adventure.util.RoadNetwork.fillRoadHoles(this, new java.util.HashSet<>(touched), touched);
        // Chunk-texture patches for every changed tile plus a 2-tile ring around it - a road
        // tile's neighbors blend against it, same neighbor-staleness reasoning as
        // repaintBiomeAroundTown()'s post-loop repaint.
        if (onTileRepainted != null && !touched.isEmpty()) {
            java.util.HashSet<Long> refreshed = new java.util.HashSet<>();
            for (long key : touched) {
                int tx = (int) (key >> 32);
                int rawY = (int) (key & 0xffffffffL);
                int wy = height - rawY - 1;
                for (int nx = tx - 2; nx <= tx + 2; nx++) {
                    if (nx < 0 || nx >= width)
                        continue;
                    for (int ny = wy - 2; ny <= wy + 2; ny++) {
                        if (ny < 0 || ny >= height)
                            continue;
                        if (refreshed.add((long) nx << 32 | (ny & 0xffffffffL)))
                            onTileRepainted.accept(nx, ny);
                    }
                }
            }
            reloadDoodadChunks(touched); // round 368
        }
        return touched.size();
    }

    public void repaintBiomeAroundTown(PointOfInterest point, String biomeName, int radius,
                                        BiConsumer<Integer, Integer> onTileRepainted,
                                        BiConsumer<Integer, Integer> onChunkNeedsReload) {
        if (point == null || data == null || biomeMap == null || terrainMap == null)
            return;
        List<BiomeData> biomes = data.GetBiomes();
        int biomeIndex = -1;
        for (int i = 0; i < biomes.size(); i++) {
            if (biomeName.equalsIgnoreCase(biomes.get(i).name)) {
                biomeIndex = i;
                break;
            }
        }
        if (biomeIndex < 0)
            return;
        BiomeData biome = biomes.get(biomeIndex);

        // Round 255 (user: "the center of the player terrain does not seem 100% center of the map ... it seems
        // off from the 5 surrounding cities"). A town's art is 48x48 or 64x64 and getPosition() is its bottom-left
        // corner, so painting a disc around it landed up to two tiles off the town it belongs to. Centre.
        int centerWorldX = (int) (point.getCenter().x / data.tileSize);
        int centerWorldY = (int) (point.getCenter().y / data.tileSize);
        int radiusSq = radius * radius;
        int mm = data.miniMapTileSize;
        // Roads are one extra bit past the last real biome (see the road-drawing pass in
        // generateNew()). Preserved across a repaint by carrying existingRoadBit forward into the
        // new biomeMap value below, instead of skipping the tile entirely (the old behavior) - a
        // skipped tile's ground never updates to match its repainted surroundings, which is what
        // let roads visibly trace a stale-biome border once a chunk rebuilt (see MOD_CHANGELOG.md).
        // Safe unlike a bit-preservation idea that regressed elsewhere this round (ocean): road's
        // own tileset has exactly one region (index 0, verified in world.json - no terrain/
        // structures entries), and a road tile's terrainMap is always exactly 0 (set unconditionally
        // by the road-drawing pass), so "draw the road texture" is road's only possible meaning at
        // that index - no shared-terrainMap misinterpretation risk the way ocean's multi-region
        // tileset had.
        long roadBit = roadMask(); // round 346: either road kind is preserved, neither is an owner
        // The blue-border fix, extended to PLAYER town captures (reported: the border was gone at
        // every AI color's territory but still present around the player's own captured towns).
        // Mechanism, same as claimWastelandRing()'s dual-bit write: a single-bit repainted tile
        // breaks its NEIGHBORS' waste layers' full-coverage checks in generateBiomeSprite(), which
        // promotes the first set bit - base/ocean, literal blue - to the base layer at the claim
        // edge. Keeping the waste bit underneath restores the symmetry. Only safe for "player"
        // over former waste specifically: player's terrain/structure table layout is an exact
        // colorless clone (1+2+7+7 regions, verified), so the kept waste layer decodes the
        // translated player-space terrainMap value coherently - an AI color's differently-sized
        // tables would misinterpret it, and AI captures get engulfed by their color's own dual-bit
        // expansion anyway (which is why the border never showed there).
        int colorlessIdx = -1;
        for (int i = 0; i < biomes.size(); i++)
            if ("waste".equalsIgnoreCase(biomes.get(i).name)) { colorlessIdx = i; break; }
        boolean keepWasteUnder = "player".equalsIgnoreCase(biomeName) && colorlessIdx >= 0;
        // Round 98 (user spec 2026-09-03): water bodies are never painted over. A water tile carries no
        // biome bit at all (highestBiome() then returns a negative index and translateStructure() passes
        // the tile through unchanged - straight into the new biome), or belongs to a biome named
        // ocean/water if the plane defines one.
        int oceanIdx = -1;
        for (int i = 0; i < biomes.size(); i++)
            if ("ocean".equalsIgnoreCase(biomes.get(i).name) || "water".equalsIgnoreCase(biomes.get(i).name)) { oceanIdx = i; break; }
        for (int wx = centerWorldX - radius; wx <= centerWorldX + radius; wx++) {
            if (wx < 0 || wx >= width)
                continue;
            int dx = wx - centerWorldX;
            for (int wy = centerWorldY - radius; wy <= centerWorldY + radius; wy++) {
                if (wy < 0 || wy >= height)
                    continue;
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;

                int rawY = height - wy - 1;
                long existingRoadBit = biomeMap[wx][rawY] & roadBit;

                int oldBiomeIndex = highestBiome(biomeMap[wx][rawY]); // read before overwriting below
                if ((biomeMap[wx][rawY] & ~roadBit) == 0L || oldBiomeIndex == oceanIdx)
                    continue; // round 98: water stays water
                if (isBarrierRaw(wx, rawY))
                    continue; // round 294: the barrier stays as world generation made it - a capture never converts it
                // Round 272, found by the claim-path trace: the SOURCE space is not always the owner's.
                // A tile daily expansion claimed carries the colour's bit over the wasteland's while its
                // value stays in WASTELAND numbering, so translating it out of the owner's tables read a
                // crater as green's water, a wasteland mountain as green's tree5 - and values 14..16,
                // which white/red/green cannot express at all, fell off the end of the table and came
                // back as 0, erasing the structure and its collision bit. Every town capture did this to
                // most of its own disc. Translate out of the space the value is actually in.
                boolean sourceIsWasteSpace = oldBiomeIndex == colorlessIdx // the wasteland's own land
                        || holdsWasteSpaceValue(oldBiomeIndex, wx, wy, biomeMap[wx][rawY]);
                int sourceBiomeIndex = sourceIsWasteSpace ? colorlessIdx : oldBiomeIndex;
                // The player's tables are an index-for-index clone of the wasteland's (2 terrain + 7 + 7,
                // same names in the same order - verified in world.json), so a wasteland-space value is
                // already a valid player-space value naming the same structure. Keeping it as-is, rather
                // than translating, is what makes "dual bit means wasteland space" true by construction
                // instead of true by luck - holdsWasteSpaceValue() relies on exactly that. It also stops
                // pickReplacement() re-rolling between the two identical tree/rock/mountain entries on
                // every capture, which shuffled the ground for no reason.
                boolean keepAsWasteSpace = keepWasteUnder && sourceIsWasteSpace;
                Integer newTerrain = keepAsWasteSpace ? terrainMap[wx][rawY]
                        : translateStructure(sourceBiomeIndex, biomeIndex, terrainMap[wx][rawY]);
                if (newTerrain == null)
                    continue;
                long wasteUnderBit = keepAsWasteSpace ? (1L << colorlessIdx) : 0L;
                biomeMap[wx][rawY] = existingRoadBit | wasteUnderBit | (1L << biomeIndex);
                terrainMap[wx][rawY] = newTerrain;

                redrawMinimapTile(wx, rawY); // real content (variants/structures/roads), not a flat stamp - see its comment
                updateFogOfWarPixmap(wx, rawY);
            }
        }
        // Chunk-texture patches deferred to after the loop, radius+2 to also catch every border
        // tile whose neighborhood changed - same neighbor-blend staleness fix as
        // claimWastelandRing()'s own post-loop repaint (see its comment): patching per tile
        // mid-loop drew each tile against half-repainted neighbors and never revisited it,
        // leaving the recolored disc visibly blocky until the player walked over it.
        if (onTileRepainted != null) {
            int repaintRadiusSq = (radius + 2) * (radius + 2);
            for (int wx = centerWorldX - radius - 2; wx <= centerWorldX + radius + 2; wx++) {
                if (wx < 0 || wx >= width)
                    continue;
                int dx = wx - centerWorldX;
                for (int wy = centerWorldY - radius - 2; wy <= centerWorldY + radius + 2; wy++) {
                    if (wy < 0 || wy >= height)
                        continue;
                    int dy = wy - centerWorldY;
                    if (dx * dx + dy * dy > repaintRadiusSq)
                        continue;
                    onTileRepainted.accept(wx, wy);
                }
            }
        }

        regenerateDoodadsInRadius(centerWorldX, centerWorldY, 0, radius, biome);

        if (onChunkNeedsReload != null) {
            int chunkSize = getChunkSize();
            int minChunkX = Math.floorDiv(centerWorldX - radius, chunkSize);
            int maxChunkX = Math.floorDiv(centerWorldX + radius, chunkSize);
            int minChunkY = Math.floorDiv(centerWorldY - radius, chunkSize);
            int maxChunkY = Math.floorDiv(centerWorldY + radius, chunkSize);
            for (int cx = minChunkX; cx <= maxChunkX; cx++)
                for (int cy = minChunkY; cy <= maxChunkY; cy++)
                    onChunkNeedsReload.accept(cx, cy);
        }

        // The per-tile drawPixmap loop above can partially paint over a nearby POI's own marker
        // icon on the minimap - markers are only ever baked in once (world-gen's own placement loop,
        // or the one-time post-sweep redrawAllPoiMarkers() call in generateNew()), never refreshed
        // for a live, mid-game repaint like this one until now. Confirmed via grep that
        // redrawAllPoiMarkers() previously had exactly one caller (the world-gen-time sweep) -
        // covering it here too fixes both an AI mage's capture (onMageArrived()) and the player's
        // own, since both go through this same method. Guarded the same way the loop above already
        // guards its own biomeImage use.
        if (biomeImage != null)
            redrawAllPoiMarkers();
    }

    /**
     * Territory Control (MOD_SCOPE.md #7): reassigns every tile belonging to the named color biome
     * to the "waste" (colorless) biome, EXCEPT within radiusTiles of keepCenter - the ownership half
     * of what used to also be a content-reskinning pass, before the spatially-aware placement
     * redesign (see MOD_CHANGELOG.md). Deliberately does NOT touch terrainMap: generateNew()'s
     * placement pass already computed every tile's content using colorless's own recipe wherever
     * it's farther than radiusTiles from this color's real castle (that's the whole point of the
     * redesign - content is native from the start, never reconstructed after the fact) - rewriting
     * it here via translateStructure() would misinterpret an already-colorless-shaped index as if
     * it were still this color's own, the same class of bug the ocean-bit regression was earlier
     * this session. Only `biomeMap`'s ownership bit, the minimap pixel, and fog-of-war need
     * touching here. Used once, right after normal generateNew() finishes (unlike
     * repaintBiomeAroundTown()'s live, mid-game single-town use, world-gen hasn't produced a live
     * WorldStage/WorldBackground yet, so onTileRepainted/onChunkNeedsReload are typically null here
     * - nothing needs a live-refresh callback before the scene has even loaded).
     * <p>
     * Deliberately scans the *entire* map rather than a precomputed bounding box: the original
     * per-biome painting loop in generateNew() tracks x/y as raw array indices, while this method
     * (like repaintBiomeAroundTown()) works in world/game tile coordinates via getBiome()'s own
     * height-y-1 flip - reusing that already-correct accessor sidesteps re-deriving the bounding
     * box's own flip conversion by hand, at the cost of a full-map scan. Acceptable for a one-time
     * post-generation pass (not a per-frame or even per-capture operation).
     */
    public void neutralizeTerritoryOutsideRadius(String colorBiomeName, Vector2 keepCenter, int radiusTiles,
                                                  BiConsumer<Integer, Integer> onTileRepainted,
                                                  BiConsumer<Integer, Integer> onChunkNeedsReload) {
        if (data == null || biomeMap == null || terrainMap == null)
            return;
        List<BiomeData> biomes = data.GetBiomes();
        int colorIndex = -1, colorlessIndex = -1;
        for (int i = 0; i < biomes.size(); i++) {
            if (colorBiomeName.equalsIgnoreCase(biomes.get(i).name))
                colorIndex = i;
            if ("waste".equalsIgnoreCase(biomes.get(i).name))
                colorlessIndex = i;
        }
        if (colorIndex < 0 || colorlessIndex < 0)
            return;

        int centerTileX = (int) (keepCenter.x / data.tileSize);
        int centerTileY = (int) (keepCenter.y / data.tileSize);
        int radiusSq = radiusTiles * radiusTiles;
        long roadBit = roadMask(); // round 346
        int mm = data.miniMapTileSize;
        int tilesReassigned = 0;

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        for (int wx = 0; wx < width; wx++) {
            for (int wy = 0; wy < height; wy++) {
                // Road-bit mask (2026-08-15 review finding): getBiome() is unmasked, and the road
                // pseudo-bit sits above every real biome index, so highestBiome() on a road tile
                // this color owns would return the road index, never colorIndex - the tile would
                // never qualify for reassignment below and would keep this color's ownership bit
                // forever. Same bug class already fixed in claimWastelandRing(); mask for
                // CLASSIFICATION only, same as there - the write below already preserves the road
                // bit itself via existingRoadBit.
                if (highestBiome(getBiome(wx, wy) & ~roadBit) != colorIndex)
                    continue;
                int dx = wx - centerTileX;
                int dy = wy - centerTileY;
                if (dx * dx + dy * dy <= radiusSq)
                    continue; // close enough to the castle - stays this color

                int rawY = height - wy - 1;
                long existingRoadBit = biomeMap[wx][rawY] & roadBit; // preserve roads, same as repaintBiomeAroundTown()
                biomeMap[wx][rawY] = existingRoadBit | (1L << colorlessIndex);
                tilesReassigned++;

                redrawMinimapTile(wx, rawY); // real content, not a flat stamp - see its comment
                updateFogOfWarPixmap(wx, rawY);

                if (onTileRepainted != null)
                    onTileRepainted.accept(wx, wy);
                minX = Math.min(minX, wx); maxX = Math.max(maxX, wx);
                minY = Math.min(minY, wy); maxY = Math.max(maxY, wy);
            }
        }
        System.out.println("[TerritoryControl] " + colorBiomeName + ": " + tilesReassigned + " tile(s) reassigned to colorless outside radius " + radiusTiles);

        if (onChunkNeedsReload != null && minX <= maxX) {
            int chunkSize = getChunkSize();
            int minChunkX = Math.floorDiv(minX, chunkSize);
            int maxChunkX = Math.floorDiv(maxX, chunkSize);
            int minChunkY = Math.floorDiv(minY, chunkSize);
            int maxChunkY = Math.floorDiv(maxY, chunkSize);
            for (int cx = minChunkX; cx <= maxChunkX; cx++)
                for (int cy = minChunkY; cy <= maxChunkY; cy++)
                    onChunkNeedsReload.accept(cx, cy);
        }
    }

    /**
     * Territory Control (MOD_SCOPE.md #7) expansion, weighted-pull model (2026-08-08 redesign per
     * user: "if two borders meet, the one closer to that color's capitol overrides the other...
     * take into account distance from Castle, Capitol and nearby towns"). Claims tiles in the
     * annulus [innerRadiusTiles, outerRadiusTiles] around center for the named color.
     * <p>
     * allPullSources: every faction's influence sources, keyed by color name plus "player". Each
     * source is {tileX, tileY, weightMultiplier, hardProtectRadiusTiles}. A faction's PULL on a
     * tile is min over its sources of dist*weight - lower is stronger, so a castle (weight 1.0)
     * projects further than a captured town (1.3), and a forward capital/town bends the border
     * outward around itself. Rules per tile:
     * <ul>
     * <li>WASTELAND tile: claimed if no rival's pull is strictly stronger than mine (ties: first
     * claimer this tick keeps it, same as the old Voronoi).</li>
     * <li>Tile owned by another faction (an AI color or the player): TAKEN OVER only if my pull is
     * strictly stronger than the owner's - borders are contested, not first-come-forever. Both
     * sides compute identical pulls, so ownership converges (no daily flip-flop): the stronger
     * side takes the tile once and the weaker side can never take it back unless the sources
     * themselves change (a town changes hands, a capital falls...).</li>
     * <li>Hard protection: a tile within ANY rival source's hardProtectRadius is never touched -
     * castle keeps stay whole, and every town (AI or player) keeps at least the inner HALF of its
     * current territory radius (the "towns can lose up to 50% of their ground" user rule).</li>
     * <li>base/ocean and anything not in allPullSources stays untouchable, as ever.</li>
     * </ul>
     * The player's old special-cases are gone: Spawn no longer projects any protection (the
     * central-teleporter bubble is deliberately claimable now, per user), and player towns follow
     * the exact same pull + 50%-hard-protection rules as AI towns.
     * <p>
     * Called every in-game day a color's territory grows (unlike neutralizeTerritoryOutsideRadius(),
     * a one-time world-gen-time sweep) - scoped to a bounding box around center, not a full-map scan.
     */
    public int claimWastelandRing(String colorBiomeName, Vector2 center,
                                    Map<String, List<float[]>> allPullSources,
                                    int innerRadiusTiles, int outerRadiusTiles,
                                    BiConsumer<Integer, Integer> onTileRepainted,
                                    BiConsumer<Integer, Integer> onChunkNeedsReload) {
        return claimWastelandRing(colorBiomeName, center, allPullSources, innerRadiusTiles,
                outerRadiusTiles, onTileRepainted, onChunkNeedsReload, null);
    }

    // [TFR-ClaimPerf] counters, round 191. colorClaim + townGrowth are what is left of the daily
    // territory cost after round 190 batched the minimap rebake away, and they are the half that
    // GROWS: 48ms/68ms early against 138ms/133ms over the last 100 days of the 441-day run.
    //
    // The per-tile work here splits sharply. Everything before the pull loops is a couple of array
    // reads; the two pull loops are O(mySources + rivalFlat) EACH TILE. So the cost is
    // (contested tiles) x (source count), and these counters separate those two factors instead of
    // leaving it to be guessed - round 190 is the standing reminder of how that goes, where four
    // confidently-named suspects all measured 0.0ms. Read and reset by TerritoryControl each day.
    public static long claimTilesVisited, claimTilesAlreadyMine, claimTilesUntouchable, claimTilesContested;
    // Round 654: tiles a ring won but could not reach - no land of the claimant's touches them (behind the barrier).
    public static long claimTilesCutOff;
    public static long claimSourceComparisons;

    // outClaimedTiles (2026-08-13 FoW fix): lets the player-Capitol expansion reveal exactly the
    // ground it actually claimed rather than the whole geometric radius disc (which included
    // ocean and rival-owned land, inflating the fully-explored counter far past what was really
    // owned or seen - the "map fully explored fired too early" bug). Packed with packTile(wx, wy)
    // in WORLD coordinates, same encoding the repaint dedup below already uses. Null = don't
    // collect (AI colors never reveal, so they pass null via the delegate above).
    public int claimWastelandRing(String colorBiomeName, Vector2 center,
                                    Map<String, List<float[]>> allPullSources,
                                    int innerRadiusTiles, int outerRadiusTiles,
                                    BiConsumer<Integer, Integer> onTileRepainted,
                                    BiConsumer<Integer, Integer> onChunkNeedsReload,
                                    Set<Long> outClaimedTiles) {
        if (data == null || biomeMap == null || terrainMap == null)
            return 0;
        List<BiomeData> biomes = data.GetBiomes();
        int colorIndex = -1, colorlessIndex = -1;
        // Every biome index that can appear as a CONTESTABLE owner, mapped to its pull-source key
        // in allPullSources ("white".."green" plus "player"). Anything else (base/ocean) stays
        // untouchable.
        Map<Integer, String> contestableOwners = new HashMap<>();
        for (int i = 0; i < biomes.size(); i++) {
            String biomeName = biomes.get(i).name;
            if (colorBiomeName.equalsIgnoreCase(biomeName))
                colorIndex = i;
            if ("waste".equalsIgnoreCase(biomeName))
                colorlessIndex = i;
            if (biomeName != null && allPullSources.containsKey(biomeName.toLowerCase()))
                contestableOwners.put(i, biomeName.toLowerCase());
        }
        if (colorIndex < 0 || colorlessIndex < 0)
            return 0;
        List<float[]> mySources = allPullSources.get(colorBiomeName.toLowerCase());
        if (mySources == null || mySources.isEmpty())
            return 0; // no sources -> no pull -> nothing to claim with
        BiomeData colorBiome = biomes.get(colorIndex);
        BiomeData colorlessBiome = biomes.get(colorlessIndex);
        // The geometry the structure-position formula runs in must match the scale the redirect
        // WFC pattern was BUILT at (getOrBuildColorlessRedirectStructures()): each AI color's
        // pattern is built at that color's own biome extent, but "player" claims (town expansion)
        // use COLORLESS's extent instead - player towns live in the central waste region, which
        // colorless's own extent covers, while the player biome's own tiny spawn-centered extent
        // wouldn't (a pattern queried outside its build extent returns no structures at all).
        boolean playerClaim = "player".equalsIgnoreCase(colorBiomeName);
        BiomeData structureGeometryBiome = playerClaim ? colorlessBiome : colorBiome;
        int colorBiomeXStart = (int) Math.round(structureGeometryBiome.startPointX * (double) width);
        int colorBiomeYStart = (int) Math.round(structureGeometryBiome.startPointY * (double) height);
        int colorBiomeWidth = (int) Math.round(structureGeometryBiome.width * (double) width);
        int colorBiomeHeight = (int) Math.round(structureGeometryBiome.height * (double) height);
        // Same per-color clone of colorless's structures[] that generateNew()'s Pass B redirects
        // outside-castle-radius tiles to (MOD_SCOPE.md #7) - every tile this method claims starts
        // out wasteland by definition (the claim condition below requires highestBiome == colorless),
        // so it always needs this redirect content, never colorBiome's own real structures[] (those
        // are reserved for the small kept circle around the castle, which daily expansion never
        // touches - it only grows outward from the edge of what's already claimed).
        // Non-blocking lookup - this method runs on the game's main/render thread every time the day
        // counter advances, and building a fresh WFC pattern is a genuinely heavy computation; a
        // blocking wait here is exactly what caused a real, reported freeze the first time a color's
        // pattern was needed on a loaded save (generateNew() never runs for a loaded save, so nothing
        // had pre-built it). If not ready yet, this call still claims the tiles with correct ground/
        // collision, just without decorative structures - a background build is already in flight (see
        // getColorlessRedirectStructuresIfReady()) and every later call, including tomorrow's for the
        // next ring outward, will find it cached.
        BiomeStructureData[] redirectStructures = getColorlessRedirectStructuresIfReady(colorBiomeName);
        if (redirectStructures == null)
            System.out.println("[TerritoryControl] " + colorBiomeName + ": redirect structure pattern still building in the background, claiming this ring with plain ground for now");
        int tilesClaimed = 0, tilesWithStructure = 0;

        int centerTileX = (int) (center.x / data.tileSize);
        int centerTileY = (int) (center.y / data.tileSize);
        int innerRadiusSq = innerRadiusTiles * innerRadiusTiles;
        int outerRadiusSq = outerRadiusTiles * outerRadiusTiles;
        long roadBit = roadMask(); // round 346
        int mm = data.miniMapTileSize;

        // Flatten the rival sources once (skipping my own color's list - those are mySources).
        // Each becomes {tileX, tileY, weightSquared, hardProtectRadiusSquared, ownerOrdinal} with
        // ownerOrdinal indexing rivalKeys, so the per-tile loop below can track the owner's pull
        // and the best rival pull in a single pass.
        List<String> rivalKeys = new ArrayList<>();
        List<float[]> rivalFlat = new ArrayList<>();
        for (Map.Entry<String, List<float[]>> entry : allPullSources.entrySet()) {
            if (entry.getKey().equalsIgnoreCase(colorBiomeName))
                continue;
            int ordinal = rivalKeys.size();
            rivalKeys.add(entry.getKey());
            for (float[] source : entry.getValue())
                rivalFlat.add(new float[]{source[0], source[1], source[2] * source[2], source[3] * source[3], ordinal});
        }

        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;
        // Tiles this call actually claims (passed the geometric AND nearest-anchor checks below) -
        // regenerateDoodadsInRadius() used to independently re-derive "which tiles belong to this
        // color" using only the geometric annulus, silently ignoring the nearest-anchor check this
        // loop applies - so a tile losing that check to a nearer rival (another AI castle, or a
        // player town) still got this color's doodads placed on it, while ground ownership correctly
        // stayed with the rival (or colorless). A real, reported bug: doodads visibly spread into a
        // chord-shaped section of the circle - exactly the shape a straight Voronoi boundary between
        // two anchors would cut - while the ground there never changed color. Collecting the actual
        // claimed set here and handing it directly to doodad placement (see below) means there's only
        // ever one definition of "does this color own this tile," not two that can drift apart.
        Set<Long> claimedTiles = new HashSet<>();
        // Round 654: what claimOneTile() needs and counts, so the scan below and the flood after it claim the same way.
        ClaimRun run = new ClaimRun(roadBit, colorIndex, colorlessIndex, colorBiome, colorlessBiome, redirectStructures,
                colorBiomeXStart, colorBiomeYStart, colorBiomeWidth, colorBiomeHeight, claimedTiles);
        Set<Long> waiting = new HashSet<>();
        // Per-column analytic y-range (2026-08-25 perf fix: "freeze at the end of every day, gets
        // worse the longer a playthrough runs"). This loop used to scan the FULL (2*outerRadiusTiles
        // +1)^2 bounding box and reject non-ring tiles one at a time via the distSq check below -
        // O(outerRadiusTiles^2) despite the surrounding comments' claim that only the new ring is
        // scanned. outerRadiusTiles is a color's/town's live territory radius, which grows toward a
        // 450-tile cap essentially never reached in a normal session (observed climbing 21->107,
        // >5x, over one 13-week playtest, i.e. >25x more wasted iteration by the end) - and this
        // method runs synchronously on the render thread every day a color/town/Capitol expands, so
        // that growing cost was paid as a direct, worsening frame stall at every day-rollover.
        // For each column (dx), the valid y-range is the row-solve of x^2+y^2<=outerRadiusSq (and,
        // for the annulus case where |dx| is small enough to also be inside the inner circle, MINUS
        // the row-solve of x^2+y^2<innerRadiusSq, splitting the column into two segments straddling
        // the inner hole). Iterating only those segments turns the per-call cost into O(ring area)
        // instead of O(bounding box area) - cheap even as the radius grows into the hundreds. The
        // original distSq check is kept as a defensive no-op safety net, not load-bearing for
        // correctness of which tiles get visited anymore.
        for (int wx = Math.max(0, centerTileX - outerRadiusTiles); wx <= Math.min(width - 1, centerTileX + outerRadiusTiles); wx++) {
            int dx = wx - centerTileX;
            int dxSq = dx * dx;
            if (dxSq > outerRadiusSq)
                continue; // column doesn't intersect the outer circle at all
            int outerY = (int) Math.floor(Math.sqrt((double) (outerRadiusSq - dxSq)));
            int segStart1 = centerTileY - outerY, segEnd1 = centerTileY + outerY;
            int segStart2 = 1, segEnd2 = 0; // sentinel: empty (segStart2 > segEnd2) unless overwritten below
            if (dxSq < innerRadiusSq) {
                // this column also punches through the inner circle - split into two segments
                int innerY = (int) Math.ceil(Math.sqrt((double) (innerRadiusSq - dxSq)));
                segEnd1 = centerTileY - innerY;
                segStart2 = centerTileY + innerY;
                segEnd2 = centerTileY + outerY;
            }
            for (int seg = 0; seg < 2; seg++) {
                int segStart = seg == 0 ? segStart1 : segStart2;
                int segEnd = seg == 0 ? segEnd1 : segEnd2;
            for (int wy = Math.max(0, segStart); wy <= Math.min(height - 1, segEnd); wy++) {
                int dy = wy - centerTileY;
                int distSq = dx * dx + dy * dy;
                if (distSq > outerRadiusSq || distSq < innerRadiusSq)
                    continue;
                // Road bit masked OFF for ownership classification (2026-08-15 FoW fix): a road
                // tile's highestBiome() is the road pseudo-index (one above every real biome), so
                // roads always fell through the "non-faction biome - untouchable" gate below and
                // were NEVER claimed - meaning they never received the player bit, so
                // isPersistentlyRevealed() kept them at FoW stage 2 (hazed) forever inside
                // otherwise fully-revealed player territory (user report: hazed road strips and
                // hazed rings around neutral towns' own world-gen 3x3 road stamps). Masking lets
                // the tile contest by its UNDERLYING owner; the road bit itself is preserved on
                // the claim write (isRoadTile branch below), so rendering and the road-vs-offroad
                // speed logic still see a road.
                claimTilesVisited++;
                if (isBarrierRaw(wx, height - wy - 1)) {
                    // Round 294 (user: "The Player and AI should not 'convert' the barrier, it should remain as it is
                    // on world gen"): untouchable, like water - nobody's ground, whoever's circle passes over it.
                    claimTilesUntouchable++;
                    continue;
                }
                long rawBiomeBits = getBiome(wx, wy);
                boolean isRoadTile = (rawBiomeBits & roadBit) != 0;
                int ownerIndex = highestBiome(rawBiomeBits & ~roadBit);
                if (ownerIndex == colorIndex) {
                    claimTilesAlreadyMine++;
                    continue; // already mine
                }
                boolean isWasteland = ownerIndex == colorlessIndex;
                String ownerKey = isWasteland ? null : contestableOwners.get(ownerIndex);
                if (!isWasteland && ownerKey == null) {
                    claimTilesUntouchable++;
                    continue; // base/ocean or some non-faction biome - untouchable
                }
                // Reaching here is the EXPENSIVE case: the two pull loops below are
                // O(mySources + rivalFlat) per tile, and everything above is a couple of array
                // reads. Round 191 counts these separately so the next log says whether the cost
                // is tile count or source count - which decides whether the fix is fewer tiles or
                // a spatial index over the sources. See [TFR-ClaimPerf].
                claimTilesContested++;

                // My pull: min over my sources of distSq*weightSq (monotonic in dist*weight). This
                // one genuinely needs the true minimum - it is the threshold the rival scan below
                // tests against - so it keeps scanning all of mySources (one owner's list, far
                // shorter than the flattened rivals). Round 193: the counter now measures ACTUAL
                // comparisons rather than assuming every rival is visited, so the log shows what
                // the short-circuit below really saves.
                claimSourceComparisons += mySources.size();
                float myPullSq = Float.MAX_VALUE;
                for (float[] source : mySources) {
                    float sdx = wx - source[0], sdy = wy - source[1];
                    float pull = (sdx * sdx + sdy * sdy) * source[2] * source[2];
                    if (pull < myPullSq)
                        myPullSq = pull;
                }
                // Rivals: hard protection, the owner's pull, and the best rival pull, one pass.
                // Round 193: this scan SHORT-CIRCUITS. It used to compute the exact minimum pull
                // over EVERY rival (and separately over the owner's own sources) before reaching a
                // decision that only ever asks "did anything beat me?" - and [TFR-ClaimPerf]
                // measured that as 21.5 MILLION distance computations per in-game day (73,766
                // contested tiles x ~291 sources each), i.e. essentially all of the remaining daily
                // territory cost after round 190.
                //
                // EXACT, not an approximation. Every early exit below reaches the same `continue`
                // the original did, and the three original outcomes map one-for-one:
                //   - hard protection: unchanged, still `continue`.
                //   - wasteland tile: the original skipped iff min(allRivalPulls) < myPullSq, which
                //     is true iff ANY rival pull < myPullSq - so the first such rival settles it and
                //     the true minimum is never needed.
                //   - owned tile: the original skipped iff myPullSq >= min(ownerPulls), i.e. iff ANY
                //     of the OWNER's own sources is at or under myPullSq. A non-owner rival's pull
                //     never entered this branch at all, so it is not consulted here either.
                // Falling out of the loop with no exit means nothing beat us - exactly the original
                // claim condition. bestRivalPullSq/ownerPullSq were used nowhere else, so no caller
                // loses information.
                //
                // The win comes from the shape of the data: most contested tiles are LOST (a bracket
                // claims a few hundred tiles out of tens of thousands contested), and a losing tile
                // now stops at the first rival that beats it instead of scanning all ~291.
                boolean loses = false;
                int ownerOrdinal = ownerKey == null ? -1 : rivalKeys.indexOf(ownerKey);
                for (float[] rival : rivalFlat) {
                    float rdx = wx - rival[0], rdy = wy - rival[1];
                    float rDistSq = rdx * rdx + rdy * rdy;
                    claimSourceComparisons++;
                    if (rival[3] > 0 && rDistSq <= rival[3]) {
                        loses = true; // inside a castle keep or a town's inner-half - inviolable
                        break;
                    }
                    float pull = rDistSq * rival[2];
                    if (isWasteland) {
                        if (pull < myPullSq) {
                            loses = true; // a strictly stronger rival will claim this on its own tick
                            break;
                        }
                    } else if ((int) rival[4] == ownerOrdinal && pull <= myPullSq) {
                        loses = true; // takeover needs a STRICTLY stronger pull than the current owner
                        break;
                    }
                }
                if (loses)
                    continue;

                // Round 654 (the user, of the History map: green and blue "spread across/under the mountains to take
                // territory that was not really close to them" - "it should not spread under/over the mountains, that
                // should form a natural/impenetrable barrier"): territory is CONTIGUOUS. A tile this ring wins is claimed
                // only when it touches (4 ways) land the claimant already holds; the barrier and water are never anybody's,
                // so a claim has to go round a mountain range instead of jumping it. A won tile that touches nothing yet
                // waits: the flood after this loop takes it as soon as a neighbour is claimed - which is what lets a ring
                // close round the end of a range and fill the far side the same day.
                // The claim's own center seeds it (distSq <= 4): a Capitol's first ring starts from ground that may not
                // be painted the player's yet.
                if (distSq > 4 && !touchesOwner(wx, wy, colorIndex, roadBit)) {
                    waiting.add(packTile(wx, wy));
                    continue;
                }
                claimOneTile(run, wx, wy, isRoadTile);
            }
            }
        }
        // Round 654: the flood - each claimed tile hands the claim on to its waiting neighbours.
        java.util.ArrayDeque<Long> frontier = new java.util.ArrayDeque<>(run.order);
        while (!frontier.isEmpty() && !waiting.isEmpty()) {
            long packed = frontier.poll();
            int tx = (int) (packed >> 32), ty = (int) packed;
            for (int[] step : FOUR_WAYS) {
                long next = packTile(tx + step[0], ty + step[1]);
                if (!waiting.remove(next))
                    continue;
                int nx = tx + step[0], ny = ty + step[1];
                claimOneTile(run, nx, ny, (getBiome(nx, ny) & roadBit) != 0);
                frontier.add(next);
            }
        }
        claimTilesCutOff += waiting.size();
        tilesClaimed = run.tilesClaimed;
        tilesWithStructure = run.tilesWithStructure;
        minX = run.minX; maxX = run.maxX; minY = run.minY; maxY = run.maxY;
        // Repaint the live chunk textures only AFTER every tile's biomeMap/terrainMap write is
        // final - NOT per tile inside the loop above (the old behavior). generateBiomeSprite()
        // blends each tile against its 8 neighbors' current bits, so a mid-loop patch drew each
        // tile as if its not-yet-claimed east/south neighbors were still wasteland (edge pieces on
        // those sides), and a tile already patched never got re-patched when the loop then claimed
        // its neighbors - leaving the whole ring a grid of stale, hard-edged "islands" (reported:
        // "blocky/chunky creep... resolves when you walk over it" - walking re-patches the local
        // neighborhood with final state, which is exactly why it self-healed). Each claimed tile
        // AND its 8 neighbors get patched (deduped) - border tiles just OUTSIDE the claim also
        // re-blend, since their neighborhoods changed too.
        // Round 336: the ring re-rolled structures on the tiles it claimed, and a tree can land under a place's icon -
        // sweep the places the ring touched, and repaint what the sweep emptied along with the ring itself.
        Set<Long> sweptClear = new HashSet<>();
        if (!claimedTiles.isEmpty()) {
            clearObstaclesAroundPlaces(claimedTiles, sweptClear, false);
            for (long packed : sweptClear)
                redrawMinimapTile((int) (packed >> 32), height - 1 - (int) packed);
        }
        if (onTileRepainted != null && (!claimedTiles.isEmpty() || !sweptClear.isEmpty())) {
            Set<Long> tilesToRepaint = new HashSet<>();
            Set<Long> touched = new HashSet<>(claimedTiles);
            touched.addAll(sweptClear);
            for (long packed : touched) {
                int tx = (int) (packed >> 32);
                int ty = (int) packed;
                for (int nx = -1; nx <= 1; nx++)
                    for (int ny = -1; ny <= 1; ny++)
                        tilesToRepaint.add(packTile(tx + nx, ty + ny));
            }
            for (long packed : tilesToRepaint)
                onTileRepainted.accept((int) (packed >> 32), (int) packed);
        }
        if (tilesClaimed > 0) {
            System.out.println("[TerritoryControl] " + colorBiomeName + ": daily expansion claimed "
                    + tilesClaimed + " tile(s), " + tilesWithStructure + " with a structure");
            // Same reasoning as repaintBiomeAroundTown()'s own call: the per-tile minimap redraws
            // above can paint over a nearby POI's marker icon (markers are baked pixels, not
            // separate actors) - daily expansion sweeps across town markers as it grows, which
            // was clipping them out of the minimap a few pixels per day. Rect-scoped (2026-08-26
            // perf fix): only markers inside this ring's own repainted bounding box could have
            // been clipped, so only those get restored - the old full-map redraw here ran for
            // every one of 2000+ POIs, once per owner per day, and was the single largest
            // component of the reported day-end freeze. 5-tile margin: the widest marker (32px,
            // Capitol/castle) half-extends 16px from its POI's center, and at miniMapTileSize=4
            // one WORLD tile is 4 minimap pixels, so 16px = 4 tiles of reach - plus one spare.
            if (biomeImage != null && minX <= maxX)
                redrawPoiMarkers(minX - 5, minY - 5, maxX + 5, maxY + 5);
        }

        regenerateDoodadsInRadius(centerTileX, centerTileY, innerRadiusTiles, outerRadiusTiles, colorBiome, claimedTiles);

        if (onChunkNeedsReload != null && minX <= maxX) {
            int chunkSize = getChunkSize();
            int minChunkX = Math.floorDiv(minX, chunkSize);
            int maxChunkX = Math.floorDiv(maxX, chunkSize);
            int minChunkY = Math.floorDiv(minY, chunkSize);
            int maxChunkY = Math.floorDiv(maxY, chunkSize);
            for (int cx = minChunkX; cx <= maxChunkX; cx++)
                for (int cy = minChunkY; cy <= maxChunkY; cy++)
                    onChunkNeedsReload.accept(cx, cy);
        }
        if (outClaimedTiles != null)
            outClaimedTiles.addAll(claimedTiles);
        return tilesClaimed;
    }

    /**
     * Removes mapObjectIds doodad entries (rocks/flowers/etc, placed via BiomeData.spriteNames)
     * within the annulus between innerRadiusTiles and outerRadiusTiles, then re-places new ones
     * using the target biome's own spriteNames list. Simplified vs. the original world-gen
     * placement loop: density-only, no noise-region (startArea/endArea) gating - reasonable for a
     * small localized patch, not worth threading through the world-gen noise field for.
     * <p>
     * innerRadiusTiles exists for Territory Control's expansion mechanic (MOD_SCOPE.md #7): a
     * repeated, growing-radius claim needs to touch only the *new* ring each time, not re-clear
     * and re-randomize every doodad in the whole already-claimed interior on every tick (which
     * would visibly reshuffle settled territory's scenery every in-game day). Pass 0 for the
     * original single-circle behavior (repaintBiomeAroundTown()'s own use).
     *
     * BiomeSpriteData.density values (e.g. "Stone" at 0.01) are tuned for full world-gen, where
     * the map is thousands of tiles - over a radius-10 patch (~300 tiles) that same density only
     * yields ~3 doodads, easy to miss entirely. DOODAD_DENSITY_MULTIPLIER boosts density for just
     * this localized-repaint path so a recolored patch reads as visibly decorated, without
     * touching the shared density value world-gen itself still uses.
     */
    // Round 331 (the user, at Green after the territory grew: "there are a LOT of doodads on the edge that grew, is
    // that correct"): it was, and it was 5x. The boost was tuned for the stock lists, where a repainted ring came out
    // bare; rounds 303/309 re-tuned every density for the HD scatter (world generation and the one-time re-scatter
    // both place at 1x), so the same boost turned every growth ring into a dense band of bushes and flowers. A ring
    // now takes the land's own density - a grown edge looks like the land around it. DOODAD_SET 331 re-scatters the
    // saves that already have the bands.
    private static final float DOODAD_DENSITY_MULTIPLIER = 1f;

    // Round 654: the state one claimWastelandRing() call shares between its scan and its flood.
    private static final class ClaimRun {
        final long roadBit;
        final int colorIndex, colorlessIndex, xStart, yStart, width, height;
        final BiomeData colorBiome, colorlessBiome;
        final BiomeStructureData[] redirectStructures;
        final Set<Long> claimedTiles;
        final List<Long> order = new ArrayList<>();
        int tilesClaimed, tilesWithStructure;
        int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE, minY = Integer.MAX_VALUE, maxY = Integer.MIN_VALUE;

        ClaimRun(long roadBit, int colorIndex, int colorlessIndex, BiomeData colorBiome, BiomeData colorlessBiome,
                 BiomeStructureData[] redirectStructures, int xStart, int yStart, int width, int height,
                 Set<Long> claimedTiles) {
            this.roadBit = roadBit;
            this.colorIndex = colorIndex;
            this.colorlessIndex = colorlessIndex;
            this.colorBiome = colorBiome;
            this.colorlessBiome = colorlessBiome;
            this.redirectStructures = redirectStructures;
            this.xStart = xStart;
            this.yStart = yStart;
            this.width = width;
            this.height = height;
            this.claimedTiles = claimedTiles;
        }
    }

    private static final int[][] FOUR_WAYS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** Round 654: does any of the four tiles beside this one (world coordinates, y up) belong to this biome? */
    private boolean touchesOwner(int wx, int wy, int ownerIndex, long roadBit) {
        for (int[] step : FOUR_WAYS) {
            int nx = wx + step[0], ny = wy + step[1];
            if (nx < 0 || ny < 0 || nx >= width || ny >= height)
                continue;
            if (highestBiome(getBiome(nx, ny) & ~roadBit) == ownerIndex)
                return true;
        }
        return false;
    }

    /** One tile of a claimWastelandRing() claim - moved out of its loop in round 654 so the flood can claim the same way. */
    private void claimOneTile(ClaimRun r, int wx, int wy, boolean isRoadTile) {
        int rawY = height - wy - 1;
        long existingRoadBit = biomeMap[wx][rawY] & r.roadBit; // preserve roads, same as repaintBiomeAroundTown()
        if (isRoadTile) {
            // Ownership-bits-only claim for road tiles (2026-08-15 FoW fix, see the
            // classification comment above): flip the owner bits so the player bit (and
            // AI colors' own bits, same code path) actually lands on roads, but leave
            // EVERYTHING else about a road tile alone - terrainMap stays 0 (the invariant
            // the road-drawing passes set and rely on), no structure/doodad generation
            // (skipped via not joining claimedTiles), and no redrawMinimapTile (the
            // minimap's road pixel must stay a road pixel). updateFogOfWarPixmap still
            // runs so the tile's fog stage updates immediately.
            biomeMap[wx][rawY] = existingRoadBit | (1L << r.colorlessIndex) | (1L << r.colorIndex);
            r.tilesClaimed++;
            r.order.add(packTile(wx, wy));
            updateFogOfWarPixmap(wx, rawY);
            r.minX = Math.min(r.minX, wx); r.maxX = Math.max(r.maxX, wx);
            r.minY = Math.min(r.minY, wy); r.maxY = Math.max(r.maxY, wy);
            return;
        }
        // The colorless bit is KEPT underneath the color's own bit (unlike repaintBiome-
        // AroundTown()'s single-bit overwrite) - this is the actual fix for the long-
        // standing "blue border" artifact at expansion boundaries and along roads.
        // Mechanism, derived from generateBiomeSprite() directly: the renderer draws every
        // set bit's layer bottom-up, needs at least one full-coverage base layer, and if
        // none qualifies it promotes the FIRST set bit - which is base/ocean, literal blue
        // water - to full. A single-bit claimed tile breaks its NEIGHBORS' waste layers'
        // full-neighborhood checks (and road tiles, skipped by this loop entirely, keep
        // ocean|waste|road while everything around them loses waste), so wherever a nearby
        // tile's own base coverage failed, ocean got promoted and rendered as blue flanks.
        // Keeping waste underneath restores neighbor-bit symmetry: the waste layer renders
        // as a genuine full base under the color's edge pieces - the exact multi-bit
        // blending mechanism stock world-gen boundaries already rely on - so ocean never
        // gets promoted, and the claim edge reads as a soft transition instead of a hard
        // cut. Ownership is unaffected: highestBiome() still reports the color, since every
        // AI color's biome index is above colorless's (world.json order: base, colorless,
        // then the 5 colors, then player). The ocean bit itself stays dropped - re-adding
        // THAT was the reverted checkerboard regression (see MOD_CHANGELOG.md's ocean-bit
        // entry); this keeps a bit whose own terrain table matches the tile's
        // colorless-recipe terrain values exactly (redirectStructures ARE colorless
        // clones), so there's no shared-terrainMap misinterpretation risk.
        biomeMap[wx][rawY] = existingRoadBit | (1L << r.colorlessIndex) | (1L << r.colorIndex);

        // Native computation, not a reskin - mirrors generateNew()'s Pass B exactly (same
        // terrain-variant noise formula/seed via getTerritoryNoise(), same structure-position
        // formula, using this color's own colorBiomeXStart/YStart/Width/Height since
        // redirectStructures' WFC pattern was built at that same scale) so a tile claimed by
        // daily expansion comes out exactly as dense/varied as one claimed at world-gen time.
        // translateStructure() (reskinning whatever single structure wasteland's own WFC
        // pattern had already placed at this spot, 1:1) could only preserve or drop existing
        // density, never add it the way native computation can - this was the actual root
        // cause of "black skips an area with the fill" / "white looks flat on the minimap
        // where it spreads": daily expansion still had the exact density cap Pass B was built
        // to eliminate for the initial circle, just never extended to it (MOD_SCOPE.md #7).
        int terrainCounter = 1;
        terrainMap[wx][rawY] = 0;
        if (r.colorlessBiome.terrain != null) {
            for (BiomeTerrainData terrain : r.colorlessBiome.terrain) {
                float terrainNoise = ((float) getTerritoryNoise().eval(wx / (float) width * (data.noiseZoomBiome * terrain.resolution), rawY / (float) height * (data.noiseZoomBiome * terrain.resolution)) + 1) / 2;
                if (terrainNoise >= terrain.min && terrainNoise <= terrain.max) {
                    terrainMap[wx][rawY] = terrainCounter;
                }
                terrainCounter++;
            }
        }
        if (r.colorBiome.collision)
            terrainMap[wx][rawY] |= collisionBit;
        if (r.redirectStructures != null) {
            for (BiomeStructureData structureData : r.redirectStructures) {
                BiomeStructure structure = getOrBuildNativePattern(structureData, r.width, r.height);
                int structureXStart = wx - (r.xStart - r.width / 2) - (int) ((structureData.x * r.width) - (structureData.width * r.width / 2));
                int structureYStart = rawY - (r.yStart - r.height / 2) - (int) ((structureData.y * r.height) - (structureData.height * r.height / 2));

                int structureIndex = structure.objectID(structureXStart, structureYStart);
                if (structureIndex >= 0) {
                    terrainMap[wx][rawY] = terrainCounter + structureIndex;
                    if (structure.collision(structureXStart, structureYStart))
                        terrainMap[wx][rawY] |= collisionBit;
                    terrainMap[wx][rawY] |= isStructureBit;
                    r.tilesWithStructure++;
                }
                terrainCounter += structure.structureObjectCount();
            }
        }
        r.tilesClaimed++;
        r.claimedTiles.add(packTile(wx, wy));
        r.order.add(packTile(wx, wy));

        // This tile's terrainMap was just written in colorless index space above, and
        // drawMinimapTile() works that out for itself now (round 272) instead of being told -
        // see holdsWasteSpaceValue() for why being told was not safe.
        //
        // THE ONE RESIDUAL, measured rather than assumed: a tile this method claims INSIDE the
        // colour's own castle keep gets a wasteland-space value at a position where
        // holdsWasteSpaceValue() answers "the colour's own space". It happens where world-gen
        // left a hole in the colour's claim that close to its castle - 43 such tiles inside
        // white's keep in the user's save 2, ~3% of the disc - and expansion later fills it.
        // Around 13% of tiles carry a structure, so the ceiling is a few dozen mis-drawn tiles
        // map-wide against the ~215 this round fixes. The exact cure is to stop deriving the
        // space and record it per tile (terrainMap bit 29 is free) - MOD_CHANGELOG round 272.
        redrawMinimapTile(wx, rawY); // real content, not a flat stamp
        updateFogOfWarPixmap(wx, rawY);

        r.minX = Math.min(r.minX, wx); r.maxX = Math.max(r.maxX, wx);
        r.minY = Math.min(r.minY, wy); r.maxY = Math.max(r.maxY, wy);
    }

    // Packs a world tile coordinate into one long key for a Set<Long> membership test - x/y are
    // always small, non-negative map indices here, well within 32 bits each.
    private static long packTile(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    private void regenerateDoodadsInRadius(int centerWorldX, int centerWorldY, int innerRadiusTiles, int outerRadiusTiles, BiomeData biome) {
        regenerateDoodadsInRadius(centerWorldX, centerWorldY, innerRadiusTiles, outerRadiusTiles, biome, null);
    }

    // claimedTiles, if non-null, restricts BOTH doodad removal and placement to exactly that set of
    // world tile coordinates instead of the full geometric annulus. Needed by claimWastelandRing():
    // its own ownership loop applies a nearest-anchor (Voronoi) check on top of the plain geometric
    // radius, which can reject a tile within outerRadiusTiles because a nearer rival (another AI
    // castle, or a player town) already owns it. Without this, this method used to remove/re-place
    // doodads across the FULL geometric ring regardless of who actually won each tile - stripping a
    // rival's legitimate doodads and placing this color's doodads on ground that never changed
    // color. See claimWastelandRing()'s own comment. repaintBiomeAroundTown() (the other caller, via
    // the null-forwarding overload above) has no Voronoi concept - a captured town unconditionally
    // owns its whole repaint disc - so it keeps the old geometric-only behavior unchanged.
    private void regenerateDoodadsInRadius(int centerWorldX, int centerWorldY, int innerRadiusTiles, int outerRadiusTiles, BiomeData biome, Set<Long> claimedTiles) {
        int innerRadiusSq = innerRadiusTiles * innerRadiusTiles;
        int outerRadiusSq = outerRadiusTiles * outerRadiusTiles;
        int tileSize = data.tileSize;
        int chunkSize = getChunkSize();
        int minChunkX = Math.floorDiv(centerWorldX - outerRadiusTiles, chunkSize);
        int maxChunkX = Math.floorDiv(centerWorldX + outerRadiusTiles, chunkSize);
        int minChunkY = Math.floorDiv(centerWorldY - outerRadiusTiles, chunkSize);
        int maxChunkY = Math.floorDiv(centerWorldY + outerRadiusTiles, chunkSize);

        for (int cx = minChunkX; cx <= maxChunkX; cx++) {
            for (int cy = minChunkY; cy <= maxChunkY; cy++) {
                List<Pair<Vector2, Integer>> objects = mapObjectIds.positions(cx, cy);
                objects.removeIf(entry -> {
                    int tx = (int) (entry.getLeft().x / tileSize);
                    int ty = (int) (entry.getLeft().y / tileSize);
                    if (claimedTiles != null)
                        return claimedTiles.contains(packTile(tx, ty));
                    int dx = tx - centerWorldX;
                    int dy = ty - centerWorldY;
                    int distSq = dx * dx + dy * dy;
                    return distSq <= outerRadiusSq && distSq >= innerRadiusSq;
                });
            }
        }

        if (biome.spriteNames == null)
            return;
        // Same road-preservation logic as repaintBiomeAroundTown()'s ground loop - a tile that
        // was skipped there (still the old biome/terrain because it's a road) shouldn't get a
        // fresh doodad placed on top of it either.
        // Round 335 (the user, with two screenshots of their grown land: "how many doodads the player terrain is getting.
        // It seems high"): world generation places each kind of doodad only inside its own noise band
        // (startArea..endArea), so a natural green tile gets one 18% of the time ([TFR-Doodads]); this path passed no
        // noise, so every kind was eligible on every tile and a grown tile got one ~85% of the time - the dense band
        // round 331 removed with the 5x multiplier, back through another door. A ring now takes the world's own bands
        // (the same seed and zoom as generateNew() and rescatterDoodads()), so it is as busy as the land around it.
        OpenSimplexNoise bandNoise = new OpenSimplexNoise(seed);
        float bandZoom = data.noiseZoomBiome;
        long roadBit = roadMask(); // round 346
        for (int wx = centerWorldX - outerRadiusTiles; wx <= centerWorldX + outerRadiusTiles; wx++) {
            if (wx < 0 || wx >= width)
                continue;
            int dx = wx - centerWorldX;
            for (int wy = centerWorldY - outerRadiusTiles; wy <= centerWorldY + outerRadiusTiles; wy++) {
                if (wy < 0 || wy >= height)
                    continue;
                int dy = wy - centerWorldY;
                int distSq = dx * dx + dy * dy;
                if (distSq > outerRadiusSq || distSq < innerRadiusSq)
                    continue;
                if (claimedTiles != null && !claimedTiles.contains(packTile(wx, wy)))
                    continue;
                if ((biomeMap[wx][height - wy - 1] & roadBit) != 0)
                    continue;
                // Round 303: pickDoodad() - ground doodads on plain tiles (as here before), water doodads on water.
                BiomeSpriteData sprite = pickDoodad(wx, wy, biome, bandNoise, bandZoom, random, DOODAD_DENSITY_MULTIPLIER);
                if (sprite == null)
                    continue;
                String spriteKey = sprite.key();
                int key = mapObjectIds.containsKey(spriteKey)
                        ? mapObjectIds.intKey(spriteKey)
                        : mapObjectIds.put(spriteKey, sprite, data.GetBiomeSprites());
                mapObjectIds.putPosition(key, new Vector2(
                        (wx + .25f + random.nextFloat() / 2) * tileSize,
                        (wy + .25f - random.nextFloat() / 2) * tileSize));
            }
        }
    }

    /**
     * Round 303: the doodad for tile (x, y) of `biome`, or null - the one placement rule every doodad pass uses. A plain
     * tile takes the biome's ground doodads; a structure tile takes only a doodad whose onStructures names the
     * structure the tile is drawn as (lily pads on "water"); a ground patch (terrain[], no structure name) takes none,
     * as before. noise null = no noise band (the repaint paths had none until round 335); densityFactor = their boost. The first
     * doodad in the list that passes wins, as world generation always did.
     */
    private BiomeSpriteData pickDoodad(int x, int y, BiomeData biome, OpenSimplexNoise noise, float noiseZoom, Random rng,
                                       float densityFactor) {
        if (biome.spriteNames == null)
            return null;
        String structure = null;
        if (isStructure(x, y)) {
            structure = structureNameAtTile(x, y);
            if (structure == null)
                return null;
        }
        int invertedHeight = height - y - 1;
        for (String name : biome.spriteNames) {
            BiomeSpriteData sprite = data.GetBiomeSprites().getSpriteData(name);
            if (sprite == null)
                continue;
            boolean structureDoodad = sprite.onStructures != null && sprite.onStructures.length > 0;
            if (structure == null ? structureDoodad
                    : !(structureDoodad && Arrays.asList(sprite.onStructures).contains(structure)))
                continue;
            if (noise != null) {
                // world generation's own formula, y / invertedHeight included
                double spriteNoise = (noise.eval(x / (double) width * noiseZoom * sprite.resolution,
                        y / (double) invertedHeight * noiseZoom * sprite.resolution) + 1) / 2;
                if (spriteNoise < sprite.startArea || spriteNoise > sprite.endArea)
                    continue;
            }
            if (rng.nextFloat() > Math.min(1f, sprite.density * densityFactor))
                continue;
            return sprite;
        }
        return null;
    }

    /**
     * Round 303: the name of the structure at tile (x, y) ("water", "hole"...), or null - by the renderer's own rule:
     * a tile holding wasteland numbering (holdsWasteSpaceValue(), castle keeps included) is named in the wasteland's
     * set, which drawableTerrainIndex() then maps by name (a wasteland "hole" on the player's land is the player's
     * lake). The castle anchors that rule needs exist before any doodad pass: generateNew() places the points of
     * interest before its territory placement and its doodads, and a loaded world has them. (A first version read
     * every waste-bit tile as wasteland, and missed each lake near a castle - colour land there carries the bit.)
     */
    private String structureNameAtTile(int x, int y) {
        int index = getTerrainIndex(x, y);
        long tileBiomes = biomeMap[x][height - y - 1];
        int layer = highestBiome(tileBiomes);
        List<BiomeData> biomes = data.GetBiomes();
        if (layer < 0 || layer >= biomes.size())
            return null;
        if (index <= 0) {
            // Round 305 (user: "add, just a few, Wirlpools to the Ocean around the border of the world"): a collision
            // biome's own ground - the ocean, whose every tile is blocked - is named after the biome, so a doodad can
            // ask for it ("onStructures": ["ocean"]). Any other plain tile has no structure at all.
            return biomes.get(layer).collision ? biomes.get(layer).name : null;
        }
        if (holdsWasteSpaceValue(layer, x, y, tileBiomes)) {
            BiomeData waste = wasteBiome();
            return waste == null ? null : structureNameAt(waste, index);
        }
        return structureNameAt(biomes.get(layer), index);
    }

    // Round 303: water doodads draw from their own random stream, so world generation's `random` sequence - which
    // everything after the doodad pass also draws from - is exactly what it was for plain ground.
    private static final long STRUCTURE_DOODAD_SALT = 0x5712C7L;

    /** Round 303: world generation's doodad pass (moved here from generateNew()), shared with rescatterDoodads(). */
    private int[] placeAllDoodads(SpritesDataMap into, OpenSimplexNoise noise, float noiseZoom, Random groundRng,
                                  Random structureRng) {
        return placeAllDoodads(into, noise, noiseZoom, groundRng, structureRng, null, null);
    }

    /** openTiles / onStructures, if given, count each biome's plain tiles (the ground doodads' candidates) and the
     *  doodads placed on structures (the water ones, per kind) for the log. */
    private final StringBuilder rareSpots = new StringBuilder();

    private int[] placeAllDoodads(SpritesDataMap into, OpenSimplexNoise noise, float noiseZoom, Random groundRng,
                                  Random structureRng, int[] openTiles, Map<String, Integer> onStructures) {
        rareSpots.setLength(0);
        List<BiomeData> biomes = data.GetBiomes();
        int[] placed = new int[biomes.size()];
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                int currentBiome = highestBiome(biomeMap[x][height - y - 1]);
                if (currentBiome < 0 || currentBiome >= biomes.size())
                    continue; // roads
                boolean structure = isStructure(x, y);
                if (openTiles != null && !structure)
                    openTiles[currentBiome]++;
                Random rng = structure ? structureRng : groundRng;
                BiomeSpriteData sprite = pickDoodad(x, y, biomes.get(currentBiome), noise, noiseZoom, rng, 1f);
                if (sprite == null)
                    continue;
                String spriteKey = sprite.key();
                int key = into.containsKey(spriteKey) ? into.intKey(spriteKey) : into.put(spriteKey, sprite, data.GetBiomeSprites());
                into.putPosition(key, new Vector2((((float) x) + .25f + rng.nextFloat() / 2) * data.tileSize,
                        (((float) y + .25f) - rng.nextFloat() / 2) * data.tileSize));
                placed[currentBiome]++;
                if (structure && onStructures != null) {
                    onStructures.merge(sprite.name, 1, Integer::sum);
                    if (sprite.density < 0.001 && rareSpots.length() < 400) // round 305: where the whirlpools went
                        rareSpots.append(rareSpots.length() == 0 ? "" : ", ").append(sprite.name).append(" (")
                                .append(x).append(",").append(y).append(")");
                }
            }
        }
        return placed;
    }

    /**
     * Round 303 (user: "update the Doodads for ALL colors"): doodads are placed once, at world generation, and a save
     * keeps them by name - one from before this round holds only the old kinds (blue land had nothing but shells, and
     * no water had any). The first time such a world draws a chunk, every doodad is placed again from the biomes'
     * current lists, the way generateNew() places them (the world seed's noise bands), on the land as it is NOW,
     * claimed territory included. Decoration only - doodads collide with nothing and nothing refers to them.
     */
    private void rescatterDoodads() {
        long t0 = System.currentTimeMillis();
        int before = 0;
        for (int cx = 0; cx < getWidthInChunks(); cx++)
            for (int cy = 0; cy < getHeightInChunks(); cy++)
                before += mapObjectIds.positions(cx, cy).size();
        int oldSet = doodadSet;
        SpritesDataMap fresh = new SpritesDataMap(getChunkSize(), data.tileSize, data.width / getChunkSize());
        int[] open = new int[data.GetBiomes().size()];
        Map<String, Integer> onStructures = new TreeMap<>();
        int[] placed = placeAllDoodads(fresh, new OpenSimplexNoise(seed), data.noiseZoomBiome,
                new Random(seed ^ 0x303L), new Random(seed ^ STRUCTURE_DOODAD_SALT), open, onStructures);
        mapObjectIds = fresh;
        doodadSet = DOODAD_SET;
        int total = 0;
        StringBuilder per = new StringBuilder();
        List<BiomeData> biomes = data.GetBiomes();
        for (int i = 0; i < placed.length; i++) {
            total += placed[i];
            per.append(per.length() == 0 ? "" : ", ").append(biomes.get(i).name).append(" ").append(placed[i])
                    .append("/").append(open[i]).append(open[i] > 0
                            ? String.format(" (%.1f%%)", 100f * placed[i] / open[i]) : "");
        }
        System.out.println("[TFR-Doodads] a save from doodad set " + oldSet + ": its " + before + " doodads placed again"
                + " from the current lists -> " + total + " (" + per + ") in " + (System.currentTimeMillis() - t0) + " ms;"
                + " on structures " + onStructures);
        if (rareSpots.length() > 0)
            System.out.println("[TFR-Doodads] rare ones at (tiles): " + rareSpots);
    }

    // Companion to neutralizeTerritoryOutsideRadius() - that method never touches mapObjectIds
    // (rocks/flowers/
    // etc), so a color's own original doodads were left sitting untouched on now-wasteland ground
    // even after every structure nearby was correctly reskinned - part of why the swept area
    // didn't read as "one continuous area" with wasteland's own core territory. Full-map scan
    // (like neutralizeTerritoryOutsideRadius() itself) rather than a bounded radius, since "every
    // tile this biome currently owns" has no single center/radius after 5 colors' sweeps have all
    // run - acceptable for the same reason that method's own full-map scan is: a one-time
    // post-generation pass, not per-frame or per-capture. Uses the biome's own natural density (no
    // DOODAD_DENSITY_MULTIPLIER boost - that's calibrated for a small, otherwise-sparse localized
    // patch, not appropriate at map scale here).
    public void regenerateDoodadsForBiome(String biomeName) {
        if (data == null || biomeMap == null || mapObjectIds == null)
            return;
        List<BiomeData> biomes = data.GetBiomes();
        int biomeIndex = -1;
        for (int i = 0; i < biomes.size(); i++) {
            if (biomeName.equalsIgnoreCase(biomes.get(i).name)) {
                biomeIndex = i;
                break;
            }
        }
        if (biomeIndex < 0)
            return;
        BiomeData biome = biomes.get(biomeIndex);
        if (biome.spriteNames == null)
            return;

        int tileSize = data.tileSize;
        final int targetBiomeIndex = biomeIndex;
        for (int cx = 0; cx < getWidthInChunks(); cx++) {
            for (int cy = 0; cy < getHeightInChunks(); cy++) {
                List<Pair<Vector2, Integer>> objects = mapObjectIds.positions(cx, cy);
                objects.removeIf(entry -> {
                    int tx = (int) (entry.getLeft().x / tileSize);
                    int ty = (int) (entry.getLeft().y / tileSize);
                    return highestBiome(getBiome(tx, ty)) == targetBiomeIndex;
                });
            }
        }

        long roadBit = roadMask(); // round 346
        for (int wx = 0; wx < width; wx++) {
            for (int wy = 0; wy < height; wy++) {
                if (highestBiome(getBiome(wx, wy)) != biomeIndex)
                    continue;
                if ((biomeMap[wx][height - wy - 1] & roadBit) != 0)
                    continue;
                BiomeSpriteData sprite = pickDoodad(wx, wy, biome, null, 0f, random, 1f); // round 303
                if (sprite == null)
                    continue;
                String spriteKey = sprite.key();
                int key = mapObjectIds.containsKey(spriteKey)
                        ? mapObjectIds.intKey(spriteKey)
                        : mapObjectIds.put(spriteKey, sprite, data.GetBiomeSprites());
                mapObjectIds.putPosition(key, new Vector2(
                        (wx + .25f + random.nextFloat() / 2) * tileSize,
                        (wy + .25f - random.nextFloat() / 2) * tileSize));
            }
        }
    }

    /**
     * Marks tiles within radius of (centerWorldX, centerWorldY) as explored (circular area, tile
     * coordinates in the same world-space as getBiome()/getBiomeSprite()). For each tile that was
     * not already explored, updates the minimap fog pixmap and invokes onTileRevealed(x, y) so
     * callers (e.g. WorldBackground) can patch any already-built ground textures in place.
     */
    public void revealArea(int centerWorldX, int centerWorldY, int radius, BiConsumer<Integer, Integer> onTileRevealed) {
        if (!isFogOfWarEnabled() || explored == null) return;
        int minX = Math.max(0, centerWorldX - radius);
        int maxX = Math.min(width - 1, centerWorldX + radius);
        int minY = Math.max(0, centerWorldY - radius);
        int maxY = Math.min(height - 1, centerWorldY + radius);
        int radiusSq = radius * radius;
        for (int wx = minX; wx <= maxX; wx++) {
            int dx = wx - centerWorldX;
            for (int wy = minY; wy <= maxY; wy++) {
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;
                int rawY = height - wy - 1;
                if (rawY < 0 || rawY >= height || explored[wx][rawY])
                    continue;
                explored[wx][rawY] = true;
                updateFogOfWarPixmap(wx, rawY);
                if (onTileRevealed != null)
                    onTileRevealed.accept(wx, wy);
            }
        }
    }

    /**
     * FoW Stage 2 (2026-08-11 user spec): "if 80% of the world map is discovered, reveal the
     * entire map." Called once per in-game day (WorldStage's daily tick, alongside Territory
     * Control/Dungeon Rotation's own once-a-day checks) rather than every frame - a full
     * width*height scan is cheap at that cadence, not at 60fps. onTileRevealed lets the caller
     * (WorldStage.refreshBackgroundTile) patch any already-built ground chunks in place, same
     * bridge revealArea() already uses - deliberately NOT routed through temporarilyReveal()'s
     * discovery-flash layer (#3), since a whole-map flash reads as noise, not a moment worth
     * calling out; tiles just settle straight into their ordinary known/dimmed tier.
     */
    // Lazily-cached land-tile denominator for checkFogOfWarStage2 (2026-08-13 fix) - see below.
    private transient int cachedLandTileTotal = -1;
    // Round 741: the mountain-range tiles left out of it, for the [TFR-FoW] line. Cached and reset with the total.
    private transient int cachedMountainTileTotal = 0;

    /** True for tiles that are actual explorable land - anything beyond the pure base/ocean
     *  biome (index 0 by world.json convention: base, colorless, the 5 colors, then player -
     *  the same ordering claimWastelandRing()'s own untouchable-tile classification relies on). */
    private boolean isLandTile(int x, int rawY) {
        return biomeMap != null && highestBiome(biomeMap[x][rawY]) != 0;
    }

    /** Round 741 (the user: "the mountain ranges are not counted in that 80%, just like water"): land that is not
     *  a barrier (mountain range, round 294) tile - the ground the full-reveal measure counts. */
    private boolean countsTowardFullReveal(int x, int rawY) {
        return isLandTile(x, rawY) && !isBarrierRaw(x, rawY);
    }

    public void checkFogOfWarStage2(BiConsumer<Integer, Integer> onTileRevealed) {
        if (!isFogOfWarEnabled() || explored == null || fogOfWarStage2Revealed)
            return;
        // 2026-08-13 fix (user report: "the map had revealed itself... but I don't think it was
        // accurate"): the 80% used to be measured over ALL width*height tiles, ocean included.
        // Deep ocean can never be walked and (post-fix) is never revealed by territory growth, so
        // the old denominator both let a huge Capitol reveal disc trip the threshold while the
        // visible landmass still looked mostly dark, AND would have made the message unreachable
        // once territory reveals stopped covering ocean. Measured over land tiles only now, which
        // matches the intuitive meaning of "80% of the map".
        // Round 741: the mountain ranges (the barrier, round 294 - impassable on foot) are left out the same way, on
        // both sides of the ratio. A world with no barrier counts exactly as before.
        if (cachedLandTileTotal < 0) {
            int landCount = 0;
            int mountainCount = 0;
            for (int x = 0; x < width; x++)
                for (int rawY = 0; rawY < height; rawY++)
                    if (countsTowardFullReveal(x, rawY))
                        landCount++;
                    else if (isLandTile(x, rawY))
                        mountainCount++;
            cachedLandTileTotal = landCount;
            cachedMountainTileTotal = mountainCount;
        }
        if (cachedLandTileTotal <= 0)
            return;
        int exploredLand = 0;
        for (int x = 0; x < width; x++)
            for (int rawY = 0; rawY < height; rawY++)
                if (explored[x][rawY] && countsTowardFullReveal(x, rawY))
                    exploredLand++;
        double pct = exploredLand / (double) cachedLandTileTotal;
        // Diagnostic logging standard - one line per daily evaluation so the threshold's actual
        // inputs are verifiable from forge.log (this whole mechanic previously never logged
        // itself; the 2026-08-13 early-fire bug had to be reconstructed from territory-radius
        // lines alone).
        System.out.println("[TFR-FoW] stage2 check: exploredLand=" + exploredLand + "/" + cachedLandTileTotal
                + " (" + String.format(java.util.Locale.ROOT, "%.1f", pct * 100) + "%, threshold 80%; "
                + cachedMountainTileTotal + " mountain-range tiles not counted)");
        if (pct < 0.80)
            return;
        System.out.println("[TFR-FoW] stage2 FIRED - revealing the full map");
        fogOfWarStage2Revealed = true;
        for (int x = 0; x < width; x++) {
            for (int rawY = 0; rawY < height; rawY++) {
                if (explored[x][rawY])
                    continue;
                explored[x][rawY] = true;
                if (onTileRevealed != null)
                    onTileRevealed.accept(x, height - rawY - 1); // rawY -> world Y, inverse of revealArea()'s rawY math
            }
        }
        rebuildFogOfWarPixmap();
        // authoredMarkup=true, or the tint-BLACK default multiplies the [CYAN] tag away (same
        // rule GameHUD.addNotification documents; found 2026-08-12 while confirming Stage 2).
        GameHUD.getInstance().addNotification("[CYAN]Enough of the realm is known that its full shape reveals itself to you - the map is now fully explored.", true);
    }

    public boolean isExploredWorld(int x, int y) {
        if (!isFogOfWarEnabled() || explored == null)
            return true;
        try {
            return explored[x][height - y - 1];
        } catch (ArrayIndexOutOfBoundsException e) {
            return false;
        }
    }

    /**
     * Round 185 (user: "the previous POI area it revealed is not being re-revealed"): is there any
     * still-unknown ground inside this circle? WorldBackground uses it as the "is this a genuine first
     * discovery" test, so a POI whose circle overlaps ground a town already uncovered can still flash
     * and reveal the WHOLE circle, while walking past a POI you already know flashes nothing.
     */
    public boolean hasUnexploredIn(int centerWorldX, int centerWorldY, int radius) {
        if (!isFogOfWarEnabled() || explored == null)
            return false;
        int radiusSq = radius * radius;
        for (int wx = Math.max(0, centerWorldX - radius); wx <= Math.min(width - 1, centerWorldX + radius); wx++) {
            int dx = wx - centerWorldX;
            for (int wy = Math.max(0, centerWorldY - radius); wy <= Math.min(height - 1, centerWorldY + radius); wy++) {
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;
                int rawY = height - wy - 1;
                if (rawY >= 0 && rawY < height && !explored[wx][rawY])
                    return true;
            }
        }
        return false;
    }

    /**
     * Reveals only the tiles the player actually OWNS (player biome bit set) within the given
     * radius of a center - the ownership-accurate replacement (2026-08-13) for the load-time
     * Capitol sweep that used to reveal the whole geometric territory-radius disc, ocean and
     * rival land included (a major contributor to the fully-explored-fired-too-early bug).
     * Returns how many tiles were newly revealed, for the [TFR-FoW] log at the call site.
     */
    public int revealPlayerOwnedTiles(int centerWorldX, int centerWorldY, int radius,
                                       BiConsumer<Integer, Integer> onTileRevealed) {
        if (!isFogOfWarEnabled() || explored == null || biomeMap == null)
            return 0;
        long playerBit = playerBiomeBit();
        if (playerBit == 0)
            return 0;
        int revealed = 0;
        int minX = Math.max(0, centerWorldX - radius);
        int maxX = Math.min(width - 1, centerWorldX + radius);
        int minY = Math.max(0, centerWorldY - radius);
        int maxY = Math.min(height - 1, centerWorldY + radius);
        int radiusSq = radius * radius;
        for (int wx = minX; wx <= maxX; wx++) {
            int dx = wx - centerWorldX;
            for (int wy = minY; wy <= maxY; wy++) {
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;
                int rawY = height - wy - 1;
                if (rawY < 0 || rawY >= height || explored[wx][rawY])
                    continue;
                if ((biomeMap[wx][rawY] & playerBit) == 0)
                    continue;
                explored[wx][rawY] = true;
                updateFogOfWarPixmap(wx, rawY);
                revealed++;
                if (onTileRevealed != null)
                    onTileRevealed.accept(wx, wy);
            }
        }
        return revealed;
    }

    /**
     * One-shot repair for a save whose explored[][] was over-inflated by the pre-2026-08-13
     * radius-disc reveals (console command "fog reset"): rebuilds explored from scratch as
     * player-owned ground plus every owned town's vision circle, and re-arms the Stage-2
     * fully-explored trigger. Deliberately opt-in - walked-exploration history is not separable
     * from the over-reveal, so this also forgets legitimately walked ground.
     */
    public String resetFogOfWarToOwnership() {
        if (!isFogOfWarEnabled() || explored == null || biomeMap == null)
            return "Fog of war is not enabled on this plane.";
        rebuildPlayerTownVision();
        long playerBit = playerBiomeBit();
        int revealed = 0;
        for (int x = 0; x < width; x++) {
            for (int rawY = 0; rawY < height; rawY++) {
                int wy = height - rawY - 1;
                boolean keep = playerBit != 0 && (biomeMap[x][rawY] & playerBit) != 0;
                if (!keep) {
                    for (int[] area : playerTownVisionAreas) {
                        int dx = x - area[0];
                        int dy = wy - area[1];
                        if (dx * dx + dy * dy <= area[2]) {
                            keep = true;
                            break;
                        }
                    }
                }
                if (!keep) { // round 336: a bonfire's light stays known too
                    for (int[] fire : bonfires) {
                        int r = bonfireRadius(fire);
                        int dx = x - fire[0];
                        int dy = wy - fire[1];
                        if (r > 0 && dx * dx + dy * dy <= r * r) {
                            keep = true;
                            break;
                        }
                    }
                }
                explored[x][rawY] = keep;
                if (keep)
                    revealed++;
            }
        }
        fogOfWarStage2Revealed = false;
        rebuildFogOfWarPixmap();
        System.out.println("[TFR-FoW] reset-to-ownership: " + revealed + " tiles revealed, stage2 flag re-armed");
        return "Fog rebuilt from ownership: " + revealed + " tiles revealed, full-map trigger re-armed. "
                + "Save and reload to fully refresh the rendered map.";
    }

    // Day/night cycle: opt-in per-plane via config.json ("dayNightCycleEnabled": true), defaulting
    // to off so this doesn't affect Shandalar or any other existing plane. advanceTime() is only
    // ever called by WorldStage.onActing(), so the clock naturally freezes in towns/dungeons
    // (MapStage) and while the game is paused or showing a dialog.
    public void advanceTime(float delta) {
        if (!isDayNightCycleEnabled())
            return;
        dayProgress += delta / dayLengthSeconds();
        while (dayProgress >= 1f) {
            dayProgress -= 1f;
            dayCount++;
        }
    }

    public boolean isDayNightCycleEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.dayNightCycleEnabled;
    }

    public boolean isTerritoryControlEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.territoryControlEnabled;
    }

    public boolean isEditionProgressionEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.editionProgressionEnabled;
    }

    public boolean isFunctioningNeutralTownsEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.functioningNeutralTownsEnabled;
    }

    /** Fraction of the current day elapsed, in [0,1), where 0 is midnight. */
    public float getDayProgress() {
        return dayProgress;
    }

    public float getHourOfDay() {
        return dayProgress * 24f;
    }

    public int getCurrentDay() {
        return dayCount;
    }

    /** Round 626: the console's "days skip" - the next day at once (WorldStage runs its day tick for it). */
    public void debugNextDay() {
        dayCount++;
    }

    public boolean isNight() {
        float hour = getHourOfDay();
        return hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR;
    }

    /**
     * Day/night terrain life modifier (user spec 2026-08-12; MOD_SCOPE.md #6's long-planned
     * "monsters buffed by day or night", and the first real consumer of isNight()). OVERWORLD
     * fights only - the DuelScene call site excludes Arena/Inn events and town/dungeon
     * interiors. By the CURRENT terrain color under the fight (same tile-ownership lookup the
     * re-theme/roaming spawner uses, so captured land counts as its new owner):
     * White +10% day / -10% night; Green +5% / -5%; Black -10% day / +10% night; Red -5% / +5%;
     * Blue, neutral/wasteland, and player terrain unaffected. The delta is ceil() of the
     * percentage ("rounded up" per spec, applied to both directions), floored at 1 life.
     */
    public int applyDayNightTerrainLife(int baseLife, int tileX, int tileY) {
        return applyDayNightTerrainLife(baseLife, tileX, tileY, true);
    }

    /** Round 719: log false for the Alt info plates (TfrPlates), which ask every frame - only a duel writes the line. */
    public int applyDayNightTerrainLife(int baseLife, int tileX, int tileY, boolean log) {
        if (!isDayNightCycleEnabled() || baseLife <= 0)
            return baseLife;
        // Round 932 (Fable P2-19): the land under a road. The road bits sit above every biome, so a road tile read as no
        // land and the rule never applied there (the spec, 2026-08-12: "the terrain the fight happens on").
        int biomeIndex = highestBiome(getBiome(tileX, tileY) & ~roadMask());
        java.util.List<BiomeData> biomes = data == null ? null : data.GetBiomes();
        if (biomes == null || biomeIndex < 0 || biomeIndex >= biomes.size())
            return baseLife;
        String terrain = biomes.get(biomeIndex).name;
        int dayPct;
        switch (terrain == null ? "" : terrain) {
            case "white": dayPct = 10; break;
            case "green": dayPct = 5; break;
            case "black": dayPct = -10; break;
            case "red": dayPct = -5; break;
            default: return baseLife;
        }
        int pct = isNight() ? -dayPct : dayPct;
        int delta = (int) Math.ceil(baseLife * Math.abs(pct) / 100f);
        int result = pct > 0 ? baseLife + delta : Math.max(1, baseLife - delta);
        // Diagnostic-only logging - greppable in forge.log as "[TFR-DayNight]".
        if (log)
            System.out.println("[TFR-DayNight] " + terrain + " terrain, " + (isNight() ? "night" : "day")
                    + ": enemy life " + baseLife + " -> " + result);
        return result;
    }

    // FoW player vision radius scales with difficulty (2026-08-11 user spec): `visionRadius`
    // itself stays the Normal/Hard baseline (still the item-upgradeable value #3's own comment
    // refers to) with a difficulty offset applied on top - Easy sees one tile further, Insane one
    // tile less, the two middle tiers unchanged. Deliberately not the linear per-step scale
    // TerritoryControl.maxActiveMagesPerColor() uses elsewhere - this one ties Normal/Hard
    // together on purpose, first/last tier treated as Easy/Insane regardless of how many
    // difficulties are actually configured.
    public int getVisionRadius() {
        // Torch (2026-08-13): the item multiplier applies to the difficulty-adjusted radius, not
        // just the bare baseline - "3x current radius" per spec, and this is the exact extension
        // point the class comment above already anticipated ("items will raise this later").
        // Round 790: Far Sight adds whole tiles AFTER the light - it was +15% on the product, and on Insane 2 x 1.15
        // rounded back to 2, so the pick did nothing (the user's report, 2026-10-27).
        int base = visionRadius + visionRadiusDifficultyOffset();
        float light = Current.player().visionRadiusMultiplier();
        int farSight = forge.adventure.util.Ascendance.visionTiles();
        int radius = Math.round(base * light) + farSight;
        String key = base + "/" + light + "/" + farSight;
        if (!key.equals(lastVisionLog)) {
            lastVisionLog = key;
            System.out.println("[TFR-Vision] base " + visionRadius + ", difficulty " + visionRadiusDifficultyOffset()
                    + ", light x" + light + ", Far Sight +" + farSight + " -> " + radius + " tile(s)");
        }
        return radius;
    }

    /** Round 790: the last [TFR-Vision] inputs logged; cleared on every load and new game so each prints once. */
    private static String lastVisionLog;

    public static void resetVisionLog() {
        lastVisionLog = null;
    }

    private int visionRadiusDifficultyOffset() {
        DifficultyData playerDifficulty = Current.player().getDifficulty();
        DifficultyData[] allDifficulties = Config.instance().getConfigData().difficulties;
        if (playerDifficulty == null || playerDifficulty.name == null || allDifficulties == null || allDifficulties.length == 0)
            return 0;
        for (int i = 0; i < allDifficulties.length; i++) {
            if (playerDifficulty.name.equals(allDifficulties[i].name)) {
                if (i == 0)
                    return 1;
                if (i == allDifficulties.length - 1)
                    return -1;
                return 0;
            }
        }
        return 0;
    }

    public void setVisionRadius(int visionRadius) {
        this.visionRadius = visionRadius;
    }

    // Two-tier fog: "known" (explored[][], persisted forever once seen - see isExploredWorld())
    // vs "currently visible" (real-time, live vision radius around the player's current position,
    // NOT persisted - recomputed every frame from these two fields). Known-but-not-currently-visible
    // tiles render hazed (see hazeTile()) rather than fully hidden or fully bright: you remember the
    // terrain shape, but not what's happening there right now (a monster that's since wandered
    // through, etc). Set once per frame by WorldBackground.draw(), which already knows the player's
    // current tile position for the reveal-on-move logic.
    private int visiblePlayerTileX = Integer.MIN_VALUE;
    private int visiblePlayerTileY = Integer.MIN_VALUE;
    // Difficulty-scaled radius, cached because isCurrentlyVisible() runs per TILE during chunk
    // builds (up to several thousand tiles in one frame at a chunk seam) and per enemy per frame
    // - getVisionRadius() walks the config's difficulty list with string compares on every call,
    // far too hot for those paths (2026-08-12 review finding). Refreshed here once per frame
    // alongside the position; difficulty can't change mid-session, so staleness isn't possible
    // beyond the first frame, and the <0 sentinel covers any pre-first-frame call.
    private int cachedVisionRadius = -1;

    public void setPlayerTilePosition(int tileX, int tileY) {
        visiblePlayerTileX = tileX;
        visiblePlayerTileY = tileY;
        cachedVisionRadius = getVisionRadius();
    }

    // Fog of war, third tier (per user spec 2026-08-08): the area around every PLAYER-OWNED town
    // counts as REVEALED - fully visible, not just explored/hazed - at that town's current
    // territory radius (townTerritoryRadius, RECOLOR_RADIUS at capture, growing to
    // TOWN_MAX_TERRITORY_RADIUS), "same radius as first captured... this will also expand as the
    // town grows its borders." Cached as {tileX, tileY, radiusSq} triples rather than re-derived
    // per call - isCurrentlyVisible() runs per tile during chunk builds/haze patching, and
    // scanning every POI + save-flag there would be far too hot. Rebuilt only when ownership or a
    // radius can actually have changed: save load, a town restore, an AI capture, and the daily
    // expansion tick.
    private final List<int[]> playerTownVisionAreas = new ArrayList<>();

    public void rebuildPlayerTownVision() {
        playerTownVisionAreas.clear();
        if (data == null)
            return;
        for (PointOfInterest poi : getAllPointOfInterest()) {
            forge.adventure.pointofintrest.PointOfInterestChanges changes =
                    WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
            if (!TownRestoration.isTownRestored(changes))
                continue;
            playerTownVisionAreas.add(new int[]{ // round 255: the town's centre, not its corner
                    (int) (poi.getCenter().x / data.tileSize),
                    (int) (poi.getCenter().y / data.tileSize),
                    getTownVisionRadiusTiles(poi, changes)});
        }
        // Squared once, after the fact, so getTownVisionRadiusTiles() can stay in plain tiles for
        // its other callers (EconomyBuildings' Outlook build/destroy refresh).
        for (int[] area : playerTownVisionAreas)
            area[2] = area[2] * area[2];
    }

    /**
     * A player-owned town's fog-of-war vision radius in TILES. The Capitol's is deliberately its
     * castle keep radius, NOT its mirrored territory radius (2026-08-09 FoW repair): the mirror
     * grows toward MAX_TERRITORY_RADIUS (450) with daily expansion, and using it here made a huge
     * disc count as permanently Revealed regardless of what the player actually held or had even
     * explored - which is what collapsed fog of war to two visible states (everything near the
     * player Revealed-bright, everything else unexplored-black, no hazed middle tier anywhere)
     * and let mage minimap dots show over unexplored ground inside the circle (both
     * user-reported). Actual held GROUND is Revealed via the ownership-bit check in
     * isPersistentlyRevealed() instead - exact, not a circle. Outlook (vision building): x2 for a
     * town, x3 for the Capitol (user spec 2026-08-09).
     */
    public int getTownVisionRadiusTiles(PointOfInterest poi, forge.adventure.pointofintrest.PointOfInterestChanges changes) {
        boolean isCapitol = TownRestoration.CAPITOL_POI_NAME.equals(poi.getData().name);
        int r;
        if (isCapitol) {
            r = TerritoryControl.CASTLE_KEEP_RADIUS_TILES;
        } else {
            Integer radius = townTerritoryRadius.get(poi.getID());
            r = radius != null ? radius : TerritoryControl.RECOLOR_RADIUS;
        }
        boolean outlook = changes != null && changes.hasEconomyBuildingOfType(EconomyBuildings.OUTLOOK);
        if (!isCapitol && forge.adventure.util.TownSpecialties.isOutpost(changes))
            r *= (outlook ? 3 : 2) // round 760: an Outpost town is lit as if it had an Outlook; with one, as the Capitol's
                    + forge.adventure.util.RealmMilestones.watchtowerLight(); // round 774: Watchtowers, one step more
        else if (outlook)
            r *= isCapitol ? 3 : 2;
        return r + forge.adventure.util.RealmMilestones.lamplighterTiles(); // round 774: Lamplighters
    }

    // Lazily-resolved "player" biome bit for isPersistentlyRevealed()'s ownership check; -2 =
    // not looked up yet, -1 = this plane has no player biome (every stock plane).
    private int playerBiomeIndexCache = -2;

    private long playerBiomeBit() {
        if (playerBiomeIndexCache == -2) {
            playerBiomeIndexCache = -1;
            List<BiomeData> biomes = data.GetBiomes();
            for (int i = 0; i < biomes.size(); i++) {
                if ("player".equalsIgnoreCase(biomes.get(i).name)) {
                    playerBiomeIndexCache = i;
                    break;
                }
            }
        }
        return playerBiomeIndexCache < 0 ? 0L : 1L << playerBiomeIndexCache;
    }

    /** Round 604, Home Ground: is this tile (y-up, as isPersistentlyRevealed) the player's own land - the player biome
     *  a capture or a restored town's growth painted? */
    public boolean isPlayerLand(int x, int y) {
        long playerBit = playerBiomeBit();
        if (playerBit == 0 || biomeMap == null || x < 0 || x >= width || y < 0 || y >= height)
            return false;
        return (biomeMap[x][height - y - 1] & playerBit) != 0;
    }

    /**
     * The PERSISTENT (player-position-independent) Revealed tier: ground the player actually owns
     * (the player biome bit painted by captures/expansion - exact per tile, not a circle), plus
     * each owned town's vision circle (which Outlook widens). Split out from isCurrentlyVisible()
     * so the minimap fog overlay can use exactly this tier without the player's transient vision
     * circle (the overlay only re-snapshots per day/enter, so a baked-in transient circle would
     * just go stale and smear).
     */
    public boolean isPersistentlyRevealed(int x, int y) {
        long playerBit = playerBiomeBit();
        if (playerBit != 0 && biomeMap != null && x >= 0 && x < width && y >= 0 && y < height) {
            int rawY = height - y - 1;
            if (rawY >= 0 && rawY < height && (biomeMap[x][rawY] & playerBit) != 0)
                return true;
        }
        for (int[] area : playerTownVisionAreas) {
            int tx = x - area[0];
            int ty = y - area[1];
            if (tx * tx + ty * ty <= area[2])
                return true;
        }
        for (int[] fire : bonfires) { // round 336: a bonfire's light, shrinking a tile a day
            int r = bonfireRadius(fire);
            if (r <= 0)
                continue;
            int fx = x - fire[0];
            int fy = y - fire[1];
            if (fx * fx + fy * fy <= r * r)
                return true;
        }
        return false;
    }

    /** Round 338: the fog zone at a tile, for the spawn rules - 3 in view right now (the player's own light, their land,
     *  a town's or a bonfire's lift; fog off = everything), 2 explored but dim, 1 unexplored. */
    public int fogZone(int x, int y) {
        if (!isFogOfWarEnabled() || isCurrentlyVisible(x, y))
            return 3;
        return isExploredWorld(x, y) ? 2 : 1;
    }

    public boolean isLitTile(int x, int y) {
        return fogZone(x, y) == 3;
    }

    public boolean isCurrentlyVisible(int x, int y) {
        if (!isFogOfWarEnabled())
            return true;
        int dx = x - visiblePlayerTileX;
        int dy = y - visiblePlayerTileY;
        int radius = cachedVisionRadius >= 0 ? cachedVisionRadius : getVisionRadius();
        if (dx * dx + dy * dy <= radius * radius)
            return true;
        if (isTemporarilyRevealed(x, y))
            return true;
        return isPersistentlyRevealed(x, y);
    }

    // Discovery flash (2026-08-10, user spec): "when you first get close to a town, or enemy
    // capital, the FoW should clear briefly, then go to the middle state". The player's own live
    // vision circle already does this for tiles close enough to stand near, but
    // WorldBackground's wider DISCOVERY_REVEAL_RADIUS burst around a newly-found POI marks its
    // OUTER ring explored (dimmed-tier forever after) without ever passing through a bright
    // moment first, since those tiles are typically outside the live vision circle. This is a
    // separate, TIME-LIMITED tier bolted onto isCurrentlyVisible() above - a tile flashes bright
    // for TEMPORARY_REVEAL_SECONDS, then falls through to its ordinary tier (dimmed once
    // explored, unless something else keeps it persistently bright).
    private final java.util.Map<Long, Float> temporaryRevealTimers = new java.util.HashMap<>();
    private static final float TEMPORARY_REVEAL_SECONDS = 3f;

    private static long packWorldTile(int x, int y) {
        return ((long) x << 32) | (y & 0xffffffffL);
    }

    /** Starts (or refreshes) a discovery flash on this tile - see the class comment above. */
    public void temporarilyReveal(int wx, int wy) {
        temporaryRevealTimers.put(packWorldTile(wx, wy), TEMPORARY_REVEAL_SECONDS);
    }

    /** Same with an explicit duration; a longer flash already running on the tile is never shortened (round 124). */
    public void temporarilyReveal(int wx, int wy, float seconds) {
        long key = packWorldTile(wx, wy);
        Float remaining = temporaryRevealTimers.get(key);
        temporaryRevealTimers.put(key, remaining == null ? seconds : Math.max(remaining, seconds));
    }

    /**
     * Round 121 (user request: leaving a town should "briefly reveal the surrounding area, just like when
     * first discovered"). The first-discovery burst in WorldBackground.draw() only flashes tiles that were
     * NOT yet explored - revealArea() skips the rest - so replaying it around a known town would show
     * nothing. This flashes EVERY tile in the circle bright for TEMPORARY_REVEAL_SECONDS, explored or not,
     * marks the still-unknown ones explored on the way (the same permanence the discovery burst gives them)
     * and repaints each through onTileChanged; tickTemporaryReveals() then drops them back to their
     * ordinary tier. Costs one getBiomeSprite() composition per tile, like the discovery burst itself.
     */
    public void flashArea(int centerWorldX, int centerWorldY, int radius, BiConsumer<Integer, Integer> onTileChanged) {
        flashArea(centerWorldX, centerWorldY, radius, TEMPORARY_REVEAL_SECONDS, onTileChanged);
    }

    /**
     * Same as above with an explicit flash duration - the Torch pulse (round 124, user request 2026-09-06) is a
     * shorter, wider burst around the player than a discovery flash: WorldBackground.pulseVision() flares the
     * vision to a multiple of its radius for torchPulseSeconds, and every tile it touches stays explored.
     */
    public void flashArea(int centerWorldX, int centerWorldY, int radius, float seconds, BiConsumer<Integer, Integer> onTileChanged) {
        if (!isFogOfWarEnabled() || explored == null)
            return;
        revealArea(centerWorldX, centerWorldY, radius, null); // every tile is repainted below anyway
        int radiusSq = radius * radius;
        for (int wx = Math.max(0, centerWorldX - radius); wx <= Math.min(width - 1, centerWorldX + radius); wx++) {
            int dx = wx - centerWorldX;
            for (int wy = Math.max(0, centerWorldY - radius); wy <= Math.min(height - 1, centerWorldY + radius); wy++) {
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;
                temporarilyReveal(wx, wy, seconds);
                if (onTileChanged != null)
                    onTileChanged.accept(wx, wy);
            }
        }
    }

    public boolean isTemporarilyRevealed(int wx, int wy) {
        // Called per tile from isCurrentlyVisible() during chunk builds - the isEmpty() check
        // skips the Long autoboxing + map lookup in the near-permanent no-flash-active state
        // (same fast path tickTemporaryReveals() already had).
        if (temporaryRevealTimers.isEmpty())
            return false;
        Float remaining = temporaryRevealTimers.get(packWorldTile(wx, wy));
        return remaining != null && remaining > 0f;
    }

    /**
     * Ticks every active discovery flash down by delta, repainting any tile whose flash JUST
     * expired back to its ordinary tier (it was drawn bright while flashing - without this it
     * would stay looking bright forever once the timer silently hit zero). Cheap no-op whenever
     * nothing is currently flashing, which is nearly always true.
     */
    public void tickTemporaryReveals(float delta, BiConsumer<Integer, Integer> onTileChanged) {
        if (temporaryRevealTimers.isEmpty())
            return;
        java.util.Iterator<java.util.Map.Entry<Long, Float>> it = temporaryRevealTimers.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<Long, Float> entry = it.next();
            float remaining = entry.getValue() - delta;
            if (remaining <= 0f) {
                it.remove();
                long key = entry.getKey();
                int wx = (int) (key >> 32);
                int wy = (int) (key & 0xffffffffL);
                if (onTileChanged != null)
                    onTileChanged.accept(wx, wy);
            } else {
                entry.setValue(remaining);
            }
        }
    }

    private Pixmap getFogTile() {
        if (fogTilePixmap == null) {
            fogTilePixmap = new Pixmap(getTerrainTileSize(), getTerrainTileSize(), Pixmap.Format.RGBA8888); // round 300
            fogTilePixmap.setColor(0, 0, 0, 1);
            fogTilePixmap.fill();
        }
        return fogTilePixmap;
    }

    // Returns a darkened COPY of the given tile - never mutates it in place, since some callers of
    // getBiomeSprite() (the edge-of-map case in generateBiomeSprite()) return a shared/cached Pixmap
    // reused across many tile lookups, not a fresh one, and tinting it in place would corrupt every
    // other tile that shares it.
    private Pixmap hazeTile(Pixmap real) {
        Pixmap haze = new Pixmap(real.getWidth(), real.getHeight(), Pixmap.Format.RGBA8888);
        haze.setBlending(Pixmap.Blending.None);
        haze.drawPixmap(real, 0, 0);
        haze.setBlending(Pixmap.Blending.SourceOver);
        // Neutral black, no color bias - was (0,0,0.05,0.55), a slight blue tint that reads as a
        // "border" wherever the player walks away from an area (known-but-not-currently-visible
        // tiles trailing the vision-radius circle), reported as a weird blue border effect.
        haze.setColor(0f, 0f, 0f, 0.55f);
        haze.fillRectangle(0, 0, haze.getWidth(), haze.getHeight());
        return haze;
    }

    // rawX/rawY are in biomeMap's raw/image-space (unflipped), matching the x,y loop that built biomeImage.
    // THREE tiers now (2026-08-09, user-requested - was two): unknown (solid black), explored
    // (dimmed veil), and persistently Revealed (full brightness - owned ground and owned-town
    // vision circles). The transient vision circle around the player deliberately does NOT get
    // the bright tier here: the minimap texture only re-snapshots per in-game day (or scene
    // enter), so baking the player's momentary circle in would leave a stale bright smear
    // wherever they happened to be standing at snapshot time.
    private void updateFogOfWarPixmap(int rawX, int rawY) {
        if (fogOfWarPixmap == null || biomeImage == null || data == null)
            return;
        int mm = data.miniMapTileSize;
        // UNEXPLORED tiles stay solid black - this method used to unconditionally paint the hazed
        // "discovered" look (biome copy + translucent veil), which was correct for its original
        // sole caller (revealArea(), which marks a tile explored first) but wrong for Territory
        // Control's repaint paths, which call this for EVERY tile they touch: a fresh fog-of-war
        // game showed the AI castles' areas and every day's expansion creep on the minimap as if
        // the player had discovered them (real, reported bug).
        if (explored == null || !explored[rawX][rawY]) {
            fogOfWarPixmap.setBlending(Pixmap.Blending.None);
            fogOfWarPixmap.setColor(0, 0, 0, 1);
            fogOfWarPixmap.fillRectangle(rawX * mm, rawY * mm, mm, mm);
            fogOfWarPixmap.setBlending(Pixmap.Blending.SourceOver);
            return;
        }
        fogOfWarPixmap.setBlending(Pixmap.Blending.None);
        fogOfWarPixmap.drawPixmap(biomeImage, rawX * mm, rawY * mm, mm, mm, rawX * mm, rawY * mm, mm, mm);
        fogOfWarPixmap.setBlending(Pixmap.Blending.SourceOver);
        if (!isPersistentlyRevealed(rawX, height - rawY - 1)) {
            fogOfWarPixmap.setColor(0f, 0f, 0.05f, 0.5f);
            fogOfWarPixmap.fillRectangle(rawX * mm, rawY * mm, mm, mm);
        }
    }

    /**
     * Re-derives the fog overlay AND the baked ground textures for every tile within radius of a
     * center tile - for events that change a whole area's REVEALED state without touching
     * explored[][] at all (Outlook built/destroyed, a town gained/lost). revealArea() can't do
     * this: it early-outs on already-explored tiles, which are exactly the ones whose tier
     * changed. Call rebuildPlayerTownVision() first - both the fog overlay and the re-baked
     * ground read the vision cache.
     */
    public void refreshFogInRadius(int centerWorldX, int centerWorldY, int radius, BiConsumer<Integer, Integer> onTileRepainted) {
        if (!isFogOfWarEnabled() || data == null)
            return;
        int radiusSq = radius * radius;
        for (int wx = Math.max(0, centerWorldX - radius); wx <= Math.min(width - 1, centerWorldX + radius); wx++) {
            int dx = wx - centerWorldX;
            for (int wy = Math.max(0, centerWorldY - radius); wy <= Math.min(height - 1, centerWorldY + radius); wy++) {
                int dy = wy - centerWorldY;
                if (dx * dx + dy * dy > radiusSq)
                    continue;
                updateFogOfWarPixmap(wx, height - wy - 1);
                if (onTileRepainted != null)
                    onTileRepainted.accept(wx, wy);
            }
        }
    }

    /** Rebuilds the minimap's fog overlay from the current explored[][] state. Only needed after
     *  toggling fog of war on mid-session (e.g. the debug HUD toggle) - normal reveals patch the
     *  pixmap incrementally via updateFogOfWarPixmap() instead of a full rebuild. */
    public void rebuildFogOfWarPixmap() {
        if (!isFogOfWarEnabled() || biomeImage == null || explored == null) {
            // Round 934 (Fable P3-24): the last world's 2800x2800 pixmap (about 31 MB native) went too, not only when a
            // new one replaced it - and getBiomeImage() kept handing it out.
            if (fogOfWarPixmap != null) {
                fogOfWarPixmap.dispose();
                fogOfWarPixmap = null;
            }
            return;
        }
        if (fogOfWarPixmap != null)
            fogOfWarPixmap.dispose();
        fogOfWarPixmap = new Pixmap(biomeImage.getWidth(), biomeImage.getHeight(), Pixmap.Format.RGBA8888);
        fogOfWarPixmap.setColor(0, 0, 0, 1);
        fogOfWarPixmap.fill();
        int mm = data.miniMapTileSize;
        for (int x = 0; x < width; x++) {
            for (int y = 0; y < height; y++) {
                if (explored[x][y]) {
                    updateFogOfWarPixmap(x, y);
                }
            }
        }
    }

    public List<Pair<Vector2, Integer>> GetMapObjects(int chunkX, int chunkY) {
        if (doodadSet < DOODAD_SET)
            rescatterDoodads(); // round 303: once, for a save from before the current doodad set
        List<Pair<Vector2, Integer>> objects = mapObjectIds.positions(chunkX, chunkY);
        // Round 368 (the user: "Is it possible to have no doodads on the plaza and roads"). Placement only ever checked
        // the doodad's anchor tile (its art reaches into the next tiles), and roads and plazas laid after world
        // generation never removed what was already there. Every chunk hands its doodads over through here - world
        // generation's, a re-scatter's, the growth rings', and those of saves from before this round - so one test here
        // covers them all. The list is the saved one: a doodad dropped here is gone from the save as well.
        if (objects != null && !objects.isEmpty() && biomeMap != null && data != null) {
            int before = objects.size();
            objects.removeIf(e -> e != null && e.getLeft() != null && doodadOnRoad(e.getLeft().x, e.getLeft().y));
            if (objects.size() != before)
                System.out.println("[TFR-Doodads] chunk (" + chunkX + "," + chunkY + "): " + (before - objects.size())
                        + " doodad(s) off the road");
        }
        return objects;
    }

    /** Round 368: does a doodad drawn from world pixel (px, py) - one tile of art from its bottom-left - touch a road
     *  or a plaza? The middle half of its footprint, the tiles the renderer reads at height - y - 1. */
    private boolean doodadOnRoad(float px, float py) {
        int ts = data.tileSize;
        long mask = roadMask();
        for (float fx = 0.25f; fx < 1f; fx += 0.5f) {
            for (float fy = 0.25f; fy < 1f; fy += 0.5f) {
                int tx = (int) ((px + ts * fx) / ts), ty = (int) ((py + ts * fy) / ts);
                if (tx < 0 || ty < 0 || tx >= width || ty >= height)
                    continue;
                if ((biomeMap[tx][height - ty - 1] & mask) != 0)
                    return true;
            }
        }
        return false;
    }

    /** Round 368: a road laid while the player is on the map - the chunks around its tiles hand their doodads over
     *  again, so those now on it go (GetMapObjects). */
    private void reloadDoodadChunks(java.util.Set<Long> touched) {
        forge.adventure.stage.WorldStage stage = forge.adventure.stage.WorldStage.getInstance();
        if (stage == null || touched == null || touched.isEmpty())
            return;
        int cs = getChunkSize();
        java.util.HashSet<Long> chunks = new java.util.HashSet<>();
        for (long key : touched) {
            int tx = (int) (key >> 32);
            int wy = height - (int) (key & 0xffffffffL) - 1;
            for (int nx = tx - 1; nx <= tx + 1; nx++)
                for (int ny = wy - 1; ny <= wy + 1; ny++)
                    if (nx >= 0 && ny >= 0 && nx < width && ny < height)
                        chunks.add((long) (nx / cs) << 32 | ((ny / cs) & 0xffffffffL));
        }
        for (long c : chunks)
            stage.reloadBackgroundChunkObjects((int) (c >> 32), (int) (c & 0xffffffffL));
    }

    public List<PointOfInterest> getPointsOfInterest(Actor player) {
        return mapPoiIds.pointsOfInterest((int) player.getX() / data.tileSize / getChunkSize(), (int) player.getY() / data.tileSize / getChunkSize());
    }

    public List<PointOfInterest> getPointsOfInterest(int chunkX, int chunkY) {
        return mapPoiIds.pointsOfInterest(chunkX, chunkY);
    }

    public PointOfInterest findPointsOfInterest(String name) {
        return mapPoiIds.findPointsOfInterest(name);
    }

    public List<PointOfInterest> getAllPointOfInterest(){
        // mapPoiIds is only populated by generateNew()/load() - null here means no world exists
        // yet (confirmed via forge.log: GameHUD's singleton, and now TownCountActor inside it, is
        // constructed once as part of opening Adventure mode itself, before the player has picked
        // New Game/Continue/Load - not just lazily on first real gameplay frame as assumed).
        // Empty list is the correct "no towns yet" answer, not a crash.
        return mapPoiIds == null ? new ArrayList<>() : mapPoiIds.getAllPointOfInterest();
    }

    public int getChunkSize() {
        return (Math.max(Scene.getIntendedWidth(), Scene.getIntendedHeight())) / data.tileSize;
    }

    public void dispose() {
        drawingInfoCache.clear();
        // Engine merge 09.11: upstream's safeDispose (tolerates an already-disposed Pixmap) for the fog-of-war
        // pixmaps this plane adds too.
        // Round 289: globalTileDrawing is deliberately absent - this plane does not use upstream's shared tile
        // pixmap (see generateBiomeSprite). globalTexture is upstream's marker sheet and still belongs here.
        if (data != null) // engine merge 12.16 (upstream #13300): the padded map-sprite atlases
            data.disposeSprites();
        Forge.safeDispose(biomeImage, fogOfWarPixmap, fogTilePixmap, globalTexture);
    }

    /** Round 296: the world's generation seed (BarrierMountains lays its pieces out from it). */
    public long getSeed() {
        return seed;
    }

    public void setSeed(long seedOffset) {
        random.setSeed(seedOffset + seed);
    }

    public Texture getGlobalTexture() {
        if (globalTexture == null) {
            globalTexture = Forge.getAssets().getTexture(Config.instance().getFile("ui/sprite_markers.png"), true, true);
            System.out.print("Loading auxiliary sprites.\n");
        }
        return globalTexture;
    }

    public static final class AsyncSaveSnapshot implements Disposable {
        private SaveFileData data;

        private AsyncSaveSnapshot(SaveFileData data) {
            this.data = data;
        }

        public SaveFileData encode() {
            SaveFileData result = data;
            if (result == null) {
                throw new IllegalStateException("Snapshot already consumed");
            }
            data = null;
            return result;
        }

        @Override
        public void dispose() {
            data = null;
        }
    }

    public AsyncSaveSnapshot snapshotForAsyncSave() {
        if (biomeImage == null) {
            throw new IllegalStateException("World biome image is unavailable");
        }

        // save() reuses the cached PNG, so it is cheap enough for the calling thread.
        return new AsyncSaveSnapshot(save());
    }
}
