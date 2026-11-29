package forge.adventure.util;

import forge.adventure.data.AdventureQuestData;
import forge.adventure.data.ConfigData;
import forge.adventure.data.PointOfInterestData;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.stage.GameHUD;
import forge.adventure.world.World;
import forge.adventure.world.WorldSave;

/**
 * Dungeon rotation (user request 2026-08-08): generic hostile dungeons/caves appear and disappear
 * across the map over time, so the overworld doesn't stay static. Mechanism: hide/show via the
 * (now-honored) persisted {@link PointOfInterest#setActive} flag - hidden POIs stop rendering,
 * can't be entered, drop off the minimap on the next marker refresh, and are excluded from NEW
 * quest target selection (AdventureQuestStage already filters on getActive()). Reappearing in
 * place after a cooldown is the "new dungeon appears" half - true relocation isn't practical
 * (POI positions are baked into the chunk-indexed world registry at world-gen), and a returning
 * dungeon after 10-30 hidden days reads the same to the player.
 * <p>
 * Safety rules (see MOD_CHANGELOG.md for the full POI taxonomy this was derived from):
 * <ul>
 * <li>Only type "dungeon"/"cave" POIs carrying the "Hostile" tag rotate - castles, capitals,
 * towns, Spawn, all sideboss* types (Planeswalker/unique bosses), friendly caves (Oasis etc),
 * and DEBUGZONE are structurally excluded.</li>
 * <li>Anything tagged "Story" or belonging to a quest LINE ("Quest_*" name/tag) never rotates.</li>
 * <li>A dungeon currently targeted by an active STORY quest never despawns (timer just
 * re-rolls); one targeted by an active SIDE quest gets SIDEQUEST_EXTENSION_DAYS added instead of
 * despawning, and 3 loss-attempts before a defeat can despawn it.</li>
 * </ul>
 * Losing a duel inside a rotatable dungeon despawns it immediately (user spec) - unless it's an
 * active side-quest target, in which case the player gets MAX_QUEST_ATTEMPTS tries with an
 * "attempts remaining" warning each loss.
 * <p>
 * Opt-in per-plane via config.json ("dungeonRotationEnabled": true), default off - inert on
 * Shandalar and every other stock plane. All timers/counters persist on World (poiDespawnDay/
 * poiRespawnDay/poiFailedAttempts), keyed by PointOfInterest.getID().
 */
public class DungeonRotation {
    // Pool-based rotation (user redesign 2026-08-08): world-gen places POOL_MULTIPLIER times the
    // normal count of every rotatable dungeon/cave, only 1/POOL_MULTIPLIER start visible, and a
    // despawn activates a RESERVE location instead of the same spot returning later - dungeons
    // genuinely appear somewhere else. World.generateNew()'s placement loop reads this multiplier.
    public static final int POOL_MULTIPLIER = 5;
    // A visible dungeon lives dungeonLifespanMinDays..MaxDays before vanishing; a just-hidden location
    // can't be re-picked as a fresh spawn for dungeonSpotRestMinDays..MaxDays (so a vanished dungeon
    // doesn't pop straight back where it was). These were constants (20-60 and 10-30, "first-guess,
    // tune after testing") until round 244 (user: "let's trim the upper end from 60 day lifespan, to
    // 40") made them TuningData settings - read through the four helpers below, which also keep a
    // mis-set pair (max below min, or nothing at all) from ever reaching rollDays().
    private static int despawnMinDays() {
        return Math.max(1, Config.instance().getTuningData().dungeonLifespanMinDays);
    }
    private static int despawnMaxDays() {
        return Math.max(despawnMinDays(), Config.instance().getTuningData().dungeonLifespanMaxDays);
    }
    private static int respawnMinDays() {
        return Math.max(1, Config.instance().getTuningData().dungeonSpotRestMinDays);
    }
    private static int respawnMaxDays() {
        return Math.max(respawnMinDays(), Config.instance().getTuningData().dungeonSpotRestMaxDays);
    }
    // Per user spec, exactly: "+30 days added to the timer" for an active side-quest target,
    // "3 chances" on losses inside one.
    private static final int SIDEQUEST_EXTENSION_DAYS = 30;
    private static final int MAX_QUEST_ATTEMPTS = 3;

    private DungeonRotation() {}

