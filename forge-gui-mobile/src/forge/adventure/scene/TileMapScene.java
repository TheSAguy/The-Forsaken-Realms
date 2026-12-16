package forge.adventure.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.maps.tiled.TiledMap;
import forge.Forge;
import forge.adventure.data.EffectData;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.PointOfInterestMapRenderer;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.*;
import forge.adventure.world.WorldSave;
import forge.model.FModel;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;

/**
 * Scene that will render tiled maps.
 * Used for towns dungeons etc
 */
public class TileMapScene extends HudScene {
    TiledMap map;
    PointOfInterestMapRenderer tiledMapRenderer;
    private String nextMap;
    private int nextSpawnPoint;
    private boolean autoheal = false;

    private TileMapScene() {
        super(MapStage.getInstance());
        //set initial camera width and height
        MapStage.getInstance().setDialogStage(hud);
    }

    private static TileMapScene object;

    public static TileMapScene instance() {
        if (object == null)
            object = new TileMapScene();
        return object;
    }

    public MapStage currentMap() {
        return (MapStage) stage;
    }

    private PointOfInterestMapRenderer getTiledMapRenderer() {
        if (tiledMapRenderer == null) {
            tiledMapRenderer = new PointOfInterestMapRenderer((MapStage) stage);
        }
        return tiledMapRenderer;
    }
    @Override
    public void dispose() {
        Forge.safeDispose(map, tiledMapRenderer);
    }

    private void disposeRenderer() {
        Forge.safeDispose(tiledMapRenderer);
    }

    @Override
    public void act(float delta) {
        if (map == null)
            return;
        if (nextMap != null) {
            String target = nextMap;
            int spawn = nextSpawnPoint;
            nextMap = null;
            nextSpawnPoint = 0;
            try {
                load(target, spawn);
            } catch (Exception e) {
                System.err.println("Error loading map " + target + "...");
                e.printStackTrace();
                MapStage.getInstance().exitDungeon(false, false);
            }
        }
        stage.act(Gdx.graphics.getDeltaTime());
        hud.act(Gdx.graphics.getDeltaTime());
        if (autoheal) {
            stage.getPlayerSprite().playEffect(Paths.EFFECT_HEAL, 2);
            SoundSystem.instance.play(SoundEffectType.Enchantment, false);
            autoheal = false;
        }
    }

    @Override
    public void render() {
        if (map == null)
            return;
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);

        Gdx.gl.glBlendFunc(GL20.GL_SRC_ALPHA, GL20.GL_ONE_MINUS_SRC_ALPHA);

        float camX = stage.getCamera().position.x;
        float camY = stage.getCamera().position.y;
        float zoom = ((OrthographicCamera) stage.getCamera()).zoom;
        float viewWidth = Scene.getIntendedWidth() * zoom;
        float viewHeight = Scene.getIntendedHeight() * zoom;

