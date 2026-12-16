package forge.adventure.stage;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.MapObject;
import com.badlogic.gdx.maps.MapProperties;
import com.badlogic.gdx.maps.objects.RectangleMapObject;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.maps.tiled.objects.TiledMapTileMapObject;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.physics.box2d.*;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.*;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TypingAdapter;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.character.*;
import forge.adventure.data.*;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.scene.*;
import forge.adventure.util.*;
import forge.adventure.util.pathfinding.NavigationMap;
import forge.adventure.util.pathfinding.NavigationVertex;
import forge.adventure.util.pathfinding.ProgressableGraphPath;
import forge.adventure.world.WorldSave;
import forge.gui.FThreads;
import forge.haptic.HapticEngine;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.screens.TransitionScreen;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.util.ScreenUtil;

import java.time.LocalDate;
import java.util.*;
import java.util.Queue;

/**
 * Stage to handle tiled maps for points of interests
 */
public class MapStage extends GameStage {

    public static MapStage instance;
    final Array<MapActor> actors = new Array<>();
    public com.badlogic.gdx.physics.box2d.World gdxWorld;
    public TiledMap tiledMap;
    public Array<Rectangle> collisionRect = new Array<>();
    public Map<Float, NavigationMap> navMaps = new HashMap<>();
    private boolean isInMap = false;
    MapLayer spriteLayer;
    private PointOfInterestChanges changes;
    private EnemySprite currentMob;
    // Round 139: which enemy placement in THIS map (if any) an arena-exclusive champion has taken
    // over, decided once in prepareCaveChampion() before the layer loop so exactly one of the
    // cave's roamers can be promoted. Reset on every load - a stale id would promote an unrelated
    // object in the next map, MapStage being a process singleton.
    private int caveChampionObjectId = -1;
    private EnemyData caveChampionData = null;
    // Round 407: the castle champions standing in THIS map, so a castle's two (Insane) are never the same Archmage.
    private final java.util.Set<String> castleChampionsTaken = new java.util.HashSet<>();
    Queue<Vector2> positions = new LinkedList<>();
    private boolean isLoadingMatch = false;
    private boolean isPlayerLeavingDungeon = false;
    //private HashMap<String, Byte> mapFlags = new HashMap<>(); //Stores local map flags. These aren't available outside this map.
    private boolean mustClearOnExit = false;

    //Map properties.
    //These maps are defined as embedded properties within the Tiled maps.
    private EffectData effect;             //"Dungeon Effect": Character Effect applied to all adversaries within the map.

    /**
     * Whether THIS map carries a dungeon effect - the "Strange magical energies flow within this
     * place..." buff that every opponent here fights with.
     * <p>
     * Round 200, user: "Why did this guy not get a crown, he seems special. Started with an
     * additional card in play." He was not special; the CAVE was. The crown is drawn from
     * EnemySprite.effect, a per-enemy battle effect, and this is an entirely separate field that
     * reaches the duel as DuelScene.dungeonEffect - so nothing was crowned and the buff was
     * invisible after the entry dialog had been dismissed. EnemySprite draws a small pip for it,
     * deliberately NOT the crown: if a dungeon effect crowned things, every enemy in the map would
     * wear one and the crown would stop meaning "this one is special".
     */
    public boolean hasDungeonEffect() {
        return effect != null;
    }
    private boolean ignoreGlobalEffect;    //Duels in this map skip the plane-wide effect.
    private boolean ignoreBiomeEffect;     //Duels in this map skip the effect of the biome the map is in.
    private String battleBackground;       //Optional battle background folder for this map or floor.
    private String currentMap;
    private boolean preventEscape = false; //Prevents player from escaping the dungeon by any means that aren't an exit.

    private boolean respawnEnemies;
    private boolean canFailDungeon = false;
    protected ArrayList<EnemySprite> enemies = new ArrayList<>();
    // Round 443: where this level's walkable stairs lead (entry teleports) - the level ledger's links, see PlaceLevels.
    private final LinkedHashSet<String> levelStairs = new LinkedHashSet<>();
    public Map<Integer, Vector2> waypoints = new HashMap<>();

    // A shop's own "shop" object is just its 16x16 doorstep footprint - the real building art is
    // baked directly into the town's tile layers (typically "Walls" for the body, "Overlay" for
    // the roof, drawn on a separate layer so it renders in front of the player) one or more tiles
    // above that footprint. There's no object-level way to hide a baked tile, so instead of
    // guessing a fixed pixel offset to draw an overlay over (which didn't hold across every town
    // map tried), this locates the actual tile(s) per shop at map-load time and lets ShopActor
    // hide/restore them directly - see findOverheadTiles()/setShopOverheadTilesHidden().
    private final Map<Integer, List<OverheadTile>> shopOverheadTiles = new HashMap<>();
    // Round 349: the map property noShopTileHiding. The player's Capitol and Town draw their shops as the shops' own
    // sprites and huts, so the search below found no building of theirs - it found the outer wall (a land shop's "gap"
    // in it), courtyard roads and a neighbor's roof, and hid those whenever a shop was rubble or an economy building.
    private boolean noShopTileHiding;
    // Round 820: the Capitol's old booster lot (its object's boosterLot property), -1 on any other map.
    private int boosterLotId = -1;

    // Card Shop Type Re-Roll (2026-08-11, round 8, user spec: "add a re-roll card shop type for
    // 50 shards... randomly pick a new card shop type... change the little bulletin board").
    // shopCandidatePools: the raw comma-list of possible shop names this specific object could
    // ever roll from (captured once at load time, from the exact same possibleShops the initial
    // roll below already computes) - only populated for genuinely multi-choice, non-rotating shop
    // objects, which naturally excludes Armory/land shops (single-name commonShopList values) and
    // Rotating shops (their own date-seeded mechanism, not this one) without needing a separate
    // type check. shopSigns: the sign TextureSprite actually on screen for this object, so a
    // re-roll can swap its artwork live instead of requiring a fresh map reload to see the change.
    private final Map<Integer, Array<String>> shopCandidatePools = new HashMap<>();
    private final Map<Integer, TextureSprite> shopSigns = new HashMap<>();
    // The sign's COLOUR BAR (ShopData.overlaySprite - e.g. "Overlay6Blue"), tracked from
    // 2026-08-31 so a type change can swap it too. User playtest report: after buying three
    // "Cloaks of Invisibility" the signs looked right "but one had a colored bar on the side - it
    // was blue". setShopType() swapped only the base sign region and left the previous type's
    // overlay actor sitting on top of it, so the bar advertised the shop the slot USED to be.
    private final Map<Integer, ShopSignSprite> shopSignOverlays = new HashMap<>();
    // The sign anchor (already offset by signXOffset/signYOffset), kept so an overlay can be
    // CREATED later - a slot whose original type had no color bar still needs one the moment it
    // becomes a type that does.
    private final Map<Integer, Vector2> shopSignAnchors = new HashMap<>();

    // Card Shop Type CHOOSER (2026-08-30, user request: "when you build a card shop, you get a
    // drop-down menu of all types of card shops... so the player can choose what type they want").
    // Unlike shopCandidatePools above - which holds only the ONE tier list this slot happened to
    // roll into at load time - this keeps all three tiers separately, keyed tier -> names, so the
    // player can deliberately buy ACROSS tiers (the user's own pricing example goes Uncommon ->
    // Common). Without it a slot that rolled "common" could only ever become one of the 116 common
    // types, which the requested Common/Uncommon/Rare price ladder assumes it can escape.
    // Populated under the same guard as shopCandidatePools (non-rotating, real choice available).
    private final Map<Integer, Map<String, Array<String>>> shopTierPools = new HashMap<>();
    public static final String TIER_COMMON = "Common";
    public static final String TIER_UNCOMMON = "Uncommon";
    public static final String TIER_RARE = "Rare";
    public static final String TIER_MYTHIC = "Mythic"; // round 350: Capitol-only, above Rare

    /** tier -> shop names for this slot, or null if this object has no chooser-eligible pools. */
    public Map<String, Array<String>> getShopTierPools(int objectId) {
        return shopTierPools.get(objectId);
    }

    /** Object ids that have chooser tier pools on the currently-loaded map - lets the blueprint
     *  drops enumerate every shop type a chooser could ever offer. */
    public java.util.Set<Integer> getShopTierPoolObjectIds() {
        return shopTierPools.keySet();
    }

    /** Reads one tier's comma-list off a shop object's TMX properties, de-duplicated (the raw
     *  lists repeat names - player_town.tmx's commonShopList has "Colorless" twice, and a chooser
     *  must not show the same entry twice) and order-preserving. */
    /** Round 350: drops from {@code tier} every name a lower tier of the same slot already lists (the pools are a
     *  LinkedHashMap filled Common first), and the tier itself when nothing is left. */
    private static void dropLowerTierDuplicates(Map<String, Array<String>> pools, String tier) {
        Array<String> names = pools.get(tier);
        if (names == null)
            return;
        for (Map.Entry<String, Array<String>> entry : pools.entrySet()) {
            if (entry.getKey().equals(tier))
                break;
            for (String lower : new Array.ArrayIterator<>(entry.getValue()))
                names.removeValue(lower, false);
        }
        if (names.size == 0)
            pools.remove(tier);
    }

    private static void addTierPool(Map<String, Array<String>> into, String tier,
                                    MapProperties prop, String propertyName) {
        if (!prop.containsKey(propertyName))
            return;
        String raw = prop.get(propertyName).toString();
        if (raw.trim().isEmpty())
            return;
        Array<String> names = new Array<>();
        for (String name : raw.split(",")) {
            String trimmed = name.trim();
            if (!trimmed.isEmpty() && !names.contains(trimmed, false))
                names.add(trimmed);
        }
        if (names.size > 0)
            into.put(tier, names);
    }

    /**
     * Pins an EXPLICIT shop type on this slot (the chooser's counterpart to rerollShopType()'s
     * random pick) and swaps the on-screen sign to match. Returns the resolved ShopData, or null
     * if the name doesn't resolve - callers must treat null as "no change, charge nothing".
     */
    public ShopData setShopType(int objectId, String shopName) {
        if (shopName == null || shopName.isEmpty())
            return null;
        ShopData newData = null;
        for (ShopData candidate : new Array.ArrayIterator<>(WorldData.getShopList())) {
            if (candidate.name.equals(shopName)) {
                newData = candidate;
                break;
            }
        }
        if (newData == null)
            return null;
        applyShopType(objectId, newData, true, "chooser");
        return newData;
    }

    /**
     * Makes a slot BE the given shop type, everywhere it shows, without a map reload.
     * <p>
     * This exists because the 2026-08-30 chooser only did two of the six things that identity is
     * made of - it pinned the name and swapped the sign's base art - and left the live ShopActor
     * still holding the type the slot rolled at load time. The player's 2026-08-31 report is
     * exactly what that produces: "The shop I bought, does not match the shop that was built. In
     * the first town, I bought 3 'Cloaks of Invisibility'" but walking in gave Library of Lat-Nam,
     * Mistform Hive and Fresh Volunteers - three different shops, each with the wrong name, the
     * wrong inventory and the previous type's color bar still on its sign. Leaving and re-entering
     * the town fixed it because THAT path rebuilds the actor from the pin.
     * <p>
     * The six: the persisted pin, the actor's ShopData (name/description/restock price), the
     * inventory (regenerated under the new type's reward rules AND the town's edition
     * restrictions), the sign art, the sign's color-bar overlay, and the purchase history.
     *
     * @param freshSeed true to reroll the inventory seed and clear cardsBought - correct for a
     *                  deliberate type change, since the new identity should not inherit the old
     *                  shop's stock roll or what the player already bought from it.
     */
    public void applyShopType(int objectId, ShopData newData, boolean freshSeed, String trigger) {
        if (newData == null)
            return;
        PointOfInterestChanges changes = getChanges();
        changes.setPinnedShopName(objectId, newData.name);
        if (freshSeed)
            changes.generateNewShopSeed(objectId);

        forge.adventure.character.ShopActor actor = getShopActor(objectId);
        if (actor != null) {
            // Same stale-price correction map load applies to a pinned slot: ShopData instances are
            // SHARED between every slot resolving to that name, so restockPrice can be whatever
            // some unrelated town last wrote. Keep this slot's own tier price.
            int restockPrice = actor.getShopData() != null ? actor.getShopData().restockPrice : newData.restockPrice;
            newData.restockPrice = restockPrice;
            actor.setShopData(newData);
            Array<Reward> ret = new Array<>();
            WorldSave.getCurrentSave().getWorld().getRandom().setSeed(changes.getShopSeed(objectId));
            ret.addAll(RewardData.generateShopStock(EditionProgression.restrictShopRewardsForCurrentTown( // round 1129
                    new Array.ArrayIterator<>(newData.rewards), changes, newData.name, trigger), newData.name));
            EconomyBuildings.injectGuaranteedTorchIfOwed(ret, newData, changes);
            EconomyBuildings.excludeMythicItemsForNeutralArmory(ret, newData, changes);
            actor.setRewardData(ret);
        }
        String overlayOutcome = refreshShopSignArt(objectId, newData);
        // Reports what happened to the sign ACTORS, not just what the JSON says (2026-08-31).
        // The previous version printed newData.overlaySprite, which is a fact about shops.json and
        // is identical whether the swap worked or wrote to a detached orphan - which is exactly why
        // the colour-bar bug looked clean in the log.
        System.out.println("[TFR-ShopChooser] applied type " + newData.name + " to object " + objectId
                + " (trigger=" + trigger + ", actor=" + (actor != null ? "live" : "none")
                + ", overlay=" + overlayOutcome + ")");
    }

    /** Repoints a slot's sign art AND its color bar at the given type. Creates the overlay actor
     *  on demand (a slot whose first type had no color bar still needs one if it becomes a type
     *  that does) and suppresses it when the new type has none. */
    private String refreshShopSignArt(int objectId, ShopData newData) {
        TextureSprite sign = shopSigns.get(objectId);
        if (sign == null)
            return "no-sign"; // this slot has no sign at all (hasSign false) - nothing to repoint
        try {
            sign.setRegion(Config.instance().getAtlasSprite(newData.spriteAtlas, newData.sprite));
        } catch (Exception e) {
            System.err.println("[TFR-ShopChooser] no sign sprite for " + newData.name + ": " + e);
        }
        boolean hasOverlay = newData.overlaySprite != null && !newData.overlaySprite.isEmpty();
        ShopSignSprite overlay = shopSignOverlays.get(objectId);
        if (!hasOverlay) {
            if (overlay != null)
                overlay.setSuppressed(true);
            return "suppressed";
        }
        try {
            if (overlay == null) {
                Vector2 anchor = shopSignAnchors.get(objectId);
                if (anchor == null)
                    return "no-anchor";
                overlay = new ShopSignSprite(Config.instance().getAtlasSprite(newData.spriteAtlas, newData.overlaySprite), objectId);
                overlay.setX(anchor.x);
                overlay.setY(anchor.y);
                addMapActor(overlay);
                shopSignOverlays.put(objectId, overlay);
                overlay.setSuppressed(false);
                return "created:" + newData.overlaySprite;
            }
            overlay.setRegion(Config.instance().getAtlasSprite(newData.spriteAtlas, newData.overlaySprite));
            overlay.setSuppressed(false);
            return "swapped:" + newData.overlaySprite;
        } catch (Exception e) {
            System.err.println("[TFR-ShopChooser] no overlay sprite for " + newData.name + ": " + e);
            return "FAILED:" + newData.overlaySprite;
        }
    }

    public forge.adventure.character.ShopActor getShopActor(int objectId) {
        for (forge.adventure.character.ShopActor actor : getShopActors()) {
            if (actor.getObjectId() == objectId)
                return actor;
        }
        return null;
    }

    /** Names of the card-shop types actually STANDING in this town right now - used by the
     *  one-type-per-town rule in the chooser (user spec 2026-08-31). Rubble does not count: a
     *  ruined slot still carries whatever type it rolled at load, but nothing is built there. */
    public java.util.Set<String> getBuiltShopTypeNames() {
        java.util.Set<String> built = new java.util.HashSet<>();
        for (forge.adventure.character.ShopActor actor : getShopActors()) {
            if (actor.getShopData() == null || actor.isDestroyed())
                continue;
            if (EconomyBuildings.getBuildingType(getChanges(), actor.getObjectId()) != EconomyBuildings.NONE)
                continue; // slot is a Bank/Mine/etc now, not a card shop
            built.add(actor.getShopData().name);
        }
        return built;
    }

    /**
     * A shop's sign, or the color bar that sits on top of it. Both used to be anonymous
     * TextureSprite subclasses created inline at map load with copy-pasted visibility rules - and
     * the two copies had DRIFTED: the overlay's copy was missing the isPermanentlyBrokenShop()
     * clause the base sign had, which is why a ruined shop slot showed a naked color bar with no
     * sign under it (2026-08-31 user report: "I walked into a Neutral town and the shop color bars
     * for the broken/ruined shops were still showing"). One class, one rule, both actors.
     * <p>
     * {@code suppressed} exists because a type change can take a slot from a type WITH a color bar
     * to one without: the overlay actor stays alive (so it can be reused if a later type has one
     * again) but stops drawing.
     */
    private class ShopSignSprite extends TextureSprite {
        private final int shopId;
        private boolean suppressed;

        ShopSignSprite(com.badlogic.gdx.graphics.g2d.TextureRegion region, int shopId) {
            super(region);
            this.shopId = shopId;
        }

        void setSuppressed(boolean suppressed) {
            this.suppressed = suppressed;
        }

        @Override
        public void act(float delta) {
            super.act(delta);
            // While a wasteland shop is still rubble the sign would give away what it sells before
            // the player has rebuilt it; a permanently-broken slot never advertises anything at
            // all; and once the slot becomes an economy building (Bank/Mine/Exchange) the sign art
            // is keyed to a shop type that is no longer there.
            setVisible(!suppressed
                    && (!TownRestoration.isWastelandTown() || TownRestoration.isShopRebuilt(MapStage.this, shopId))
                    && !TownRestoration.isPermanentlyBrokenShop(MapStage.this, shopId)
                    && EconomyBuildings.getBuildingType(getChanges(), shopId) == EconomyBuildings.NONE);
        }
    }

    private static class OverheadTile {
        final TiledMapTileLayer layer;
        final int col, row;
        final TiledMapTileLayer.Cell originalCell;

        OverheadTile(TiledMapTileLayer layer, int col, int row, TiledMapTileLayer.Cell originalCell) {
            this.layer = layer;
            this.col = col;
            this.row = row;
            this.originalCell = originalCell;
        }
    }

    // Searches "Walls" then "Overlay" for the nearest non-empty cell at or above the shop's own
    // column/row. Two rounds of getting this wrong taught real lessons worth recording:
    //
    // 1) The shop's own row (`getCell(col, row)`, dr=0) is NOT empty - the Walls tile actually
    //    lives *there*, not one tile above it. Confirmed by decompiling libGDX's own
    //    BaseTmxMapLoader (javap -c on gdx-1.13.5.jar): TmxMapLoader.Parameters defaults
    //    flipY=true, so object x/y properties get computed as `heightInPixels - rawXmlY` (a
    //    continuous pixel-space flip), while loadTileLayer() computes a tile layer's row as
    //    `(heightInTiles - 1) - rawXmlRow` (a discrete tile-index flip, with its own "-1"). These
    //    two flips don't cancel out cleanly when converting between them via simple division -
    //    working an actual shop's numbers through both formulas side by side (not just reasoning
    //    about direction in the abstract, which is what went wrong the first two times) showed
    //    the Walls tile's true gdx row equals `actor.getY() / tileHeight` exactly, no offset.
    //    Previously started this search at dr=1, so it always skipped the one row that actually
    //    had the Walls tile.
    // 2) Overlay (the roof) is one row above that (dr=1 in gdx terms, matching Walls' raw-XML row
    //    minus one, i.e. one row closer to the top of the authored map).
    //
    // Searches dr=0..3 above first (where the evidence points), falling back to below in case a
    // particular town's authoring differs. Only ever called once per shop, at map-load time,
    // before any shop's tiles have been hidden - later shops searching past an earlier shop's
    // now-hidden cell would get a false miss.
    private List<OverheadTile> findOverheadTiles(int shopCol, int shopRow) {
        List<OverheadTile> found = new ArrayList<>();
        if (tiledMap == null)
            return found;
        for (String layerName : new String[]{"Walls", "Overlay"}) {
            MapLayer mapLayer = tiledMap.getLayers().get(layerName);
            if (!(mapLayer instanceof TiledMapTileLayer))
                continue;
            TiledMapTileLayer layer = (TiledMapTileLayer) mapLayer;
            TiledMapTileLayer.Cell hit = null;
            int hitRow = -1;
            for (int dr = 0; dr <= 3 && hit == null; dr++) {
                TiledMapTileLayer.Cell cell = layer.getCell(shopCol, shopRow + dr);
                if (cell != null) {
                    hit = cell;
                    hitRow = shopRow + dr;
                }
            }
            if (hit == null) {
                for (int dr = 1; dr <= 3 && hit == null; dr++) {
                    TiledMapTileLayer.Cell cell = layer.getCell(shopCol, shopRow - dr);
                    if (cell != null) {
                        hit = cell;
                        hitRow = shopRow - dr;
                    }
                }
            }
            if (hit != null)
                found.add(new OverheadTile(layer, shopCol, hitRow, hit));
        }
        return found;
    }

    /** Hides (or restores) the real building art found above this shop, live - safe to call every frame. */
    public void setShopOverheadTilesHidden(int shopId, boolean hidden) {
        List<OverheadTile> tiles = shopOverheadTiles.get(shopId);
        if (tiles == null)
            return;
        for (OverheadTile t : tiles)
            t.layer.setCell(t.col, t.row, hidden ? null : t.originalCell);
    }