    private static boolean isEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.dungeonRotationEnabled;
    }

    // The despawn-eligibility gate. Deliberately a whitelist shape (must be dungeon/cave AND
    // Hostile) with explicit story exclusions, so anything new/unusual added later defaults to
    // NOT rotating rather than vanishing by surprise. Public data-level variant so World's POI
    // placement loop can apply POOL_MULTIPLIER to exactly the same set.
    public static boolean isRotatableData(PointOfInterestData data) {
        return notRotatableReason(data) == null;
    }

    private static boolean isDungeonOrCave(PointOfInterestData data) {
        return data != null && ("dungeon".equalsIgnoreCase(data.type) || "cave".equalsIgnoreCase(data.type));
    }

    /**
     * Round 229: null when this POI data is rotatable, otherwise WHY it is not. This IS the rule -
     * isRotatableData() is just "no reason against" - so the gate and the explanation the log prints
     * for it (see logStays()) are one piece of code and cannot drift apart.
     * <p>
     * Why it exists: round 228's bug report was "I lost a duel in this dungeon, but it did not
     * disappear", and the log could not answer it, because onDungeonDefeat() and onDungeonClear()
     * returned without a word for anything not rotatable. The cause then was a NoRotate tag that did
     * not belong there; the next one should take one grep, not an investigation.
     */
    public static String notRotatableReason(PointOfInterestData data) {
        if (data == null)
            return "it has no POI data";
        if (!isDungeonOrCave(data))
            return "type '" + data.type + "' never rotates (only dungeons and caves do)";
        if (data.name == null || data.name.startsWith("Quest_") || "DEBUGZONE".equals(data.name) || "Test".equals(data.name))
            return "'" + data.name + "' is a quest or debug map";
        boolean hostile = false;
        if (data.questTags != null) {
            for (String tag : data.questTags) {
                if (tag == null)
                    continue; // real data has null entries (e.g. MageTowerC6)
                if ("Story".equals(tag) || tag.startsWith("Quest_"))
                    return "it is tagged " + tag + " - story and quest maps never vanish";
                // Round 184 (user-approved, after the "Fifth Shard" report): a map that locks part of itself
                // behind an item found in ANOTHER part of itself cannot be allowed to vanish mid-collection -
                // a LOSS inside a rotatable dungeon despawns it immediately, so losing one duel could put
                // the sealed door out of reach with its keys already in your pack. Round 228 corrected
                // WHICH maps do this: the five-shard cave and the two Blue Towers on
                // magetower_8_illusion.tmx. (Round 184 had also named the Evil Grove and the vampire
                // castle; their maps have no such gate.) dev-tools/norotate_scan.py decides it from the
                // maps themselves - run it after map edits.
                if ("NoRotate".equals(tag))
                    return "it is tagged NoRotate - it locks a door behind an item found inside it (dev-tools/norotate_scan.py)";
                if ("Hostile".equals(tag))
                    hostile = true;
            }
        }
        return hostile ? null : "it is not tagged Hostile";
    }

    /** Round 229: the one line that says a loss or a clear did NOT despawn a place, and why. */
    private static void logStays(String event, PointOfInterest poi, String reason) {
        System.out.println("[DungeonRotation] " + event + " at " + (poi == null ? "an unknown POI" : poi.getDisplayName())
                + " - it stays on the map: " + reason);
    }

    /**
     * Round 299 (user, after emptying Slime Hive: "I emptied the dungeon, but it remained. Can you check on that" - then:
     * lairs come back, "Any +Life should only be handed out once", every other reward "cut by 50%"). The 18 side-boss
     * lairs sat outside rotation by type (notRotatableReason() above), and rotation is also what takes an emptied place
     * off the map, so a lair stayed forever once emptied. A VANISHING lair - a sideboss* type tagged Hostile, minus
     * story / quest / NoRotate - now leaves when its boss is down and the player walks out with nothing left
     * (onLairExit), and comes back to the same spot after the spot rest, restocked (returnClearedLairs). Not tagged
     * Hostile, so staying for good: Skep (five shops inside) and the Unhallowed Abbey.
     * <p>
     * null when the place is a vanishing lair, otherwise why not - the log's answer, like notRotatableReason().
     */
    public static String lairStaysReason(PointOfInterestData data) {
        if (data == null)
            return "it has no POI data";
        if (isSetPiece(data))
            return null; // round 466: opted in by its data - its Story tag keeps it out of rotation, not out of this
        if (isClearReturner(data))
            return null; // round 468: a NoRotate dungeon leaves on a full clear and comes back like a lair
        if (!isLairType(data))
            return "type '" + data.type + "' is not a boss lair";
        if (data.name == null || data.name.startsWith("Quest_"))
            return "'" + data.name + "' is a quest map";
        boolean hostile = false;
        if (data.questTags != null) {
            for (String tag : data.questTags) {
                if (tag == null)
                    continue;
                if ("Story".equals(tag) || tag.startsWith("Quest_"))
                    return "it is tagged " + tag + " - story and quest maps never vanish";
                if ("NoRotate".equals(tag))
                    return "it is tagged NoRotate";
                if ("Hostile".equals(tag))
                    hostile = true;
            }
        }
        return hostile ? null : "it is not tagged Hostile";
    }

    public static boolean isVanishingLair(PointOfInterestData data) {
        return lairStaysReason(data) == null;
    }

    private static boolean isLairType(PointOfInterestData data) {
        return data != null && data.type != null && data.type.toLowerCase().startsWith("sideboss");
    }

    /**
     * Round 466 (the user: "The Valors Arena should disappear once you have killed all the Contenders and you leave" -
     * then, of its return: "the next time it appears, let's have all enemy contestants start with an extra 'Waste
     * Lands' besides any other bonuses already. So round 2 would be harder"). A place whose data sets leavesWhenBeaten
     * runs on a cleared boss lair's rules - it leaves on the walk-out, comes back to its own spot after the spot rest,
     * restocked, and its return visits pay what a lair's do (PlaceRewards) - with two differences: no boss to beat
     * (every duelist on it is a contender: MapStage.contendersLeft()), and a fresh start when it returns (its map
     * flags too - the arena's gate counts wins in one). Its returnStartCards go to every opponent once it is back
     * (MapStage.applyReturnStartCards()).
     */
    public static boolean isSetPiece(PointOfInterestData data) {
        return data != null && data.leavesWhenBeaten;
    }

    /**
     * Round 468 (a player on Discord, of a Blue Tower: "it does not disappear after beating every foe" - the user then
     * took the recommendation: "a NoRotate place leaves only on a full clear (every floor, nothing left) and comes back
     * restocked after a rest, like a boss lair. Losses and timers still never remove it"). NoRotate keeps a place that
     * locks a door behind an item found inside it from vanishing mid-collection - on a loss or its timer - and a full
     * clear cannot strand anything. A Hostile dungeon or cave tagged NoRotate (the Blue Towers, the Forgotten Cave), not
     * story or quest: the lair rules with no boss to beat - the walk-out's usual every-level, nothing-left test decides.
     */
    public static boolean isClearReturner(PointOfInterestData data) {
        if (!isDungeonOrCave(data) || data.name == null || data.name.startsWith("Quest_") || data.questTags == null)
            return false;
        boolean noRotate = false, hostile = false;
        for (String tag : data.questTags) {
            if (tag == null)
                continue;
            if ("Story".equals(tag) || tag.startsWith("Quest_"))
                return false;
            noRotate |= "NoRotate".equals(tag);
            hostile |= "Hostile".equals(tag);
        }
        return noRotate && hostile;
    }

    /**
     * Round 466/468: how many times a set piece's returnStartCards go to each opponent - one more for every time it has
     * been cleared, up to its returnStartCardsMax (the user, of Valor's Reach Arena: "Let's make this repeat for the 3 and
     * 4th visit also, each time add another land"). 0 before its first clear, or for any other place.
     */
    public static int returnStartCopies(PointOfInterest poi) {
        PointOfInterestData data = poi == null ? null : poi.getData();
        if (!isSetPiece(data) || data.returnStartCards == null || data.returnStartCards.length == 0)
            return 0;
        int clears = WorldSave.getCurrentSave().getWorld().getLairClearCount().getOrDefault(poi.getID(), 0);
        return Math.min(clears, Math.max(1, data.returnStartCardsMax));
    }

    /** Round 468: the returnStartCards line the log prints - "Wastes|EOC x2" from the second copy on. */
    private static String returnStartLine(PointOfInterest poi, int copies) {
        return String.join(", ", poi.getData().returnStartCards) + (copies > 1 ? " x" + copies : "");
    }

    /**
     * Round 299: a boss fell inside this place - MapStage.getReward() on the win, and PlaceRewards.noteEarlierDefeat()
     * at map load for a boss killed before this round (the user's Slime Hive). Recorded for vanishing lairs only: it
     * is what lets onLairExit() count the walk-out as a clear. An empty entrance level alone is not one - Tibalt's
     * Fortress keeps its bosses deeper down. Round 347 corrected the other example this named: the Strange Desert has NO
     * boss-flagged enemy in any of its 17 levels, so it never records one and never leaves the map - a permanent place
     * in practice, left that way (its five-shard gate is a one-time puzzle).
     */
    public static void onLairBossDefeated(PointOfInterest root, String bossName, boolean earlierVisit) {
        if (!isEnabled() || root == null || !isVanishingLair(root.getData()))
            return;
        World world = WorldSave.getCurrentSave().getWorld();
        if (world.getLairBossDownDay().containsKey(root.getID()))
            return;
        world.getLairBossDownDay().put(root.getID(), world.getCurrentDay());
        System.out.println("[TFR-Lair] " + root.getDisplayName() + ": its boss " + bossName + " is down"
                + (earlierVisit ? " (beaten on an earlier visit)" : "")
                + " - it leaves the map once you walk out with nothing left");
    }

    /**
     * Round 299: MapStage's exit rules for boss lairs (the rotatable-dungeon rules beside it no-op for them). Called on
     * every walk-out of a sideboss* place; the lair vanishes when its boss is down and nothing is left on the level the
     * player leaves from - the same "no enemies, no loot" test dungeons use - unless an active STORY quest points at it.
     * enemiesLeft: null when none are left, otherwise the names MapStage found (for the log).
     */
    public static void onLairExit(PointOfInterest poi, String enemiesLeft, boolean lootLeft) {
        if (!isEnabled() || poi == null
                || !(isLairType(poi.getData()) || isSetPiece(poi.getData()) || isClearReturner(poi.getData())))
            return;
        if (!poi.getActive()) {
            // Round 466: already off the map. Only a test teleport walks into a hidden place, and walking out of the
            // hidden arena counted its clear a second time - a lair has its boss-down mark, which its clear removes.
            System.out.println("[TFR-Lair] walked out of " + poi.getDisplayName() + " - it is already off the map");
            return;
        }
        World world = WorldSave.getCurrentSave().getWorld();
        String id = poi.getID();
        boolean setPiece = isSetPiece(poi.getData()); // round 466: enemiesLeft is its contenders, and there is no boss
        boolean noBoss = setPiece || isClearReturner(poi.getData()); // round 468: nor in a NoRotate dungeon
        String reason = lairStaysReason(poi.getData());
        if (reason == null && activeQuestStatus(poi) == QUEST_STORY)
            reason = "an active story quest targets it";
        if (reason == null && !noBoss && !world.getLairBossDownDay().containsKey(id))
            reason = "its boss has not been beaten";
        if (reason == null && enemiesLeft != null)
            reason = (setPiece ? "contenders are still standing (" : "enemies are still inside (") + enemiesLeft + ")";
        if (reason == null && lootLeft)
            reason = "loot is still on the floor";
        if (reason != null) {
            System.out.println("[TFR-Lair] walked out of " + poi.getDisplayName() + " - it stays on the map: " + reason);
            return;
        }
        int currentDay = world.getCurrentDay();
        int clears = world.getLairClearCount().getOrDefault(id, 0) + 1;
        world.getLairClearCount().put(id, clears);
        TfrAchievements.onPlaceCleared(world, poi.getData().name); // round 718: Into the Deep
        world.getLairBossDownDay().remove(id);
        poi.setActive(false);
        // A fresh roster when it returns, like a rotated dungeon (round 201) - round 443: on every level.
        for (forge.adventure.pointofintrest.PointOfInterestChanges levelChanges
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(id))
            levelChanges.clearFixedRoster();
        int backDay = currentDay + rollDays(world, respawnMinDays(), respawnMaxDays());
        world.getPoiRespawnDay().put(id, backDay);
        int copies = returnStartCopies(poi); // round 468: with this clear counted
        System.out.println("[TFR-Lair] " + poi.getDisplayName() + " cleared (clear #" + clears + ") - gone until day "
                + backDay + ", then back restocked on return-visit rewards"
                + (copies > 0 ? ", every opponent starting with " + returnStartLine(poi, copies) + " in play" : "")
                + (isClearReturner(poi.getData()) ? " (a NoRotate place: it left on a full clear - round 468)" : ""));
        if (setPiece) // round 466: a lone place vanishing behind the player is a surprise - say it comes back
            GameHUD.getInstance().addNotification(poi.getDisplayName() + " closes for the season - it will be back, and"
                    + " its contenders will be ready for you.");
        AdventureQuestController.instance().updateDungeonCleared(poi); // "clear N dungeons" counts an emptied lair too
        world.refreshWorldMapMarkers();
    }

    /**
     * Round 299: bring cleared boss lairs back to their own spot once the rest is over - restocked, and every visit
     * from now on is a return visit (PlaceRewards pays half). Unlike a dungeon a lair has no lifespan: it stays until
     * it is cleared again. Only lairs this class hid (a clear count) - anything hidden for another reason is left.
     */
    private static boolean returnClearedLairs(World world, int currentDay) {
        boolean changed = false;
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (poi.getActive() || !isVanishingLair(poi.getData()))
                continue;
            String id = poi.getID();
            Integer clears = world.getLairClearCount().get(id);
            if (clears == null)
                continue;
            Integer backDay = world.getPoiRespawnDay().get(id);
            if (backDay != null && currentDay < backDay)
                continue;
            returnLair(world, poi, "day " + currentDay + ", after clear #" + clears);
            changed = true;
        }
        return changed;
    }

    /** Round 299's return of a cleared lair to its own spot, restocked; round 389 also calls it for a quest target. */
    private static void returnLair(World world, PointOfInterest poi, String why) {
        String id = poi.getID();
        poi.setActive(true);
        world.getPoiRespawnDay().remove(id);
        world.getLairBossDownDay().remove(id);
        int restocked = restock(poi);
        // Round 466: a set piece starts its new season from scratch - the arena's gate opens on a win count kept in a
        // map flag, which would otherwise let the player straight through to the champion.
        // Round 932 (Fable P2-6): a clear-returner too. restock() brought its NPCs back with their old count, so a grant
        // gated on enemiesDefeated (Court of Paliano, Mtenda Mesa, the Dueling Club) paid at the door every return.
        int flags = 0;
        boolean newSeason = isSetPiece(poi.getData()) || isClearReturner(poi.getData());
        if (newSeason)
            flags = resetMapFlags(poi);
        int copies = returnStartCopies(poi); // round 468
        System.out.println("[TFR-Lair] " + poi.getDisplayName() + " is back on the map (" + why + "): " + restocked
                + " enemies/rewards restocked - return visits pay half, no +Life, no signature item"
                + (newSeason ? "; a new season: " + flags + " map flag(s) reset"
                        + (copies > 0 ? ", every opponent starts with " + returnStartLine(poi, copies) + " in play" : "")
                        : ""));
    }

    /**
     * Round 389 (a player on Discord: "I also completed the pest control quest and received it again, but the hive for
     * the second quest does not exist; my arrow is pointing to something invisible"). Pest Control targets the one place
     * tagged Xira - Xira's Hive, a vanishing lair - and a lair the player emptied is off the map for its rest. The quest
     * stage's fallback binds a hidden place when no visible one carries the tag, and onQuestTargetBound() brings a hidden
     * DUNGEON back for it, but returned at once for a lair (not rotatable), so the arrow pointed at nothing. Now a lair
     * a quest needs comes back early: when the quest binds it, and on load for a quest already pointing at a hidden one
     * (a quest's saved target is its own copy of the place, so the world's place is looked up by id).
     */
    private static boolean returnLairForQuest(World world, PointOfInterest poi, String why) {
        if (poi == null || poi.getActive() || !isVanishingLair(poi.getData()) || isRetired(poi))
            return false;
        returnLair(world, poi, why);
        world.refreshWorldMapMarkers();
        return true;
    }

    /** Round 389: on load - every hidden lair a quest in the log still needs comes back. Round 1101: and every hidden
     *  rotatable dungeon (returnDungeonForQuest). */
    public static void returnQuestTargetLairs(World world) {
        if (!isEnabled() || world == null || Current.player() == null)
            return;
        java.util.Map<String, String> needed = new java.util.HashMap<>();
        for (AdventureQuestData quest : Current.player().getQuests())
            for (PointOfInterest target : quest.getAllPendingTargetPOIs())
                if (target != null && target.getID() != null)
                    needed.put(target.getID(), quest.name);
        if (needed.isEmpty())
            return;
        for (PointOfInterest poi : world.getAllPointOfInterest())
            if (needed.containsKey(poi.getID())
                    && !returnLairForQuest(world, poi, "the quest '" + needed.get(poi.getID()) + "' points at it - repaired on load"))
                returnDungeonForQuest(world, poi, needed.get(poi.getID()));
    }

    /**
     * Round 1101 (Krozzork on Discord, 1.30: "The quest marker still points to the spot but I can't enter it"): until this
     * round a walk-out with nothing left hid a rotatable dungeon a side quest still pointed at (onDungeonClear spared
     * story quests only), so saves hold quests aimed at a hidden place. On load such a place comes back to its own spot as
     * the player left it: what they beat and took stays beaten and taken, and its map flags (the temple's win count)
     * are kept - it is the same visit, not a new appearance. Its timer is a quest target's (a fresh lifetime + 30 days).
     * A place retired for good stays retired.
     */
    private static boolean returnDungeonForQuest(World world, PointOfInterest poi, String quest) {
        if (poi == null || poi.getActive() || !isRotatable(poi) || isRetired(poi))
            return false;
        String id = poi.getID();
        int currentDay = world.getCurrentDay();
        poi.setActive(true);
        world.getPoiRespawnDay().remove(id);
        world.getPoiFailedAttempts().remove(id);
        world.getPoiLootedDay().remove(id);
        world.getPoiLootHeldDay().remove(id);
        world.getPoiDespawnDay().put(id,
                currentDay + rollDays(world, despawnMinDays(), despawnMaxDays()) + SIDEQUEST_EXTENSION_DAYS);
        DungeonSources.onAppeared(world, poi, currentDay);
        int kept = 0, flags = 0;
        for (forge.adventure.pointofintrest.PointOfInterestChanges changes
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(id)) {
            kept += changes.getDeletedObjectCount();
            flags += changes.getMapFlags().size();
        }
        world.refreshWorldMapMarkers();
        System.out.println("[TFR-QuestTarget] repaired on load: " + poi.getDisplayName() + " was off the map while the quest \""
                + quest + "\" points at it - back on its spot as the player left it (" + kept + " enemies/pickups stay gone, "
                + flags + " map flag(s) kept), despawns day " + world.getPoiDespawnDay().get(id));
        return true;
    }

    /**
     * Round 299, found while building the lair return: a place that came back from rotation came back EMPTY. The save
     * remembers every enemy defeated and every reward taken in it (PointOfInterestChanges.deletedObjects, one set per
     * level) and nothing forgot that on the way back, so a reused reserve spot loaded without whatever the player had
     * already taken there. Forgets it for the place and every level below it; returns how many objects came back.
     * Callers: the lair return above, activateFromReserve() and a quest force-spawn.
     */
    static int restock(PointOfInterest poi) {
        int objects = 0;
        for (forge.adventure.pointofintrest.PointOfInterestChanges changes
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(poi.getID())) {
            objects += changes.getDeletedObjectCount();
            changes.clearDeletedObjects();
        }
        return objects;
    }

    /**
     * Round 798 (found while designing the gauntlet dungeons): restock() brings the enemies back but not the map flags,
     * so a place back from the reserve kept the win counts its gates open on. The Mages' Fort's ward opened at once on
     * its second appearance, and a gauntlet would let the player walk past its Apprentices. Round 466 already reset a
     * returning set piece; a reserve return now does the same for any place. Returns how many flags were reset.
     */
    static int resetMapFlags(PointOfInterest poi) {
        int flags = 0;
        for (forge.adventure.pointofintrest.PointOfInterestChanges changes
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(poi.getID())) {
            flags += changes.getMapFlags().size();
            changes.getMapFlags().clear();
        }
        return flags;
    }

    /**
     * Round 844 (Fable review P2-3): a quest that binds a dungeon brings its enemies and gates back
     * (PointOfInterestChanges.resetDeletedObjectsRecursive), so its gates must close again too - the Mages' Fort's
     * ward opened at once after "Eviction Notice" restored its wizards. Clears the tree's map flags like a reserve
     * return, but keeps the gauntlet's drawn group (GauntletGroups.GROUP): the restored enemies keep their theme.
     * Returns how many flags were reset.
     */
    public static int resetMapFlagsForQuest(PointOfInterest poi, String quest) {
        int flags = 0;
        for (forge.adventure.pointofintrest.PointOfInterestChanges changes
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(poi.getID())) {
            java.util.Map<String, Byte> map = changes.getMapFlags();
            Byte group = map.get(GauntletGroups.GROUP);
            flags += map.size() - (group == null ? 0 : 1);
            map.clear();
            if (group != null)
                map.put(GauntletGroups.GROUP, group);
        }
        if (flags > 0)
            System.out.println("[DungeonRotation] quest \"" + quest + "\" bound " + poi.getDisplayName()
                    + ": its enemies are back, map flags reset: " + flags + " (gates closed)");
        return flags;
    }

    /**
     * Round 798 (user-approved 2026-10-28): a gauntlet dungeon (tagged Gauntlet) is three Apprentices, two Adepts and a
     * Master in a row before its chest, so a loss at the Master would otherwise throw away five wins. A loss keeps it on
     * the map with its beaten enemies still beaten; its timer still runs.
     */
    public static boolean isGauntlet(PointOfInterestData data) {
        if (data == null || data.questTags == null)
            return false;
        for (String tag : data.questTags)
            if ("Gauntlet".equals(tag))
                return true;
        return false;
    }

    static boolean isRotatable(PointOfInterest poi) {
        return poi != null && isRotatableData(poi.getData());
    }

    /**
     * Called once from World.generateNew() right after POI placement, BEFORE the minimap/marker
     * bake - the placement loop placed POOL_MULTIPLIER x the normal count of every rotatable
     * dungeon/cave, and this hides all but 1/POOL_MULTIPLIER of them (the rest become the reserve
     * pool despawning dungeons swap into). The visible density therefore matches a non-rotation
     * world exactly. The active target persists on World so the daily tick can keep the visible
     * count level for the whole game.
     */
    public static void initializeNewWorld(World world) {
        if (!isEnabled())
            return;
        java.util.List<PointOfInterest> rotatable = new java.util.ArrayList<>();
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (isRotatable(poi))
                rotatable.add(poi);
        }
        if (rotatable.isEmpty())
            return;
        // Round 394: each kind of place starts with its own share on the map (typeQuota) - one shuffled draw over all of
        // them put 5 of the 10 Mind Slaver's Encampments by the user's start, where the data asks for 2.
        java.util.Collections.shuffle(rotatable, world.getRandom());
        java.util.Map<String, int[]> tally = typeTally(world);
        java.util.Map<String, Integer> shown = new java.util.HashMap<>();
        int activeTarget = 0;
        for (PointOfInterest poi : rotatable) {
            String type = typeKey(poi);
            int n = shown.getOrDefault(type, 0);
            if (n < typeQuota(tally.get(type)[0]) && !isNotYet(poi, world.getCurrentDay())) { // round 513
                shown.put(type, n + 1);
                activeTarget++;
                DungeonSources.onAppeared(world, poi, world.getCurrentDay()); // round 377: their age starts
            } else {
                poi.setActive(false); // reserve pool - no cooldown, immediately swappable
                if (isNotYet(poi, world.getCurrentDay()))
                    System.out.println("[DungeonRotation] new world: " + poi.getDisplayName()
                            + " held in the reserve until day " + poi.getData().notBeforeDay + " (round 513)");
            }
        }
        world.setPoiActiveTarget(activeTarget);
        world.setRotationBalanced(BALANCE_VERSION);
        System.out.println("[DungeonRotation] new world: " + activeTarget + " of " + rotatable.size()
                + " rotatable dungeons/caves active, the rest held in reserve - each kind at its share (round 394)");
    }

    private static final int QUEST_NONE = 0, QUEST_SIDE = 1, QUEST_STORY = 2;

    // Whether a live quest in the player's log currently targets this POI instance - the
    // static "Sidequest" tag on POI data only marks quest-pool ELIGIBILITY and is deliberately
    // ignored here; what protects a dungeon is a live quest actually pointing at it.
    // Checks EVERY still-pending stage's target, not just the currently-active stage's
    // (2026-08-16 review finding: initialize() binds all stages' targets at quest generation,
    // so a Clear stage behind an unmet prerequisite already holds a bound dungeon - the old
    // getTargetPOI()-based check ignored it, and that dungeon could despawn before the player
    // ever advanced far enough to need it).
    private static int activeQuestStatus(PointOfInterest poi) {
        AdventureQuestData quest = questHolding(Current.player().getQuests(), poi.getID());
        return quest == null ? QUEST_NONE : quest.storyQuest ? QUEST_STORY : QUEST_SIDE; // strongest protection wins
    }

    /**
     * Round 1101: the unfinished quest that still points at the place with this id - a story quest before a side quest
     * (the strongest hold), null when none. The pure half of activeQuestStatus(), shared with the clear rule and the
     * load repair, so a test can read it without a save.
     */
    public static AdventureQuestData questHolding(Iterable<AdventureQuestData> quests, String poiId) {
        if (quests == null || poiId == null)
            return null;
        AdventureQuestData side = null;
        for (AdventureQuestData quest : quests) {
            if (quest == null)
                continue;
            for (PointOfInterest target : quest.getAllPendingTargetPOIs()) {
                if (target == null || !poiId.equals(target.getID()))
                    continue;
                if (quest.storyQuest)
                    return quest;
                if (side == null)
                    side = quest;
            }
        }
        return side;
    }

    /**
     * Round 1101 (follow-up; the user's pick: "Place lost, quest fails"): the third loss at a side-quest target loses the
     * place, and every unfinished side quest pointing at it fails with it, so nothing in the log points at an empty
     * spot. Fails them (AdventureQuestData.fail(); showQuestDialogs() takes them out of the log right after the loss) and
     * returns them. Story quests are never here: a story target never vanishes.
     */
    public static java.util.List<AdventureQuestData> failQuestsLostWith(Iterable<AdventureQuestData> quests, String poiId) {
        java.util.List<AdventureQuestData> failed = new java.util.ArrayList<>();
        if (quests == null || poiId == null)
            return failed;
        for (AdventureQuestData quest : quests) {
            if (quest == null || quest.storyQuest || quest.failed)
                continue;
            for (PointOfInterest target : quest.getAllPendingTargetPOIs()) {
                if (target != null && poiId.equals(target.getID())) {
                    quest.fail();
                    failed.add(quest);
                    break;
                }
            }
        }
        return failed;
    }

    /**
     * Round 1101 (Krozzork on Discord, 1.30: "I was on the tides give, the tides take quest. I exited the dungeon before
     * completing and the dungeon icon disappeared. The quest marker still points to the spot but I can't enter it"): why
     * a clear (or a walk-out with nothing left) must leave this place on the map - null when it may go. Until this round
     * only a story quest kept it: a side quest was let go on the reasoning that its own Clear objective is met by the
     * same event. That holds for a Clear stage only. Svyelunite Temple's quest counts 18 wins in a map flag, and the
     * temple reads as clear from the first step (all 70 of its fighters carry a defeatDialog, so none holds the clear -
     * MapStage.holdsTheClear), so taking its 8 pickups and walking out hid it mid-quest. Now any unfinished quest stage
     * that points at the place keeps it; a Clear stage is complete by the time of the walk-out (its MATCHCOMPLETE event
     * runs right after the win-time call), so that walk-out still takes the place, one exit later at most.
     */
    public static String clearKeepsReason(Iterable<AdventureQuestData> quests, String poiId) {
        AdventureQuestData quest = questHolding(quests, poiId);
        if (quest == null)
            return null;
        return "the " + (quest.storyQuest ? "story" : "side") + " quest \"" + quest.name + "\" still points at it";
    }

    /**
     * Called by AdventureQuestStage the moment a quest stage binds this POI as its target
     * (2026-08-16 user request: "confirm the dungeon actually exists... if not, we need to
     * spawn that into existence. Also, when given we need to add 30 days to that location's
     * despawn timer"). Two jobs: (1) if the chosen POI is currently a hidden reserve slot,
     * force-spawn it - setActive(true), clear its cooldown/attempt bookkeeping, refresh the
     * minimap - so a quest never points at a location the player can't see or enter; (2) either
     * way, push its despawn day out by SIDEQUEST_EXTENSION_DAYS so the freshly-given quest has
     * a guaranteed runway regardless of how far through its natural lifetime the dungeon
     * already was. Harmless no-op for non-rotatable targets (towns, story dungeons, bosses) and
     * on planes without rotation. May briefly leave one more dungeon active than
     * poiActiveTarget - activateFromReserve() only ever fills UP to the target, never culls,
     * so the density self-corrects at the next natural despawn.
     */
    public static void onQuestTargetBound(PointOfInterest poi) {
        if (!isEnabled())
            return;
        if (!isRotatable(poi)) {
            returnLairForQuest(WorldSave.getCurrentSave().getWorld(), poi, "a new quest targets it"); // round 389
            return;
        }
        if (isRetired(poi)) {
            // Round 347: AdventureQuestStage no longer offers a retired place at all; this guards any other caller. A
            // place retired for good never comes back, not even for a quest - the Demon's Bargain would deal again.
            System.out.println("[DungeonRotation] " + poi.getDisplayName() + " is retired for good ("
                    + poi.getData().retireOnQuestFlag + ") - not spawned as a quest target");
            return;
        }
        World world = WorldSave.getCurrentSave().getWorld();
        int currentDay = world.getCurrentDay();
        String id = poi.getID();
        if (!poi.getActive()) {
            poi.setActive(true);
            restock(poi); // round 299: a spot the player emptied before comes back full
            resetMapFlags(poi); // round 798: and its gates closed
            world.getPoiRespawnDay().remove(id);
            world.getPoiFailedAttempts().remove(id);
            world.getPoiLootedDay().remove(id); // round 128
            world.getPoiLootHeldDay().remove(id); // round 290: a new incarnation starts with no hold
            world.getPoiDespawnDay().put(id,
                    currentDay + rollDays(world, despawnMinDays(), despawnMaxDays()) + SIDEQUEST_EXTENSION_DAYS);
            DungeonSources.onAppeared(world, poi, currentDay); // round 377
            world.refreshWorldMapMarkers();
            System.out.println("[DungeonRotation] " + poi.getDisplayName()
                    + " force-spawned from reserve as a new quest target, despawns day " + world.getPoiDespawnDay().get(id));
        } else {
            Integer despawnDay = world.getPoiDespawnDay().get(id);
            int base = despawnDay != null ? despawnDay : firstDespawnDay(world, poi, currentDay + 1);
            world.getPoiDespawnDay().put(id, base + SIDEQUEST_EXTENSION_DAYS);
            System.out.println("[DungeonRotation] quest target " + poi.getDisplayName()
                    + " timer extended " + SIDEQUEST_EXTENSION_DAYS + " days, despawns day " + world.getPoiDespawnDay().get(id));
        }
    }

    /** Called from WorldStage's day-change block, alongside the other daily systems. */
    public static void processDaysPassed(int newDayCount) {
        if (!isEnabled())
            return;
        World world = WorldSave.getCurrentSave().getWorld();
        boolean changed = returnClearedLairs(world, newDayCount); // round 299
        java.util.List<PointOfInterest> activeRotatable = new java.util.ArrayList<>();
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (isRotatable(poi) && poi.getActive())
                activeRotatable.add(poi);
        }
        // Old save / pre-pool world: lock the target to whatever's currently visible, preserving
        // that world's density (a NEW world's target was set by initializeNewWorld() instead, to
        // 1/POOL_MULTIPLIER of its deliberately-overprovisioned pool).
        if (world.getPoiActiveTarget() <= 0 && !activeRotatable.isEmpty())
            world.setPoiActiveTarget(activeRotatable.size());
        for (PointOfInterest poi : activeRotatable) {
            String id = poi.getID();
            if (isRetired(poi)) { // round 334: its prize is paid - off the map for good
                poi.setActive(false);
                world.getPoiDespawnDay().remove(id);
                changed = true;
                System.out.println("[DungeonRotation] " + poi.getDisplayName() + " retired for good - the player holds "
                        + poi.getData().retireOnQuestFlag);
                continue;
            }
            if (isNotYet(poi, newDayCount) && activeQuestStatus(poi) == QUEST_NONE) {
                // Round 513: showing before its day (a world made before this round) - back to the reserve, no cooldown.
                poi.setActive(false);
                world.getPoiDespawnDay().remove(id);
                changed = true;
                System.out.println("[DungeonRotation] " + poi.getDisplayName() + " back to the reserve until day "
                        + poi.getData().notBeforeDay);
                continue;
            }
            Integer despawnDay = world.getPoiDespawnDay().get(id);
            if (despawnDay == null) {
                // First sight of this POI (fresh world, newly activated, or a save predating the
                // feature) - seed a lifetime rather than despawning anything on day one.
                world.getPoiDespawnDay().put(id, firstDespawnDay(world, poi, newDayCount));
                continue;
            }
            // Round 244: a timer rolled under a LONGER ceiling (the 60 days before this round, or a
            // settings value since lowered) is pulled in to today's ceiling, so shortening the lifespan
            // takes effect in a running save instead of weeks later. Never for a quest target - its
            // runway (SIDEQUEST_EXTENSION_DAYS, the story re-roll) is deliberately longer than any lifespan.
            if (despawnDay - newDayCount > despawnMaxDays() && activeQuestStatus(poi) == QUEST_NONE) {
                int pulledIn = newDayCount + despawnMaxDays();
                System.out.println("[DungeonRotation] " + poi.getDisplayName() + " had " + (despawnDay - newDayCount)
                        + " days left, more than the " + despawnMaxDays() + "-day lifespan ceiling - despawn day "
                        + despawnDay + " -> " + pulledIn);
                world.getPoiDespawnDay().put(id, pulledIn);
                continue;
            }
            if (newDayCount < despawnDay)
                continue;
            int questStatus = activeQuestStatus(poi);
            if (questStatus == QUEST_STORY) {
                // Never pull a story quest's target out from under the player - just re-roll.
                world.getPoiDespawnDay().put(id, newDayCount + rollDays(world, despawnMinDays(), despawnMaxDays()));
            } else if (questStatus == QUEST_SIDE) {
                // Active side quest points here - "30 days should be added to the timer before it
                // disappears" (user spec). Re-extended each time it comes due while the quest is
                // still active, so a long-running quest keeps its target.
                world.getPoiDespawnDay().put(id, despawnDay + SIDEQUEST_EXTENSION_DAYS);
                System.out.println("[DungeonRotation] " + poi.getDisplayName() + " is a side-quest target, extending its timer " + SIDEQUEST_EXTENSION_DAYS + " days");
            } else if (world.getPoiLootHeldDay().containsKey(id)) {
                // Round 257 (user: "Don't de-spawn till all loot is cleared"): the player has been here and left
                // reward objects on the floor. Hold the place and re-roll, so the timer does not simply pile up
                // and fire the moment the loot is taken.
                world.getPoiDespawnDay().put(id, newDayCount + rollDays(world, despawnMinDays(), despawnMaxDays()));
                System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName()
                        + " still has loot in it - its despawn is held (timer re-rolled)");
            } else {
                hidePoi(world, poi, newDayCount, null);
                changed = true;
            }
        }
        changed |= activateFromReserve(world, newDayCount);
        // Batched minimap refresh (2026-08-26 perf, user-approved trade-off): the [TFR-DayTick]
        // instrumentation attributed a steady ~120ms of every late-game day-rollover to this one
        // call - refreshWorldMapMarkers() is a FULL minimap ground rebake + marker redraw + fog
        // pixmap rebuild, and by mid-game the rotation genuinely changes something almost every
        // day. Daily rotation changes now only mark the map dirty, and the heavy refresh runs at
        // most once per MARKER_REFRESH_INTERVAL_DAYS - a despawned dungeon's minimap icon can
        // linger up to that many days stale (it's already non-enterable and gone from the main
        // map immediately; only the baked minimap pixels lag). Player-driven paths stay
        // immediate: quest force-spawns (extendForQuestTarget) and the player personally
        // clearing/defeating a dungeon (onDungeonDefeat/onDungeonClear) still call
        // refreshWorldMapMarkers() directly - those are rare, player-visible moments.
        // Round 190: the batching state and interval moved to the shared MapMarkerRefresh, so this
        // system and TerritoryControl's guard-level pass (which was still refreshing unbatched -
        // see its own comment, and MapMarkerRefresh's javadoc for the measurement that caught it)
        // COALESCE into one rebake instead of each keeping its own schedule and both potentially
        // firing on the same day. Behaviour here is unchanged: mark dirty daily, and the flush
        // WorldStage runs once per day rollover does at most one refresh per interval.
        if (changed)
            MapMarkerRefresh.markDirty();
    }

    /**
     * Forget this system's session-local state. Called from WorldStage.clearCache() (every Load and
     * every new world). The marker-refresh baseline that used to live here moved to
     * {@link MapMarkerRefresh#resetSessionState()}, which WorldStage.clearCache() now also calls.
     */
    public static void resetSessionState() {
        MapMarkerRefresh.resetSessionState();
        fadeLogged.clear(); // round 791: a load logs each place's fade line once again
    }

    // Pool-swap: bring RESERVE locations into play until the visible count is back at the
    // target - a despawned dungeon is thereby replaced by one appearing somewhere ELSE on the
    // map (user redesign 2026-08-08), not by the same spot returning later. A just-hidden
    // location's cooldown (poiRespawnDay) keeps it out of the draw for 10-30 days so despawns
    /** Round 334 (the user, of the Sphinx's Sanctum: "after it pays, the dungeon should not ever re-appear"): a place
     *  whose PointOfInterestData.retireOnQuestFlag the player holds. The day tick deactivates it and the reserve never
     *  activates it again; round 347: nor does a quest (AdventureQuestStage drops it from every target pool,
     *  onQuestTargetBound() refuses it). The flag is per game, so a new game gets the place back. */
    public static boolean isRetired(PointOfInterest poi) {
        String flag = poi == null || poi.getData() == null ? null : poi.getData().retireOnQuestFlag;
        return flag != null && !flag.isEmpty() && Current.player() != null && Current.player().checkQuestFlag(flag);
    }

    /** Round 513 (the user: "the Sphinx cave should not appear in the first week"): a place whose
     *  PointOfInterestData.notBeforeDay is still ahead. A new world starts it in the reserve, the reserve skips it, the
     *  day tick puts back one already showing (a world made before this round), and no quest picks it - until that day. */
    public static boolean isNotYet(PointOfInterest poi) {
        World world = WorldSave.getCurrentSave() == null ? null : WorldSave.getCurrentSave().getWorld();
        return world != null && isNotYet(poi, world.getCurrentDay());
    }

    private static boolean isNotYet(PointOfInterest poi, int day) {
        int from = poi == null || poi.getData() == null ? 0 : poi.getData().notBeforeDay;
        return from > 0 && day < from;
    }

    // don't bounce straight back.
    private static boolean activateFromReserve(World world, int currentDay) {
        int activeCount = 0;
        java.util.List<PointOfInterest> eligibleReserve = new java.util.ArrayList<>();
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (!isRotatable(poi))
                continue;
            if (poi.getActive()) {
                activeCount++;
                continue;
            }
            if (isRetired(poi))
                continue; // round 334: never comes back
            if (isNotYet(poi, currentDay))
                continue; // round 513: not before its day
            Integer cooldownUntil = world.getPoiRespawnDay().get(poi.getID());
            if (cooldownUntil == null || currentDay >= cooldownUntil)
                eligibleReserve.add(poi);
        }
        int target = world.getPoiActiveTarget();
        boolean changed = false;
        java.util.Map<String, int[]> tally = typeTally(world);
        while (activeCount < target && !eligibleReserve.isEmpty()) {
            // Round 394: a kind below its share first - a dungeon that leaves is mostly replaced by its own kind or
            // another one short of its share, so the mix stays what the data asks for.
            java.util.List<PointOfInterest> under = new java.util.ArrayList<>();
            java.util.List<PointOfInterest> overflow = new java.util.ArrayList<>(); // round 433
            for (PointOfInterest p : eligibleReserve) {
                String key = typeKey(p);
                int[] t = tally.get(key);
                if (t != null && t[1] < typeQuota(t[0]))
                    under.add(p);
                else if (!isGroupKey(key))
                    overflow.add(p);
            }
            // Round 433: every kind at its share and the target still unmet (a kind's copies all retired or resting) -
            // any kind may go one over, but a rotation group never does (Deep Caverns stays one at a time).
            java.util.List<PointOfInterest> from = !under.isEmpty() ? under : overflow;
            if (from.isEmpty())
                break;
            PointOfInterest pick = from.get(world.getRandom().nextInt(from.size()));
            eligibleReserve.remove(pick);
            bringIn(world, pick, currentDay, tally);
            activeCount++;
            changed = true;
        }
        // Round 516 (code review of round 513): a place held back by notBeforeDay took no slot when the world was made,
        // so on its day the map is already at its target without it. In the week its day opens, a kind still below its
        // share brings one in anyway - one over the target, like a quest's force-spawn; the next despawn evens it out.
        for (PointOfInterest p : new java.util.ArrayList<>(eligibleReserve)) {
            int from = p.getData() == null ? 0 : p.getData().notBeforeDay;
            if (from <= 0 || currentDay >= from + 7)
                continue;
            int[] t = tally.get(typeKey(p));
            if (t == null || t[1] >= typeQuota(t[0]))
                continue;
            eligibleReserve.remove(p);
            bringIn(world, p, currentDay, tally);
            System.out.println("[DungeonRotation] " + p.getDisplayName() + " - its first day (" + from
                    + ") has come; in above the target (round 516)");
            changed = true;
        }
        return changed;
    }

    /** One reserve place onto the map today: restocked, its bookkeeping cleared, a fresh lifespan, a source from today. */
    private static void bringIn(World world, PointOfInterest pick, int currentDay, java.util.Map<String, int[]> tally) {
        int[] pickTally = tally.get(typeKey(pick));
        if (pickTally != null)
            pickTally[1]++;
        pick.setActive(true);
        int restocked = restock(pick); // round 299: a spot the player emptied before comes back full
        if (restocked > 0)
            System.out.println("[DungeonRotation] " + pick.getDisplayName() + " restocked: " + restocked
                    + " enemies/rewards from an earlier visit are back");
        int flags = resetMapFlags(pick); // round 798
        if (flags > 0)
            System.out.println("[DungeonRotation] " + pick.getDisplayName() + " map flags reset: " + flags
                    + " from an earlier visit (its gates start closed)");
        world.getPoiRespawnDay().remove(pick.getID());
        world.getPoiFailedAttempts().remove(pick.getID());
        world.getPoiLootedDay().remove(pick.getID()); // round 128
        world.getPoiLootHeldDay().remove(pick.getID()); // round 290: nor does one back from reserve
        world.getPoiDespawnDay().put(pick.getID(), currentDay + rollDays(world, despawnMinDays(), despawnMaxDays()));
        DungeonSources.onAppeared(world, pick, currentDay); // round 377: a source from today
        System.out.println("[DungeonRotation] " + pick.getDisplayName() + " has appeared on the map");
    }

    /**
     * Called from MapStage.exitDungeon() when the player was DEFEATED inside a dungeon/cave.
     * Non-rotatable POIs (story dungeons, bosses, towns...) are untouched - the plain "kicked
     * out" behavior stays exactly as it was for them.
     */
    public static void onDungeonDefeat(PointOfInterest poi) {
        if (!isEnabled())
            return;
        if (!isRotatable(poi)) {
            // Round 229: losses are rare, so every one of them says so - a castle, a boss lair and a
            // NoRotate cave all get their line, and "why is it still here" is answered by the log.
            logStays("defeat", poi, poi == null ? "the map has no root POI"
                    : isLairType(poi.getData()) ? "a boss lair leaves the map only when it is cleared (round 299)"
                    : isSetPiece(poi.getData()) ? "it leaves the map only when its contenders are beaten (round 466)"
                    : isClearReturner(poi.getData()) ? "a NoRotate place leaves the map only on a full clear (round 468)"
                    : notRotatableReason(poi.getData()));
            return;
        }
        if (isGauntlet(poi.getData())) {
            logStays("defeat", poi, "a gauntlet keeps its place and its beaten enemies on a loss; its timer still runs (round 798)");
            return;
        }
        World world = WorldSave.getCurrentSave().getWorld();
        int questStatus = activeQuestStatus(poi);
        if (questStatus == QUEST_STORY) {
            logStays("defeat", poi, "an active story quest targets it"); // round 229
            return; // story targets never vanish, defeat or not
        }
        int currentDay = world.getCurrentDay();
        if (questStatus == QUEST_SIDE) {
            int attempts = world.getPoiFailedAttempts().getOrDefault(poi.getID(), 0) + 1;
            world.getPoiFailedAttempts().put(poi.getID(), attempts);
            int remaining = MAX_QUEST_ATTEMPTS - attempts;
            if (remaining > 0) {
                // Bold, not color markup - notifications render tint-black, which erases inline
                // colors (see GameHUD.addNotification()'s comment).
                GameHUD.getInstance().addNotification("Defeated at " + poi.getDisplayName() + " - "
                        + remaining + " attempt" + (remaining == 1 ? "" : "s") + " remaining before it is lost!"); // round 549: no bold - it smears
                System.out.println("[DungeonRotation] defeat at side-quest target " + poi.getDisplayName() + ", " + remaining + " attempt(s) remaining");
                return;
            }
            // Round 1101 (follow-up; the user's pick "Place lost, quest fails"): the quest goes with the place - it
            // used to stay in the log, its marker on an empty spot.
            java.util.List<AdventureQuestData> lostQuests = failQuestsLostWith(Current.player().getQuests(), poi.getID());
            StringBuilder names = new StringBuilder();
            for (AdventureQuestData quest : lostQuests)
                names.append(names.length() == 0 ? "" : ", ").append('"').append(quest.name).append('"');
            System.out.println("[TFR-QuestTarget] third loss at " + poi.getDisplayName() + ": the place is lost"
                    + (lostQuests.isEmpty() ? "" : " and the quest " + names + " fails with it"));
            hidePoi(world, poi, currentDay, "Your final attempt at " + poi.getDisplayName() + " has failed - it is lost!"
                    + (lostQuests.isEmpty() ? "" : " The quest " + names + " fails with it."));
        } else {
            // 2026-08-19 user request: routine, non-quest despawns fire constantly over a normal
            // playthrough - no popup for this case (the "N attempts remaining" side-quest warning
            // above and the final-loss message stay, since those carry real quest-risk info).
            hidePoi(world, poi, currentDay, null);
        }
        activateFromReserve(world, currentDay); // a replacement appears elsewhere - density stays level
        world.refreshWorldMapMarkers();
    }

    /**
     * Called from MapStage's dungeon-exit rules when the player leaves a dungeon/cave they have
     * stripped of every reward pickup while live enemies are still inside (user request
     * 2026-09-06: "If a player visits a dungeon and takes all resources out of the dungeon, so
     * only enemies are left, the dungeon timer should be cut in half - the time from it
     * disappearing / cycling"). The complement of {@link #onDungeonClear}: that one fires when
     * BOTH the loot and the enemies are gone and despawns outright; this one fires when only the
     * loot is gone and the place is still guarded, and merely brings the despawn forward.
     * <p>
     * "Cut in half" is applied to the REMAINING days, not to the original lifetime - a cave with
     * 40 of its 50 days left goes to 20 remaining, not to 25. Half of nothing is nothing, so a
     * dungeon already inside its last day is left alone rather than being yanked out from under a
     * player who is standing in it. The factor is TuningData.dungeonLootedDespawnFactor (0.5),
     * clamped to (0, 1] so a mis-set value can never extend the timer through this path.
     * <p>
     * Fires at most once per visible lifetime, tracked by World.getPoiLootedDay(): without that,
     * every subsequent walk-in/walk-out of the same emptied dungeon would halve again and collapse
     * the timer to one day in three visits. Both STORY and SIDE quest targets are exempt - the
     * rest of this class spends its effort guaranteeing quest targets a runway
     * (SIDEQUEST_EXTENSION_DAYS, MAX_QUEST_ATTEMPTS), and pulling that runway in because the
     * player looted the place first would work directly against it. A looted quest target
     * therefore keeps its full timer; the rule applies to it again only if it later returns from
     * reserve with no quest attached.
     */
    /**
     * Round 257: the player left this place with reward objects still in it, so the day tick must not rotate it
     * away (user: "Don't de-spawn till all loot is cleared"). Recorded per POI and released by
     * releaseLootHold() the moment the last reward is taken. Self-gates like its neighbours: only rotatable,
     * non-story dungeons can be held, because only those can rotate away in the first place.
     */
    public static void holdForLoot(PointOfInterest poi) {
        if (!isEnabled() || poi == null || !isRotatableData(poi.getData()))
            return;
        World world = WorldSave.getCurrentSave().getWorld();
        String id = poi.getID();
        if (world.getPoiLootHeldDay().containsKey(id))
            return;
        world.getPoiLootHeldDay().put(id, world.getCurrentDay());
        System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName()
                + " keeps its loot - it will not rotate away until the player takes it");
    }

    /** Round 257: the loot is gone, so the hold goes with it. */
    public static void releaseLootHold(PointOfInterest poi) {
        if (poi == null)
            return;
        World world = WorldSave.getCurrentSave().getWorld();
        if (world.getPoiLootHeldDay().remove(poi.getID()) != null)
            System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName() + " is emptied - its despawn hold is lifted");
    }

    /**
     * Round 257 (user: "let's apply the same rule as when all enemies are dead, cut time de-spawn by 75%. Apply
     * to all dungeons"): the last enemy is down, so the place is spent as a fight even if loot remains. Cuts the
     * remaining days by the same factor looting does, once per visible lifetime - the loot hold above still stops
     * it vanishing before the player comes back for what is on the floor.
     */
    public static void onDungeonCleared(PointOfInterest poi) {
        DungeonSources.onCleared(poi); // round 377: the source falls quiet and the nearest town is grateful
        cutRemainingDays(poi, "cleared of enemies");
    }

    public static void onDungeonLooted(PointOfInterest poi) {
        cutRemainingDays(poi, "emptied of loot with enemies still inside");
    }

    /**
     * Round 257: the shared body of onDungeonLooted() and onDungeonCleared(). One cut per incarnation, whichever
     * reason comes first - the poiLootedDay guard below is what stops a place being cut twice for being both
     * cleared and looted.
     */
    private static void cutRemainingDays(PointOfInterest poi, String reason) {
        if (!isEnabled() || !isRotatable(poi))
            return;
        int questStatus = activeQuestStatus(poi);
        if (questStatus != QUEST_NONE) {
            System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName() + " is " + reason + " but is an active "
                    + (questStatus == QUEST_STORY ? "story" : "side") + "-quest target - timer left alone");
            return;
        }
        World world = WorldSave.getCurrentSave().getWorld();
        String id = poi.getID();
        if (world.getPoiLootedDay().containsKey(id))
            return; // already halved for this incarnation - see the class doc
        int currentDay = world.getCurrentDay();
        Integer despawnDay = world.getPoiDespawnDay().get(id);
        if (despawnDay == null) {
            // Not seeded yet (a world whose first day tick has not run, or a POI activated this
            // same day): seed the lifetime processDaysPassed() would have given it, then halve
            // that, so the rule is not silently skipped just because of tick ordering.
            despawnDay = firstDespawnDay(world, poi, currentDay + 1);
        }
        int remaining = despawnDay - currentDay;
        if (remaining <= 1) {
            System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName() + " is " + reason + " but only "
                    + remaining + " day(s) remain - timer left alone");
            world.getPoiLootedDay().put(id, currentDay);
            return;
        }
        float factor = Config.instance().getTuningData().dungeonLootedDespawnFactor;
        if (!(factor > 0f) || factor > 1f)
            factor = 0.25f; // round 244: the user's "remove 75% of remaining time left"
        int halved = Math.max(1, Math.round(remaining * factor));
        world.getPoiDespawnDay().put(id, currentDay + halved);
        world.getPoiLootedDay().put(id, currentDay);
        System.out.println("[TFR-DungeonLooted] " + poi.getDisplayName() + " " + reason
                + " - despawn day " + despawnDay + " -> " + (currentDay + halved)
                + " (day " + currentDay + ", " + remaining + " days left x" + factor + " = " + halved + ")");
    }

    /**
     * Called from AdventureQuestController.updateQuestsWin() the moment the player has CLEARED
     * a rotatable dungeon/cave - killed every enemy inside, not merely won one fight in it
     * (2026-08-18 user request: "Does the dungeon also disappear if you 'complete' it... Silly
     * to have an empty dungeon on the map... we should have it de-spawn, to make room for new
     * dungeons"). Unlike onDungeonDefeat(), a clear is unconditional success - there's no
     * attempts/grace system here, it despawns immediately, same as a rotatable dungeon's final
     * loss does. A dungeon currently targeted by a STORY quest is still exempt (identical
     * exemption to onDungeonDefeat() - "story targets never vanish"); a side-quest target
     * despawns on clear too, since its own Clear objective is already satisfied by this same
     * event (see AdventureQuestStage's Clear case) - there's nothing left to come back for.
     * Non-rotatable POIs (story dungeons, bosses, towns...) are untouched, same as
     * onDungeonDefeat().
     * <p>
     * Round 443: "every enemy inside" is every level (PlaceLevels), and the win-time call comes only with no loot
     * left either - with loot left that path calls onDungeonCleared() and the walk-out decides.
     */
    public static void onDungeonClear(PointOfInterest poi) {
        DungeonSources.onCleared(poi); // round 377: once per incarnation, whatever the rotation then does with it
        if (!isEnabled())
            return;
        if (!isRotatable(poi)) {
            // Round 229: only for a dungeon or a cave. MapStage calls in here on every exit from ANY
            // emptied map - towns, the Capitol, castles (round 122 removed exactly that noise from
            // [TFR-DungeonClear]) - and nobody wonders why a town is still there.
            if (poi != null && isDungeonOrCave(poi.getData()))
                logStays("cleared", poi, isClearReturner(poi.getData())
                        ? "a NoRotate place - it leaves on the walk-out once every level is clear and nothing is left (round 468)"
                        : notRotatableReason(poi.getData()));
            return;
        }
        String keep = clearKeepsReason(Current.player().getQuests(), poi.getID());
        if (keep != null) {
            // Round 1101: [TFR-QuestTarget] so a log review finds the hold beside the other quest-target lines.
            System.out.println("[TFR-QuestTarget] " + poi.getDisplayName() + " is clear but stays on the map: " + keep);
            return;
        }
        World world = WorldSave.getCurrentSave().getWorld();
        int currentDay = world.getCurrentDay();
        // 2026-08-19 user request: same as onDungeonDefeat()'s routine case - no popup, this fires
        // too often over a normal playthrough to be worth a notification every time.
        boolean wasOnTheMap = poi.getActive(); // round 240: hidePoi() is a no-op the second time this is called
        hidePoi(world, poi, currentDay, null);
        if (wasOnTheMap)
            AdventureQuestController.instance().updateDungeonCleared(poi); // round 240: "clear N dungeons" quests
        activateFromReserve(world, currentDay); // a replacement appears elsewhere - density stays level
        world.refreshWorldMapMarkers();
    }

    private static void hidePoi(World world, PointOfInterest poi, int currentDay, String notification) {
        // 2026-08-19 fix (user log review): guard against a double-roll - a combat-triggered
        // despawn (onDungeonDefeat/onDungeonClear) and processDaysPassed()'s own natural-expiry
        // check can both fire for the same POI on the same day (no prior coordination between
        // them), each re-rolling a fresh random respawn day and overwriting the other's. Once
        // inactive, a second call is a no-op - re-rolling an already-despawned POI's cooldown
        // serves no purpose and was silently discarding the first roll every time it happened.
        if (!poi.getActive())
            return;
        poi.setActive(false);
        // Round 201 (user: "if the dungeon fades/disappears and re-appears on the map later, it will
        // be random till you enter it again for the first time at its new location"). This is the
        // half of the fixed-roster feature that keeps rotation meaningful - without it a dungeon
        // would keep the same creatures for the rest of the run. Round 443: every level's roster - this read only
        // the first level's, so a lower floor came back with the same creatures. The tree never creates an entry.
        for (forge.adventure.pointofintrest.PointOfInterestChanges levelChanges
                : WorldSave.getCurrentSave().getPointOfInterestChangesTree(poi.getID()))
            levelChanges.clearFixedRoster();
        world.getPoiDespawnDay().remove(poi.getID());
        world.getPoiFailedAttempts().remove(poi.getID());
        world.getPoiLootedDay().remove(poi.getID()); // round 128: next incarnation may be halved again
        // Round 290 (code review): the round-257 loot hold goes with the place, like poiLootedDay above. It
        // used to survive a despawn, so a dungeon despawned by a LOSS while loot sat on its floor came back
        // later still "held", and the day tick re-rolled its timer every time it came due - it could stay on
        // the map for the rest of the run. Also cleared on the two re-activation paths above.
        world.getPoiLootHeldDay().remove(poi.getID());
        DungeonSources.onHidden(world, poi); // round 377: its age and its cleared mark go with the incarnation
        world.getPoiRespawnDay().put(poi.getID(), currentDay + rollDays(world, respawnMinDays(), respawnMaxDays()));
        System.out.println("[DungeonRotation] " + poi.getDisplayName() + " despawned until day " + world.getPoiRespawnDay().get(poi.getID()));
        if (notification != null)
            GameHUD.getInstance().addNotification(notification);
    }

    private static int rollDays(World world, int min, int max) {
        return min + world.getRandom().nextInt(max - min + 1);
    }

    /** Round 906 (Fable P3-7): the despawn day a place's first timer gives it when rolled on {@code day}. It draws from the
     *  world seed and the place, where rollDays' shared Random gave a save reloaded on the same day another timer, so
     *  round 835's per-appearance seed could change between two tries. Same odds as rollDays. */
    private static int firstDespawnDay(World world, PointOfInterest poi, int day) {
        long h = ResourceSpawns.mixSeed(world.getSeed() ^ 0x44455350L); // "DESP": apart from the other seeds
        h = ResourceSpawns.mixSeed(h + poi.getID().hashCode());
        int min = despawnMinDays();
        return day + min + new java.util.Random(h).nextInt(despawnMaxDays() - min + 1);
    }

    /** Round 906: a place's despawn day - the stored one, or for a rotating place the tick has not reached yet, the one
     *  tomorrow's tick will store. Null for a place with no timer. A read: nothing is stored, nothing drawn from the world. */
    public static Integer appearanceDay(World world, PointOfInterest poi) {
        Integer stored = world.getPoiDespawnDay().get(poi.getID());
        if (stored != null || !isEnabled() || !isRotatable(poi) || !poi.getActive())
            return stored;
        return firstDespawnDay(world, poi, world.getCurrentDay() + 1);
    }

    // ------------------------------------------------------------------ round 791: how long a place has left

    /** Round 791: fadeDays() for a place with no line (not a dungeon, cave or lair, or rotation is off). */
    public static final int FADE_NONE = -1;
    /** Round 791: fadeDays() for a dungeon, cave or lair that never leaves (story, quest map, not Hostile). */
    public static final int FADE_STAYS = -2;
    /** Round 791: fadeDays() for a place a live quest in the log points at - its timer keeps getting pushed out. */
    public static final int FADE_QUEST = -3;
    /** Round 791: fadeDays() for a boss lair (or a NoRotate place, or the Arena) - it has no timer, a full clear takes it. */
    public static final int FADE_WHEN_CLEARED = -4;
    /** Round 791: fadeDays() for a place the walk-out takes off the map - every level clear, nothing left. */
    public static final int FADE_ON_LEAVE = 0;

    /** Round 791: the last answer logged per place, so [TFR-Fade] prints on a change and not every frame. */
    private static final java.util.Map<String, Integer> fadeLogged = new java.util.HashMap<>();

    /**
     * Round 791 (the user: "when you're in a cave/dungeon and you press "Alt" ... a small number will appear in the top
     * left or right, for how many days the cave will be around before fading out"). What the Alt plates say of a place's
     * time on the map: the days until the day tick takes it (processDaysPassed() hides it on the first day change at or
     * past its despawn day, so it is despawn day - today, and the day only changes on the world map - inside, the number
     * cannot run out), or one of the FADE_ answers above. nothingLeft: the player stands inside it and every level is
     * clear, so the walk-out takes it (MapStage.applyDungeonExitRules) - false on the world map.
     * <p>
     * A place that has not had its first day tick yet (activated today) has no despawn day; it is rolled here exactly as
     * the tick would roll it, so the number shown is the one that holds.
     */
    public static int fadeDays(PointOfInterest poi, boolean nothingLeft) {
        if (!isEnabled() || poi == null || poi.getData() == null)
            return FADE_NONE;
        PointOfInterestData data = poi.getData();
        boolean rotatable = isRotatableData(data), vanishing = isVanishingLair(data);
        int answer;
        if (!isDungeonOrCave(data) && !isLairType(data) && !isSetPiece(data)) {
            answer = FADE_NONE;
        } else if ((rotatable || vanishing) && !poi.getActive()) {
            answer = FADE_ON_LEAVE; // the last kill already took it off the map (round 443)
        } else if (!rotatable && !vanishing) {
            answer = activeQuestStatus(poi) != QUEST_NONE ? FADE_QUEST : FADE_STAYS;
        } else {
            int quest = activeQuestStatus(poi);
            World world = WorldSave.getCurrentSave().getWorld();
            boolean noBoss = !rotatable && (isSetPiece(data) || isClearReturner(data));
            if (quest == QUEST_STORY)
                answer = FADE_QUEST; // a clear does not take it either (onDungeonClear, onLairExit)
            else if (nothingLeft && (rotatable || noBoss || world.getLairBossDownDay().containsKey(poi.getID())))
                answer = FADE_ON_LEAVE;
            else if (!rotatable)
                answer = FADE_WHEN_CLEARED;
            else if (quest == QUEST_SIDE)
                answer = FADE_QUEST; // +SIDEQUEST_EXTENSION_DAYS each time its day comes while the quest stands
            else
                answer = daysLeft(world, poi);
        }
        Integer was = fadeLogged.put(poi.getID(), answer);
        if (was == null || was != answer) {
            Integer despawnDay = appearanceDay(WorldSave.getCurrentSave().getWorld(), poi);
            System.out.println("[TFR-Fade] " + poi.getDisplayName() + ": " + fadeWords(answer) + " (day "
                    + WorldSave.getCurrentSave().getWorld().getCurrentDay()
                    + (despawnDay == null ? "" : ", despawn day " + despawnDay) + ")");
        }
        return answer;
    }

    /** Round 791: a timed place's days left - the day the tick will seed if it has not yet (round 906: read, never stored;
     *  this runs from the HUD's draw), and a timer over today's lifespan ceiling read as the tick will pull it in (round
     *  244). At least 1: the next day change takes it. */
    private static int daysLeft(World world, PointOfInterest poi) {
        int today = world.getCurrentDay();
        Integer despawnDay = appearanceDay(world, poi);
        if (despawnDay == null) // an inactive place: fadeDays never asks, but it must not fall over if it does
            return 1;
        return Math.max(1, Math.min(despawnDay - today, despawnMaxDays()));
    }

    /** Round 791: fadeDays() in words, for the log. */
    public static String fadeWords(int fade) {
        switch (fade) {
            case FADE_NONE: return "no line";
            case FADE_STAYS: return "stays";
            case FADE_QUEST: return "quest target - stays";
            case FADE_WHEN_CLEARED: return "leaves when cleared";
            case FADE_ON_LEAVE: return "fades when you leave";
            default: return "fades in " + fade + " day" + (fade == 1 ? "" : "s");
        }
    }

    // ------------------------------------------------------------------ round 394: each kind's share

    /** Bumped when the per-kind balance rules change and every save should be balanced again (World.rotationBalanced).
     *  2 = round 433's rotation groups (Deep Caverns' four kinds share one place). */
    public static final int BALANCE_VERSION = 2;

    private static final String GROUP_PREFIX = "group:";

    /** A place's kind - its data entry; every copy world-gen placed of one entry is one kind. Round 433 (the user: "There
     *  is a Cave, Called 'Deep Cave' It's massive. I'd like to lower the probability of this cave showing up. By at least
     *  75%"): entries with the same PointOfInterestData.rotationGroup are ONE kind, at one entry's share. */
    static String typeKey(PointOfInterest poi) {
        if (poi.getData() == null)
            return "";
        String group = poi.getData().rotationGroup;
        return group != null && !group.isEmpty() ? GROUP_PREFIX + group : poi.getData().name;
    }

    private static boolean isGroupKey(String key) {
        return key.startsWith(GROUP_PREFIX);
    }

    /** How many of a kind the map shows at once: the copies placed / POOL_MULTIPLIER (its data count per land), at least 1. */
    static int typeQuota(int placed) {
        return Math.max(1, Math.round(placed / (float) POOL_MULTIPLIER));
    }

    /** Every rotatable kind in this world: {copies placed, copies on the map now}. Round 433: a group's "placed" is its
     *  largest member entry's, so typeQuota() gives the group one entry's share, not the sum of its members'. */
    static java.util.Map<String, int[]> typeTally(World world) {
        java.util.Map<String, int[]> out = new java.util.HashMap<>();
        java.util.Map<String, Integer> memberPlaced = new java.util.HashMap<>();
        for (PointOfInterest poi : world.getAllPointOfInterest()) {
            if (!isRotatable(poi))
                continue;
            String key = typeKey(poi);
            int[] t = out.computeIfAbsent(key, k -> new int[2]);
            t[0]++;
            if (poi.getActive())
                t[1]++;
            if (isGroupKey(key))
                memberPlaced.merge(key + "\n" + poi.getData().name, 1, Integer::sum);
        }
        java.util.Map<String, Integer> groupPlaced = new java.util.HashMap<>();
        for (java.util.Map.Entry<String, Integer> e : memberPlaced.entrySet())
            groupPlaced.merge(e.getKey().substring(0, e.getKey().indexOf('\n')), e.getValue(), Math::max);
        for (java.util.Map.Entry<String, Integer> e : groupPlaced.entrySet())
            out.get(e.getKey())[0] = e.getValue();
        return out;
    }

    /** Round 433: the visible count every kind's share adds up to - what a new world starts with. */
    static int quotaSum(java.util.Map<String, int[]> tally) {
        int sum = 0;
        for (int[] t : tally.values())
            sum += typeQuota(t[0]);
        return sum;
    }

    /**
     * Round 394 (the user: "There seems to be a lot of Mind Slaver dungeons on my map" - their world showed 5 of its 10
     * placed, where its share is 2; then "go ahead with the per-type rotation balance"): a save from before this round
     * is balanced once on load. A kind over its share loses its surplus - only copies the player never went into, that
     * no quest needs and that hold no loot, farthest from the player first - and the reserve refills the kinds short of
     * theirs. Copies the player has been into stay; the kind settles as they rotate out.
     */
    public static void balanceOnLoad(World world) {
        if (!isEnabled() || world == null || world.getRotationBalanced() >= BALANCE_VERSION)
            return;
        world.setRotationBalanced(BALANCE_VERSION);
        int day = world.getCurrentDay();
        java.util.Map<String, int[]> tally = typeTally(world);
        com.badlogic.gdx.math.Vector2 here = forge.adventure.stage.WorldStage.getInstance().getPlayerSprite() == null ? null
                : new com.badlogic.gdx.math.Vector2(forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().getX(),
                forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().getY());
        java.util.Map<String, java.util.List<PointOfInterest>> active = new java.util.HashMap<>();
        for (PointOfInterest poi : world.getAllPointOfInterest())
            if (isRotatable(poi) && poi.getActive())
                active.computeIfAbsent(typeKey(poi), k -> new java.util.ArrayList<>()).add(poi);
        int hidden = 0, kinds = 0;
        StringBuilder detail = new StringBuilder();
        for (java.util.Map.Entry<String, java.util.List<PointOfInterest>> e : active.entrySet()) {
            int quota = typeQuota(tally.get(e.getKey())[0]);
            int surplus = e.getValue().size() - quota;
            if (surplus <= 0)
                continue;
            java.util.List<PointOfInterest> spare = new java.util.ArrayList<>();
            for (PointOfInterest poi : e.getValue()) {
                forge.adventure.pointofintrest.PointOfInterestChanges c =
                        WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
                boolean visited = c != null && c.hasDeletedObjects();
                if (!visited && activeQuestStatus(poi) == QUEST_NONE && !world.getPoiLootHeldDay().containsKey(poi.getID()))
                    spare.add(poi);
            }
            if (here != null)
                spare.sort((a, b) -> Float.compare(b.getPosition().dst2(here), a.getPosition().dst2(here)));
            int took = 0;
            for (int i = 0; i < Math.min(surplus, spare.size()); i++) {
                hidePoi(world, spare.get(i), day, null);
                took++;
            }
            if (took > 0) {
                hidden += took;
                kinds++;
                detail.append(detail.length() == 0 ? "" : ", ").append(e.getValue().get(0).getDisplayName())
                        .append(" ").append(e.getValue().size()).append("->").append(e.getValue().size() - took)
                        .append(" (share ").append(quota).append(")");
            }
        }
        // Round 433: the visible target is the shares' sum, as a new world sets it - a group's members no longer each add
        // their own, so a save made before carries a target the reserve would otherwise refill past the shares. Only
        // ever lowered here.
        int oldTarget = world.getPoiActiveTarget();
        int sharesTarget = quotaSum(tally);
        if (sharesTarget < oldTarget)
            world.setPoiActiveTarget(sharesTarget);
        boolean refilled = activateFromReserve(world, day);
        if (hidden > 0 || refilled)
            world.refreshWorldMapMarkers();
        System.out.println("[TFR-RotationBalance] save balanced once (v" + BALANCE_VERSION + "): " + hidden
                + " surplus place(s) of " + kinds + " kind(s) taken off the map, the reserve refilled the kinds short of"
                + " their share; visible target " + oldTarget + " -> " + world.getPoiActiveTarget()
                + (detail.length() == 0 ? "" : ": " + detail));
    }
}