        getTiledMapRenderer().setView(stage.getCamera().combined, camX - viewWidth / 2.0f, camY - viewHeight / 2.0f, viewWidth, viewHeight);
        if (!Forge.isLandscapeMode()) {
            stage.getCamera().position.x = stage.getPlayerSprite().getX();
        }
        getTiledMapRenderer().updateCamera();
        getTiledMapRenderer().render();
        hud.draw();
    }

    @Override
    public void enter() {
        // set on each entry, as the start menu clears it and a resumed map is not loaded again
        Config.instance().setPlaceIgnoresExcludedSets(rootPoint != null && rootPoint.getData().ignoreExcludedSets);
        super.enter();
        if (isAutoHealLocation()) {
            // Color reputation (MOD_SCOPE.md #1): entering a Partner-tier color's town/capital
            // (not player-owned - those match no color, see ColorReputation.colorOfTown()) grants
            // a free overheal to maxLife+2; entering any other town/capital (including a
            // player-owned one) drops an unused grant back down to maxLife - "lose it if you
            // don't use it before your next duel" (also cleared in DuelScene.GameEnd()).
            String repColor = ColorReputation.colorOfTown(rootPoint.getData());
            boolean playerOwned = repColor != null && TownRestoration.isTownRestored(
                    WorldSave.getCurrentSave().peekPointOfInterestChanges(rootPoint.getID()));
            // The base free heal below used to be unconditional - user report 2026-08-11: "still
            // getting life restored when visiting a town... unhappy/at war with" (the reputation
            // check further down only ever governed the Partner BONUS, never the base heal itself
            // - see ColorReputation.isFreeHealBlocked()'s own comment). Player-owned towns are
            // exempt from every color effect, same as everywhere else in this system.
            boolean healBlocked = repColor != null && !playerOwned && ColorReputation.isFreeHealBlocked(repColor);
            if (!healBlocked && Current.player().fullHeal())
                autoheal = true; // to play sound/effect on act
            if (repColor != null && !playerOwned && ColorReputation.getStatus(repColor) == ColorReputation.Status.PARTNER)
                Current.player().grantPartnerOverheal();
            else
                Current.player().clearPartnerOverhealIfActive();
        }
        if (WorldSave.getCurrentSave().getPlayer().hasAnnounceFantasy()) {
            WorldSave.getCurrentSave().getPlayer().clearAnnounceFantasy();
            MapStage.getInstance().showDeckAwardDialog("{BLINK=WHITE;RED}" +
                Forge.getLocalizer().getMessage("lblMode") + " " +
                Forge.getLocalizer().getMessage("lblChaos") + "{ENDBLINK}\n" +
                Forge.getLocalizer().getMessage("lblChaosModeDescription"),
                WorldSave.getCurrentSave().getPlayer().getSelectedDeck(), this::announceExcludedStarterCards);
        } else if (WorldSave.getCurrentSave().getPlayer().hasAnnounceCustom()) {
            WorldSave.getCurrentSave().getPlayer().clearAnnounceCustom();
            MapStage.getInstance().showDeckAwardDialog("{GRADIENT}" +
                Forge.getLocalizer().getMessage("lblMode") + " " +
                Forge.getLocalizer().getMessage("lblCustom") + "{ENDGRADIENT}\n" +
                Forge.getLocalizer().getMessage("lblCustomModeDescription"),
                WorldSave.getCurrentSave().getPlayer().getSelectedDeck(), this::announceExcludedStarterCards);
        } else {
            announceExcludedStarterCards();
        }
    }

    private void announceExcludedStarterCards() {
        if (!Current.player().hasAnnounceExcludedStarterCards()) {
            announcePlaceIgnoresExcludedSets();
            return;
        }
        Current.player().clearAnnounceExcludedStarterCards();
        MapStage.getInstance().showImageDialog(Forge.getLocalizer().getMessage("lblStarterDeckChangedByExclusions"), null, this::announcePlaceIgnoresExcludedSets);
    }

    private void announcePlaceIgnoresExcludedSets() {
        if (!placeNoticePending) {
            initializeDialogs();
            return;
        }
        placeNoticePending = false;
        MapStage.getInstance().showImageDialog(Forge.getLocalizer().getMessage("lblPlaceIgnoresExcludedSets"), null, this::initializeDialogs);
    }

    private void initializeDialogs() {
        // The standalone welcome popup used to hook in here (first POI entry) - relocated to
        // GameScene.enter()/WorldStage.showWelcomeDialog() 2026-08-20 after two collisions:
        // shown here it was immediately replaced by the tutorial intro dialog, and a
        // "Welcome" option grafted into that quest dialog soft-locked the tutorial (an
        // option with no follow-up node strands the dialog before Intro/Skip can set
        // mainQuest, leaving the spawn portal inactive). The world map has no competing
        // auto-dialogs, and every new game reaches it right after the tutorial teleport.
        AdventureQuestController.instance().updateEnteredPOI(rootPoint);
        EffectData globalEffect = Config.instance().getConfigData().globalEffect;
        String modifiers = Current.player().getModifiersDescription();
        if (WorldStage.getInstance().consumeGlobalEffectDialog() && (globalEffect != null || !modifiers.isEmpty())) {
            String intro = globalEffect == null ? Forge.getLocalizer().getMessage("lblModifiersIntro")
                    : globalEffect.getIntro(Forge.getLocalizer().getMessage("lblGlobalEffectDialogDescription"));
            String details = globalEffect == null ? "" : globalEffect.getEnemySideDescription();
            if (!modifiers.isEmpty())
                details += "\n" + Forge.getLocalizer().getMessage("lblModifiers") + "\n" + modifiers;
            //The stage has one dialog, so quest dialogs wait until this one is closed.
            stage.effectDialog(intro, details, () -> AdventureQuestController.instance().showQuestDialogs(stage));
            return;
        }
        AdventureQuestController.instance().showQuestDialogs(stage);
    }
    @Override
    public boolean leave() {
        // clear player collision on WorldStage and the GameHUD will restore it after the flicker animation.
        // There's at least 2 seconds to get away from problematic collision point and player can retry
        // a few times to move to different position if the POI is loaded again from WorldStage
        WorldStage.getInstance().getPlayerSprite().clearCollisionHeight();
        // Dispose renderer and other maps to release textures and other disposables
        disposeRenderer();
        return super.leave();
    }

    /** Round 106 (user spec 2026-09-04): the map file for a POI. A Ring City gets its arm's layout
     *  (ring_city_<color>.tmx, white at the top) whoever holds it - the player's variant, with an Armory, once captured. */
    public static String resolveMapPath(PointOfInterest point) {
        if (point == null || point.getData() == null)
            return null;
        if (forge.adventure.util.TerritoryControl.isRingTown(point)) {
            String[] colors = {"white", "blue", "black", "red", "green"};
            String name = point.getData().name;
            int arm = name.charAt(name.length() - 1) - '1';
            if (arm >= 0 && arm < colors.length) {
                boolean playerHeld = TownRestoration.isTownRestored(WorldSave.getCurrentSave().peekPointOfInterestChanges(point.getID()));
                return "../The Forsaken Realms/maps/map/towns/ring_city_" + (playerHeld ? "player_" : "") + colors[arm] + ".tmx";
            }
        }
        // Round 351 (the user: "The Ruined towns should not use the new layout. That should be used when the player
        // restores a town. When you restore the center town, before the cap, so from ruin to town, that should also use
        // the new layout. (But with warden inside)"). Round 343 painted the player's town over the one file every
        // wasteland town loads, ruins and functioning neutral towns included. A wasteland town the player does not
        // hold loads the wasteland layout again; Orazca, once restored, loads the player town's layout with the Warden.
        // The POI data keeps its map - the POI id carries it. Same object ids in all of them.
        String map = point.getData().map;
        forge.adventure.pointofintrest.PointOfInterestChanges changes =
                WorldSave.getCurrentSave().peekPointOfInterestChanges(point.getID());
        boolean held = TownRestoration.isTownRestored(changes);
        if (TownRestoration.ORAZCA_POI_NAME.equals(point.getData().name))
            return held ? ORAZCA_RESTORED_MAP : map;
        // Round 398 (the user's wasteland_ruin.tmx: the wasteland layout without the Inn's picture, whose ruin the game
        // draws - OnCollide.withRuinArt): a ruin loads it, a functioning neutral town keeps the wasteland layout.
        if (map != null && map.endsWith("/towns/player_town.tmx") && !held)
            return TownRestoration.isNeutralSeededTown(changes) ? WASTELAND_TOWN_MAP : WASTELAND_RUIN_MAP;
        return map;
    }

    /** Round 351: a functioning neutral wasteland town (a ruin until round 398 too). */
    public static final String WASTELAND_TOWN_MAP = "../The Forsaken Realms/maps/map/towns/wasteland_town.tmx";
    /** Round 398: a wasteland town still in ruins. */
    public static final String WASTELAND_RUIN_MAP = "../The Forsaken Realms/maps/map/towns/wasteland_ruin.tmx";
    /** Round 351: Orazca restored, before the Capitol - the player town's layout with the Warden. */
    public static final String ORAZCA_RESTORED_MAP = "../The Forsaken Realms/maps/map/towns/orazca_restored.tmx";
    public void load(PointOfInterest point) {
        AdventureQuestController.instance().mostRecentPOI = point;
        if (rootPoint != point) {
            // If we go from one town to another, don't resume the previous track.
            SoundSystem.instance.clearShelvedPlaylist();
        }
        rootPoint = point;
        // Main-quest hooks (2026-08-26, "Where Am I?" tutorial extension): "ruined" vs
        // "surviving" wasteland town is pure RUNTIME state (identical POI templates/tags), so a
        // Travel objective can't distinguish them - the distinction only exists here, at actual
        // map entry, via the same TownRestoration checks the town interior itself uses.
        // setCharacterFlag re-fires harmlessly on every entry (idempotent value, quest stages
        // complete once); guarded so a fresh save's spawn-dungeon entry can't NPE anything.
        try {
            if (forge.adventure.util.TerritoryControl.isRingTown(point)) { // round 105: quest 75's stages complete on ENTERING a Ring City
                String ringName = point.getData().name;
                char arm = ringName.charAt(ringName.length() - 1);
                Current.player().setCharacterFlag("enteredRingCity" + arm, 1);
                System.out.println("[TFR-MainQuest] enteredRingCity" + arm + " -> 1 (" + point.getDisplayName() + ")");
                // round 107: a Ring City's shops are never ruined - drop any broken-slot flags an older world seeded
                WorldSave.getCurrentSave().getPointOfInterestChanges(point.getID()).getMapFlags().keySet().removeIf(k -> k.startsWith("permanentlyBrokenShop_"));
            }
            // Round 132: the five "Find the <Color> Capital" quests (87-91) complete on ENTERING
            // that capital, and AdventureQuestController only offers one while its flag is unset.
            // Same idempotent set-on-entry idiom as the Ring Cities above. colorOfTown() returns a
            // colour only for a "<Colour> Capital" name, so the Player Capitol and Naktamun - both
            // type "capital" - fall out on their own without needing an ownership check here.
            if ("capital".equals(point.getData().type)) {
                String capitalColor = forge.adventure.util.ColorReputation.colorOfTown(point.getData());
                if (capitalColor != null && Current.player().getCharacterFlag("visitedCapital_" + capitalColor) == 0) {
                    Current.player().setCharacterFlag("visitedCapital_" + capitalColor, 1);
                    System.out.println("[TFR-MainQuest] visitedCapital_" + capitalColor + " -> 1 ("
                            + point.getDisplayName() + ")");
                }
            }
            if (TownRestoration.isWastelandTown(point.getData())) {
                forge.adventure.pointofintrest.PointOfInterestChanges entryChanges =
                        WorldSave.getCurrentSave().getPointOfInterestChanges(point.getID());
                if (TownRestoration.isNeutralSeededTown(entryChanges) && !forge.adventure.util.TerritoryControl.isRingTown(point)) { // round 111: Ring Cities do not count
                    Current.player().setCharacterFlag("enteredSurvivingTown", 1);
                    System.out.println("[TFR-MainQuest] enteredSurvivingTown -> 1 (" + point.getDisplayName() + ")");
                } else if (!TownRestoration.isTownRestored(entryChanges) && !forge.adventure.util.TerritoryControl.isRingTown(point)) { // round 118: a Ring City is not a ruin either
                    Current.player().setCharacterFlag("enteredRuinedTown", 1);
                    System.out.println("[TFR-MainQuest] enteredRuinedTown -> 1 (" + point.getDisplayName() + ")");
                }
            }
        } catch (Exception e) {
            e.printStackTrace(); // never let a tutorial convenience break map loading
        }
        Config.instance().setPlaceIgnoresExcludedSets(point.getData().ignoreExcludedSets);
        placeNoticePending = point.getData().ignoreExcludedSets && !Config.instance().getConfigData().ignoreExcludedSets
                && FModel.getMagicDb().getCommonCards().hasPrintExclusion();
        String mapPath = resolveMapPath(point); // round 106: Ring Cities use their own layouts
        oldMap = mapPath;
        disposePreviousMap(); // round 123 review S4-1
        map = new TemplateTmxMapLoader().load(Config.instance().getCommonFilePath(mapPath));
        TemplateTmxMapLoader.padTilesets(map); // engine merge 12.16 (upstream #13300)
        ((MapStage) stage).setPointOfInterest(getPointOfInterestChanges());
        // Sell prices follow the town you are STANDING IN (2026-08-31 fix). This field previously
        // had exactly one writer - the Inn Sell Cards button - and was never cleared, so every
        // quoted sell price came from whichever shop screen was opened last, in whatever town, and
        // survived a save load. Two callers spend real gold on it: the ante Buy Back charge and
        // the auto-sell payout on a Loot reward screen, which is where Inn tournament prizes land.
        Current.player().setCurrentLocationChanges(getPointOfInterestChanges());
        stage.getPlayerSprite().setPosition(0, 0);
        WorldSave.getCurrentSave().getWorld().setSeed(point.getSeedOffset());
        getTiledMapRenderer().loadMap(map, "", oldMap, 0);
        stage.getPlayerSprite().stop();
    }

    public PointOfInterest rootPoint;
    private boolean placeNoticePending;
    String oldMap;
    private final static String[] AUTO_HEAL_LOCATIONS = { "capital", "town" };
    public boolean isAutoHealLocation() {
        if (rootPoint == null || rootPoint.getData() == null) {
            return false;
        }

        String currentType = rootPoint.getData().type;
        for (int i = 0; i < AUTO_HEAL_LOCATIONS.length; i++) {
            if (AUTO_HEAL_LOCATIONS[i].equals(currentType)) {
                return true;
            }
        }
        return false;
    }

    private void load(String targetMap, int nextSpawnPoint) {
        disposePreviousMap(); // round 123 review S4-1
        map = new TemplateTmxMapLoader().load(Config.instance().getFilePath(targetMap));
        TemplateTmxMapLoader.padTilesets(map);
        ((MapStage) stage).setPointOfInterest(getPointOfInterestChanges(targetMap));
        stage.getPlayerSprite().setPosition(0, 0);
        WorldSave.getCurrentSave().getWorld().setSeed(rootPoint.getSeedOffset());
        getTiledMapRenderer().loadMap(map, oldMap, targetMap, nextSpawnPoint);
        oldMap = targetMap;
        stage.getPlayerSprite().stop();
    }

    /**
     * Round 123 (2026-09-05 code review S4-1): TmxMapLoader uploads a fresh Texture for every tileset image of
     * a map and hands ownership to the TiledMap; the only dispose() was the scene's own at application exit, so
     * every town, dungeon floor or cave entered kept its tilesets in GPU/native memory for the whole session
     * (upstream behavior, but this game's loop is town-to-town all day). Nothing renders the old map between
     * this call and the next load: MapStage.loadMap() drops every actor that referenced it, the sign and
     * overlay sprites come from the atlas cache, and the renderer takes the new map in loadMap().
     */
    private void disposePreviousMap() {
        if (map == null)
            return;
        try {
            map.dispose();
        } catch (Exception e) {
            System.err.println("[TFR-Map] could not dispose the previous map: " + e);
        }
        map = null;
    }

    public PointOfInterestChanges getPointOfInterestChanges() {
        return WorldSave.getCurrentSave().getPointOfInterestChanges(rootPoint.getID());
    }

    public PointOfInterestChanges getPointOfInterestChanges(String targetMap) {
        return WorldSave.getCurrentSave().getPointOfInterestChanges(PointOfInterestChanges.changesKey(rootPoint.getID(), targetMap));
    }

    /** Round 331: the saved-changes key of the level the player is on - the place's own id for its first map, the
     *  id plus the level's map path below it (the keys getPointOfInterestChanges(String) reads). Null with no place. */
    public String currentLevelKey() {
        if (rootPoint == null)
            return null;
        if (oldMap == null || rootPoint.getID().endsWith(oldMap))
            return rootPoint.getID();
        return rootPoint.getID() + oldMap;
    }


    @Override
    public boolean isInHudOnlyMode() {
        return MapStage.getInstance().isDialogOnlyInput();
    }

    public void loadNext(String targetMap, int entryTargetObject) {
        MapStage.getInstance().recordLevelLedger(); // round 443: the level being left, for PlaceLevels' whole-place clear
        MapStage.getInstance().recordFloorProgress();
        nextMap = targetMap;
        nextSpawnPoint = entryTargetObject;
    }
}