    /** Whether this shop object was recorded with a genuine multi-choice candidate pool at load
     *  time - see shopCandidatePools' own comment. RewardScene uses this to decide whether to
     *  show its "Re-roll Shop Type" button at all. */
    public boolean isShopTypeRerollable(int objectId) {
        return shopCandidatePools.containsKey(objectId);
    }

    /** Re-rolls this shop's TYPE (2026-08-11, round 8, user spec: "add a re-roll card shop type
     *  for 50 shards... randomly pick a new card shop type... change the little bulletin board in
     *  front of the shop also on re-roll to match new shop type"). Picks a new ShopData from the
     *  SAME raw candidate pool this object's own tmx property offered at load time (excluding
     *  whatever it currently is, so a re-roll always actually changes something), pins it via the
     *  same PointOfInterestChanges.setPinnedShopName() mechanism the Capitol migration already
     *  uses for "lock this slot to an exact shop identity", and swaps the live sign sprite's
     *  artwork in place. Returns the new ShopData, or null if this object has no recorded
     *  candidate pool (see isShopTypeRerollable()) or the pool has nothing left to switch to. */
    public ShopData rerollShopType(int objectId, String currentShopName) {
        Array<String> candidates = shopCandidatePools.get(objectId);
        if (candidates == null || candidates.size == 0)
            return null;
        // Booster shops kept separate from ordinary card shops (2026-08-14 user request - found
        // mixed together in the 5 AI-capital towns' commonShopList property, e.g. "...,Instant6Green,
        // GreenBoosterPackShop,Elf,..." - meaning a plain card shop could reroll INTO a Booster shop
        // and vice versa). currentShopName.contains("Booster") mirrors EconomyBuildings.
        // isBoosterShop(ShopData)'s own check (name-based) without needing to resolve currentShopName
        // to a ShopData first - only the name is available here.
        boolean currentIsBooster = currentShopName != null && currentShopName.contains("Booster");
        // One type per town (user spec 2026-08-31). The chooser enforces this by greying built
        // types, but this random re-type is the OTHER way a slot changes identity - the same
        // destroy-and-rebuild bypass the blueprint filter below had to close. Without it, a
        // rebuild could hand the town a second copy of a type the chooser would have refused.
        java.util.Set<String> builtHere = getBuiltShopTypeNames();
        builtHere.remove(currentShopName); // this slot is the one being replaced
        Array<ShopData> matches = new Array<>();
        for (ShopData candidateData : new Array.ArrayIterator<>(WorldData.getShopList())) {
            if (candidates.contains(candidateData.name, false) && !candidateData.name.equals(currentShopName)
                    && EconomyBuildings.isBoosterShop(candidateData) == currentIsBooster
                    // Blueprint gate (2026-08-30): this random re-type is also what
                    // EconomyBuildings.destroyShopFromRewardScene() calls, so without this filter a
                    // player could reach any LOCKED shop type just by destroying and rebuilding -
                    // which would make the whole unlock system cosmetic.
                    && EconomyBuildings.isShopTypeUnlocked(candidateData.name)
                    && !builtHere.contains(candidateData.name))
                matches.add(candidateData);
        }
        if (matches.size == 0) {
            System.out.println("[TFR-Blueprint] rerollShopType(" + objectId + "): no UNLOCKED "
                    + "alternative to \"" + currentShopName + "\" in this slot's pool - keeping current type");
            return null;
        }
        ShopData newData = matches.get(WorldSave.getCurrentSave().getWorld().getRandom().nextInt(matches.size));
        // freshSeed=false: the only caller is destroyShopFromRewardScene(), which generates its own
        // new seed straight after - doing it twice would just burn an extra roll.
        applyShopType(objectId, newData, false, "reroll");
        return newData;
    }

    //todo: add additional graphs for other sprite sizes if desired. Current implementation
    // allows for mobs of any size to fit into 16x16 tiles for navigation purposes
    float collisionWidthMod = 0.4f;
    float defaultSpriteSize = 16f;
    float navMapSize =  defaultSpriteSize * collisionWidthMod;
    private final Vector2 AIVector = new Vector2();
    private final Vector2 playerPosReg = new Vector2();
    private final NavigationVertex navigationVertex = new NavigationVertex(new Vector2());
    private final Comparator<NavigationVertex> distanceComparator = new Comparator<NavigationVertex>() {
        @Override
        public int compare(NavigationVertex o1, NavigationVertex o2) {
            float px = playerPosReg.x;
            float py = playerPosReg.y;

            float d1 = (o1.pos.x - px) * (o1.pos.x - px) + (o1.pos.y - py) * (o1.pos.y - py);
            float d2 = (o2.pos.x - px) * (o2.pos.x - px) + (o2.pos.y - py) * (o2.pos.y - py);
            return Float.compare(d1, d2);
        }
    };

    public boolean canEscape() {
        return !preventEscape;
    } //Check if escape is possible.

    private String loadedMapName = "";

    /** Round 724: the map file loadMap() last loaded, for the [TFR-Escape] log line. */
    public String getLoadedMapName() {
        return loadedMapName;
    }

    // Round 724 (the user: "be able to use [F4] if no one is chasing you, but not if an enemy is actively
    // following/chasing you"): the enemy onActing() last steered at the player. A chaser is an enemy with aggro that
    // actually moved this way: one that lost the player (aggro drops past pursueRange) or walks back to its post has no
    // aggro, and a frozen one, or one with no path to the player, never reaches steer(). CHASE_GRACE_MS bridges the
    // odd frame where a chaser stands on a path node, so the HUD's grey does not flicker.
    private EnemySprite chaser;
    private long chaserSeenAt;
    private static final long CHASE_GRACE_MS = 500L;

    // Round 818 (a player trapped in the Svyelunite Temple: allied merfolk "won't let [me] move without them talking to
    // me"): an enemy whose dialog cannot fight or remove it (MapDialog.canFightOrLeave) only talks. Stock Forge showed
    // that talk on every contact, and resetPosition() backs the player up only 4 frames, so a patrolling ally walking
    // back into them reopened it at once - three allies round a beach corner left no way out. Pure chatter
    // (MapDialog.isChatter) now speaks once per visit; talk with actions (a quest giver) again once the player has
    // stepped a tile clear (steppedAway). Cleared in loadMap().
    private final Set<EnemySprite> talkedThisVisit = new HashSet<>();
    private final Set<EnemySprite> talkTouching = new HashSet<>();
    private final Rectangle talkReach = new Rectangle();
    private static final float TALK_REARM_MARGIN = 16f; // one tile

    /** Round 818: the player is a tile clear of the talker. Mere separation is not enough: resetPosition() itself can
     *  leave the player a pixel out of contact, and the next step re-opened the talk (agent test: a River Merfolk on
     *  the path re-opened on every try). */
    private boolean steppedAway(EnemySprite talker) {
        talkReach.set(talker.boundingRect());
        talkReach.x -= TALK_REARM_MARGIN;
        talkReach.y -= TALK_REARM_MARGIN;
        talkReach.width += 2 * TALK_REARM_MARGIN;
        talkReach.height += 2 * TALK_REARM_MARGIN;
        return !talkReach.overlaps(player.boundingRect());
    }

    /** Round 724: the enemy of this map chasing the player now, or null. */
    public EnemySprite getChasingEnemy() {
        if (!isInMap)
            return null;
        boolean held = noteHold();
        if (chaser != null && !stillChasing(chaser))
            chaser = null;
        // Round 982 (Discord, Nova: "Whenever you open a card pack or a chest with cards in them everything stops and
        // you f4 to disengage"): a pickup, a map dialog and a won duel freeze every enemy until the player moves
        // (freezeAllEnemyBehaviors), and onActing() returns before the enemy loop that stamps chaserSeenAt - so the
        // 500 ms grace ran out while the chaser stood frozen with its aggro, and F4 opened for as long as the player
        // stood still. The grace clock now counts only while the enemies can act: a chase held through a freeze, a
        // pause, a dialog or a scene away ends when it would have ended live. Losing the duel to the chaser still frees
        // the player (isFrozen() in stillChasing), and nobody chasing still means F4 is free (round 724).
        // The field holds one chaser: when two chase and the duel takes the one on record, the other - frozen by the
        // win - never steers again to be recorded (agent test: F4 opened beside a frozen Chainbound Skeleton after
        // beating Mark Le Pine). So in a hold, any enemy that was chasing when the hold began counts.
        if (chaser == null && held)
            chaser = chaserAtHold();
        if (chaser == null)
            return null;
        if (held) {
            chaserSeenAt = com.badlogic.gdx.utils.TimeUtils.millis();
            if (chaseHeldLogged != chaser) {
                chaseHeldLogged = chaser;
                System.out.println("[TFR-Escape] chase held through the freeze: " + chaser.getName() + " #"
                        + chaser.getId() + " in " + loadedMapName);
            }
            return chaser;
        }
        chaseHeldLogged = null;
        if (com.badlogic.gdx.utils.TimeUtils.timeSinceMillis(chaserSeenAt) > CHASE_GRACE_MS) {
            chaser = null;
            return null;
        }
        return chaser;
    }

    private EnemySprite chaseHeldLogged; // round 982: one [TFR-Escape] "held" line per freeze
    private final java.util.Map<EnemySprite, Long> chaseSeen = new java.util.HashMap<>(); // round 982: when each enemy last chased
    private long heldSince = -1L; // round 982: when the current hold began, -1 while the enemies can act

    /** Round 982: the map's enemies cannot move right now - the same holds onActing() returns early for. */
    private boolean enemiesHeld() {
        return freezeAllEnemyBehaviors || isPaused() || isDialogOnlyInput() || Forge.advFreezePlayerControls
                || Forge.getCurrentScene() != forge.adventure.scene.TileMapScene.instance();
    }

    /** Round 982: enemiesHeld(), and stamps the moment a hold begins (onActing and getChasingEnemy both call it). */
    private boolean noteHold() {
        boolean held = enemiesHeld();
        if (!held)
            heldSince = -1L;
        else if (heldSince < 0)
            heldSince = com.badlogic.gdx.utils.TimeUtils.millis();
        return held;
    }

    private boolean stillChasing(EnemySprite mob) {
        return mob.aggro && !mob.inactive && !mob.isFrozen() && enemies.contains(mob);
    }

    /** Round 982: an enemy that was chasing (steered at the player) within the grace before the hold began, or null. */
    private EnemySprite chaserAtHold() {
        if (heldSince < 0)
            return null;
        for (java.util.Map.Entry<EnemySprite, Long> e : chaseSeen.entrySet()) {
            if (heldSince - e.getValue() <= CHASE_GRACE_MS && stillChasing(e.getKey()))
                return e.getKey();
        }
        return null;
    }

    // Round 971 (Fable P2-9): the enemy whose duel result is still being played out - set by setWinner, cleared when its
    // follow-up runs (or on a load). From the result to the loot screen (the win's attack animation behind a Timer task,
    // then the death animation's pause) the player cannot leave the map, take an entry or start another duel: the result
    // used to land on the next map (changes.deleteObject on the wrong place, the clear booked against it) or, with a
    // second enemy touched, pay that enemy's death with no duel and leave the first as a ghost.
    private EnemySprite resultMob;
    private String lastPendingRefusal;

    /** Round 971: is a duel result still waiting to be booked on this map? resultMob counts only while a pause or its
     *  callback is still armed, so a callback something else overwrote can never lock the player in. */
    public boolean isResultPending() {
        return hasPendingResultTask() || (resultMob != null && (isPaused() || onEndAction != null));
    }

    /** Round 971: true (and one [TFR-ResultWindow] line per thing refused) while a duel result is pending. */
    public boolean refusedForPendingResult(String what) {
        if (!isResultPending())
            return false;
        if (!what.equals(lastPendingRefusal)) {
            lastPendingRefusal = what;
            System.out.println("[TFR-ResultWindow] " + what + " refused - the duel result for "
                    + (resultMob != null ? resultMob.getName() + " #" + resultMob.getId() : "an enemy")
                    + " is still pending in " + loadedMapName);
        }
        return true;
    }

    /** Round 126: see GameStage.cancelPendingActions() - a load must also forget the mob the
     *  pending result was about, or the stale reference outlives the map it belonged to. */
    @Override
    public void cancelPendingActions() {
        super.cancelPendingActions();
        InMapAutoSave.cancel("a load or a new game"); // round 1095
        currentMob = null;
        resultMob = null;
        freezeAllEnemyBehaviors = false;
        isLoadingMatch = false;
    }

    public void clearIsInMap() {
        InMapAutoSave.cancel("the player left the map first"); // round 1095
        isInMap = false;
        effect = null; //Reset effect so battles outside the dungeon don't use the last visited dungeon's effects.
        ignoreGlobalEffect = false;
        ignoreBiomeEffect = false;
        battleBackground = null;
        currentMap = null;
        preventEscape = false;
        chaser = null; // round 724
        chaseSeen.clear(); // round 982
        GameHUD.getInstance().showHideMap(true);
        forge.adventure.util.TfrHud.mapLeft(); // round 989: the world map's HUD view back after a cave or dungeon
    }

    public void draw(Batch batch) {
        //Camera camera = getCamera() ;
        //camera.update();
        //update camera after all layers got drawn
        if (!getRoot().isVisible()) return;
        getRoot().draw(batch, 1);
    }

    public MapLayer getSpriteLayer() {
        return spriteLayer;
    }

    public PointOfInterestChanges getChanges() {
        return TileMapScene.instance().getPointOfInterestChanges();
    }

    //The same on every visit: the town's seed, then the map (submaps share the town's seed and repeat object ids)
    private static long shopSeed(String map, int objectId) {
        long townSeed = WorldSave.getCurrentSave().getWorld().getSeed() + TileMapScene.instance().rootPoint.getSeedOffset();
        return new Random((townSeed * 31 + String.valueOf(map).hashCode()) * 31 + objectId).nextLong();
    }

    private boolean freezeAllEnemyBehaviors = false;

    protected MapStage() {
        disposeWorld();
        createNewWorld();
    }

    public static MapStage getInstance() {
        return instance == null ? instance = new MapStage() : instance;
    }

    @Override
    public void dispose() {
        disposeWorld();
    }

    public void disposeWorld() {
        Forge.safeDispose(gdxWorld);
        gdxWorld = null; // double dispose crashes in native code so we have to be careful not to call this twice
    }

    public void addMapActor(MapObject obj, MapActor newActor) {
        newActor.setWidth(Float.parseFloat(obj.getProperties().get("width").toString()));
        newActor.setHeight(Float.parseFloat(obj.getProperties().get("height").toString()));
        newActor.setX(Float.parseFloat(obj.getProperties().get("x").toString()));
        newActor.setY(Float.parseFloat(obj.getProperties().get("y").toString()));
        actors.add(newActor);
        foregroundSprites.addActor(newActor);
    }

    public void addMapActor(MapActor newActor) {
        actors.add(newActor);
        foregroundSprites.addActor(newActor);
    }

    /**
     * The currently-loaded map's live shop actors, with whatever ShopData each actually rolled
     * this load - the Capitol migration snapshots these to pin the upgraded town's exact shop
     * lineup onto the capital layout (see TownRestoration.upgradeToCapitol()).
     */
    public java.util.List<forge.adventure.character.ShopActor> getShopActors() {
        java.util.List<forge.adventure.character.ShopActor> shopActors = new java.util.ArrayList<>();
        for (MapActor actor : actors) {
            if (actor instanceof forge.adventure.character.ShopActor)
                shopActors.add((forge.adventure.character.ShopActor) actor);
        }
        return shopActors;
    }

    // Edition-restriction stale-bake-in fix (2026-08-13) - a shop's RewardData is normally only
    // (re)computed at the moments listed on EditionProgression.restrictShopRewardsForCurrentTown()'s
    // own doc comment (map load, restock, armory reroll/upgrade, shop-type reroll). None of those
    // fire when a wasteland town/shop transitions from AI-owned to player-owned via
    // TownRestoration.buildRestoreTownDialog()/buildRebuildShopDialog(),
    // EconomyBuildings.buildOption(NONE) (plain Card Shop rebuild), or
    // EconomyBuildings.buildSimpleRepairDialog() - those dialogs only spend the cost and set a
    // quest flag, so a freshly-restored shop kept showing whatever AI-color/neutral edition shard
    // it was born with (MapStage's very first build of it, necessarily before restoration) until
    // the player left and re-entered the town or paid for an unrelated restock/reroll. Called from
    // each of those four dialogs' "yes"/"repair" action right after the flag flips. Reuses the
    // shop's EXISTING seed (same as RewardScene.restockShop()) rather than rerolling one - this
    // only corrects which editions are eligible, it isn't a free extra reroll.
    //
    // trigger (adversarial review, 2026-08-13) - threaded through to [TFR-ShopEditions] so a
    // hardcoded label can't make every one of the town's shops log an identical, indistinguishable
    // trigger regardless of which of the 4 call sites actually fired.
    public void refreshAllShopRewards(String trigger) {
        PointOfInterestChanges changes = getChanges();
        for (forge.adventure.character.ShopActor shopActor : getShopActors()) {
            ShopData data = shopActor.getShopData();
            Array<Reward> ret = new Array<>();
            long shopSeed = changes.getShopSeed(shopActor.getObjectId());
            WorldSave.getCurrentSave().getWorld().getRandom().setSeed(shopSeed);
            ret.addAll(RewardData.generateShopStock(EditionProgression.restrictShopRewardsForCurrentTown( // round 1129
                    new Array.ArrayIterator<>(data.rewards), changes, data.name, trigger), data.name));
            EconomyBuildings.injectGuaranteedTorchIfOwed(ret, data, changes);
            shopActor.setRewardData(ret);
        }
    }

    @Override
    public boolean isColliding(Rectangle adjustedBoundingRect) {
        for (Rectangle collision : collisionRect) {
            if (collision.overlaps(adjustedBoundingRect)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void prepareCollision(Vector2 pos, Vector2 direction, Rectangle boundingRect) {
    }

    Group collisionGroup;

    @Override
    public void debugCollision(boolean b) {
        // Build the group only when switching ON. It used to be built either way, which meant
        // turning the overlay off materialised a group out of whatever collisionRect held at that
        // moment - after loadMap() cleared it, an empty one - purely to throw it away.
        if (b) {
            if (collisionGroup == null) {
                collisionGroup = new Group();

                for (Rectangle rectangle : collisionRect) {
                    MapActor collisionActor = new MapActor(0);
                    collisionActor.setBoundDebug(true);
                    collisionActor.setWidth(rectangle.width);
                    collisionActor.setHeight(rectangle.height);
                    collisionActor.setX(rectangle.x);
                    collisionActor.setY(rectangle.y);
                    collisionGroup.addActor(collisionActor);
                }

            }
            addActor(collisionGroup);
        } else if (collisionGroup != null) {
            collisionGroup.remove();
        }
        super.debugCollision(b);
    }

    Array<EntryActor> otherEntries = new Array<>();
    Array<EntryActor> spawnClassified = new Array<>();
    Array<EntryActor> sourceMapMatch = new Array<>();

    private void createNewWorld() {
        try {
            gdxWorld = new World(new Vector2(0, 0),false);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
    public void loadMap(TiledMap map, String sourceMap, String targetMap) {
        loadMap(map, sourceMap, targetMap, 0);
    }

    // Round 773: time spent generating shop stock in the map being loaded, for the [TFR-Perf] town entry line.
    private long perfShopStockNanos;
    private int perfShopStockCount;

    public void loadMap(TiledMap map, String sourceMap, String targetMap, int spawnTargetId) {
        long perfStarted = System.nanoTime();
        perfShopStockNanos = 0;
        perfShopStockCount = 0;
        disposeWorld();
        createNewWorld();
        isLoadingMatch = false;
        isInMap = true;
        currentMap = targetMap;
        GameHUD.getInstance().showHideMap(false);
        this.tiledMap = map;
        noShopTileHiding = isTrueProperty(map.getProperties().get("noShopTileHiding"));
        if (noShopTileHiding)
            System.out.println("[TFR-ShopTiles] " + targetMap + ": noShopTileHiding - no tile near a shop is ever hidden");
        for (MapActor actor : new Array.ArrayIterator<>(actors)) {
            actor.remove();
            foregroundSprites.removeActor(actor);
        }
        positions.clear();
        talkedThisVisit.clear();
        talkTouching.clear();
        actors.clear();
        // Round 129: floating "+N Shards" pickup labels live on the STAGE, not in `actors`, so the
        // loop above never removed them - a label left mid-animation by a player who walked out
        // within its 3-second lifetime resumed over the next map loaded into this singleton.
        clearStatusMessages();
        collisionRect.clear();
        waypoints.clear();
        shopOverheadTiles.clear();
        // Per-map shop registries (2026-08-31 fix). MapStage is a PROCESS SINGLETON, and these
        // five maps are keyed by tmx object id - a number that is reused by every town in the
        // plane. The loop above detaches every actor from the stage, but these maps kept holding
        // the detached corpses and the previous town's data, so a fresh town inherited whatever
        // the last one left behind under the same id.
        //
        // That is the whole of the user's 2026-08-31 report ("the small lines on the card shop
        // sign did not refresh till I left the town and came back in"): refreshShopSignArt()
        // tests `overlay == null` as its ONLY liveness check, so a stale key looked live, it took
        // the else-branch and called setRegion() on an actor that is no longer in the scene graph.
        // Silent - no exception, nothing in the log. The base sign always refreshed because
        // shopSigns.put() runs for EVERY signed slot at load, so its stale entry is always
        // overwritten; shopSignOverlays.put() only runs when the slot's rolled type happens to
        // have a colour bar (161 of 293 types do), so roughly half the slots kept an orphan.
        //
        // The same leak also let isShopTypeRerollable() answer with a DIFFERENT town's candidate
        // pool, which is how a Buy Blueprint button appeared on a Cartographer's Guild - a
        // single-name land slot that has no candidate pool of its own at all.
        shopSigns.clear();
        shopSignOverlays.clear();
        shopSignAnchors.clear();
        shopCandidatePools.clear();
        shopTierPools.clear();
        boosterLotId = -1;
        // The blueprint drop universe is DERIVED from those pools, so its cache has to go too
        // (2026-09-01 release review). invalidateChooserShopNames() existed and documented itself
        // as "dropped when a new map loads" - but nothing had ever called it, so the universe
        // stayed frozen at whatever the first pickup of the session happened to see.
        EconomyBuildings.invalidateChooserShopNames();

        if (collisionGroup != null)
            collisionGroup.remove();
        collisionGroup = null;

        float width = Float.parseFloat(map.getProperties().get("width").toString());
        float height = Float.parseFloat(map.getProperties().get("height").toString());
        float tileHeight = Float.parseFloat(map.getProperties().get("tileheight").toString());
        float tileWidth = Float.parseFloat(map.getProperties().get("tilewidth").toString());
        setBounds(width * tileWidth, height * tileHeight);
        // Round 280: the map's diagonal in pixels, for onRewardTaken()'s hunt range. Captured here because
        // `map` is a parameter of this method, not a field, and the dimensions are already to hand.
        lootHuntRange = (float) Math.sqrt((width * tileWidth) * (width * tileWidth)
                + (height * tileHeight) * (height * tileHeight));
        //collision = new Array[(int) width][(int) height];

        //Load dungeon effects.
        MapProperties MP = map.getProperties();

        // TFR round 932 (Fable P2-8): each level's own effect. It was cleared only on leaving the place, so a deeper level's
        // effect followed the player up to a level with none (and applyReturnStartCards stacked its cards per level change).
        effect = null;
        if (MP.get("dungeonEffect") != null && !MP.get("dungeonEffect").toString().isEmpty()) {
            effect = JSONStringLoader.parse(EffectData.class, map.getProperties().get("dungeonEffect").toString(), "");
        }
        applyReturnStartCards(); // round 466
        if (MP.get("ignoreGlobalEffect") != null)
            ignoreGlobalEffect = Boolean.parseBoolean(MP.get("ignoreGlobalEffect").toString());
        if (MP.get("ignoreBiomeEffect") != null)
            ignoreBiomeEffect = Boolean.parseBoolean(MP.get("ignoreBiomeEffect").toString());
        battleBackground = MP.get("battleBackground", String.class);
        if (MP.get("respawnEnemies") != null && MP.get("respawnEnemies") instanceof Boolean && (Boolean) MP.get("respawnEnemies")) {
            respawnEnemies = true;
        } else {
            respawnEnemies = false;
        }
        if (MP.get("canFailDungeon") != null && MP.get("canFailDungeon") instanceof Boolean && (Boolean) MP.get("canFailDungeon")) {
            canFailDungeon = true;
        } else {
            canFailDungeon = false;
        }
        if (MP.get("preventEscape") != null) preventEscape = (boolean) MP.get("preventEscape");
        // Round 724: the HUD's exit and bookmark buttons grey out here and say why when pressed. Nothing else changes
        // preventEscape mid-map (it is set only here and cleared in clearIsInMap()), so this one refresh covers it.
        // Round 725: no TFR map sets preventEscape any more (stock planes' maps still do); see GameHUD.escapeLocked().
        loadedMapName = targetMap;
        chaser = null;
        chaseSeen.clear(); // round 982
        GameHUD.getInstance().refreshEscapeButtons();

        if (MP.get("music") != null && !MP.get("music").toString().isEmpty()) {
            //TODO: Add a way to play a music file directly without using a playlist.
        }

        getPlayerSprite().stop();
        spriteLayer = null;
        otherEntries.clear();
        spawnClassified.clear();
        sourceMapMatch.clear();
        enemies.clear();
        levelStairs.clear(); // round 443
        lootPositions.clear(); // round 279 - per map, like everything else here
        lootBehindGates = 0; // round 378
        beatenPlacements.clear(); // round 322
        if (changes != null)
            changes.clearRosterSpecial(); // round 377: the placements below mark them afresh on every entry
        localInnID = -1;
        castleChampionsTaken.clear();
        prepareCaveChampion(map);
        for (MapLayer layer : map.getLayers()) {
            if (layer.getProperties().containsKey("spriteLayer") && layer.getProperties().get("spriteLayer", boolean.class)) {
                spriteLayer = layer;
            }
            if (layer instanceof TiledMapTileLayer) {
                // Round 349 (the user, of the Capitol's outer gate): a layer marked noCollision - the Capitol's Overlay, the
                // wall tops drawn over the player - blocks nothing, whatever its tiles' own collision boxes say.
                if (isTrueProperty(layer.getProperties().get("noCollision")))
                    System.out.println("[TFR-Collision] " + targetMap + ": layer " + layer.getName() + " is noCollision");
                else
                    loadCollision((TiledMapTileLayer) layer);
            } else {
                loadObjects(layer, sourceMap, targetMap);
            }
        }
        // Round 322: a quest target beaten here on an earlier visit, while the re-theme stood another creature in its
        // placement (v1.10-v1.14), completes its stage now - see AdventureQuestController.creditBeatenQuestTargets().
        AdventureQuestController.instance().creditBeatenQuestTargets(AdventureQuestController.instance().mostRecentPOI, beatenPlacements);
        // Blueprint tier-fallback drift check (#92, 2026-09-01). AFTER the layer loop, so
        // shopTierPools holds the whole map: FLAT_TOWN_SHOP_TIERS is a union over an entire file
        // resolved lowest-tier-first, so a per-slot comparison would report drift that the next
        // slot in the same file contradicts. No-ops unless this map is player_town.tmx or
        // player_capital.tmx, the two templates the table is derived from.
        EconomyBuildings.auditFlatTownTierFallback(shopTierPools.values(), targetMap);
        // Round 820: after the layer loop, so every shop actor stands - the conversion looks for another Booster Shop.
        if (boosterLotId >= 0)
            EconomyBuildings.settleCapitolBoosterLot(this, boosterLotId);
        assignLootGuards(targetMap); // round 279, after the layer loop so every booster, chest and enemy is in
        spawn(spawnTargetId);
        forge.adventure.util.TfrHud.mapLoaded(targetMap); // round 989: a cave or dungeon starts with the HUD hidden

        if (effect != null && enemies.size() > 0) {
            effectDialog(effect);
        }

        //reduce geometry in collision rectangles
        int oldSize;
        do {
            oldSize = collisionRect.size;
            for (int i = 0; i < collisionRect.size; i++) {
                Rectangle r1 = collisionRect.get(i);
                for (int j = i + 1; j < collisionRect.size; j++) {
                    Rectangle r2 = collisionRect.get(j);
                    if ((Math.abs(r1.x - (r2.x + r2.width)) < 1 && Math.abs(r1.y - r2.y) < 1 && Math.abs(r1.height - r2.height) < 1)//left edge is the same as right edge

                            || (Math.abs((r1.x + r1.width) - r2.x) < 1 && Math.abs(r1.y - r2.y) < 1 && Math.abs(r1.height - r2.height) < 1)//right edge is the same as left edge

                            || (Math.abs(r1.x - r2.x) < 1 && Math.abs((r1.y + r1.height) - r2.y) < 1 && Math.abs(r1.width - r2.width) < 1)//top edge is the same as bottom edge

                            || (Math.abs(r1.x - r2.x) < 1 && Math.abs(r1.y - (r2.y + r2.height)) < 1 && Math.abs(r1.width - r2.width) < 1)//bottom edge is the same as left edge

                            || containsOrEquals(r1, r2) || containsOrEquals(r2, r1)
                    ) {
                        r1.merge(r2);
                        collisionRect.removeIndex(j);
                        i--;
                        break;
                    }
                }
            }
        } while (oldSize != collisionRect.size);
        if (spriteLayer == null) System.err.print("Warning: No spriteLayer present in map.\n");

        navMaps.clear();
        navMaps.put(navMapSize, new NavigationMap(navMapSize));
        navMaps.get(navMapSize).initializeGeometryGraph();
        // Round 186: the F12 overlay is TWO things - the collision rectangles (a Group, cleared at
        // the top of this method along with collisionRect) and two flags, the stage's setDebugAll
        // and the player sprite's own bound box. Only the first half was ever reset. MapStage is a
        // process singleton, so the flags outlived the map they were switched on for: the user
        // pressed F12 in a flooded cave, walked out, and a box was still drawn around their sprite
        // in the next town - with no rectangles to go with it, since those had been cleared.
        // Switched off per map on purpose: F12 is an inspection of the map in front of you, and
        // carrying it into every POI you enter afterwards is what got reported as a bug. It is a
        // toggle now, so turning it back on in the next map is one keypress.
        debugCollision(false);
        getPlayerSprite().stop();
        forge.adventure.util.TownSpecialties.onMapLoaded(this); // round 760: a held town with no specialty asks once
        if (perfShopStockCount > 0)
            System.out.println("[TFR-Perf] town entry: " + (System.nanoTime() - perfStarted) / 1000000 + " ms for " + targetMap
                    + " (shop stock " + perfShopStockNanos / 1000000 + " ms over " + perfShopStockCount + " shop(s))");
    }

    public void spawn(int targetId){
        stop(); //Prevent player from unintentionally going back through entrance again when holding input
        boolean hasSpawned = false;
        if (targetId > 0){
            for (int i = 0; i < actors.size; i++) {
                if (actors.get(i).getObjectId() == targetId) {
                    if (actors.get(i) instanceof EntryActor) {
                        ((EntryActor)(actors.get(i))).spawn();
                        hasSpawned = true;
                    }
                }
            }
        }
        if (!hasSpawned){
            if (!spawnClassified.isEmpty())
                spawnClassified.first().spawn();
            else if (!sourceMapMatch.isEmpty())
                sourceMapMatch.first().spawn();
            else if (!otherEntries.isEmpty())
                otherEntries.first().spawn();
        }
    }

    static public boolean containsOrEquals(Rectangle r1, Rectangle r2) {
        float xmi = r2.x;
        float xma = xmi + r2.width;
        float ymi = r2.y;
        float yma = ymi + r2.height;
        return xmi >= r1.x && xmi <= r1.x + r1.width && xma >= r1.x && xma <= r1.x + r1.width && ymi >= r1.y && ymi <= r1.y + r1.height && yma >= r1.y && yma <= r1.y + r1.height;
    }

    /** Round 349: a Tiled bool property - libGDX hands it over as a Boolean, an untyped one as the string "true". */
    private static boolean isTrueProperty(Object value) {
        return value != null && Boolean.parseBoolean(value.toString());
    }

    /** Round 517: a Tiled string property that holds something (a dialog's JSON, a name). */
    private static boolean hasText(Object value) {
        return value != null && !value.toString().trim().isEmpty();
    }

    private void loadCollision(TiledMapTileLayer layer) {
        for (int x = 0; x < layer.getWidth(); x++) {
            for (int y = 0; y < layer.getHeight(); y++) {
                TiledMapTileLayer.Cell cell = layer.getCell(x, y);
                if (cell == null)
                    continue;
                for (MapObject collision : cell.getTile().getObjects()) {
                    if (collision instanceof RectangleMapObject) {
                        Rectangle r = ((RectangleMapObject) collision).getRectangle();
                        collisionRect.add(new Rectangle(((layer.getTileWidth() * x) + r.x), ((layer.getTileHeight() * y) + r.y), Math.round(r.width), Math.round(r.height)));
                    }
                }
            }
        }
    }

    private boolean canSpawn(MapProperties prop) {
        DifficultyData difficultyData = Current.player().getDifficulty();
        boolean spawnEasy = prop.get("spawn.Easy", Boolean.class);
        boolean spawnNorm = prop.get("spawn.Normal", Boolean.class);
        boolean spawnHard = prop.get("spawn.Hard", Boolean.class);
        boolean spawnInsane = prop.get("spawn.Insane", Boolean.class);
        if (difficultyData.spawnRank == 3 && !spawnInsane) return false;
        if (difficultyData.spawnRank == 2 && !spawnHard) return false;
        if (difficultyData.spawnRank == 1 && !spawnNorm) return false;
        if (difficultyData.spawnRank == 0 && !spawnEasy) return false;
        if (prop.containsKey("spawnCondition") && !prop.get("spawnCondition").toString().isEmpty()){

        }

        return true;
    }

    /**
     * Round 139 (user spec 2026-09-07): a cave has a configured chance to host one arena-exclusive
     * champion in place of one of its ordinary roamers - "this way they will exist out there at
     * some point and they are not wasted. This also gives caves a more dangerous proposition."
     * <p>
     * Runs before the layer loop so the pick can be made across the WHOLE map: which of the cave's
     * placements gets promoted cannot be decided while walking them one at a time without either
     * promoting several or biasing the choice to whichever the file happens to list first. The
     * candidate scan repeats loadObjects()'s own three admission tests (deleted, canSpawn,
     * resolvable name) so a promotion can never land on an object that then fails to be built.
     * <p>
     * Which placement is chosen is derived from the POI id rather than rolled, so the champion
     * does not wander to a different corner of the same cave on a re-entry; WHETHER there is one
     * at all is the persisted roll, held in World.caveChampion.
     */
    // Round 181 (user: "Proceed with the Cave champions and When a dungeon's land changes owner fix").
    private static final java.util.Set<String> STORY_TAGS = java.util.Set.of("Boss", "Story", "Legendary", "Challenger");

    /**
     * A map placement that must stay exactly as authored: a boss, an arena-only / event fighter (spawnRate 0 -
     * the round-59 rule, SpawnTierWeighting.isExempt()), or an enemy with an explicit story marker (the
     * Doppelganger tower's Challengers, the factory's Boss-tagged Esper Artificer). It was "any quest tag", and this
     * plane tags nearly every enemy as metadata ("Undead", "BiomeBlack"...): 2,100 of 2,358 map placements were
     * protected, so a cave champion never found a slot in the 78 generated caves and a dungeon whose land changed
     * hands kept all but a handful of its original enemies.
     */
    private static boolean isScriptedPlacement(EnemyData e) {
        if (forge.adventure.util.SpawnTierWeighting.isExempt(e))
            return true;
        if (e.questTags != null)
            for (String tag : e.questTags)
                // Round 194: `tag != null` is the whole fix for a GAME-BREAKING cave crash. STORY_TAGS
                // is a Set.of(), i.e. java.util.ImmutableCollections, whose contains() THROWS
                // NullPointerException on a null argument where HashSet would simply answer false.
                // 11 enemies in this plane (and 35 across all planes, inherited from common/) carry a
                // null entry in questTags - "Ancient Demon", "Angelic Page", "Minor Demon" among them
                // - so the moment prepareCaveChampion() scanned a cave holding one of them, loadMap()
                // threw, the map never finished loading, and the player was left stuck on the
                // "Autosaving" screen unable to leave. The data is upstream and not wholly ours to
                // police, so the guard belongs here regardless of the data cleanup that accompanies it.
                if (tag != null && STORY_TAGS.contains(tag))
                    return true;
        return false;
    }

    private void prepareCaveChampion(TiledMap map) {
        caveChampionObjectId = -1;
        caveChampionData = null;
        if (!CaveChampions.isEnabled())
            return;
        // Round 201: a dungeon whose roster is already fixed does not re-roll anything, and that
        // includes WHICH placement carries the champion. The champion from the first visit comes
        // back through the stored roster in loadObjects() instead; re-running this would promote a
        // second, different placement on top of it.
        if (changes != null && changes.hasFixedRoster())
            return;
        PointOfInterest poi = AdventureQuestController.instance().mostRecentPOI;
        if (!CaveChampions.isCave(poi))
            return;
        Array<Integer> candidates = new Array<>();
        for (MapLayer layer : map.getLayers()) {
            if (layer instanceof TiledMapTileLayer)
                continue;
            for (MapObject obj : layer.getObjects()) {
                MapProperties prop = obj.getProperties();
                if (!"enemy".equals(prop.get("type", String.class)))
                    continue;
                int objectId = prop.get("id", int.class);
                if (changes != null && changes.isObjectDeleted(objectId))
                    continue;
                if (!canSpawn(prop))
                    continue;
                // Round 301: never a hidden placement (TMX hidden=true, or an object hidden in Tiled - a burrowed
                // ambusher). The champion is the cave's named fight; hidden, it would show itself only to a player
                // who happened to walk past it, and since an ambusher that never springs holds no clear
                // (countsAsEnemyLeft), the cave could rotate away with its champion never met.
                if (!obj.isVisible() || Boolean.parseBoolean(String.valueOf(prop.get("hidden"))))
                    continue;
                Object enemy = prop.get("enemy");
                if (enemy == null || enemy.toString().isEmpty())
                    continue;
                EnemyData existing = WorldData.getEnemy(enemy.toString());
                // Never displace a boss, a scripted placement or a quest's target (round 322) - the same test the
                // territory re-theme in loadObjects() applies before swapping an enemy out.
                if (existing == null || isScriptedPlacement(existing)
                        || AdventureQuestController.instance().isQuestTargetPlacement(existing, poi))
                    continue;
                // Round 517 (the user, of the Demon's Bargain: "the first time I visited it, he was a spider, I left and
                // returned and he was the demon, as he should be"): nor a placement the map keeps as authored (round
                // 345), nor one that talks - the demon was the cave's only enemy, so the champion took his place.
                if (isTrueProperty(prop.get("keepAuthored")) || hasText(prop.get("dialog")) || hasText(prop.get("defeatDialog")))
                    continue;
                candidates.add(objectId);
            }
        }
        if (candidates.isEmpty())
            return;
        EnemyData champion = CaveChampions.championFor(poi, Current.player().getStatistic().rank());
        if (champion == null)
            return;
        // Round 183 (code review S12): floorMod - Math.abs(Integer.MIN_VALUE) is still negative.
        caveChampionObjectId = candidates.get(Math.floorMod(poi.getID().hashCode(), candidates.size));
        caveChampionData = champion;
        System.out.println("[TFR-CaveChampion] " + poi.getData().name + ": " + champion.getName()
                + " takes placement " + caveChampionObjectId + " of " + candidates.size + " candidate(s)");
    }

    /**
     * Round 252 (the user walked past an enemy standing beside a chest): an enemy whose map sets NEITHER threatRange
     * nor fleeRange reacts to nothing at all - EnemySprite.getTargetVector() skips its player-seeking block entirely -
     * and 378 of the plane's 2,359 map enemies were in that state, 59 of them walking patrol routes while ignoring
     * the player. Such an enemy is given the plane's default reaction radius here, at load, rather than stamping a
     * number into 378 map objects that the next map edit or upstream map would undo. Any authored range wins, and a
     * negative threatRange is a map author's "this one really never reacts" (cleared to 0 after the test).
     * Returns true when the default was applied, for the one summary line per map.
     */
    // Round 279: loot positions collected while the layers load, consumed by assignLootGuards() once the whole
    // map is in. Cleared per load with everything else. Round 280 added the object id and the booster flag: the
    // id so a guard can be woken when ITS loot is taken, the flag because holding a post is booster-only while
    // chasing a thief applies to chests too (see assignLootGuards).
    private static final class GuardedLoot {
        final int id;
        final Vector2 pos;
        final boolean booster;
        /** Round 286e: a chest. Needed because "everything else" - gold, wood, stone, shards - also
         *  registers here, and the three tiers are prioritised differently for guards. */
        final boolean treasure;

        GuardedLoot(int id, Vector2 pos, boolean booster, boolean treasure) {
            this.id = id;
            this.pos = pos;
            this.booster = booster;
            this.treasure = treasure;
        }
    }

    private final Array<GuardedLoot> lootPositions = new Array<>();
    /** Round 378: rewards on this level marked noGuard=true (behind a gate) - left out of the guard pairing. */
    private int lootBehindGates;
    /** Round 322: what the MAP authored at each enemy placement already beaten on the level being loaded - whatever
     *  stood there when it was beaten. Consumed by AdventureQuestController.creditBeatenQuestTargets() after the
     *  layer loop. Cleared per load. */
    private final ArrayList<EnemyData> beatenPlacements = new ArrayList<>();
    /** Round 280: the current map's diagonal in pixels - how far a robbed guard will hunt. Set in loadMap(). */
    private float lootHuntRange;

    /**
     * Round 279, user: *"I entered the Blue Tower and there are two unguarded boosters. I'd like to make sure all
     * boosters are protected ... This goes for all Booster Guards: They should all have a small reaction radius
     * and then go back to the booster once the player leaves the radius."*
     * <p>
     * The map data was not the whole story. An audit of all 261 boosters found 71 with no guard within three
     * tiles - a real gap, fixed in the maps - but the Blue Tower's were NOT among them: the map puts a Master
     * Blue Wizard and two Djinn within a tile of theirs, and five of that map's seven enemies carry `waypoints`.
     * They patrol off and never come back, so the player arrives to an empty room. Marking the nearest enemy as
     * that booster's guard pins it: {@link EnemySprite#guardPost} takes precedence over the movement-behaviour
     * deque, so a patrol can no longer walk a guard away from its post, and losing aggro walks it home.
     * <p>
     * The nearest non-dialog enemy wins, one guard per booster, and the post is the enemy's OWN authored
     * position - beside the booster already and known-walkable, which is what rounds 269 and 275 paid for.
     * Dialog carriers are never guards: round 253 exempted them from reaction ranges because a quest NPC that
     * charges the player is a bug, and pinning the Warden to a booster would be the same mistake.
     * <p>
     * Round 280, user: *"If the Booster or Chest is taken, and the guard is still alive, to have the guard chase
     * the player?"* So every reward gets a guard REGISTERED here, chests included, and the two behaviours are
     * deliberately not the same shape:
     * <ul>
     * <li>holding a post is BOOSTER-only, which is what was asked for in round 279. A chest's guard keeps its
     *     patrol.</li>
     * <li>chasing the thief applies to both, via {@link EnemySprite#guardedRewardId} and
     *     {@link #onRewardTaken}.</li>
     * </ul>
     * A wandering chest guard that turns and hunts you the moment the lid opens is the better version of that
     * anyway - it does not require it to have been standing there when you arrived.
     */
    /** Booster first, then chest, then any other reward - see assignLootGuards(). */
    private static int lootPriority(GuardedLoot loot) {
        if (loot.booster)
            return 2;
        return loot.treasure ? 1 : 0;
    }

    private void assignLootGuards(String targetMap) {
        if (lootPositions.isEmpty()) {
            if (lootBehindGates > 0)
                System.out.println("[TFR-BoosterGuard] " + targetMap + ": " + lootBehindGates
                        + " reward(s) behind gates (noGuard) - no guards paired");
            return;
        }
        // Three tiles, the same radius dev-tools/booster_guards.py audits with, so the tool and the runtime
        // agree about what "guarding this booster" means.
        float reach = Current.world().getTileSize() * 3f;
        int paired = 0, unguarded = 0, posts = 0;
        // Round 286e: BOOSTERS get first pick of the guards.
        //
        // Every reward registers here, not just boosters and chests - round 280 hooked the whole
        // RewardSprite branch, so a gold pile, a wood stack and a shard cache are all "loot" with a
        // guard. One enemy can only guard ONE piece (guardedRewardId != 0 skips it afterwards), so on
        // the plane's own numbers 141 boosters and chests end up with no dedicated guard at all -
        // and in file order a gold pile can take the enemy that should have been watching the chest
        // beside it. `graveyard_5.tmx` logged "3 of 12" while containing no booster or chest
        // whatsoever: 5 gold, 2 stone, 3 manashards, 2 wood.
        //
        // Sorting the pass so boosters are matched first, then chests, then everything else does not
        // add a single enemy; it just stops the cheapest pickup in the room outbidding the best one.
        Array<GuardedLoot> byValue = new Array<>(lootPositions);
        byValue.sort((a, b) -> Integer.compare(lootPriority(b), lootPriority(a)));
        for (GuardedLoot loot : byValue) {
            EnemySprite best = null;
            float bestDist = Float.MAX_VALUE;
            for (MapActor actor : actors) {
                if (!(actor instanceof EnemySprite))
                    continue;
                EnemySprite mob = (EnemySprite) actor;
                if (mob.dialog != null || mob.guardedRewardId != 0)
                    continue; // an NPC, or already another piece of loot's guard
                float d = new Vector2(mob.pos()).sub(loot.pos).len();
                if (d <= reach && d < bestDist) {
                    best = mob;
                    bestDist = d;
                }
            }
            if (best == null) {
                if (loot.booster)
                    unguarded++;
                continue;
            }
            best.guardedRewardId = loot.id;
            if (loot.booster) {
                best.guardPost = new Vector2(best.pos());
                posts++;
            }
            paired++;
        }
        // Round 286e: the old wording said "booster(s)/chest(s)" for a total that counts EVERY
        // reward, so graveyard_5 - 5 gold, 2 stone, 3 manashards, 2 wood and not one chest - reported
        // "3 of 12 booster(s)/chest(s)". Count the three tiers separately and say which is which.
        int boosters = 0, chests = 0;
        for (GuardedLoot l : lootPositions) {
            if (l.booster)
                boosters++;
            else if (l.treasure)
                chests++;
        }
        System.out.println("[TFR-BoosterGuard] " + targetMap + ": " + paired + " of "
                + lootPositions.size + " reward(s) have a guard (" + boosters + " booster(s), "
                + chests + " chest(s), " + (lootPositions.size - boosters - chests)
                + " other pickup(s)), " + posts + " of them pinned to a post"
                + (unguarded > 0 ? "; " + unguarded + " booster(s) with no enemy within 3 tiles" : "")
                + (lootBehindGates > 0 ? "; " + lootBehindGates + " behind gates (noGuard) left out" : "")); // round 378
    }

    /**
     * Round 280, user: *"If the Booster or Chest is taken, and the guard is still alive, to have the guard chase
     * the player?"*
     * <p>
     * Called from the one place a reward is ever collected - the `RewardSprite` branch of the player-collision
     * loop, which both the inline pickups (gold, life, shards) and the reward-screen path pass through - so
     * there is no second route a theft can take. A guard that is already dead is not in `actors`, which is
     * exactly the "if the guard is still alive" condition, for free.
     * <p>
     * The hunt range is the map's own diagonal, so pursuit cannot lapse anywhere inside it:
     * `EnemySprite.getTargetVector()` gives up only when the player is further off than `pursueRange`.
     * <p>
     * It also gets a speed, because without one the feature would be decoration: the median enemy runs 30
     * against the player's 40, and only 434 of the plane's 1,974 enemies are faster than the player, so for
     * roughly four fifths of guards the chase could never close. `robbedGuardSpeedFactor` x the plane's own
     * `playerBaseSpeed` (1.1 x 40 = 44 by default), derived rather than hardcoded for the reason
     * `RoamingGuards.speedFor()` gives. Set the factor to 0 in settings.json for a chase the player always
     * outruns; it needs no rebuild.
     */
    private void onRewardTaken(int rewardId) {
        if (rewardId == 0)
            return;
        // lootHuntRange is the map's own diagonal, captured in loadMap() where the dimensions are already to
        // hand. NOT the viewport's world size: that is what setBounds() feeds and a window resize updates it,
        // so it is no reliable stand-in for how big the map is.
        float huntRange = lootHuntRange > 0 ? lootHuntRange : 2048f;
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        float factor = tuning == null ? 0f : tuning.robbedGuardSpeedFactor;
        float targetSpeed = factor > 0 ? Config.instance().getConfigData().playerBaseSpeed * factor : 0f;
        for (MapActor actor : actors) {
            if (!(actor instanceof EnemySprite))
                continue;
            EnemySprite mob = (EnemySprite) actor;
            if (mob.guardedRewardId != rewardId)
                continue;
            mob.enrageOverStolenLoot(huntRange, targetSpeed);
            // Round 982: the hunt is a chase from this moment. The pickup's own freeze stops the guard before it can
            // steer, and round 724 counted only an enemy that had steered - so F4 was open the moment the loot was
            // taken, the exact escape Nova described ("open a card pack or a chest ... and you f4").
            chaser = mob;
            chaserSeenAt = com.badlogic.gdx.utils.TimeUtils.millis();
            chaseSeen.put(mob, chaserSeenAt);
            System.out.println("[TFR-BoosterGuard] " + mob.getName() + " saw its loot (object " + rewardId
                    + ") taken - abandoning its post and hunting the player across the map at speed "
                    + mob.speed());
        }
    }

    /** Nothing was filled. */
    private static final int REACTION_NONE = 0;
    /** The enemy had no reaction at all and was given a threatRange (round 252's case). */
    private static final int REACTION_THREAT = 1;
    /** The enemy already noticed the player but could not sustain a chase; only pursueRange was
     *  filled (round 279's case - 85.6% of the plane). */
    private static final int REACTION_PURSUE = 2;

    /**
     * Round 286: returns WHICH default was filled rather than a bare boolean.
     * <p>
     * The two cases are different bugs and the log used to call both "reacted to nothing", which was
     * true of round 252's enemies and false of round 279's - those DID react, they just gave up a
     * pixel later. Reading a real play-test log, that line claimed eight enemies in a mage tower had
     * no reaction when most of them had an authored `threatRange` and were only missing a pursue
     * range. A diagnostic that misdescribes what it found costs more than it saves.
     */
    private int applyDefaultReactionRange(EnemySprite mob) {
        // Round 253: never an NPC. EnemySprite.dialog "Overrides standard battle" - contact opens a conversation
        // instead of a duel - and 43 of the 378 rangeless enemies round 252 found are exactly that: the Warden,
        // the mages who hand out quests, the five castle bosses' heralds, the whole Skep village. Giving them a
        // reaction radius would have them walk up to the player and fire their dialog unasked.
        if (mob.dialog != null)
            return REACTION_NONE;
        if (mob.threatRange < 0) {
            mob.threatRange = 0;
            return REACTION_NONE;
        }
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        float threat = tuning == null ? 0f : tuning.mapEnemyDefaultThreatRange;
        int filled = REACTION_NONE;
        if (mob.threatRange <= 0 && mob.fleeRange <= 0) {
            if (threat <= 0)
                return REACTION_NONE;
            mob.threatRange = threat;
            filled = REACTION_THREAT;
        }
        // Round 279: the pursueRange fill used to sit BEHIND an early return on "threatRange already set", so it
        // only ever reached the enemies that had no threatRange at all. Measured across the plane: 2,021 of
        // 2,361 placements - 85.6% - carried a threatRange and no pursueRange, and that combination cannot
        // chase. EnemySprite pursues while `len <= threatRange || (aggro && len <= pursueRange)` and drops aggro
        // the moment `aggro && len > pursueRange`, so with pursueRange 0 an enemy notices the player at one or
        // two tiles and gives up a pixel later. It is the reason the user twice walked up to booster guards and
        // looted unopposed, and round 271 made it worse by stamping threatRange=20 into 251 more enemies, which
        // moved them from "no range, gets the runtime default for both" into exactly this state.
        //
        // The two fields are independent: honouring an authored threatRange never meant leaving pursueRange at
        // zero. Same expression the method already used, just no longer gated - so the numbers are round 252's
        // own (`mapEnemyDefaultPursueRange`, 64 px), which the user has already accepted for the 378.
        if (mob.threatRange > 0 && mob.pursueRange <= 0 && tuning != null) {
            mob.pursueRange = Math.max(mob.threatRange, tuning.mapEnemyDefaultPursueRange);
            // An enemy that just had its threatRange filled gets its pursueRange in the same breath;
            // it is still round 252's case, not a separate finding, so REACTION_THREAT wins.
            if (filled == REACTION_NONE)
                filled = REACTION_PURSUE;
        }
        return filled;
    }

    private void loadObjects(MapLayer layer, String sourceMap, String currentMap) {
        player.setMoveModifier(2);
        int reactionThreat = 0; // round 252 - no reaction at all
        int reactionPursue = 0; // round 279 - reacted, but could not sustain a chase
        Array<String> shopsAlreadyPresent = new Array<>();
        StringBuilder shopSlotLog = new StringBuilder(); // round 971: one [TFR-ShopSlot] line per map
        for (MapObject obj : layer.getObjects()) {
            MapProperties prop = obj.getProperties();
            String type = prop.get("type", String.class);
            if (type != null) {
                int id = prop.get("id", int.class);
                if (changes.isObjectDeleted(id)) {
                    // Round 299: an enemy beaten before the once-per-place rules existed - mark what it paid, and a
                    // lair's boss as down (PlaceRewards.noteEarlierDefeat()).
                    if ("enemy".equals(type)) {
                        PlaceRewards.noteEarlierDefeat(prop.get("enemy"), prop.get("reward")); // round 347: + its placement's items
                        Object authored = prop.get("enemy"); // round 322: see beatenPlacements
                        EnemyData authoredData = authored == null ? null : WorldData.getEnemy(authored.toString());
                        if (authoredData != null)
                            beatenPlacements.add(authoredData);
                    }
                    continue;
                }

                boolean hidden = !obj.isVisible(); //Check if the object is invisible.

                String rotatingShop = "";

                switch (type) {
                    case "collision":
                        float cX = Float.parseFloat(prop.get("x").toString());
                        float cY = Float.parseFloat(prop.get("y").toString());
                        float cW = Float.parseFloat(prop.get("width").toString());
                        float cH = Float.parseFloat(prop.get("height").toString());
                        collisionRect.add(new Rectangle(cX, cY, cW, cH));
                        break;
                    case "waypoint":
                        waypoints.put(id, new Vector2(Float.parseFloat(prop.get("x").toString()), Float.parseFloat(prop.get("y").toString())));
                        break;
                    case "entry":
                        float x = Float.parseFloat(prop.get("x").toString());
                        float y = Float.parseFloat(prop.get("y").toString());
                        float w = Float.parseFloat(prop.get("width").toString());
                        float h = Float.parseFloat(prop.get("height").toString());

                        String targetMap = prop.containsKey("teleport")?prop.get("teleport").toString():"";
                        String direction = prop.containsKey("direction")?prop.get("direction").toString():"";
                        boolean canStillSpawnPlayerThere = (targetMap == null || targetMap.isEmpty() && sourceMap.isEmpty()) ||//if target is null and "from world"
                                !sourceMap.isEmpty() && targetMap.equals(sourceMap);

                        int entryTargetId = (!prop.containsKey("teleportObjectId") || prop.get("teleportObjectId") ==null || prop.get("teleportObjectId").toString().isEmpty())? 0: Integer.parseInt(prop.get("teleportObjectId").toString());

                        EntryActor entry = new EntryActor(this, id, targetMap, x, y, w, h, direction, currentMap, entryTargetId);
                        if (prop.containsKey("spawn") && prop.get("spawn").toString().equals("true")) {
                            spawnClassified.add(entry);
                        } else if (canStillSpawnPlayerThere) {
                            sourceMapMatch.add(entry);
                        } else {
                            otherEntries.add(entry);
                        }
                        if (!prop.containsKey("noExit") || prop.get("noExit").toString().equals("false")) {
                            addMapActor(obj, entry);
                            if (targetMap != null && !targetMap.isEmpty())
                                levelStairs.add(targetMap); // round 443: a level this one leads to (PlaceLevels)
                        }
                        break;
                    case "portal":
                        float px = Float.parseFloat(prop.get("x").toString());
                        float py = Float.parseFloat(prop.get("y").toString());
                        float pw = Float.parseFloat(prop.get("width").toString());
                        float ph = Float.parseFloat(prop.get("height").toString());

                        Object portalSpriteProvided = prop.get("sprite");
                        String portalSpriteToUse;
                        portalSpriteToUse = "sprites/portal.atlas";
                        if (portalSpriteProvided != null && !portalSpriteProvided.toString().isEmpty()) portalSpriteToUse = portalSpriteProvided.toString();
                        else
                            System.err.printf("No sprite defined for portal (ID:%s), defaulting to \"sprites/portal.atlas\"", id);

                        String portalTargetMap = prop.get("teleport").toString();
                        boolean validSpawnPoint = (portalTargetMap == null || portalTargetMap.isEmpty() && sourceMap.isEmpty()) ||//if target is null and "from world"
                                !sourceMap.isEmpty() && portalTargetMap.equals(sourceMap);

                        int portalTargetId = (!prop.containsKey("teleportObjectId") || prop.get("teleportObjectId") ==null || prop.get("teleportObjectId").toString().isEmpty())? 0: Integer.parseInt(prop.get("teleportObjectId").toString());

                        PortalActor portal = new PortalActor(this, id, prop.get("teleport").toString(), px, py, pw, ph, prop.get("direction").toString(), currentMap, portalTargetId, portalSpriteToUse);

                        if (prop.containsKey("activeQuestFlag") && Current.player().checkQuestFlag(prop.get("activeQuestFlag").toString())){
                            portal.setAnimation("active");
                        }
                        else if (prop.containsKey("inactiveQuestFlag") && Current.player().checkQuestFlag(prop.get("inactiveQuestFlag").toString())){
                            portal.setAnimation("inactive");
                        }
                        else if (prop.containsKey("closedQuestFlag") && Current.player().checkQuestFlag(prop.get("closedQuestFlag").toString())){
                            portal.setAnimation("closed");
                        }
                        else if (prop.containsKey("portalState")) {
                            portal.setAnimation(prop.get("portalState").toString());
                        }
                        if (prop.containsKey("spawn") && prop.get("spawn").toString().equals("true")) {
                            spawnClassified.add(portal);
                        } else if (validSpawnPoint) {
                            sourceMapMatch.add(portal);
                        } else {
                            otherEntries.add(portal);
                        }
                        addMapActor(obj, portal);
                        break;
                    case "reward":
                        if (!canSpawn(prop)) break;
                        Object R = prop.get("reward");
                        if (R != null && !R.toString().isEmpty()) {
                            Object S = prop.get("sprite");
                            String Sp;
                            Sp = "sprites/treasure.atlas";
                            if (S != null && !S.toString().isEmpty()) Sp = S.toString();
                            else
                                System.err.printf("No sprite defined for reward (ID:%s), defaulting to \"sprites/treasure.atlas\"", id);
                            RewardSprite RW = new RewardSprite(id, R.toString(), Sp);
                            RW.hidden = hidden;
                            addMapActor(obj, RW);
                            // Round 279: remember where the loot is, for assignLootGuards(). The sprite is the
                            // discriminator - booster.tx is the only reward template that ships
                            // "sprites/booster.atlas" - and it is read from the object rather than from the
                            // reward JSON, which is a card list indistinguishable from a treasure's.
                            // Round 280 records chests as well, since "chase the thief" covers those too.
                            // Round 378 (the user: "For chests/booster packs in dungeons, that are behind gates/locked
                            // areas... the player already needs to accomplish a task to get them, they don't need to
                            // double fight for those rewards"): a reward behind a gate carries noGuard=true (written by
                            // dev-tools/gated_loot/apply_gated_loot.py from its reachability audit) and gets no guard -
                            // no pinned post, no hunt over the theft; the enemies around it fight as ordinary ones.
                            if (isTrueProperty(prop.get("noGuard")))
                                lootBehindGates++;
                            else
                                lootPositions.add(new GuardedLoot(id, new Vector2(RW.getX(), RW.getY()),
                                        Sp.contains("booster"), Sp.contains("treasure")));
                        }
                        break;
                    case "enemy":
                        if (!canSpawn(prop)) break;
                        Object enemy = prop.get("enemy");
                        if (enemy != null && !enemy.toString().isEmpty()) {
                            EnemyData EN = WorldData.getEnemy(enemy.toString());
                            // Round 812: a gauntlet slot takes this appearance's themed group member at the slot's own
                            // rank; the placement stays keepAuthored, so nothing below re-ranks or swaps it.
                            Object gauntletSlot = prop.get("gauntletSlot");
                            if (gauntletSlot != null) {
                                EnemyData drawn = forge.adventure.util.GauntletGroups.resolve(
                                        TileMapScene.instance().rootPoint, changes, gauntletSlot.toString());
                                if (drawn != null)
                                    EN = drawn;
                            }
                            boolean rolledByLand = false; // round 647: a biome roll picked it - its rank is rolled already
                            // Round 345 (the user, of the Demon's Bargain: its demon "was a random guy" - the
                            // territory re-theme had swapped him): a placement the map marks keepAuthored loads as
                            // authored, the way a boss or a quest target does.
                            Object keepAuthored = prop.get("keepAuthored");
                            boolean keptByMap = keepAuthored != null && Boolean.parseBoolean(keepAuthored.toString());
                            // Round 322: a placement that loads exactly as the map authored it - a boss or story
                            // fighter (isScriptedPlacement), or the enemy a quest stage sends the player here to beat
                            // (the Cidryl Shard Mines' Pirate Captain for "Defeat the mine captain"). Neither the
                            // content filter, the re-theme nor a recorded roster pick below may replace it.
                            boolean asAuthored = EN != null && (keptByMap || isScriptedPlacement(EN)
                                    || AdventureQuestController.instance().isQuestTargetPlacement(EN,
                                            AdventureQuestController.instance().mostRecentPOI));
                            if (keptByMap && EN != null)
                                System.out.println("[TFR-Placement] " + (AdventureQuestController.instance().mostRecentPOI == null ? "?"
                                        : AdventureQuestController.instance().mostRecentPOI.getDisplayName())
                                        + ": #" + id + " kept as authored (" + EN.getName() + ", "
                                        + EnemyData.tierDisplayName(EN.tier) + ")"); // round 798: the rank too
                            // Round 407: a castle champion is one of its color's Archmages, picked on the first visit and
                            // kept by the roster record below - not the content filter's or the re-theme's business.
                            String championColor = asAuthored ? null : CastleChampions.colorOf(prop);
                            if (championColor != null) {
                                EnemyData champion = CastleChampions.resolve(Current.world(), changes, id, championColor,
                                        castleChampionsTaken);
                                if (champion != null)
                                    EN = champion;
                            }
                            if (EN == null) {
                                System.err.printf("Enemy \"%s\" not found, choosing a random one for current biome\n", enemy);
                                forge.adventure.world.World world = Current.world();
                                Vector2 poiPos = AdventureQuestController.instance().mostRecentPOI.getPosition();
                                int currentBiome = forge.adventure.world.World.highestBiome(world.getBiome((int) poiPos.x / world.getTileSize(), (int) poiPos.y / world.getTileSize()));
                                EN = world.getData().GetBiomes().get(currentBiome).getEnemy(Current.player().getStatistic().rank());
                                rolledByLand = true;
                            } else if (!asAuthored && championColor == null) {
                                // Content filter tables (user spec 2026-08-12): an Include=N
                                // enemy is skipped from ordinary dungeon population. Same
                                // ordinary-encounter test the re-theme below already uses -
                                // bosses and scripted placements are protected by design (a
                                // missing boss/quest target would break dungeons and quests).
                                if (!ContentFilterTables.isEnemyIncluded(EN.getName()))
                                    break;
                                // Content-level POI re-theme (MOD_SCOPE.md #7, user request
                                // 2026-08-10): if this dungeon's land has changed hands since
                                // world-gen, swap ordinary (non-boss, non-quest) encounters for a
                                // same-difficulty-ceiling pick from the CURRENT owner's roster
                                // instead of whatever color originally authored this placement.
                                PointOfInterest mostRecentPOI = AdventureQuestController.instance().mostRecentPOI;
                                if (mostRecentPOI != null) {
                                    EnemyData reThemed = TerritoryControl.reThemedEnemyFor(Current.world(), mostRecentPOI, EN.difficulty);
                                    if (reThemed != null) {
                                        EN = reThemed;
                                        rolledByLand = true; // the land's own roll already chose its rank
                                    }
                                }
                            }
                            // Round 647 (the user: "let hand-placed ordinary dungeon enemies roll their rank by the week,
                            // like roaming ones"): on the first visit - no recorded pick yet - an ordinary placement of a
                            // family creature (EnemyTiers) takes the rank the week's tier row rolls in this land, before
                            // the win-streak upgrade below may lift it further. The roster record keeps it for this
                            // incarnation of the place.
                            if (!asAuthored && championColor == null && !rolledByLand && EN != null && id != caveChampionObjectId
                                    && (changes == null || changes.getFixedEnemy(id) == null)
                                    && (prop.get("dialog") == null || prop.get("dialog").toString().isEmpty())
                                    && (prop.get("defeatDialog") == null || prop.get("defeatDialog").toString().isEmpty())
                                    && !DungeonSources.isSpecial(EN)) {
                                EnemyData rolled = forge.adventure.util.EnemyTiers.rollPlacement(EN,
                                        AdventureQuestController.instance().mostRecentPOI, id, currentMap); // round 835: the level seeds it
                                if (rolled != null)
                                    EN = rolled;
                            }
                            // Round 447 (the user: dungeon enemies "depending on your win streak ... could go up by one or
                            // two levels", "only for the active dungeon, once it cycles, it will reset"): on the first visit
                            // of this level - no recorded pick for the placement yet - an ordinary placement of a rotating
                            // place may step up a rank or two (DungeonUpgrades). The roster record below keeps it for this
                            // incarnation; a rotation clears every level's roster.
                            if (!asAuthored && championColor == null && EN != null && id != caveChampionObjectId
                                    && (changes == null || changes.getFixedEnemy(id) == null)
                                    && (prop.get("dialog") == null || prop.get("dialog").toString().isEmpty())
                                    && (prop.get("defeatDialog") == null || prop.get("defeatDialog").toString().isEmpty())) {
                                EnemyData upgraded = DungeonUpgrades.upgrade(Current.world(),
                                        AdventureQuestController.instance().mostRecentPOI, EN, id, currentMap); // round 835
                                if (upgraded != null)
                                    EN = upgraded;
                            }
                            // Round 201 (user: "each time I enter a dungeon, the creatures inside are
                            // randomized. Can we have it fixed after your first entry"). Once this
                            // POI's roster has been recorded, the stored pick WINS over every source
                            // of variation above and below - re-theme, champion promotion, the lot -
                            // so a second visit is the same dungeon. A stored name that no longer
                            // resolves (an enemy renamed or filtered out between builds) falls
                            // through to the live roll rather than emptying the placement.
                            // Round 322: never for a placement kept as authored - a v1.11-v1.14 save can hold the
                            // re-themed stand-in recorded for the mine captain, and it would return on every visit.
                            // The record is rewritten with the authored name at the end of this case.
                            if (!asAuthored && changes != null && changes.hasFixedRoster()) {
                                String fixed = changes.getFixedEnemy(id);
                                if (fixed != null) {
                                    EnemyData stored = WorldData.getEnemy(fixed);
                                    if (stored != null)
                                        EN = stored;
                                }
                            }
                            // Round 139: this cave's champion takes over the placement chosen in
                            // prepareCaveChampion(). After the re-theme above, so a promotion is
                            // never itself re-themed back into an ordinary local encounter.
                            if (id == caveChampionObjectId && caveChampionData != null && !asAuthored) { // round 517
                                System.out.println("[TFR-CaveChampion] promoting placement " + id + " from "
                                        + EN.getName() + " to " + caveChampionData.getName());
                                EN = caveChampionData;
                            }
                            // Round 220 (post-v1.10 review): on a fixed roster prepareCaveChampion()
                            // returns before choosing anything, so the champion came back by NAME
                            // through the stored roster above with caveChampionObjectId still -1.
                            // Beating it then never reached CaveChampions.onChampionDefeated() (the
                            // defeat hook keys on that id), the cave's roll was never marked spent,
                            // and the same champion returned when this POI respawned after its
                            // cooldown - the farming round 166 closed. Re-attach the champion
                            // identity to the placement carrying the recorded champion's name. Only
                            // a fixed roster gets here with the id unset: on a first visit the
                            // promotion just above has already claimed it.
                            if (caveChampionObjectId < 0 && changes != null && changes.hasFixedRoster() && EN != null
                                    && CaveChampions.isRecordedChampion(AdventureQuestController.instance().mostRecentPOI, EN.getName())) {
                                caveChampionObjectId = id;
                                caveChampionData = EN;
                                System.out.println("[TFR-CaveChampion] fixed roster: placement " + id
                                        + " carries the recorded champion " + EN.getName() + " - champion identity restored");
                            }
                            // Round 201: record what this placement actually resolved to, so the
                            // next visit reproduces it. Written on EVERY entry, which is harmless
                            // once fixed (it re-writes the same name) and is what captures the
                            // champion promotion above - prepareCaveChampion() no longer runs at all
                            // for a fixed roster, so the champion has to come back from here.
                            if (changes != null && EN != null) // round 643: a tier variant keeps its tier ("Bear|Rare")
                                changes.setFixedEnemy(id, forge.adventure.util.EnemyTiers.saveName(EN, EN.getName()));
                            EnemySprite mob = new EnemySprite(id, EN);
                            if (id == caveChampionObjectId && caveChampionData != null)
                                mob.championLoot = true; // round 413: its arena list pays through the champion budget
                            Object dialogObject = prop.get("dialog"); //Check if the enemy has a dialogue attached to it.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.dialog = new MapDialog(dialogObject.toString(), this, mob.getId(), currentMap);
                            }
                            dialogObject = prop.get("defeatDialog"); //Check if the enemy has a defeat dialogue attached to it.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.defeatDialog = new MapDialog(dialogObject.toString(), this, mob.getId(), currentMap);
                            }
                            // Round 377 (the dungeon sources): a placement that must never walk out onto the overworld -
                            // a dialog carrier, one the map keeps as authored, the cave champion, a quest's target here,
                            // or a special creature (DungeonSources.isSpecial). Marked beside the roster on every entry;
                            // DungeonSources.livingInhabitants() skips it. Not `asAuthored`: that also holds every
                            // spawnRate-0 creature, which isSpecial() already weighs on its own.
                            if (changes != null && EN != null && (mob.dialog != null || mob.defeatDialog != null || keptByMap
                                    || id == caveChampionObjectId || championColor != null // round 407: a castle champion stays home
                                    || forge.adventure.util.DungeonSources.isSpecial(EN)
                                    || AdventureQuestController.instance().isQuestTargetPlacement(EN,
                                            AdventureQuestController.instance().mostRecentPOI)))
                                changes.markRosterSpecial(id);
                            dialogObject = prop.get("displayNameOverride"); //Check for name override.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.nameOverride = dialogObject.toString();
                            }
                            dialogObject = prop.get("winQuestFlag"); // round 345: a flag the win sets (see setWinner)
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.winQuestFlag = dialogObject.toString();
                            }
                            dialogObject = prop.get("battleBackground"); //Check for battle background override.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.battleBackground = dialogObject.toString();
                            }
                            dialogObject = prop.get("effect"); //Check for special effects.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                // setEffect, not the field: this is what crowns the mob, and a
                                // crowned enemy is floored at Master size (round 186).
                                mob.setEffect(JSONStringLoader.parse(EffectData.class, dialogObject.toString(), ""));
                            }
                            dialogObject = prop.get("ignoreDungeonEffect"); //Check for special effects.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.ignoreDungeonEffect = Boolean.parseBoolean(dialogObject.toString());
                            }
                            dialogObject = prop.get("ignoreGlobalEffect");
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.ignoreGlobalEffect = Boolean.parseBoolean(dialogObject.toString());
                            }
                            dialogObject = prop.get("ignoreExcludedSets");
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.ignoreExcludedSets = Boolean.parseBoolean(dialogObject.toString());
                            }
                            dialogObject = prop.get("ignoreBiomeEffect");
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.ignoreBiomeEffect = Boolean.parseBoolean(dialogObject.toString());
                            }
                            dialogObject = prop.get("reward"); //Check for additional rewards.
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.rewards = JSONStringLoader.parse(RewardData[].class, dialogObject.toString(), "[]");
                            }
                            if (prop.containsKey("threatRange")) //Check for threat range.
                            {
                                mob.threatRange = Float.parseFloat(prop.get("threatRange").toString());
                            }
                            if (prop.containsKey("pursueRange")) // round 252: this tested "threatRange" (stock typo) and
                            {                                    // only worked because obj/enemy.tx gives every enemy both keys
                                mob.pursueRange = Float.parseFloat(prop.get("pursueRange").toString());
                            }
                            if (prop.containsKey("fleeRange")) //Check for flee range.
                            {
                                mob.fleeRange = Float.parseFloat(prop.get("fleeRange").toString());
                            }
                            switch (applyDefaultReactionRange(mob)) { // rounds 252 / 279
                                case REACTION_THREAT -> reactionThreat++;
                                case REACTION_PURSUE -> reactionPursue++;
                                default -> { }
                            }
                            if (prop.containsKey("speed")) //Check for flee range.
                            {
                                mob.ownData().speed = Float.parseFloat(prop.get("speed").toString()); // round 932: not the shared data
                            }
                            if (prop.containsKey("flying"))
                            {
                                mob.ownData().flying = Boolean.parseBoolean(prop.get("flying").toString()); // round 932
                            }
                            if (prop.containsKey("hidden"))
                            {
                                hidden = Boolean.parseBoolean(prop.get("hidden").toString());
                            }
                            if (prop.containsKey("inactive"))
                            {
                                mob.inactive = Boolean.parseBoolean(prop.get("inactive").toString());
                                if (mob.inactive) mob.clearCollisionHeight();
                            }
                            if (prop.containsKey("optionalForClear")) // round 1101 (follow-up 2): Maze1's statue
                                mob.optionalForClear = Boolean.parseBoolean(prop.get("optionalForClear").toString());
                            dialogObject = prop.get("deckOverride");
                            if (dialogObject != null && !dialogObject.toString().isEmpty())
                            {
                                mob.overrideDeck(dialogObject.toString());
                            }
                            if (hidden){
                                mob.hidden = hidden; //Evil.
                                mob.setAnimation(CharacterSprite.AnimationTypes.Hidden);
                            }
                            dialogObject = prop.get("waypoints");
                            if (dialogObject != null && !dialogObject.toString().isEmpty()) {
                                mob.parseWaypoints(dialogObject.toString());
                            }
                            if (prop.containsKey("speedModifier")) //Increase or decrease default speed for this mob
                            {
                                mob.speedModifier = Float.parseFloat(prop.get("speedModifier").toString());
                            }
                            if (championColor != null)
                                CastleChampions.applySpeedFloor(mob); // round 407: after the map's own speedModifier

                            enemies.add(mob);
                            addMapActor(obj, mob);
                        }
                        break;
                    case "dummy": //Does nothing. Mostly obstacles to be removed by ID by switches or such.
                        TiledMapTileMapObject obj2 = (TiledMapTileMapObject) obj;
                        DummySprite D = new DummySprite(id, obj2.getTextureRegion(), this);
                        if (prop.containsKey("blocking")){
                            D.blocking = Boolean.parseBoolean(prop.get("blocking").toString());
                        }
                        if (prop.containsKey("hidden")){
                            D.setVisible(!Boolean.parseBoolean(prop.get("hidden").toString()));
                        }
                        addMapActor(obj, D);
                        //TODO: Ability to toggle their solid state.
                        //TODO: Ability to move them (using a sequence such as "UULU" for up, up, left, up).
                        break;
                    case "inn":
                        localInnID = id;
                        // Never needs REPAIR (user decision 2026-08-09: single-arg OnCollide, no
                        // rebuild cost, open the moment a town is restored and always in the
                        // Capitol) - but round 241 (user 2026-09-19: "disable the Inn till the town
                        // is restored. So the only function you can do is restore the town") shuts
                        // it while the town is still a RUIN: the door shows rubble and answers with a
                        // notice instead of the Inn. Both ask TownRestoration.isInnClosedByRuin()
                        // live, so restoring the town at its Job Board opens the Inn without the
                        // player having to leave the map.
                        addMapActor(obj, new OnCollide(() -> {
                            if (TownRestoration.isInnClosedByRuin(changes, id)) {
                                System.out.println("[TFR-Inn] closed: " + TileMapScene.instance().rootPoint.getDisplayName()
                                        + " is still a ruin - its Inn opens once the town is restored");
                                getPlayerSprite().stop();
                                if (TownRestoration.buildInnClosedDialog(this, id).activate())
                                    showDialog();
                                return;
                            }
                            Forge.switchScene(InnScene.instance(TileMapScene.instance(), TileMapScene.instance().rootPoint.getID(), changes, id));
                        }).withRuinOverlay(() -> TownRestoration.isInnClosedByRuin(changes, id))
                                .withRuinArt(() -> TownRestoration.getInnRuinSprite(id))); // round 398
                        break;
                    case "spellsmith":
                        addMapActor(obj, new OnCollide(() -> {
                            // Reputation gate (2026-08-14 user spec): an AI-color town/capital's
                            // Spellsmith only deals with the player at Happy-or-better standing
                            // with that color - stricter than the general War-only capital entry
                            // toll (ColorReputation.isEntryBarred()), and specific to this
                            // building, not the whole town. Player-owned towns/Capitol and
                            // neutral/colorless towns are exempt entirely (colorOfTown() is null
                            // for both, same check EditionProgression's shop restriction uses).
                            PointOfInterest point = TileMapScene.instance().rootPoint;
                            String townColor = (point != null && !TownRestoration.isCurrentTownCapitol()
                                    && !TownRestoration.isTownRestored(changes))
                                    ? ColorReputation.colorOfTown(point.getData()) : null;
                            if (townColor != null && !ColorReputation.isSpellsmithAccessible(townColor)) {
                                String displayColor = Character.toUpperCase(townColor.charAt(0)) + townColor.substring(1);
                                DialogData blocked = new DialogData();
                                blocked.text = "The " + displayColor + " Spellsmith won't deal with you - "
                                        + "your standing with " + displayColor + " needs to be Happy or better.";
                                DialogData ok = new DialogData();
                                ok.name = "OK";
                                blocked.options = new DialogData[]{ok};
                                if (new MapDialog(blocked, this, id, null).activate())
                                    showDialog();
                                return;
                            }
                            Forge.switchScene(SpellSmithScene.instance());
                        }, id, this).withRebuiltIcon(EconomyBuildings::getSpellsmithSprite));
                        break;
                    case "shardtrader":
                        MapActor shardTraderActor = new OnCollide(() -> Forge.switchScene(ShardTraderScene.instance()), id, this);
                        addMapActor(obj, shardTraderActor);
                        if (prop.containsKey("hasSign") && Boolean.parseBoolean(prop.get("hasSign").toString()) && prop.containsKey("signYOffset") && prop.containsKey("signXOffset")) {
                            try {
                                TextureSprite sprite = new TextureSprite(Config.instance().getAtlasSprite(ShardTraderScene.spriteAtlas, ShardTraderScene.sprite));
                                sprite.setX(shardTraderActor.getX() + Float.parseFloat(prop.get("signXOffset").toString()));
                                sprite.setY(shardTraderActor.getY() + Float.parseFloat(prop.get("signYOffset").toString()));
                                addMapActor(sprite);

                            } catch (Exception e) {
                                System.err.print("Can not create Texture for Shard Trader");
                            }
                        }
                        break;
                    case "arena":
                        // Gated 3-arg OnCollide like inn/spellsmith (2026-08-08, Player Capitol
                        // round): in a wasteland town/capital the arena starts as rubble and must
                        // be rebuilt like any other building; outside wasteland towns the gate is
                        // inert and this behaves exactly as before. Straight into ArenaScene on
                        // collision (2026-08-11, user request) - the old pre-entry MapStage dialog
                        // (Enter Arena/Enter Challenge Arena/Upgrade) is gone; ArenaScene now owns
                        // its own Upgrade + Normal/Challenging toggle buttons instead.
                        addMapActor(obj, new OnCollide(() -> {
                            String challengeJson = prop.containsKey("arenaChallenge") ? prop.get("arenaChallenge").toString() : null;
                            ArenaScene.instance().enterArenaBuilding(this, id, prop.get("arena").toString(), challengeJson);
                            Forge.switchScene(ArenaScene.instance());
                        }, id, this).withRebuiltIcon(() -> EconomyBuildings.getArenaSprite(changes.getBuildingLevel(id)))
                                // 2026-08-12 cost table: Arena rebuild is 250 gold (vs the plain
                                // shop default this gate would otherwise charge).
                                .withRebuildCost(250, 0, 0, 0, "Rebuild Arena"));
                        break;
                    case "researchlab":
                        // Progressive Set Unlocks (MOD_SCOPE.md #4, user spec 2026-08-12): the
                        // Lab is a pre-existing decorative building already baked into this map's
                        // Ground2/Overlay tile layers (not a rubble-gated economy building like
                        // Arena/Spellsmith) - ungated single-arg OnCollide, same "always works"
                        // pattern as the Inn, and no withRebuiltIcon() since there's no icon of
                        // its own to draw (the art is already on the map regardless of this
                        // object's presence).
                        addMapActor(obj, new OnCollide(() -> Forge.switchScene(ResearchScene.instance())));
                        break;
                    case "exit":
                        addMapActor(obj, new OnCollide(() -> MapStage.this.exitDungeon(false, false)));
                        break;
                    case "dialog":
                        if (obj instanceof TiledMapTileMapObject) {
                            TiledMapTileMapObject tiledObj = (TiledMapTileMapObject) obj;
                            DialogActor dialog;
                            if (prop.containsKey("sprite"))
                                dialog = new DialogActor(this, id, prop.get("dialog").toString(), prop.get("sprite").toString(), currentMap);
                            else {
                                dialog = new DialogActor(this, id, prop.get("dialog").toString(), tiledObj.getTextureRegion(), currentMap);
                            }
                            if (prop.containsKey("hidden") && Boolean.parseBoolean(prop.get("hidden").toString()))
                            {
                                dialog.setVisible(false);
                            }
                            addMapActor(obj, dialog);
                        }
                        break;
                    case "quest":
                        if (prop.containsKey("questtype")) {
                            String questOrigin = prop.containsKey("questtype") ? prop.get("questtype").toString() : "";
                            DialogActor questActor = new QuestActor(TileMapScene.instance().rootPoint.getID(),changes,questOrigin, this, id);
                            questActor.setVisible(false);
                            addMapActor(obj, questActor);
                        }
                        break;

                    case "Rotating":
                        String rotation = "";
                        if (prop.containsKey("rotation")) {
                            rotation = prop.get("rotation").toString();
                        }

                        Array<String> possibleShops = new Array<>(rotation.split(","));

                        if (possibleShops.size > 0) {
                            long rotatingRandomSeed = WorldSave.getCurrentSave().getWorld().getRandom().nextLong() + LocalDate.now().toEpochDay();
                            Random rotatingShopRandom = new Random(rotatingRandomSeed);
                            rotatingShop = possibleShops.get(rotatingShopRandom.nextInt(possibleShops.size));
                            changes.setRotatingShopSeed(id, rotatingRandomSeed);
                        }

                        //Intentionally not breaking here.
                        //Flow continues into "shop" case with above data overriding base logic.

                    case "shop":
                        int restockPrice = 0;
                        String shopList = "";

                        boolean isRotatingShop = !rotatingShop.isEmpty();
                        // Round 971 (Fable P2-11): the slot's tier and type rolls come from its own seed (util/ShopSlotRoll),
                        // not from the world Random the previous slot's stock generation left behind - so a town's shop
                        // types no longer move with the week (a noRestock shop's weekly seed) or an earlier slot's restock.
                        PointOfInterest slotPlace = TileMapScene.instance().rootPoint;
                        Random slotRandom = ShopSlotRoll.slotRandom(WorldSave.getCurrentSave().getWorld().getSeed(),
                                slotPlace == null ? null : slotPlace.getID(), id);
                        int slotRarityRoll = -1;

                        if (isRotatingShop) {
                            shopList = rotatingShop;
                            restockPrice = 7;
                        } else {
                            int rarity = slotRandom.nextInt(100);
                            slotRarityRoll = rarity;
                            // Item economy (2026-08-10): per-shop rarity-mix override - every other
                            // shop keeps the original global split (thresholds 95/85/55, roughly
                            // common/uncommon/rare/mythic 56/30/10/4) unless THIS shop object sets
                            // its own via these optional TMX properties (e.g. the Capitol Armory's
                            // 30/60/8/2 - solve backward: mythic >2% -> threshold 97, rare cumulative
                            // >10% -> 89, uncommon cumulative >70% -> 29).
                            int mythicThreshold = prop.containsKey("mythicThreshold") ? Integer.parseInt(prop.get("mythicThreshold").toString()) : 95;
                            int rareThreshold = prop.containsKey("rareThreshold") ? Integer.parseInt(prop.get("rareThreshold").toString()) : 85;
                            int uncommonThreshold = prop.containsKey("uncommonThreshold") ? Integer.parseInt(prop.get("uncommonThreshold").toString()) : 55;
                            if (rarity > mythicThreshold & prop.containsKey("mythicShopList")) {
                                shopList = prop.get("mythicShopList").toString();
                                restockPrice = 5;
                            }
                            if (shopList.isEmpty() && (rarity > rareThreshold & prop.containsKey("rareShopList"))) {
                                shopList = prop.get("rareShopList").toString();
                                restockPrice = 4;
                            }
                            if (shopList.isEmpty() && (rarity > uncommonThreshold & prop.containsKey("uncommonShopList"))) {
                                shopList = prop.get("uncommonShopList").toString();
                                restockPrice = 3;
                            }
                            if (shopList.isEmpty() && prop.containsKey("commonShopList")) {
                                shopList = prop.get("commonShopList").toString();
                                restockPrice = 2;
                            }
                            if (shopList.trim().isEmpty() && prop.containsKey("shopList")) {
                                shopList = prop.get("shopList").toString(); //removed but included to not break existing custom planes
                                restockPrice = 0; //Tied to restock button
                            }
                            shopList = shopList.replaceAll("\\s", "");

                            // Armory level-based slot count (2026-08-11, round 8, user spec: "Lvl
                            // 1 has 6 and level 2 has 8. Regardless of where they are") - redirects
                            // to a "L2"-suffixed shops.json variant (same item pool, more slots)
                            // once this Armory is Level 2, covering both the Town's "Equipment"
                            // shop and the Capitol's "ArmoryCommon"/"Uncommon"/"Rare"/"Mythic"
                            // tiers with one check. Name-string match mirrors
                            // EconomyBuildings.isArmoryShop()'s own logic - that method takes an
                            // already-resolved ShopData, not available yet at this point.
                            boolean isArmoryShopList = !shopList.isEmpty()
                                    && (shopList.endsWith("Equipment") || shopList.startsWith("Armory"));
                            if (isArmoryShopList && changes.getBuildingLevel(id) >= 2) {
                                shopList = shopList + "L2";
                            }
                        }

                        // Item economy (2026-08-10): a noRestock shop reseeds automatically once a
                        // week - see the weekly-seed branch at this method's shop-seed selection
                        // below. Whether it ALSO keeps a player-paid restock button now depends on
                        // what kind of shop it is (2026-08-15 user correction): the Armory family
                        // and the fixed land shops stay button-less (their weekly refresh is the
                        // only refresh, restockPrice forced to 0 as before), but the widened
                        // ordinary card shops keep their tier-based restock price so the small
                        // "[+Refresh]" button (base price + weekly-escalating surcharge, exactly
                        // what the old Rotating shops showed) is available as a manual override on
                        // top of the automatic weekly reseed.
                        boolean noRestock = prop.containsKey("noRestock") && (boolean) prop.get("noRestock");
                        boolean fixedShopProp = prop.containsKey("fixedShop") && Boolean.parseBoolean(prop.get("fixedShop").toString());
                        if (noRestock && (EconomyBuildings.isArmoryShopName(shopList) || fixedShopProp)) {
                            restockPrice = 0;
                        }

                        if (isTrueProperty(prop.get("boosterLot")))
                            boosterLotId = id; // round 820
                        possibleShops = new Array<String>(shopList.split(","));
                        // Card Shop Type Re-Roll (round 8): record the raw, unfiltered candidate
                        // list for this object id, but only when there's genuinely a choice to
                        // re-roll among (>1 name) and this isn't a Rotating shop (own separate
                        // mechanism, not this one) - see the field's own comment.
                        if (!isRotatingShop && possibleShops.size > 1)
                            shopCandidatePools.put(id, possibleShops);
                        // Card Shop Type chooser (2026-08-30) - capture ALL tier lists, not just
                        // the one the rarity roll above happened to land on, so the chooser can
                        // offer (and price) across tiers. Read straight off the same TMX
                        // properties that roll consulted. Round 350 added mythicShopList: rival
                        // towns sold blueprints for their mythic shops (Domain of Dominaria,
                        // Planeswalker - a player's bug report) that no player town could ever
                        // build, and the user chose a Capitol-only Mythic tier. It had been left
                        // out on 2026-08-30 for want of a price.
                        if (!isRotatingShop) {
                            Map<String, Array<String>> tierPools = new java.util.LinkedHashMap<>();
                            addTierPool(tierPools, TIER_COMMON, prop, "commonShopList");
                            addTierPool(tierPools, TIER_UNCOMMON, prop, "uncommonShopList");
                            addTierPool(tierPools, TIER_RARE, prop, "rareShopList");
                            addTierPool(tierPools, TIER_MYTHIC, prop, "mythicShopList");
                            // Round 350: a mythic name the slot also lists lower down stays at the lower tier (lowest
                            // wins, as tierOfShopName() prices it) - the Capitol's booster slot lists the same five
                            // boosters in all four tiers, and a Mythic copy of each would only be a dearer duplicate.
                            dropLowerTierDuplicates(tierPools, TIER_MYTHIC);
                            if (!tierPools.isEmpty()) {
                                shopTierPools.put(id, tierPools);
                                // Feed the process-wide name -> tier map too (2026-08-31): the AI
                                // capitals declare a flat shopList and have no tier pools of their
                                // own, so blueprint pricing and the reputation ladder there depend
                                // entirely on what other maps have taught us.
                                EconomyBuildings.registerShopTiers(tierPools);
                            }
                        }
                        Array<String> filteredPossibleShops = new Array<>();
                        if (!isRotatingShop) {
                            for (String candidate : possibleShops) {
                                if (!shopsAlreadyPresent.contains(candidate, false))
                                    filteredPossibleShops.add(candidate);
                            }
                        }
                        if (filteredPossibleShops.isEmpty()) {
                            filteredPossibleShops = possibleShops;
                        }
                        Array<ShopData> shops;
                        if (filteredPossibleShops.size == 0 || shopList.isEmpty())
                            shops = WorldData.getShopList();
                        else {
                            shops = new Array<>();
                            for (ShopData data : new Array.ArrayIterator<>(WorldData.getShopList())) {
                                if (filteredPossibleShops.contains(data.name, false)) {
                                    data.restockPrice = restockPrice;
                                    shops.add(data);
                                }
                            }
                        }
                        if (shops.size == 0) continue;

                        ShopData data = shops.get(slotRandom.nextInt(shops.size));
                        // Round 1104 (upstream #13079): a shop the player's Excluded Sets leave nothing to sell is picked
                        // again from this slot's other candidates - only on a miss, so every other town keeps its shops; with
                        // none left the slot stays empty. A pinned slot (the Capitol migration, the shop chooser) keeps its shop.
                        if (data.sellsOnlyExcludedCards() && changes.getPinnedShopName(id) == null) {
                            Array<ShopData> allowed = new Array<>();
                            for (ShopData candidate : new Array.ArrayIterator<>(shops))
                                if (!candidate.sellsOnlyExcludedCards())
                                    allowed.add(candidate);
                            if (allowed.size == 0) continue;
                            data = allowed.get(slotRandom.nextInt(allowed.size));
                        }
                        // Round 693: a town that is not the player's never shows a shop its sets cannot stock (a red
                        // Wolf shop on 16 sets with no red wolves) - another from this slot's candidates instead. Own
                        // Random per town and slot (older than round 971's slotRandom, kept so the picks stay).
                        PointOfInterest shopTown = TileMapScene.instance().rootPoint;
                        if (!isRotatingShop && !shopList.isEmpty() && shopTown != null && changes.getPinnedShopName(id) == null
                                && !TownRestoration.isCurrentTownCapitol() && !TownRestoration.isTownRestored(changes)) {
                            data = EconomyBuildings.stockableShopFor(data, shops, shopsAlreadyPresent, changes,
                                    new Random(((long) shopTown.getID().hashCode() << 32) ^ id), shopTown.getData().name, id);
                        }
                        // A pinned slot ignores the roll above and becomes exactly the recorded
                        // shop - how the Capitol migration keeps the source town's actual shops
                        // (see PointOfInterestChanges.pinnedShopNames).
                        String pinnedName = changes.getPinnedShopName(id);
                        if (pinnedName != null) {
                            for (ShopData candidate : new Array.ArrayIterator<>(WorldData.getShopList())) {
                                if (pinnedName.equals(candidate.name)) {
                                    data = candidate;
                                    break;
                                }
                            }
                        }
                        // Stale-price fix (2026-08-15 review finding): a pinned name (Capitol
                        // migration, MapStage.rerollShopType()) can resolve to a ShopData outside
                        // THIS slot's own filteredPossibleShops - the only place restockPrice gets
                        // written above (line ~1007) - leaving the shared/cached instance holding
                        // whatever price some unrelated slot last wrote (or JSON's default 0).
                        // Apply this slot's own computed price unconditionally so it's never stale.
                        data.restockPrice = restockPrice;
                        shopsAlreadyPresent.add(data.name);
                        shopSlotLog.append(" #").append(id).append(' ').append(data.name).append(pinnedName != null ? " (pinned)"
                                : isRotatingShop ? " (rotating)" : " (roll " + slotRarityRoll + ")");
                        Array<Reward> ret = new Array<>();
                        // noRestock shops (Armory, land shops) reseed automatically once a week
                        // instead of being frozen on their first-ever roll - see
                        // PointOfInterestChanges.getWeeklyShopSeed().
                        long shopSeed = noRestock
                                ? changes.getWeeklyShopSeed(id, WorldSave.getCurrentSave().getWorld().getCurrentDay())
                                : changes.getShopSeed(id);
                        WorldSave.getCurrentSave().getWorld().getRandom().setSeed(shopSeed);
                        long perfStockStarted = System.nanoTime();
                        // Progressive Set Unlocks (MOD_SCOPE.md #4): restrict this shop's card
                        // rolls to whichever edition list applies to whoever owns this town - the
                        // player's own unlockedEditions (grown by research) in the Capitol/an
                        // owned town, or a permanent color/neutral shard everywhere else. Clones
                        // each RewardData rather than mutating data.rewards directly - those
                        // RewardData objects are the SAME shared instances every other town
                        // resolving to this shop name also uses.
                        Iterable<RewardData> shopRewardSource = EditionProgression.restrictShopRewardsForCurrentTown(
                                new Array.ArrayIterator<>(data.rewards), changes, data.name, "init");
                        ret.addAll(RewardData.generateShopStock(shopRewardSource, data.name)); // round 1129: sold as named
                        EconomyBuildings.injectGuaranteedTorchIfOwed(ret, data, changes);
                        EconomyBuildings.excludeMythicItemsForNeutralArmory(ret, data, changes);
                        perfShopStockNanos += System.nanoTime() - perfStockStarted;
                        perfShopStockCount++;
                        ShopActor actor = new ShopActor(this, id, ret, data);
                        // Capitol land shops: fixed identity, simple repair, no overlay icon once
                        // rebuilt (hut art baked into the map) - see ShopActor.fixedShop.
                        if (prop.containsKey("fixedShop") && (boolean) prop.get("fixedShop"))
                            actor.setFixedShop(true);
                        // RewardScene's "Inventory will refresh weekly" note keys off this flag
                        // (2026-08-15) - it used to infer weekly refresh from !canRestock(), which
                        // broke the moment noRestock ordinary card shops got their restock button
                        // back (both facts are now true at once for those shops).
                        actor.setWeeklyRefresh(noRestock);
                        addMapActor(obj, actor);
                        // Locate the real building art baked above this shop's own footprint (see
                        // findOverheadTiles()'s own doc comment) once, right after the actor's
                        // final position is set, before any shop's tiles get hidden this session.
                        // Math.round(), not a truncating cast - some shop instances aren't placed
                        // perfectly tile-aligned (a couple of pixels of authoring slop), which a
                        // plain (int) cast would round toward zero and land on the wrong row for.
                        int shopCol = Math.round(actor.getX() / actor.getWidth());
                        int shopRow = Math.round(actor.getY() / actor.getHeight());
                        shopOverheadTiles.put(id, noShopTileHiding ? new ArrayList<>() : findOverheadTiles(shopCol, shopRow));
                        // While a wasteland shop is still rubble, the sign would give away what it
                        // sells before the player has rebuilt it. Signs used to only be created at
                        // all when the shop was already rebuilt at map-load time, which meant a
                        // sign wouldn't appear until the player left and re-entered the town after
                        // rebuilding - now always created, but with a live act()-driven visibility
                        // check (same "still wasteland and not this shop's rebuilt flag" condition
                        // ShopActor.isDestroyed() itself uses), so it appears the instant the shop
                        // is rebuilt without needing a fresh map load. Also hidden once the shop
                        // becomes an economy building (Bank/Mine/Exchange) - the sign art is keyed
                        // to this shop's original random type (e.g. a Card Shop sign) which no
                        // longer matches what got built, and there's no per-building-type sign art
                        // yet (MOD_SCOPE.md wishlist item) - better to show no sign than a wrong one.
                        if (prop.containsKey("hasSign") && (boolean) prop.get("hasSign") && prop.containsKey("signYOffset") && prop.containsKey("signXOffset")) {
                            final int shopId = id;
                            try {
                                float signX = actor.getX() + Float.parseFloat(prop.get("signXOffset").toString());
                                float signY = actor.getY() + Float.parseFloat(prop.get("signYOffset").toString());
                                ShopSignSprite sprite = new ShopSignSprite(Config.instance().getAtlasSprite(data.spriteAtlas, data.sprite), shopId);
                                sprite.setX(signX);
                                sprite.setY(signY);
                                addMapActor(sprite);
                                shopSigns.put(id, sprite); // Card Shop Type Re-Roll (round 8) - see rerollShopType()
                                shopSignAnchors.put(id, new Vector2(signX, signY)); // so an overlay can be added later

                                if (!(data.overlaySprite == null || data.overlaySprite.isEmpty())) {
                                    ShopSignSprite overlay = new ShopSignSprite(Config.instance().getAtlasSprite(data.spriteAtlas, data.overlaySprite), shopId);
                                    overlay.setX(signX);
                                    overlay.setY(signY);
                                    addMapActor(overlay);
                                    shopSignOverlays.put(id, overlay);
                                }
                            } catch (Exception e) {
                                System.err.print("Can not create Texture for " + data.sprite + " Obj:" + data);
                            }
                        }
                        break;
                    default:
                        System.err.println("Unexpected value: " + type);
                }
            }
        }
        if (shopSlotLog.length() > 0) // round 971 (Fable P2-11): each slot's type, from its own seed
            System.out.println("[TFR-ShopSlot] " + currentMap + " (seeded per slot):" + shopSlotLog);
        if (reactionThreat > 0 || reactionPursue > 0) { // rounds 252 / 279
            StringBuilder sb = new StringBuilder("[TFR-Threat] ").append(currentMap).append(": ");
            if (reactionThreat > 0)
                sb.append(reactionThreat).append(" enemy(s) reacted to nothing - given the plane's ")
                        .append("default radius ")
                        .append(Config.instance().getTuningData().mapEnemyDefaultThreatRange)
                        .append(" px");
            if (reactionThreat > 0 && reactionPursue > 0)
                sb.append("; ");
            if (reactionPursue > 0)
                sb.append(reactionPursue).append(" already had a threatRange but could not sustain a ")
                        .append("chase - given pursue ")
                        .append(Config.instance().getTuningData().mapEnemyDefaultPursueRange)
                        .append(" px");
            System.out.println(sb);
        }
    }

    //We could track MapObject IDs more generally but for now this is the only one we might need.
    private int localInnID = -1;
    public InnScene findLocalInn() {
        if(localInnID == -1)
            return null;
        return InnScene.instance(TileMapScene.instance(), TileMapScene.instance().rootPoint.getID(), changes, localInnID);
    }

    public void recordFloorProgress() {
        if (!isInMap || TileMapScene.instance().isAutoHealLocation())
            return;
        // Enemies and rewards come from the map file, because a quest reset mid-visit leaves the live actors stale
        boolean hadEnemiesOrRewards = false;
        boolean cleared = true;
        for (MapLayer layer : tiledMap.getLayers()) {
            for (MapObject obj : layer.getObjects()) {
                MapProperties prop = obj.getProperties();
                if (!countsTowardClearing(prop))
                    continue;
                hadEnemiesOrRewards = true;
                cleared &= isDealtWith(prop);
            }
        }
        String poiId = TileMapScene.instance().rootPoint.getID();
        List<String> exitKeys = new ArrayList<>();
        for (MapActor actor : new Array.ArrayIterator<>(actors)) {
            if (actor instanceof EntryActor entry && !entry.getTargetMap().isEmpty())
                exitKeys.add(PointOfInterestChanges.changesKey(poiId, entry.getTargetMap()));
        }
        getChanges().recordFloor(PointOfInterestChanges.changesKey(poiId, currentMap), cleared, hadEnemiesOrRewards, exitKeys);
    }

    private boolean countsTowardClearing(MapProperties prop) {
        String type = prop.get("type", String.class);
        if (!"enemy".equals(type) && !"reward".equals(type) && !"dialog".equals(type))
            return false;
        Object content = prop.get(type);
        if (content == null || content.toString().isEmpty())
            return false;
        if ("dialog".equals(type))
            return MapDialog.isFreeLoot(content.toString(), prop.get("id", int.class));
        if (!canSpawn(prop))
            return false;
        if ("reward".equals(type))
            return true;
        EnemyData data = WorldData.getEnemy(content.toString());
        if (staysDefeated(data != null && data.boss))
            return true;
        // Where enemies respawn, one that its defeat dialogue removes is still beaten for good
        int id = prop.get("id", int.class);
        EnemySprite mob = getEnemyByID(id);
        return changes.isObjectDeleted(id) || mob != null && mob.defeatDialog != null && mob.defeatDialog.removesSelf();
    }

    private boolean isDealtWith(MapProperties prop) {
        int id = prop.get("id", int.class);
        if (changes.isObjectDeleted(id))
            return true;
        EnemySprite mob = getEnemyByID(id);
        return mob != null && mob.dialog != null && mob.dialog.isTalkOnly() && changes.wasTalkedTo(id);
    }

    private boolean staysDefeated(boolean boss) {
        return !respawnEnemies || boss;
    }

    /**
     * The two rotation rules that apply when the player walks out of a dungeon, both keyed on what
     * is left behind:
     * <ul>
     * <li>nothing at all - no live enemies AND no uncollected reward objects - fires
     * {@link DungeonRotation#onDungeonClear}, which despawns it (see exitDungeon()'s own comment
     * for why the combat-win trigger alone wasn't enough);</li>
     * <li>loot all taken but enemies still inside - fires {@link DungeonRotation#onDungeonLooted},
     * which halves the remaining days on its despawn timer (round 128, user request 2026-09-06).
     * A stripped dungeon has nothing left to come back for, so it should cycle out sooner and free
     * its rotation slot - but it is not empty, so despawning it outright would delete a fight the
     * player may still want.</li>
     * </ul>
     * Loot still on the floor means neither rule applies: the place is still worth a return visit.
     * Both callees self-gate on rotation-enabled/rotatable/story, so towns, castles, Ring Cities
     * and story dungeons fall through them untouched.
     * <p>
     * Round 443: "left" means anywhere in the place - every level, through PlaceLevels - and a place
     * already off the map is left alone.
     */
    private void applyDungeonExitRules() {
        PointOfInterest root = TileMapScene.instance().rootPoint;
        // No isEnabled() check here - it is private, and onDungeonClear()/onDungeonLooted() already
        // gate on it (plus rotatable/story) as their very first act, so calling in unconditionally
        // is correct and keeps the rules in exactly one place.
        if (root == null)
            return;
        // Round 443: the WHOLE place, not just the level the player walks out of. This level is read live (the same
        // "still actually on the map" test updateQuestsWin() uses, with its defeatDialog and round-301 ambusher
        // exemptions - countsAsEnemyLeft() - and every reward pickup still on the stage); every other level comes
        // from its ledger (PlaceLevels). A level below still holding enemies or loot, or never visited, keeps the
        // place - and a boss lair - on the map.
        PlaceLevels.Status place = placeStatus(null);
        boolean enemiesLeft = place.enemiesLeft();
        boolean lootLeft = place.lootLeft();
        // Round 299: a boss lair leaves the map on this walk-out when its boss is down and nothing is left. The
        // rotatable-dungeon rules below self-gate on isRotatable and do nothing for a lair. The names go to the log's
        // "stays" line - "enemies are still inside" alone did not say which. An ambusher that is still HIDDEN is not
        // counted, here or anywhere (round 301, countsAsEnemyLeft()). Round 299 said such an ambusher could never
        // wake without Wake frames in its art; that was wrong - its agent test never walked near Teferi's Hideout's
        // four, and round 301 found and fought all of them (CharacterSprite.load() registers every animation type,
        // so the Wake test always passes and art without Wake frames simply appears).
        StringBuilder remaining = new StringBuilder();
        int listed = 0, stillHidden = 0;
        for (EnemySprite enemy : enemies) {
            if (enemy != null && enemy.getStage() != null && enemy.optionalForClear && enemy.inactive)
                System.out.println("[TFR-Clear] " + root.getDisplayName() + ": " + enemy.getName() + " #" + enemy.getId()
                        + " is optional and was never woken - not counted as an enemy left"); // round 1101 (follow-up 2)
            if (enemy == null || enemy.getStage() == null || !holdsTheClear(enemy))   // round 806
                continue;
            if (enemy.hidden) {
                stillHidden++;
                continue;
            }
            if (listed++ < 5)
                remaining.append(remaining.length() == 0 ? "" : ", ").append(enemy.getName()).append(" #").append(enemy.getId());
        }
        if (listed > 5)
            remaining.append(" and ").append(listed - 5).append(" more");
        if (stillHidden > 0)
            System.out.println("[TFR-Ambush] " + root.getDisplayName() + ": " + stillHidden + " ambusher(s) never sprang"
                    + " - not counted as enemies left"
                    + (listed > 0 ? " (" + listed + " other enemy(ies) still inside)" : " (nothing else is left)"));
        String elsewhere = place.levels > 1 ? place.others() : "none"; // round 443: the other levels not done
        String inside = !enemiesLeft ? null : listed == 0 ? "other levels - " + elsewhere
                : "none".equals(elsewhere) ? remaining.toString() : remaining + "; other levels - " + elsewhere;
        if (DungeonRotation.isSetPiece(root.getData()))
            inside = contendersLeft(); // round 466: the arena's duos carry a defeatDialog, its shopkeeper does not
        DungeonRotation.onLairExit(root, inside, lootLeft);
        if (!root.getActive()) {
            // Round 443: already off the map - the last kill cleared it (every level, nothing left), or a lair just
            // left above. The rules below used to run anyway: the walk-out paid the clear bonus a second time
            // (DungeonSources.onCleared) and wrote a despawn timer onto a place that had already despawned.
            if (DungeonRotation.isRotatableData(root.getData()))
                System.out.println("[TFR-DungeonClear] " + root.getDisplayName()
                        + " is already off the map - nothing to hold, cut or pay on the way out");
            return;
        }
        if (lootLeft) {
            // Round 257 (user: "Don't de-spawn till all loot is cleared. but let's apply the same rule as when all
            // enemies are dead, cut time de-spawn by 75%"): the place keeps what is on its floor until the player
            // comes back for it, so the day tick may not rotate it away - and if the last enemy is already down,
            // it is spent as a fight, so its timer gets the same 75% cut looting would have given it.
            DungeonRotation.holdForLoot(root);
            if (!enemiesLeft)
                DungeonRotation.onDungeonCleared(root);
            return;
        }
        DungeonRotation.releaseLootHold(root); // round 257: nothing left on the floor
        if (place.unvisited > 0) {
            // Round 443: nothing the player has seen is left on a floor, but a level was never visited - what it holds is
            // unknown, so the place is neither held nor cut (round 128's cut is for a place stripped of its loot).
            if (DungeonRotation.isRotatableData(root.getData()))
                System.out.println("[TFR-PlaceClear] " + root.getDisplayName() + ": walked out with " + place.unvisited
                        + " level(s) not visited (" + elsewhere + ") - its timer runs as it was");
            return;
        }
        if (enemiesLeft) {
            // Round 128: looted but still guarded - bring the despawn forward instead of firing it.
            DungeonRotation.onDungeonLooted(root);
            return;
        }
        // Round 122: this line used to print for every emptied map - towns, the Capitol, Ring Cities,
        // castles - although onDungeonClear() only ever despawns rotatable dungeons and caves (log
        // review 2026-09-05: 20 of its 22 lines were towns; only the two "Cave" lines were real).
        // Gated on the same public rule onDungeonClear() applies, so it can never claim a despawn
        // that does not happen.
        if (DungeonRotation.isRotatableData(root.getData()))
            System.out.println("[TFR-DungeonClear] " + root.getDisplayName()
                    + " left with no enemies and no loot remaining - onDungeonClear decides"); // round 1101: a quest may keep it
        DungeonRotation.onDungeonClear(root);
    }

    public boolean exitDungeon(boolean defeated, boolean defeatedByBoss) {
        // Dungeon rotation's defeat hook is NOT here (an earlier version was, keyed on the
        // `defeated` parameter - it never fired in practice: a match loss with life remaining
        // routes through dungeonFailedDialog() -> exitDungeon(false, ...), and conceding likewise,
        // so `defeated` is only true when life actually hit zero). The hook lives at the match-loss
        // handler itself - see the loss branch below (the one that calls updateQuestsLose()).
        // Round 443: the level the player walks out of gets its ledger (PlaceLevels) - BEFORE the reset below, so a reset
        // level's deleted-object count no longer matches the ledger and the ledger is ignored.
        recordLevelLedger();
        recordFloorProgress(); // engine merge 12.09 (upstream #13240): the floor's cleared state
        if (mustClearOnExit) {
            mustClearOnExit = false;
            PointOfInterest poi = AdventureQuestController.instance().mostRecentPOI;
            PointOfInterestChanges.resetDeletedObjectsRecursive(poi.getID(), forge.adventure.scene.TileMapScene.resolveMapPath(poi)); // round 106: the resolved map
        }

        // Despawn-on-exit for a dungeon that is now genuinely empty (2026-08-30 user report:
        // "This cave did not disappear, even though I emptied out all the loot in it").
        // DungeonRotation.onDungeonClear() previously had exactly ONE trigger - the combat win in
        // AdventureQuestController.updateQuestsWin() where the killed enemy was the last one. That
        // misses every other way a dungeon ends up empty: enemies killed on an EARLIER visit and
        // only the loot collected on this one, enemies that were walked past, or a map whose
        // remaining content was taken rather than fought. In all of those the win event either
        // never happens or happened on a visit when loot still remained, so the despawn hook never
        // rides along and the emptied dungeon sits on the map forever, occupying a rotation slot.
        // Requires BOTH no enemies and no reward objects left, deliberately: "no enemies" alone
        // would despawn a loot-only cave the moment the player first walked in and out, stranding
        // its loot. onDungeonClear() is safe to call while still inside (see its own doc and
        // DialogData.triggerDungeonClear's comment - it only touches World-level POI bookkeeping,
        // not the loaded MapStage) and self-gates on rotatable/story/rotation-enabled, so a
        // non-rotatable or story dungeon is unaffected.
        if (!defeated && !defeatedByBoss)
            applyDungeonExitRules();
        AdventureQuestController.instance().updateQuestsLeave();
        clearIsInMap();
        AdventureQuestController.instance().showQuestDialogs(this);
        isLoadingMatch = false;
        effect = null; //Reset dungeon effects.
        if (defeated)
            WorldStage.getInstance().resetPlayerLocation();
        else if (defeatedByBoss)
            WorldStage.getInstance().defeatedFromBoss();
        else {
            // Round 121 (user request): walking out of a town replays its first-discovery burst - the area
            // around it flares bright for a moment, then settles back to the dimmed "explored" tier. Town,
            // Capitol and castle maps only (the town-like discovery tier); dungeons and caves leave quietly.
            PointOfInterest leaving = TileMapScene.instance().rootPoint;
            if (leaving != null && leaving.getData() != null && WorldBackground.isTownLikePoi(leaving))
                WorldStage.getInstance().flashDiscoveryAround(leaving);
        }
        Forge.switchScene(GameScene.instance());
        isPlayerLeavingDungeon = false;
        dialogOnlyInput = false;
        return true;
    }

    @Override
    public void setWinner(boolean playerWins, boolean isArena) {
        isLoadingMatch = false;
        // Round 927: the same guard as WorldStage's (round 310): a result with no enemy to hand it to is set aside.
        if (currentMob == null) {
            System.out.println("[TFR-SceneStack] a duel result reached a map with no enemy (winner=" + playerWins
                    + ") - set aside instead of crashing");
            return;
        }
        // Round 971 (Fable P2-9): the task and the pause below read THIS enemy and THIS map's changes, not the fields - a
        // field can move on in the second before they run. resultMob holds the map until they have (isResultPending()).
        final EnemySprite mob = currentMob;
        final PointOfInterestChanges where = changes;
        resultMob = mob;
        lastPendingRefusal = null;
        freezeAllEnemyBehaviors = true;
        if (playerWins) {
            mob.clearCollisionHeight();
            Current.player().win();
            player.setAnimation(CharacterSprite.AnimationTypes.Attack);
            float attackDuration = Math.max(1f,
                    player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 1f));
            mob.playEffect(Paths.EFFECT_BLOOD, 0.5f);
            scheduleResultTask(new Timer.Task() {
                @Override
                public void run() {
                    mob.setAnimation(CharacterSprite.AnimationTypes.Death);
                    mob.resetCollisionHeight();
                    float deathDuration = mob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Death, 0.3f);
                    startPause(deathDuration, () -> {
                        resultMob = null;
                        // Round 345: a placement's winQuestFlag (the Demon's Bargain: its POI retires on it - the
                        // user: "if you accept the deal or defeat the guy, this dungeon should never re-appear").
                        if (mob.winQuestFlag != null && !mob.winQuestFlag.isEmpty()) {
                            Current.player().setQuestFlag(mob.winQuestFlag, 1);
                            System.out.println("[TFR-Placement] " + mob.getName() + " beaten - quest flag "
                                    + mob.winQuestFlag + " set");
                        }
                        MapStage.this.getReward(mob, where);
                        AdventureQuestController.instance().updateQuestsWin(mob,enemies);
                        AdventureQuestController.instance().showQuestDialogs(MapStage.this);
                        if (currentMob == mob)
                            currentMob = null;
                    });
                    player.setAnimation(CharacterSprite.AnimationTypes.Idle);
                }
            }, attackDuration);
        } else {
            mob.clearCollisionHeight();
            player.setAnimation(CharacterSprite.AnimationTypes.Hit);
            mob.setAnimation(CharacterSprite.AnimationTypes.Attack);
            float resultAnimationDuration = Math.max(
                    player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Hit, 0.3f),
                    mob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.3f));
            startPause(resultAnimationDuration, () -> {
                resultMob = null; // before exitDungeon below, which this result itself may call
                player.setAnimation(CharacterSprite.AnimationTypes.Idle);
                mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
                mob.resetCollisionHeight();
                if (positions.peek() != null) {
                    player.setPosition(positions.peek());
                }
                mob.freezeMovement();
                // Dungeon rotation (MOD_SCOPE.md #15): THE match-loss moment - every way to lose
                // inside a dungeon funnels here (life hitting zero, losing with life remaining,
                // conceding), unlike exitDungeon()'s `defeated` parameter, which is only true when
                // life actually reached zero (an earlier hook keyed on it missed concedes/ordinary
                // losses entirely - real, reported: "I entered several dungeons and they remained
                // after I conceded/lost"). BEFORE updateQuestsLose() so the 3-attempts rule still
                // sees the protecting quest active. No-op for towns/story dungeons/bosses and any
                // non-rotatable POI.
                DungeonRotation.onDungeonDefeat(TileMapScene.instance().rootPoint);
                AdventureQuestController.instance().updateQuestsLose(mob);
                AdventureQuestController.instance().showQuestDialogs(MapStage.this);
                boolean defeated = Current.player().defeated();
                //If hardcore mode is added, check and redirect to game over screen here
                if (canFailDungeon && !defeated)
                    dungeonFailedDialog(true, mob.getData().boss && !isArena);
                else
                    exitDungeon(defeated, mob.getData().boss && !isArena);
                MapStage.this.stop();
                if (currentMob == mob)
                    currentMob = null;
            });
        }
    }

    /**
     * Round 708: a drawn duel inside a town or dungeon. Nobody won: no defeat (life, gold, quests, the dungeon's defeat
     * count, being thrown out) and no loot. The player steps back and the enemy holds still until they walk off, as after
     * a loss - and the player stays in the place.
     */
    @Override
    public void setDrawn(boolean isArena) {
        isLoadingMatch = false;
        freezeAllEnemyBehaviors = true; // released once the player moves (onActing), as after any duel
        if (currentMob == null) {
            System.out.println("[TFR-Draw] map: no enemy to hand the draw to - nothing to do");
            return;
        }
        player.setAnimation(CharacterSprite.AnimationTypes.Idle);
        currentMob.setAnimation(CharacterSprite.AnimationTypes.Idle);
        currentMob.resetCollisionHeight();
        if (positions.peek() != null)
            player.setPosition(positions.peek());
        currentMob.freezeMovement();
        System.out.println("[TFR-Draw] map: " + currentMob.getName() + " holds its ground - the player steps back and stays");
        currentMob = null;
    }

    // Standalone welcome popup (MOD_SCOPE.md #89): plain OK-dialog with the plane's
    // config.json welcomePopupText; TileMapScene shows it once per save on first map entry.
    public void showWelcomePopup(String text) {
        dialog.getButtonTable().clear();
        dialog.getContentTable().clear();
        dialog.clearListeners();
        TextraButton okButton = Controls.newTextButton("OK", this::hideDialog);
        TypingLabel label = Controls.newTypingLabel(text);
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getButtonTable().add(okButton).width(240f);
        dialog.getContentTable().add(label).width(250f);
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    private void dungeonFailedDialog(boolean exit, boolean defeatedByBoss) {
        dialog.getButtonTable().clear();
        dialog.getContentTable().clear();
        dialog.clearListeners();
        TextraButton ok = Controls.newTextButton("OK", this::hideDialog);
        ok.setVisible(false);
        TypingLabel L = Controls.newTypingLabel("{GRADIENT=RED;WHITE;1;1}" + Forge.getLocalizer().getMessage("lblDefeatedDescription"));
        L.setWrap(true);
        L.setTypingListener(new TypingAdapter() {
            @Override
            public void end() {
                ok.setVisible(true);
            }
        });
        // TFR round 932 (Fable P2-10): one exit. The tap that skips the typing exited and left the dialog up on the shared
        // HUD; its OK then exited again (two cracked items after a boss loss). Now hidden first, and once.
        final boolean[] exited = {false};
        dialog.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                L.skipToTheEnd();
                super.clicked(event, x, y);
                if (exit && !exited[0]) {
                    exited[0] = true;
                    hideDialog();
                    exitDungeon(false, defeatedByBoss);
                }
            }
        });
        dialog.getButtonTable().add(ok).width(240f);
        dialog.getContentTable().add(L).width(250f);
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    public boolean deleteObject(int id) {
        changes.deleteObject(id);
        for (int i = 0; i < actors.size; i++) {
            if (actors.get(i).getObjectId() == id && id > 0) {
                if (actors.get(i).getClass().equals(EnemySprite.class)) {
                    enemies.remove((EnemySprite) actors.get(i));
                }
                actors.get(i).remove();
                actors.removeIndex(i);
                return true;
            }
        }
        return false;
    }

    public boolean activateMapObject(int id){
        if (changes.isObjectDeleted(id)){
            return false;
        }
        for (int i = 0; i < actors.size; i++) {
            if (actors.get(i).getObjectId() == id && id > 0) {
                if (actors.get(i) instanceof EnemySprite) {
                    ((EnemySprite)(actors.get(i))).inactive = false;
                    (actors.get(i)).resetCollisionHeight();
                    return true;
                }
                else if (actors.get(i) instanceof PortalActor) {
                    PortalActor thisPortal = (PortalActor)(actors.get(i));

                    if (thisPortal.getAnimation().equals("active"))
                        thisPortal.setAnimation("closed");
                    else
                        thisPortal.setAnimation("active");
                    return true;
                }
            }
        }
        return false;
    }

    public boolean lookForID(int id) { //Search actor by ID.
        for (MapActor A : new Array.ArrayIterator<>(actors)) {
            if (A.getId() == id)
                return true;
        }
        return false;
    }

    public EnemySprite getEnemyByID(int id) { //Search actor by ID, enemies only.
        for (MapActor A : new Array.ArrayIterator<>(actors)) {
            if (A instanceof EnemySprite && A.getId() == id)
                return (EnemySprite) A;
        }
        return null;
    }

    public int getRemainingEnemyCount() {
        int count = 0;
        for (EnemySprite enemy : enemies) {
            if (countsAsEnemyLeft(enemy)) { // round 301: an ambusher that never sprang is not on the counter
                count++;
            }
        }
        return count;
    }

    /**
     * Round 301: the one test for "an enemy is left on this level" - the dungeon exit rules, the win-time clear
     * (Clear quests and dungeon rotation, AdventureQuestController.updateQuestsWin()) and the HUD's remaining-enemy
     * counter all ask it. Still on the map, removable by beating it (a defeatDialog enemy is not), and not a hidden
     * ambusher that never sprang: one shows itself only when the player comes within its threat range, so an
     * ambusher the player never walked near is invisible to them and must not hold a clear. Round 299 made that
     * call for boss lairs; it holds everywhere now.
     */
    public static boolean countsAsEnemyLeft(EnemySprite enemy) {
        return enemy != null && enemy.getStage() != null && holdsTheClear(enemy) && !enemy.hidden;
    }

    /**
     * Round 806 (found by round 804's agent test: one Apprentice down, and the Dawn Cathedral counted as "every enemy
     * is down", its despawn cut from day 30 to day 8): an enemy with a defeatDialog never held a clear - upstream's
     * rule for an enemy that defeat does not remove - except in a Gauntlet or a ClearNeedsAll place, where one whose
     * defeatDialog removes it (deleteMapObject -1) did. Round 1101 (follow-up 2; the user: "Fix the first-visit clear
     * bonus too"): that exception is now the rule everywhere (forge.adventure.util.ClearRule). Svyelunite Temple's
     * fighters all carry such a dialog, so the temple read "every enemy is down" at the door and paid its clear bonuses
     * on the first visit. A defeatDialog that leaves its enemy standing (a talker, an ally) still does not hold the
     * clear, nor does an optionalForClear enemy that is still asleep (Maze1's Warcaller statue). The ClearNeedsAll tag
     * (Fort2) is now the default and does nothing more; it stays in the data, harmless.
     */
    public static boolean holdsTheClear(EnemySprite enemy) {
        return forge.adventure.util.ClearRule.holdsTheClear(enemy.defeatDialog != null,
                enemy.defeatDialog != null && enemy.defeatDialog.removesSelf(), enemy.optionalForClear, enemy.inactive);
    }

    /**
     * Round 466: the duelists still standing in a set piece (DungeonRotation.isSetPiece) - null when none. Not
     * countsAsEnemyLeft(): that skips an enemy with a defeatDialog, and every one of Valor's Reach Arena's six duos has
     * one (it counts the win toward the gate), while it counts Gwafa Hazid, a shopkeeper who never duels. Here every
     * enemy on the map is a contender except one that talks instead of fighting (a contact dialog).
     */
    private String contendersLeft() {
        StringBuilder names = new StringBuilder();
        for (EnemySprite enemy : enemies) {
            if (enemy == null || enemy.getStage() == null || enemy.hidden || enemy.dialog != null)
                continue;
            names.append(names.length() == 0 ? "" : ", ").append(enemy.getName()).append(" #").append(enemy.getId());
        }
        return names.length() == 0 ? null : names.toString();
    }

    /**
     * Round 466 (the user, of Valor's Reach Arena's return: "let's have all enemy contestants start with an extra 'Waste
     * Lands' besides any other bonuses already"): once a set piece has come back, its returnStartCards join the map's
     * own dungeon effect - every opponent in it starts with them in play, and the "Strange magical energies" notice
     * lists them beside the map's own cards. Round 468 (the user: "Let's make this repeat for the 3 and 4th visit also,
     * each time add another land"): once more per clear, up to the place's returnStartCardsMax
     * (DungeonRotation.returnStartCopies) - the arena's second visit +1 Wastes, its third +2, its fourth on +3.
     */
    private void applyReturnStartCards() {
        PointOfInterest root = TileMapScene.instance().rootPoint;
        int copies = DungeonRotation.returnStartCopies(root);
        if (copies <= 0)
            return;
        String[] once = root.getData().returnStartCards;
        String[] extra = new String[once.length * copies];
        for (int copy = 0; copy < copies; copy++)
            System.arraycopy(once, 0, extra, copy * once.length, once.length);
        int clears = WorldSave.getCurrentSave().getWorld().getLairClearCount().getOrDefault(root.getID(), 0);
        // A copy: the map's effect comes from JSONStringLoader's cache, shared by every load of this map - adding to it
        // in place added the cards once more on every visit (agent test: two Wastes on the second entry).
        com.badlogic.gdx.utils.Json json = new com.badlogic.gdx.utils.Json();
        effect = effect == null ? new EffectData() : json.fromJson(EffectData.class, json.toJson(effect));
        String[] own = effect.startBattleWithCard == null ? new String[0] : effect.startBattleWithCard;
        String[] all = java.util.Arrays.copyOf(own, own.length + extra.length);
        System.arraycopy(extra, 0, all, own.length, extra.length);
        effect.startBattleWithCard = all;
        System.out.println("[TFR-Lair] " + root.getDisplayName() + " is back after " + clears + " clear(s) - every opponent"
                + " starts with " + String.join(", ", all) + " in play (" + String.join(", ", extra) + " for its return)");
    }

    /** Round 443: enemies left on this level by countsAsEnemyLeft(), not counting {@code exclude} (the one just beaten). */
    public int liveEnemiesLeft(EnemySprite exclude) {
        int count = 0;
        for (EnemySprite enemy : enemies)
            if (enemy != exclude && countsAsEnemyLeft(enemy))
                count++;
        return count;
    }

    /** Round 443: reward pickups still on this level - the exit rules' loot test since round 128. */
    public int liveLootLeft() {
        int count = 0;
        for (MapActor actor : new Array.ArrayIterator<>(actors))
            if (actor instanceof RewardSprite && actor.getStage() != null)
                count++;
        return count;
    }

    /**
     * Round 443: writes the ledger (PlaceLevels) of the level the player is leaving - by its stairs
     * (TileMapScene.loadNext) or by walking out (exitDungeon). A place with no stairs, read only live, gets none.
     */
    public void recordLevelLedger() {
        PointOfInterest root = TileMapScene.instance().rootPoint;
        if (changes == null || root == null || !isInMap)
            return;
        if (levelStairs.isEmpty() && root.getID().equals(TileMapScene.instance().currentLevelKey()))
            return;
        PlaceLevels.record(changes, liveEnemiesLeft(null), liveLootLeft(), levelStairs);
    }

    /** Round 443: what is left in the whole place - this level live, every other level from its ledger. */
    public PlaceLevels.Status placeStatus(EnemySprite exclude) {
        return PlaceLevels.status(TileMapScene.instance().rootPoint, TileMapScene.instance().currentLevelKey(),
                liveEnemiesLeft(exclude), liveLootLeft(), levelStairs);
    }

    /** Round 791: the walk-out would find nothing left - every level clear, no loot, no level unvisited; for the Arena,
     *  no contender standing (round 466) - the Alt corner label's "Fades when you leave" (DungeonRotation.fadeDays). */
    public boolean nothingLeftInPlace() {
        PointOfInterest root = TileMapScene.instance().rootPoint;
        if (root == null)
            return false;
        PlaceLevels.Status place = placeStatus(null);
        if (DungeonRotation.isSetPiece(root.getData()))
            return contendersLeft() == null && !place.lootLeft() && place.unvisited == 0;
        return place.nothingLeft();
    }

    public Actor getByID(int id) { //Search actor by ID.
        for (MapActor A : new Array.ArrayIterator<>(actors)) {
            if (A.getId() == id)
                return A;
        }
        return null;
    }

    /** Round 971 (Fable P2-9): the beaten enemy and its map's changes come from setWinner, never the fields. */
    protected void getReward(EnemySprite mob, PointOfInterestChanges where) {
        isLoadingMatch = false;
        Array<Reward> loot = mob.getRewards();
        // Round 299: +Life once per place (round 302: and once per game), a lair boss's signature item once per lair,
        // half on a lair's return visits - and a boss down in a lair is what lets the walk-out count as a clear
        // (DungeonRotation.onLairExit()).
        PlaceRewards.filterDuelPayout(loot, mob);
        forge.adventure.util.WrathHunt.applyBounty(loot, mob); // round 813: the hunted color's bounty
        forge.adventure.util.StreakBounty.applyBounty(loot, mob); // round 943: the Bounty
        if (mob.getData() != null && mob.getData().boss)
            DungeonRotation.onLairBossDefeated(TileMapScene.instance().rootPoint, mob.getData().getName(), false);
        // Bronze Coin ransom reclaim as a visible loot tile (user request 2026-09-01) - the
        // dungeon/town twin of WorldStage.setWinner's call. See
        // AdventurePlayer.appendCoinRansomReward.
        Current.player().appendCoinRansomReward(loot, mob.getName());
        forge.adventure.util.Ascendance.appendDuelPower(loot); // round 517: the duel's Power, paid when collected
        // VeggieShark report (v1.13 thread): an empty payout opened a bare loot screen - the chest and its OK button,
        // nothing else. It now logs one [TFR-Payout] line and only opens the screen when there is something on it;
        // everything below (champion bookkeeping, removal, the defeat dialog) runs either way.
        if (RewardScene.announceDuelPayout(loot, mob.getName())) {
            RewardScene.instance().loadRewards(loot, RewardScene.Type.Loot, null);
            Forge.switchScene(RewardScene.instance());
        }
        // Round 166 (user: "How do we prevent this?" - the round-160 review found a cave champion could
        // be farmed): once it falls, this cave's roll is spent. The killed placement used to drop out of
        // prepareCaveChampion()'s candidate list on the next visit, which moved the hash onto a
        // different placement and promoted the same champion again.
        if (mob.getId() == caveChampionObjectId && caveChampionData != null)
            CaveChampions.onChampionDefeated(AdventureQuestController.instance().mostRecentPOI, caveChampionData.getName());
        if (mob.defeatDialog == null) {
            mob.remove();
            actors.removeValue(mob, true);
            if (!respawnEnemies || mob.getData().boss)
                where.deleteObject(mob.getId());
                enemies.remove(mob);
        } else {
            mob.defeatDialog.activate();
            player.setAnimation(CharacterSprite.AnimationTypes.Idle);
            mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
        }
        InMapAutoSave.request("the win over " + mob.getName()); // round 1095: written once the reward screen is closed
    }

    /**
     * Round 1095 (logs-1123 P3-43): the auto save a win or a reward-screen pickup asked for (InMapAutoSave), written
     * once the map is back on screen with nothing in flight. It is the normal world save: the player and this place's
     * PointOfInterestChanges (dead enemies, taken pickups) in one snapshot, so a reload lands at the entrance on the
     * world map with the place as it was. No storePos(): the saved world spot stays the entrance the player came in by
     * (stored by the place-entry save) - this map's coordinates are not world coordinates.
     */
    private void writeInMapAutoSave() {
        InMapAutoSave.Action action = InMapAutoSave.decide(InMapAutoSave.isPending(), isInMap,
                Forge.getCurrentScene() == TileMapScene.instance(), isPaused() || onEndAction != null,
                isDialogOnlyInput(), Forge.advFreezePlayerControls, isResultPending(), isLoadingMatch || started,
                isPlayerLeavingDungeon, WorldSave.isSaveBlocked());
        if (action == InMapAutoSave.Action.DROP) {
            InMapAutoSave.cancel(WorldSave.isSaveBlocked() ? "saves are blocked (" + WorldSave.getSaveBlockReason() + ")"
                    : "the player is no longer in a map");
            return;
        }
        if (action != InMapAutoSave.Action.SAVE)
            return;
        String what = InMapAutoSave.take();
        long saveStarted = System.currentTimeMillis();
        WorldSave.requestPreview();
        boolean saved = WorldSave.getCurrentSave().autoSave();
        PointOfInterest root = TileMapScene.instance().rootPoint;
        System.out.println("[TFR-Save] in-map auto save after " + what + " in "
                + (root != null ? root.getDisplayName() : "?") + " (" + loadedMapName + "): "
                + (saved ? "saved" : "NOT saved") + " in " + (System.currentTimeMillis() - saveStarted) + " ms, level "
                + Ascendance.level() + ", gold " + Current.player().getGold()
                + " - a reload starts at the entrance with this place's dead enemies and taken pickups kept");
    }

    /**
     * Round 299 (test cheat, console "take loot all"): every reward pickup on this level, granted as if walked into -
     * through RewardSprite.getRewards(), so a place's reward rules (PlaceRewards) apply exactly as on a real pickup.
     * Built for testing boss lairs, whose exit rule needs the floor empty, where the agent's walker cannot reach
     * every pickup.
     */
    public String takeAllLoot() {
        int pickups = 0;
        StringBuilder got = new StringBuilder();
        for (MapActor actor : new Array<>(actors)) {
            if (!(actor instanceof RewardSprite) || actor.getStage() == null)
                continue;
            RewardSprite rs = (RewardSprite) actor;
            for (Reward reward : rs.getRewards()) {
                Current.player().addReward(reward);
                got.append(got.length() == 0 ? "" : ", ").append(reward.getType().name())
                        .append(reward.getCount() > 1 ? " " + reward.getCount() : "");
            }
            onRewardTaken(rs.getId());
            rs.remove();
            actors.removeValue(rs, true);
            changes.deleteObject(rs.getId());
            pickups++;
        }
        return "Took " + pickups + " pickup(s): " + got;
    }

    public void removeAllEnemies() {
        Array<Integer> idsToRemove = new Array<>();
        for (MapActor actor : new Array.ArrayIterator<>(actors)) {
            if (actor instanceof EnemySprite) {
                idsToRemove.add(actor.getObjectId());
            }
        }
        for (Integer i : idsToRemove) deleteObject(i);
    }

    private final ArrayList<NavigationVertex> navVerticesList = new ArrayList<>(256);
    private final ProgressableGraphPath<NavigationVertex> emptyFallbackNavPath = new ProgressableGraphPath<>(0);

    @Override
    protected void onActing(float delta) {
        noteHold(); // round 982: the moment a hold begins, for getChasingEnemy()
        writeInMapAutoSave(); // round 1095: before anything below can start the next duel
        if (isPaused() || isDialogOnlyInput() || Forge.advFreezePlayerControls || isPlayerLeavingDungeon)
            return;

        if (freezeAllEnemyBehaviors) {
            if (!positions.contains(player.pos())) {
                freezeAllEnemyBehaviors = false;
            }
            else return;
        }

        float mobSize = navMapSize; // todo: replace with actual size if multiple nav maps implemented

        navVerticesList.clear();
        navVerticesList.addAll(navMaps.get(mobSize).navGraph.getNodes());

        // cache the current player coordinates registry once
        playerPosReg.set(player.pos());

        navVerticesList.sort(distanceComparator);

        if (!freezeAllEnemyBehaviors) {
            for (int i = enemies.size() - 1; i >= 0; i--) {
                EnemySprite mob = enemies.get(i);
                if (mob == null || mob.inactive) {
                    continue;
                }
                mob.updatePositon();

                ProgressableGraphPath<NavigationVertex> navPath = emptyFallbackNavPath;

                if (mob.getData().flying) {
                    // update vertex
                    navigationVertex.pos.set(mob.getTargetVector(player, null, delta));
                    navPath.add(navigationVertex);
                } else {
                    Vector2 destination = mob.getTargetVector(player, navVerticesList, delta);

                    if (mob.isFrozen() || (destination.epsilonEquals(mob.pos()) && !mob.aggro)) {
                        mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
                        continue;
                    }

                    if (destination.equals(mob.targetVector) && mob.getNavPath() != null)
                        navPath = mob.getNavPath();

                    if (navPath.nodes.size == 0 || !destination.equals(mob.targetVector)) {
                        mob.targetVector = destination;
                        navPath = navMaps.get(mobSize).findShortestPath(mobSize, mob.pos(), mob.targetVector);
                    }

                    if (mob.aggro) {
                        // reuse
                        navigationVertex.pos.set(player.pos());
                        navPath.add(navigationVertex);
                    }
                }

                if (navPath == null || navPath.getCount() == 0 || navPath.get(0) == null) {
                    mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
                    continue;
                }

                boolean vectorCalculated = false;
                while (navPath.getCount() > 0 && navPath.get(0) != null && (navPath.get(0).pos == null || navPath.get(0).pos.dst(mob.pos()) < 0.5f)) {
                    navPath.remove(0);
                }

                if (navPath.getCount() != 0) {
                    AIVector.set(navPath.get(0).pos).sub(mob.pos());
                    vectorCalculated = true;
                }

                mob.setNavPath(navPath);
                mob.clearActions();

                if (!vectorCalculated || (AIVector.x == 0.0f && AIVector.y == 0.0f)) {
                    mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
                    continue;
                }

                mob.steer(AIVector);
                mob.update(delta);
                if (mob.aggro) { // round 724: see getChasingEnemy()
                    chaser = mob;
                    chaserSeenAt = com.badlogic.gdx.utils.TimeUtils.millis();
                    chaseSeen.put(mob, chaserSeenAt); // round 982
                }
            }
        }

        float sprintingMod = currentModifications.containsKey(PlayerModification.Sprint) ? 2f : 1f;
        player.setMoveModifier(2f * sprintingMod);

        positions.add(player.pos());
        if (positions.size() > 4)
            positions.remove();

        talkTouching.removeIf(m -> m.getStage() == null || steppedAway(m)); // round 818

        // Round 971 (Fable P2-9): while a duel result is pending nothing the player touches fires - an entry, an exit, a
        // shop, a pickup, an enemy. GameStage.act() already holds the player still then; this is the backstop. The
        // actor's own collision state is left alone, so standing on stairs takes them once the result is booked.
        if (isResultPending()) {
            for (int i = actors.size - 1; i >= 0; i--) {
                MapActor actor = actors.get(i);
                if (actor != null && actor.collideWith(player)) {
                    refusedForPendingResult(actor.getClass().getSimpleName() + " #" + actor.getId());
                    break;
                }
            }
            return;
        }

        for (int i = actors.size - 1; i >= 0; i--) {
            MapActor actor = actors.get(i);
            if (actor == null) continue;

            if (actor.collideWithPlayer(player)) {
                if (actor instanceof EnemySprite) {
                    EnemySprite mob = (EnemySprite) actor;
                    boolean talk = mob.dialog != null && mob.dialog.canShow() && !mob.dialog.canFightOrLeave();
                    if (talk && (talkedThisVisit.contains(mob) || talkTouching.contains(mob)))
                        continue; // round 818: already spoke - the player walks on, no reset, no duel
                    currentMob = mob;
                    resetPosition();
                    if (talk) {
                        boolean chatter = mob.dialog.isChatter();
                        (chatter ? talkedThisVisit : talkTouching).add(mob);
                        System.out.println("[TFR-Talk] " + mob.getName() + " #" + mob.getId() + " in " + loadedMapName
                                + (chatter ? ": greets once this visit" : ": speaks again once the player is a tile clear"));
                    }
                    if (mob.dialog != null && mob.dialog.canShow()) {
                        if (mob.dialog.isTalkOnly())
                            changes.markTalkedTo(mob.getId());
                        mob.dialog.activate();
                    } else { // Duel the enemy
                        beginDuel(mob);
                    }
                    break;
                } else if (actor instanceof RewardSprite) {
                    freezeAllEnemyBehaviors = true;
                    HapticEngine.vibrate(FPref.UI_VIBRATE_ON_ADVENTURE_REWARD, 100);
                    RewardSprite RS = (RewardSprite) actor;
                    Array<Reward> rewards = RS.getRewards();

                    if (rewards.size == 0) {
                        // Round 299: everything in it was withheld (a once-per-place +Life, a lost return-visit coin
                        // flip) - nothing to show; the pickup is still taken below.
                        System.out.println("[TFR-PlaceRewards] pickup " + RS.getId() + " is empty after the place's reward rules");
                        // Round 699 (the user: "Never consume a pickup silently empty"): the player is told.
                        GameHUD.getInstance().addNotification("Nothing left in it.");
                    } else if (rewards.size == 1) {
                        Reward reward = rewards.get(0);
                        int goldRoom = AdventurePlayer.current().getGoldRoom();
                        if (reward.getType() == Reward.Type.Gold && reward.getCount() > goldRoom)
                            reward = new Reward(goldRoom);
                        final String rewardTypeName = reward.getType().name();

                        switch (reward.getType()) {
                            case Life:
                            case Shards:
                            case Gold:
                            case Stone:
                            case Wood:
                                // Round 227: all five pass their own name. This used to hand-block
                                // Stone and Wood, from before any atlas had those regions. This plane's
                                // sprites/items.atlas has carried both since the 2026-08-12 cost
                                // overhaul (costLabel() draws [+Wood] and [+Stone] everywhere), so the
                                // block only kept this label iconless. addStatusMessage() now asks the
                                // font whether the glyph exists, so a plane without one - every stock
                                // plane, for these two - still gets no icon rather than a stray "+".
                                //
                                // Round 353 (the 09.26 engine): upstream moved round 289's cached label key onto the
                                // reward type itself (Reward.Type.getLabelKey(), our Stone and Wood included). The icon
                                // passed, rewardTypeName, is exactly what round 227's own `icon` local was.
                                if (reward.getCount() == 0)
                                    break; // upstream #12963: gold past a modifier's cap (none on TFR's plane)
                                String message = Forge.getLocalizer().getMessageorUseDefault(reward.getType().getLabelKey(), rewardTypeName);
                                AdventurePlayer.current().addResourceMessage(rewardTypeName, message, reward.getCount(), actor.getX(), actor.getY() + player.getHeight());
                                AdventurePlayer.current().addReward(reward);
                                break;
                            default:
                                showRewardScene(rewards);
                                break;
                        }
                    } else {
                        showRewardScene(rewards);
                    }
                    onRewardTaken(RS.getId()); // round 280 - BEFORE the actor goes, so the id still matches
                    RS.remove();
                    actors.removeValue(RS, true);
                    changes.deleteObject(RS.getId());
                    break;
                }
            }
        }
    }

    private void showRewardScene(Array<Reward> rewards) {
        // Round 1095: a pickup that opens the reward screen (a chest, an item) is saved once the screen closes. A lone
        // resource pile (gold, shards, ...) asks for no save of its own - the next one carries it.
        InMapAutoSave.request("a pickup");
        startPause(0.1f, () -> {
            RewardScene.instance().loadRewards(rewards, RewardScene.Type.Loot, null);
            Forge.switchScene(RewardScene.instance());
        });
    }

    boolean started = false;
    
    public void beginDuel(EnemySprite mob) {
        if (mob == null) return;
        if (refusedForPendingResult("a duel with " + mob.getName() + " #" + mob.getId())) // round 971 (Fable P2-9)
            return;
        mob.clearCollisionHeight();
        currentMob = mob;
        player.setAnimation(CharacterSprite.AnimationTypes.Attack);
        player.playEffect(Paths.EFFECT_SPARKS, 0.5f);
        mob.setAnimation(CharacterSprite.AnimationTypes.Attack);
        SoundSystem.instance.play(SoundEffectType.Block, false);
        HapticEngine.vibrate(FPref.UI_VIBRATE_ON_ENEMY_ENCOUNTER, mob.getData().boss ? 400 : 200);
        Forge.advFreezePlayerControls = true;
        player.clearCollisionHeight();
        float attackDuration = Math.max(
                player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.8f),
                mob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.8f));
        startPause(attackDuration, () -> {
            if (started)
                return;
            started = true;
            // Round 1047: a new save's first duel shows "How a Duel Works" first (util/DuelPrimer), as on the world map
            forge.adventure.util.DuelPrimer.beforeDuel(this, mob.getTieredDisplayName(), () -> {
                Forge.setCursor(null, Forge.magnifyToggle ? "1" : "2");
                SoundSystem.instance.play(SoundEffectType.ManaBurn, false);
                DuelScene duelScene = DuelScene.instance();
                FThreads.invokeInEdtNowOrLater(() -> {
                    if (!isLoadingMatch) {
                        isLoadingMatch = true;
                        Forge.setTransitionScreen(new TransitionScreen(() -> {
                            started = false;
                            duelScene.initDuels(player, mob);
                            duelScene.setEffectLayers(getBiomeEffect(), getDungeonEffect(), ignoresGlobalEffect());
                            Forge.switchScene(duelScene);
                        }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(), mob.getAtlasPath(), Current.player().getName(), mob.getTieredDisplayName())
                                .withEnemyStatKey(mob.getName()));
                    }
                });
            });
        });
    }

    public void setPointOfInterest(PointOfInterestChanges change) {
        changes = change;
    }

    public boolean isInMap() {
        return isInMap;
    }

    public EffectData getDungeonEffect() {
        return isInMap ? effect : null;
    }

    private BiomeData getPointOfInterestBiome() {
        PointOfInterest poi = TileMapScene.instance().rootPoint;
        return !isInMap || poi == null ? null : GameScene.instance().getBiomeDataByPosition(poi.getPosition());
    }

    public EffectData getBiomeEffect() {
        BiomeData biome = getPointOfInterestBiome();
        return biome == null || ignoreBiomeEffect ? null : biome.effect;
    }

    public boolean ignoresGlobalEffect() {
        BiomeData biome = getPointOfInterestBiome();
        return isInMap && (ignoreGlobalEffect || biome != null && biome.ignoreGlobalEffect);
    }

    public String getBattleBackground() {
        return battleBackground;
    }

    public String getCurrentMap() {
        return currentMap;
    }

    public void onBeginLeavingDungeon() {
        isPlayerLeavingDungeon = true;
    }

    @Override
    public void showDialog() {
        // Used to fully duplicate GameStage.showDialog()'s body instead of calling it - which
        // meant the "halt in-flight movement" fix added there (2026-08-08, "Player kept walking
        // behind dialogs") silently never ran for ANY shop/building/quest interaction, since
        // those all go through MapStage's override, not the base class directly (user report
        // 2026-08-09: fix "did not take" - this override is why). Delegating to super() means any
        // future GameStage.showDialog() fix automatically reaches MapStage too.
        super.showDialog();
        freezeAllEnemyBehaviors = true;
    }

    public void resetPosition() {
        // Round 864 (Discord: the Emrakul barrier "can be walked past by bumping into it 3 times"): the player goes back
        // to the oldest of the last 4 positions, but stock Forge left the queue as it was - it still held the inside
        // spot of this bump, so a quick second bump put the player INSIDE the gate, where the edge-triggered
        // collideWithPlayer never fired again and the third step walked through (every dialog gate: keys, the
        // gauntlets, the Mages' Fort ward). Starting the queue again from the spot we step back to means a later reset
        // never returns a spot recorded before this one.
        Vector2 back = positions.peek();
        if (back != null) {
            player.setPosition(back);
            positions.clear();
            positions.add(player.pos());
        }
        stop();
    }

    public void setQuestFlag(String key, int value) {
        changes.getMapFlags().put(key, (byte) value);

        AdventureQuestController.instance().updateQuestsMapFlag(key,value);
        AdventureQuestController.instance().showQuestDialogs(this);
        // Color Defeat's real trigger hook does NOT live here (adversarial review 2026-08-14
        // caught this - a real, blocking bug): this method backs the JSON dialog-action key
        // "setMapFlag", but each castle's boss-defeat dialog action uses the DIFFERENTLY-NAMED
        // "setQuestFlag" key (confusingly similar name, completely different code path -
        // MapDialog.java routes "setQuestFlag" to Current.player().setQuestFlag(), i.e.
        // AdventurePlayer.setQuestFlag(), never through here). See that method for the real hook.
    }

    public void advanceQuestFlag(String key) {
        changes.getMapFlags().merge(key, (byte)1, (a, b) -> (byte)(a + b));

        AdventureQuestController.instance().updateQuestsMapFlag(key,changes.getMapFlags().get(key));
        AdventureQuestController.instance().showQuestDialogs(this);
    }

    public boolean checkQuestFlag(String key) {
        return changes.getMapFlags().get(key) != null;
    }

    public int getQuestFlag(String key) {
        return (int) changes.getMapFlags().getOrDefault(key, (byte) 0);
    }

    public void resetQuestFlags() {
        changes.getMapFlags().clear();
    }

    public void clearOnExit() {
        mustClearOnExit = true;
    }
}
