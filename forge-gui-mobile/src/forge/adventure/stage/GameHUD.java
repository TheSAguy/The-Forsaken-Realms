package forge.adventure.stage;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.math.Vector3;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.actions.SequenceAction;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane.ScrollPaneStyle;
import com.badlogic.gdx.scenes.scene2d.ui.Touchpad;
import com.badlogic.gdx.scenes.scene2d.utils.ActorGestureListener;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Scaling;
import com.badlogic.gdx.utils.Timer;
import com.badlogic.gdx.utils.viewport.ScalingViewport;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.apache.commons.lang3.tuple.Pair;

import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.character.CharacterSprite;
import forge.adventure.data.ConfigData;
import forge.adventure.data.ItemData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.scene.DeckSelectScene;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.InventoryScene;
import forge.adventure.scene.MapViewScene;
import forge.adventure.scene.QuestLogScene;
import forge.adventure.scene.Scene;
import forge.adventure.scene.TileMapScene;
import forge.adventure.scene.WorldStandingsScene;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.ColorReputation;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.Current;
import forge.adventure.util.KeyBinding;
import forge.adventure.util.NavArrowActor;
import forge.adventure.util.ResourceDisplayActor;
import forge.adventure.util.TimeOfDayActor;
import forge.adventure.util.Reward;
import forge.adventure.util.RewardActor;
import forge.adventure.util.UIActor;
import forge.adventure.world.WorldSave;
import forge.deck.Deck;
import forge.gui.GuiBase;
import forge.sound.MusicPlaylist;
import forge.sound.SoundSystem;

/**
 * Stage to handle everything rendered in the HUD
 */
public class GameHUD extends Stage {

    static public GameHUD instance;
    private final GameStage gameStage;
    private final Image avatar, miniMapPlayer;
    // Territory Control (MOD_SCOPE.md #7): one minimap dot per in-flight mage, same "player marker
    // tracks a live world position" pattern as miniMapPlayer above, just dynamic (created when a
    // mage spawns, removed when it's gone - arrival or defeat, WorldStage.enemies is the source of
    // truth either way) rather than a single always-present marker. Colored per mage's own
    // territoryColor so multiple in-flight mages stay distinguishable from each other and from the
    // player's own white marker.
    private final Map<EnemySprite, Image> mageMinimapMarkers = new HashMap<>();
    /** Round 517: how far the Ascendance panel's top frame tucks under the wood/stone panel's (see the layout below). */
    private static final float PANEL_JUNCTION_OVERLAP = 3.25f;
    private static final Map<String, Color> MAGE_MARKER_COLORS = new HashMap<>();
    static {
        MAGE_MARKER_COLORS.put("white", Color.LIGHT_GRAY); // pure white would be indistinguishable from the player's own marker
        MAGE_MARKER_COLORS.put("blue", Color.BLUE);
        MAGE_MARKER_COLORS.put("black", Color.PURPLE); // same readability swap EnemySprite.drawColorHints() already uses for black
        MAGE_MARKER_COLORS.put("red", Color.RED);
        MAGE_MARKER_COLORS.put("green", Color.GREEN);
    }

    // Public so MapViewScene's zoomed map view can tint its own mage markers with the exact same
    // per-color palette as the corner minimap's dots - one source of truth, the two views must
    // never disagree about which color a mage's dot is.
    public static Color getMageMarkerColor(String territoryColor) {
        return MAGE_MARKER_COLORS.getOrDefault(territoryColor, Color.ORANGE);
    }
    private final TypingLabel keyCollection;
    private final TypingLabel lifePoints;
    private final TypingLabel money;
    private final TypingLabel shards;
    private final TypingLabel enemyCounterText;
    private final Image enemyCounterBackground;
    private final TextraLabel notificationText = Controls.newTextraLabel("");
    private final Image miniMap, gamehud, mapborder, avatarborder, blank;
    private Button treasureMapsButton; // round 478
    private final TimeOfDayActor timeOfDayActor;
    private final CheckBox waitCheckBox;
    // TEMPORARY debug toggle to fast-forward the day/night clock (and, later, territory-control's
    // multi-day attack cadence) for testing - remove once those features don't need frequent
    // manual speed-up during testing.
    private final CheckBox speedCheckBox;
    /** TFR round 992: "50x" beside Speed-Up while it is on (ConfigData.tfrHelpLabels). */
    private final com.github.tommyettinger.textra.TextraLabel speedTag;
    private final ResourceDisplayActor resourceDisplayActor;
    private final forge.adventure.util.AscendanceDisplayActor ascendanceDisplayActor; // round 493
    private final TextraButton worldStandingsActor;
    // Round 549 (Vr01 on Discord: "And a log of the announcement so you don't miss one"; the user: "add a log button in the
    // bottom left hand corner, then when you click on it, it would show the last 20 entries"): the notices' log.
    private final TextraButton noticeLogButton;
    /** Round 719: the Units toggle on touch (TfrPlates: every enemy's info plate, as Alt held on a keyboard), right of
     *  the Log button. -Dtfr.touchPlates=true shows it on the desktop. */
    private final TextraButton platesButton;
    private boolean platesShownOn;
    /** Round 791: the top-left line inside a place while the plates show - how long it has on the map
     *  (DungeonRotation.fadeDays, TfrPlates.fadeLine) - on the plates' dark box. */
    private TextraLabel fadeText;
    private Actor fadeBack;
    private String fadeShown;
    private long fadeReadAt;
    private final InputEvent eventTouchDown, eventTouchUp;
    private final TextraButton deckActor, openMapActor, menuActor, logbookActor, inventoryActor, exitToWorldMapActor, bookmarkActor;
    public final UIActor ui;
    private final Touchpad touchpad;
    private final Console console;
    float TOUCHPAD_SCALE = 70f, referenceX;
    float opacity = 1f;
    private boolean debugMap, transluscent, hidden;

    private final Dialog dialog;
    private boolean dialogOnlyInput;
    /** Round 491: the Back key whose press closed a dialog - see keyUp(). */
    private int backClosedDialog = -1;
    private final Array<TextraButton> dialogButtonMap = new Array<>();
    private final Array<TextraButton> abilityButtonMap = new Array<>();
    private final Array<RewardActor> abilityPreviews = new Array<>();
    private final Array<NavArrowActor> hiddenEnemyChevrons = new Array<>();
    private final Vector2 chevronStageCoordinates = new Vector2();
    private final Vector2 chevronNavigation = new Vector2();
    private final Vector3 playerProjectedCoordinates = new Vector3();
    private String lifepointsTextColor = "";
    private final ScrollPane notificationPane;
    private final Group mapGroup = new Group();
    private final Group hudGroup = new Group();
    private final Group menuGroup = new Group();
    private final Group avatarGroup = new Group();
    private final Vector2 touchDownCoords = new Vector2();
    private final Vector2 touchDownDirection = new Vector2();
    private final Vector2 touchDraggedDirection = new Vector2();

    private GameHUD(GameStage gameStage) {
        // round 316: upstream's shared batch (#12011); engine merge 12.16: the UI size follows upstream #13269's UI Scaling
        super(new ScalingViewport(Scaling.stretch, Scene.getUIWidth(), Scene.getUIHeight()), Forge.getGraphics().getBatch());
        instance = this;
        this.gameStage = gameStage;

        ui = new UIActor(Config.instance().getFile(GuiBase.isAndroid()
                ? Forge.isLandscapeMode() ? "ui/hud_landscape.json" : "ui/hud_portrait.json"
                : Forge.isLandscapeMode() ? "ui/hud.json" : "ui/hud_portrait.json"));

        blank = ui.findActor("blank");
        miniMap = ui.findActor("map");
        mapborder = ui.findActor("mapborder");

        avatarborder = ui.findActor("avatarborder");
        deckActor = ui.findActor("deck");
        openMapActor = ui.findActor("openmap");
        ui.onButtonPress("openmap", this::openMap);
        menuActor = ui.findActor("menu");
        referenceX = menuActor.getX();
        logbookActor = ui.findActor("logbook");
        inventoryActor = ui.findActor("inventory");
        gamehud = ui.findActor("gamehud");
        exitToWorldMapActor = ui.findActor("exittoworldmap");
        bookmarkActor = ui.findActor("bookmark");
        dialog = Controls.newDialog("");

        miniMapPlayer = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
        timeOfDayActor = new TimeOfDayActor();
        // UI tighten-up (2026-08-08, per user before/after mockups): the whole left column now
        // stacks under the minimap - Zoom, then Day/Time (nudged up, 4px gap -> 1px), then the
        // 100x and Wait checkboxes UNDER the Day/Time panel (they used to float top-left next to
        // the menu bar). Everything chains off openMapActor ("Zoom", from hud.json) downward, so
        // the column stays glued together regardless of hud.json's own values.
        timeOfDayActor.setPosition(openMapActor.getX(), openMapActor.getY() - timeOfDayActor.getHeight() - 1);
        speedCheckBox = Controls.newCheckBox(Forge.getLocalizer().getMessage("lblFastTimeToggle"));
        speedCheckBox.setPosition(timeOfDayActor.getX() + 2, timeOfDayActor.getY() - speedCheckBox.getHeight() - 2);
        speedCheckBox.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                WorldStage.getInstance().setFastTimeEnabled(((CheckBox) actor).isChecked());
            }
        });
        speedTag = Controls.newTextraLabel(forge.adventure.util.TfrLabels.speedTag(Config.instance().getTuningData().speedUpMultiplier)); // TFR round 992
        speedTag.pack();
        speedTag.setVisible(false);
        waitCheckBox = Controls.newCheckBox(Forge.getLocalizer().getMessage("lblWait"));
        waitCheckBox.setPosition(timeOfDayActor.getX() + 2, speedCheckBox.getY() - waitCheckBox.getHeight() - 2);
        waitCheckBox.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                WorldStage.getInstance().setWaitingForTime(((CheckBox) actor).isChecked());
            }
        });
        resourceDisplayActor = new ResourceDisplayActor();
        ascendanceDisplayActor = new forge.adventure.util.AscendanceDisplayActor(); // round 493: "Asc 7" and its bar
        // Territory Control (MOD_SCOPE.md #7): opens WorldStandingsScene instead of a permanent
        // HUD panel (the earlier TownCountActor version of this was taking up too much on-screen
        // space for data that only changes every few in-game days, per feedback). Built in code,
        // not hud.json, same "don't fork the shared layout file" reasoning as resourceDisplayActor
        // - chains off bookmarkActor's own hud.json-driven position the same way.
        worldStandingsActor = Controls.newTextButton("[%80]Info", this::openWorldStandings);
        noticeLogButton = Controls.newTextButton("[%80]Log", this::openNoticeLog); // round 549
        platesButton = Controls.newTextButton("[%80]Units", forge.adventure.util.TfrPlates::toggle); // round 719
        //create touchpad
        touchpad = new Touchpad(10, Controls.getSkin());
        touchpad.setBounds(15, 15, TOUCHPAD_SCALE, TOUCHPAD_SCALE);
        touchpad.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                if (MapStage.getInstance().isInMap()) {
                    if (MapStage.getInstance().isPaused())
                        return;
                    MapStage.getInstance().setTouchKnobInput(((Touchpad) actor).getKnobPercentX(), ((Touchpad) actor).getKnobPercentY());
                } else {
                    if (WorldStage.getInstance().isPaused())
                        return;
                    WorldStage.getInstance().setTouchKnobInput(((Touchpad) actor).getKnobPercentX(), ((Touchpad) actor).getKnobPercentY());
                }
            }
        });

        avatar = ui.findActor("avatar");
        ui.onButtonPress("menu", this::menu);
        ui.onButtonPress("inventory", this::openInventory);
        ui.onButtonPress("logbook", this::logbook);
        ui.onButtonPress("deck", this::openDeck);
        ui.onButtonPress("exittoworldmap", this::exitToWorldMap);
        ui.onButtonPress("bookmark", this::bookmark);
        keyCollection = ui.findActor("keyCollection");
        keyCollection.skipToTheEnd();
        lifePoints = ui.findActor("lifePoints");
        lifePoints.skipToTheEnd();
        shards = ui.findActor("shards");
        shards.skipToTheEnd();
        money = ui.findActor("money");
        money.skipToTheEnd();
        shards.setText("[%95][+Shards]");
        money.setText("[%95][+Gold]");
        // Grouped with Gold/Shards per feedback (was previously stacked under the Wait/Speed HUD
        // checkboxes near the minimap) - positioned relative to money's own hud.json-driven
        // position rather than adding to that shared layout file (see ResourceDisplayActor's own
        // doc comment for why forking hud.json is avoided). No gap to money - butts directly
        // against it so its own bordered panel reads as a continuation of the same column
        // instead of a separate floating box.
        // Round 517 (the user: "improve the layout of the HUD - the wood, stone and Power are all just a little
        // mis-aligned"): both panels share the upper panel's frame - the "gamehud" image (x 405 of 480 in hud.json, 195
        // of 270 in hud_portrait.json, 75 wide to the edge) - and fit to the right edge; their icons are centered on the
        // Gold and Shards glyphs' center (money + 6) and their numbers start on the numbers' column (money + 13.5),
        // measured off the agent's screenshot of "[+Gold] 250".
        com.badlogic.gdx.scenes.scene2d.Actor frame = ui.findActor("gamehud");
        float columnX = frame != null ? frame.getX() : keyCollection.getX() - 5;
        resourceDisplayActor.alignColumns(money.getX() - 0.5f - columnX, money.getX() + 13.5f - columnX);
        ascendanceDisplayActor.alignColumns(money.getX() - columnX, money.getX() + 13.5f - columnX);
        resourceDisplayActor.setPosition(columnX, money.getY() - resourceDisplayActor.getHeight());
        // Round 517 (the user: "remove the double bar above Power, so it matches the bar between gold and wood"): the
        // Ascendance panel tucks its top frame 3.25 units under the wood/stone panel's bottom one - the overlap the
        // gold/wood junction has (its stone band measured 37 px at 8 px a unit, this one's 63 before).
        ascendanceDisplayActor.setPosition(columnX, resourceDisplayActor.getY() - ascendanceDisplayActor.getHeight()
                + PANEL_JUNCTION_OVERLAP); // round 493
        // In line with the top menu bar (2026-08-08 tighten-up - was floating below the bar
        // chained off bookmarkActor). Matches the bar buttons' own height/row so it reads as part
        // of the bar. Renamed "World" -> "Info" and moved/narrowed 2026-08-15 (user screenshot:
        // anchoring off menuActor's left edge at the old "World" width visually overlapped the
        // minimap, since menuActor.getX()=108 minus a ~45px-wide button undercuts miniMap's own
        // right edge at x=80) - now sized to actually fit the real gap between the minimap and
        // the menu button, and anchored off the minimap's own right edge instead of the menu
        // button's left edge, so it can never overlap either neighbor regardless of hud.json
        // values changing later.
        // PORTRAIT FIX (Android tester report 2026-08-30: "the Info button is 100% over the Menu
        // button"). Everything above is a LANDSCAPE assumption - it only works because hud.json
        // puts the minimap and the button bar on the same row. hud_portrait.json puts the minimap
        // at the TOP (x 0-80, y 0-80) and the bar at the BOTTOM (y=450, menu at x=68), so the
        // subtraction goes negative (68 - 0 - 80 - 2 = -14), clamps to width 1, and the button
        // lands at x=81 - squarely inside the menu button's own 68-93 span, which is exactly the
        // 100% overlap reported. Portrait instead takes the next slot along the bar's own 25px
        // grid, the same spacing every other bar button already uses.
        if (Forge.isLandscapeMode()) {
            worldStandingsActor.setSize(Math.max(1, menuActor.getX() - miniMap.getX() - miniMap.getWidth() - 2), menuActor.getHeight());
            worldStandingsActor.setPosition(miniMap.getX() + miniMap.getWidth() + 1, menuActor.getY());
        } else {
            worldStandingsActor.setSize(menuActor.getWidth(), menuActor.getHeight());
            worldStandingsActor.setPosition(Math.max(0, menuActor.getX() - menuActor.getWidth()), menuActor.getY());
        }
        // Territory Control OR Color Reputation: the standings page is also the ONLY place the
        // Reputation/Status columns render, and reputation is documented as working with
        // territory control off (separate opt-in flags, MOD_SCOPE.md #1) - gating the sole way
        // to see your tier on the OTHER feature's flag would leave War-tier town bans and
        // capital tolls active with no way to view the standing causing them.
        worldStandingsActor.setVisible(isTerritoryControlEnabled() || ColorReputation.isEnabled());
        // Round 549: the Log button in the bottom-left corner - in landscape below the notices (which now rise to just
        // above it), in portrait on the bottom bar's row, one slot left of Info.
        if (Forge.isLandscapeMode()) {
            noticeLogButton.setSize(LOG_BUTTON_W, menuActor.getHeight() * 0.8f);
            noticeLogButton.setPosition(2, 2);
        } else {
            noticeLogButton.setSize(menuActor.getWidth(), menuActor.getHeight());
            noticeLogButton.setPosition(Math.max(0, worldStandingsActor.getX() - menuActor.getWidth()), menuActor.getY());
        }
        // Round 719: Units right of Log in landscape (it stays put in a dungeon, where Log hides), one slot left of it in
        // portrait.
        if (Forge.isLandscapeMode()) {
            platesButton.setSize(PLATES_BUTTON_W, noticeLogButton.getHeight());
            platesButton.setPosition(noticeLogButton.getX() + noticeLogButton.getWidth() + 2, noticeLogButton.getY());
        } else {
            platesButton.setSize(menuActor.getWidth(), menuActor.getHeight());
            platesButton.setPosition(Math.max(0, noticeLogButton.getX() - menuActor.getWidth()), menuActor.getY());
        }
        platesButton.setVisible(false);
        lifePoints.setText("[%95][+Life]");
        enemyCounterText = Controls.newTypingLabel(Forge.getLocalizer().getMessage("lblRemainingEnemies", String.valueOf(0)));
        enemyCounterText.setColor(Color.BLACK);
        enemyCounterText.skipToTheEnd();
        enemyCounterText.setVisible(false);

        ScrollPaneStyle paperStyle = Controls.getSkin().get("paper", ScrollPaneStyle.class);
        enemyCounterBackground = new Image(paperStyle.background);
        enemyCounterBackground.setVisible(false);
        AdventurePlayer.current().onLifeChange(() -> {
            String effect = "{EMERGE}";
            String effectEnd = "{ENDEMERGE}";
            String heartbeat = "";
            //colored lifepoints
            if (Current.player().getLife() >= Current.player().getMaxLife()) {
                //color green if max life
                lifepointsTextColor = "[GREEN]";
            } else if (Current.player().getLife() <= 5) {
                //color red if critical
                effect = "";
                effectEnd = "";
                heartbeat = "{HEARTBEAT=0.5;0.5}";
                lifepointsTextColor = "{ENDHEARTBEAT}[RED]";
            } else {
                lifepointsTextColor = "[WHITE]";
            }
            // Round 758: a fatal loss leaves life below 0 until the home heal; the HUD shows 0, the saved value is untouched.
            lifePoints.restart("[%95]" + heartbeat + "[+Life]" + lifepointsTextColor + effect + " " + Math.max(0, AdventurePlayer.current().getLife()) + effectEnd + "/" + AdventurePlayer.current().getMaxLife());
        });
        AdventurePlayer.current().onShardsChange(() -> shards.restart("[%95][+Shards]{EMERGE} " + AdventurePlayer.current().getShards() + "{ENDEMERGE}"));
        AdventurePlayer.current().onGoldChange(() -> money.restart("[%95][+Gold]{EMERGE} " + AdventurePlayer.current().getGold() + "{ENDEMERGE}"));
        AdventurePlayer.current().onEquipmentChanged(this::updateAbility);
        addActor(ui);
        addActor(miniMapPlayer);
        addActor(enemyCounterBackground);
        addActor(enemyCounterText);
        console = new Console();
        console.setVisible(false);
        ui.addActor(console);
        avatar.addListener(new ConsoleToggleListener());
        avatarborder.addListener(new ConsoleToggleListener());
        gamehud.addListener(new ConsoleToggleListener());
        WorldSave.getCurrentSave().onLoad(this::enter);

        eventTouchDown = new InputEvent();
        eventTouchDown.setPointer(-1);
        eventTouchDown.setType(InputEvent.Type.touchDown);
        eventTouchUp = new InputEvent();
        eventTouchUp.setPointer(-1);
        eventTouchUp.setType(InputEvent.Type.touchUp);

        notificationPane = new ScrollPane(notificationText);
        // Round 329: taps go through - the banner now draws over the minimap and the portrait (keepBannerOnTop()) and
        // must not block them while it shows. It is sized to its text, so it never needs to scroll.
        notificationPane.setTouchable(Touchable.disabled);
        notificationPane.setBounds(5, GuiBase.isAndroid() ? getHeight() : -notificationText.getPrefHeight(), getWidth() * 0.4f, 25);
        notificationPane.setStyle(Controls.getSkin().get("paper", ScrollPane.ScrollPaneStyle.class));
        notificationPane.getColor().a = 0f;

        //MAP (added before notificationPane so notifications are drawn over the minimap)
        mapGroup.addActor(miniMap);
        mapGroup.addActor(mapborder);
        mapGroup.addActor(miniMapPlayer);
        mapGroup.addActor(timeOfDayActor);
        mapGroup.addActor(waitCheckBox);
        mapGroup.addActor(speedCheckBox);
        mapGroup.addActor(speedTag); // TFR round 992
        ui.addActor(mapGroup);
        ui.addActor(notificationPane);
        //move touchpad here so z-index is over notificationPane and we can still move the player
        if (GuiBase.isAndroid()) //add touchpad for android
            ui.addActor(touchpad);
        //HUD
        hudGroup.addActor(gamehud);
        hudGroup.addActor(keyCollection);
        hudGroup.addActor(lifePoints);
        hudGroup.addActor(shards);
        hudGroup.addActor(money);
        hudGroup.addActor(blank);
        // Not mapGroup - that group gets hidden entirely (showHideMap/mapGroup.setVisible(false))
        // whenever the player enters a town/dungeon, which was hiding Lumber/Stone right along
        // with the minimap. hudGroup only has its alpha adjusted, never hidden outright, matching
        // Gold/Shards/HP staying visible everywhere - Lumber/Stone should behave the same way.
        hudGroup.addActor(resourceDisplayActor);
        hudGroup.addActor(ascendanceDisplayActor); // round 493
        // Round 478 (the user: "possible a map icon on the player to click on"): the treasure maps' button, just left of
        // the portrait panel - shown once any map piece is found (updateTreasureMapsButton), opens TreasureMapScene.
        // "item_frame_static" is an ImageButtonStyle in the skin - a plain Button cannot look it up (the first build threw
        // here and the rest of the HUD - the portrait panel, life, shards, gold - was never added). Guarded: an optional
        // button must never take the HUD down with it.
        try {
            com.badlogic.gdx.scenes.scene2d.ui.ImageButton button =
                    new com.badlogic.gdx.scenes.scene2d.ui.ImageButton(Controls.getSkin(), "item_frame_static");
            com.badlogic.gdx.graphics.g2d.Sprite mapIcon = Config.instance().getItemSprite("DungeonMap");
            if (mapIcon != null) {
                Image icon = new Image(mapIcon);
                icon.setTouchable(Touchable.disabled);
                button.addActor(icon);
                icon.setPosition(2f, 2f);
            }
            button.setSize(20f, 20f);
            button.setPosition(gamehud.getX() - 22f, gamehud.getY() + gamehud.getHeight() - 22f);
            button.setVisible(false);
            // A click, not a ChangeListener: un-checking the button inside its own change handler fired the handler
            // again, so one tap opened the maps twice and Back had to be pressed twice (the user's report).
            button.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
                @Override
                public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                    button.setChecked(false);
                    forge.adventure.scene.TreasureMapScene.show();
                }
            });
            hudGroup.addActor(button);
            treasureMapsButton = button;
        } catch (RuntimeException e) {
            System.out.println("[TFR-Treasure] the HUD's Treasure Maps button could not be built: " + e);
        }
        ui.addActor(hudGroup);
        //MENU
        // In the menu group, so it stays visible inside a location where the minimap is hidden
        menuGroup.addActor(openMapActor);
        menuGroup.addActor(deckActor);
        menuGroup.addActor(menuActor);
        menuGroup.addActor(logbookActor);
        menuGroup.addActor(inventoryActor);
        menuGroup.addActor(exitToWorldMapActor);
        menuGroup.addActor(bookmarkActor);
        menuGroup.addActor(worldStandingsActor);
        ui.addActor(menuGroup);
        ui.addActor(platesButton); // round 719
        // Round 791: on the stage, not in ui's groups - inside a map those fade to 40% (showHideMap), and the line went
        // with them. The box draws its own color: the batch is shared (round 329), so it leaves the batch as it was.
        fadeBack = new Actor() {
            @Override
            public void draw(Batch batch, float parentAlpha) {
                Color was = batch.getColor().cpy();
                batch.setColor(0.08f, 0.07f, 0.06f, 0.72f * parentAlpha);
                batch.draw(Forge.getAssets().getWhiteTexture(), getX(), getY(), getWidth(), getHeight());
                batch.setColor(was);
            }
        };
        fadeBack.setVisible(false);
        fadeText = Controls.newTextraLabel("");
        fadeText.setVisible(false);
        addActor(fadeBack);
        addActor(fadeText);
        ui.addActor(noticeLogButton); // round 549: not in menuGroup; round 561: shown on the world map only (draw())
        //AVATAR
        avatarGroup.addActor(avatar);
        avatarGroup.addActor(avatarborder);
        ui.addActor(avatarGroup);
        // TFR round 993: the HUD's hover tips (TfrTips regions; nothing on a plane without ConfigData.tfrTooltips)
        forge.adventure.util.TfrHudTips.register(miniMap, timeOfDayActor, speedCheckBox, waitCheckBox, resourceDisplayActor,
                ascendanceDisplayActor, avatar, money, shards, lifePoints, treasureMapsButton, worldStandingsActor,
                noticeLogButton, logbookActor, bookmarkActor, openMapActor, deckActor, inventoryActor, menuActor,
                exitToWorldMapActor);
    }

    private void openMap() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        Forge.switchScene(MapViewScene.instance());
    }

    private void logbook() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        Forge.switchScene(QuestLogScene.instance(Forge.getCurrentScene()));
    }

    private void openWorldStandings() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        Forge.switchScene(WorldStandingsScene.instance(Forge.getCurrentScene()));
    }

    private boolean isTerritoryControlEnabled() {
        ConfigData configData = Config.instance().getConfigData();
        return configData != null && configData.territoryControlEnabled;
    }

    public static GameHUD getInstance() {
        return instance == null ? instance = new GameHUD(WorldStage.getInstance()) : instance;
    }

    public Touchpad getTouchpad() {
        return touchpad;
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        touchpad.setVisible(false);
        MapStage.getInstance().setTouchKnobInput(0, 0);
        WorldStage.getInstance().setTouchKnobInput(0, 0);
        MapStage.getInstance().getPlayerSprite().setMovementDirection(Vector2.Zero);
        WorldStage.getInstance().getPlayerSprite().setMovementDirection(Vector2.Zero);
        return super.touchUp(screenX, screenY, pointer, button);
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        screenToStageCoordinates(touchDraggedDirection.set(screenX, screenY));

        float x = (touchDraggedDirection.x - miniMap.getX()) / miniMap.getWidth();
        float y = (touchDraggedDirection.y - miniMap.getY()) / miniMap.getHeight();
        //map bounds
        if (Controls.actorContainsVector(miniMap, touchDraggedDirection)) {
            touchpad.setVisible(false);
            if (mapGroup.isVisible() && debugMap) {
                WorldStage.getInstance().getPlayerSprite().setPosition(x * WorldSave.getCurrentSave().getWorld().getWidthInPixels(), y * WorldSave.getCurrentSave().getWorld().getHeightInPixels());
            } else if (!mapGroup.isVisible()) {
                return false;
            }

            return true;
        }
        return super.touchDragged(screenX, screenY, pointer);
    }

    /**
     * Round 524 (Alikus on Discord, Android: "i can't press Ascendance and info buttons, base game ones i can ... when i
     * try to tap them, movement joystick appears preventing me from pressing them"): the touchpad's list below names only
     * hud.json's own actors, so a touch on anything this mod builds in code opened the joystick under the finger, and the
     * joystick - drawn on top - took the tap. Those controls are named here: the Info button, the Speed-Up and Wait boxes,
     * the day panel, the wood/stone and Ascendance panels and the treasure maps' button. So is any other button or actor
     * with a listener under the finger, so a future one is covered too. Stage coordinates throughout - these actors sit
     * inside groups, which the hud.json checks' parent-relative bounds do not account for.
     */
    private boolean onHudControl(Vector2 stagePoint) {
        Actor[] built = {worldStandingsActor, speedCheckBox, waitCheckBox, timeOfDayActor, resourceDisplayActor,
                ascendanceDisplayActor, treasureMapsButton, noticeLogButton, platesButton};
        for (Actor actor : built)
            if (containsStagePoint(actor, stagePoint))
                return true;
        for (Actor actor = hit(stagePoint.x, stagePoint.y, true); actor != null && actor != ui && actor != getRoot();
             actor = actor.getParent())
            if (actor instanceof Button || actor.getListeners().size > 0)
                return true;
        return false;
    }

    private final Vector2 controlOrigin = new Vector2();

    private boolean containsStagePoint(Actor actor, Vector2 stagePoint) {
        if (actor == null || actor.getStage() != this || !actor.ascendantsVisible())
            return false;
        actor.localToStageCoordinates(controlOrigin.set(0, 0));
        return stagePoint.x >= controlOrigin.x && stagePoint.x < controlOrigin.x + actor.getWidth()
                && stagePoint.y >= controlOrigin.y && stagePoint.y < controlOrigin.y + actor.getHeight();
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        screenToStageCoordinates(touchDownCoords.set(screenX, screenY));
        screenToStageCoordinates(touchDownDirection.set(screenX, screenY));

        float x = (touchDownDirection.x - miniMap.getX()) / miniMap.getWidth();
        float y = (touchDownDirection.y - miniMap.getY()) / miniMap.getHeight();
        if (Controls.actorContainsVector(gamehud, touchDownDirection) || Controls.actorContainsVector(openMapActor, touchDownDirection)) {
            super.touchDown(screenX, screenY, pointer, button);
            return true;
        }
        if (Controls.actorContainsVector(miniMap, touchDownDirection)) {
            // The World standings button (2026-08-08 tighten-up: bar height, immediately left of
            // the menu button) can overlap the minimap's top-right corner in the desktop
            // landscape layout - a click there belongs to the button, not the map, and the
            // "return true" below would otherwise swallow it before the button's own
            // ClickListener ever sees it (its left half was reported click-dead for exactly
            // this reason). Buttons drawn over the minimap win; the map keeps everything else.
            if (worldStandingsActor.isVisible() && Controls.actorContainsVector(worldStandingsActor, touchDownDirection))
                return super.touchDown(screenX, screenY, pointer, button);
            if (mapGroup.isVisible() && debugMap) {
                WorldStage.getInstance().getPlayerSprite().setPosition(x * WorldSave.getCurrentSave().getWorld().getWidthInPixels(), y * WorldSave.getCurrentSave().getWorld().getHeightInPixels());
            } else if (!mapGroup.isVisible()) {
                // in this case, we want to send an action to the scene, which happens in the caller
                return false;
            }
            return true;
        }
        //auto follow touchpad
        if (GuiBase.isAndroid() && !MapStage.getInstance().isDialogOnlyInput() && !console.isVisible()) {
            if (!(Controls.actorContainsVector(avatar, touchDownCoords)) // not inside avatar bounds
                    && !(Controls.actorContainsVector(miniMap, touchDownCoords)) // not inside map bounds
                    && !(Controls.actorContainsVector(gamehud, touchDownCoords)) //not inside gamehud bounds
                    && !(Controls.actorContainsVector(menuActor, touchDownCoords)) //not inside menu button
                    && !(Controls.actorContainsVector(deckActor, touchDownCoords)) //not inside deck button
                    && !(Controls.actorContainsVector(openMapActor, touchDownCoords)) //not inside openmap button
                    && !(Controls.actorContainsVector(logbookActor, touchDownCoords)) //not inside stats button
                    && !(Controls.actorContainsVector(inventoryActor, touchDownCoords)) //not inside inventory button
                    && !(Controls.actorContainsVector(exitToWorldMapActor, touchDownCoords)) //not inside exit button
                    && !(Controls.actorContainsVector(bookmarkActor, touchDownCoords)) //not inside bookmark button
                    && !(Controls.actorContainsVector(abilityButtonMap, touchDownCoords)) //not inside abilityButtonMap
                    && !onHudControl(touchDownCoords) // round 524: nor on a control this mod built in code
                    && (Controls.actorContainsVector(ui, touchDownCoords)) //inside display bounds
                    && pointer < 1) { //not more than 1 pointer
                touchpad.setBounds(touchDownCoords.x - TOUCHPAD_SCALE / 2, touchDownCoords.y - TOUCHPAD_SCALE / 2, TOUCHPAD_SCALE, TOUCHPAD_SCALE);
                touchpad.setVisible(true);
                touchpad.setResetOnTouchUp(true);
                return super.touchDown(screenX, screenY, pointer, button);
            }
        }
        return super.touchDown(screenX, screenY, pointer, button);
    }

    @Override
    public void draw() {
        int yPos = (int) gameStage.player.getY();
        int xPos = (int) gameStage.player.getX();
        act(Gdx.graphics.getDeltaTime()); //act the Hud
        updateHiddenEnemyChevrons();
        // Round 478: the treasure maps' button once a piece is found. Round 553 (the user: "The Map Icon does not need to show
        // in Dungeons and Towns. Only Overworld"): on the world map only - the maps are read and dug there.
        if (treasureMapsButton != null)
            treasureMapsButton.setVisible(!MapStage.getInstance().isInMap()
                    && forge.adventure.util.TreasureHunt.anyPieces(WorldSave.getCurrentSave().getWorld()));
        // Round 561 (the user, of a dungeon: "log button does not need to show here. Should only show in Overworld").
        noticeLogButton.setVisible(!MapStage.getInstance().isInMap());
        // Round 719: the Units toggle on touch, gold while the plates show.
        boolean plates = forge.adventure.util.TfrPlates.enabled() && (GuiBase.isAndroid() || Boolean.getBoolean("tfr.touchPlates"));
        platesButton.setVisible(plates);
        if (plates && platesShownOn != forge.adventure.util.TfrPlates.toggledOn()) {
            platesShownOn = forge.adventure.util.TfrPlates.toggledOn();
            platesButton.setText(platesShownOn ? "[%80][#e8b84a]Units" : "[%80]Units");
        }
        updateFadeLabel(); // round 791
        super.draw(); //draw the Hud
        // Round 329 (the user, right after this round's banner change: "I just loaded my game and the screen was black,
        // no terrain"). The HUD shares one SpriteBatch with the world (round 316, upstream #12011), and scene2d leaves
        // the batch color wherever the last actor drawn set it. keepBannerOnTop() made the idle banner - alpha 0 - that
        // last actor, so the next frame drew the terrain and every place's icon fully transparent. White again for
        // whatever draws next.
        getBatch().setColor(Color.WHITE);
        int xPosMini = (int) (((float) xPos / (float) WorldSave.getCurrentSave().getWorld().getTileSize() / (float) WorldSave.getCurrentSave().getWorld().getWidthInTiles()) * miniMap.getWidth());
        int yPosMini = (int) (((float) yPos / (float) WorldSave.getCurrentSave().getWorld().getTileSize() / (float) WorldSave.getCurrentSave().getWorld().getHeightInTiles()) * miniMap.getHeight());
        miniMapPlayer.setPosition(miniMap.getX() + xPosMini - miniMapPlayer.getWidth() / 2, miniMap.getY() + yPosMini - miniMapPlayer.getHeight() / 2);

        miniMapPlayer.setVisible(miniMap.isVisible() &&
                !Controls.actorContainsVector(notificationPane, new Vector2(miniMapPlayer.getX(), miniMapPlayer.getY()))
                && (!Controls.actorContainsVector(console, new Vector2(miniMapPlayer.getX(), miniMapPlayer.getY()))
                || !console.isVisible())); // prevent drawing on top of console or notifications
        updateMageMinimapMarkers();

        int currentDayCount = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        if (currentDayCount != lastMiniMapRefreshDayCount) {
            lastMiniMapRefreshDayCount = currentDayCount;
            refreshMiniMap();
        }
    }

    // Territory Control (MOD_SCOPE.md #7): keeps mageMinimapMarkers in sync with whichever mages
    // are currently in WorldStage.enemies, same per-frame position math as miniMapPlayer above but
    // for a variable-size set of markers instead of one fixed one.
    private void updateMageMinimapMarkers() {
        Set<EnemySprite> stillActive = new HashSet<>();
        for (Pair<Float, EnemySprite> pair : WorldStage.getInstance().enemies) {
            EnemySprite mob = pair.getValue();
            // Round 239: a sighted legend gets a dot too - gold, and with no fog gate (see below): the
            // sighting was announced, so where it is is exactly what the player has been told.
            boolean legend = mob.territoryTarget == null && forge.adventure.util.RoamingChampions.isLegend(mob.getData());
            boolean wrath = mob.wrathHunter; // round 814: the Temple's Wrath - its color, larger, shown through fog
            if (mob.territoryTarget == null && !legend && !wrath)
                continue;
            stillActive.add(mob);
            Image marker = mageMinimapMarkers.get(mob);
            if (marker == null) {
                marker = new Image(Forge.getAssets().getTexture(Config.instance().getFile("ui/minimap_player.png")));
                marker.setColor(legend ? Color.GOLD : MAGE_MARKER_COLORS.getOrDefault(wrath
                        ? forge.adventure.util.WrathHunt.huntedColor() : mob.territoryColor, Color.ORANGE));
                if (wrath)
                    marker.setSize(marker.getWidth() * 1.75f, marker.getHeight() * 1.75f);
                mapGroup.addActor(marker);
                mageMinimapMarkers.put(mob, marker);
            }
            int xPosMini = (int) ((mob.getX() / WorldSave.getCurrentSave().getWorld().getTileSize() / WorldSave.getCurrentSave().getWorld().getWidthInTiles()) * miniMap.getWidth());
            int yPosMini = (int) ((mob.getY() / WorldSave.getCurrentSave().getWorld().getTileSize() / WorldSave.getCurrentSave().getWorld().getHeightInTiles()) * miniMap.getHeight());
            marker.setPosition(miniMap.getX() + xPosMini - marker.getWidth() / 2, miniMap.getY() + yPosMini - marker.getHeight() / 2);
            // Fog-of-war gate (user spec 2026-08-08): a mage's dot only shows while the mage is in
            // REVEALED territory - the live vision circle around the player, or a player-owned
            // town's own territory (isCurrentlyVisible() covers both, and returns true for
            // everything when fog of war is off, preserving the old always-visible behavior).
            int mageTileX = (int) (mob.getX() / WorldSave.getCurrentSave().getWorld().getTileSize());
            int mageTileY = (int) (mob.getY() / WorldSave.getCurrentSave().getWorld().getTileSize());
            marker.setVisible(miniMap.isVisible()
                    && (legend || wrath || WorldSave.getCurrentSave().getWorld().isCurrentlyVisible(mageTileX, mageTileY)));
        }
        mageMinimapMarkers.entrySet().removeIf(entry -> {
            if (stillActive.contains(entry.getKey()))
                return false;
            entry.getValue().remove(); // detach from mapGroup - the mage arrived, was defeated, or despawned
            return true;
        });
    }

    Texture miniMapTexture;
    Texture miniMapToolTipTexture;
    Pixmap miniMapToolTipPixmap;
    public boolean fromWorldMap = false;
    // refreshMiniMap() used to only ever run once per HUD enter() - fine for a town capture (the
    // player has to walk back out to see the overworld again anyway) but not for Territory
    // Control's daily expansion (MOD_SCOPE.md #7), which keeps editing the same World.biomeImage
    // Pixmap in the background while the player just stays on the overworld screen, day after day,
    // without ever re-entering. The corner minimap's Texture is a one-time snapshot, not a live view
    // of that Pixmap, so it silently went stale for as long as the player kept playing uninterrupted
    // - reported as "map details still being wiped out on the mini-map by the expansion creep."
    // Fixed below by re-snapshotting once per in-game day (cheap: one int comparison per frame,
    // real work only on the frame a new day actually starts) instead of only on enter().
    private int lastMiniMapRefreshDayCount = -1;

    private void refreshMiniMap() {
        if (miniMapTexture != null)
            miniMapTexture.dispose();
        miniMapTexture = new Texture(WorldSave.getCurrentSave().getWorld().getBiomeImage());
        if (miniMapToolTipTexture != null)
            miniMapToolTipTexture.dispose();
        if (miniMapToolTipPixmap != null)
            miniMapToolTipPixmap.dispose();
        miniMapToolTipPixmap = new Pixmap((int) (miniMap.getWidth() * 3), (int) (miniMap.getHeight() * 3), Pixmap.Format.RGBA8888);
        miniMapToolTipPixmap.drawPixmap(WorldSave.getCurrentSave().getWorld().getBiomeImage(), 0, 0, WorldSave.getCurrentSave().getWorld().getBiomeImage().getWidth(), WorldSave.getCurrentSave().getWorld().getBiomeImage().getHeight(), 0, 0, miniMapToolTipPixmap.getWidth(), miniMapToolTipPixmap.getHeight());
        miniMapToolTipTexture = new Texture(miniMapToolTipPixmap);
        miniMap.setDrawable(new TextureRegionDrawable(miniMapTexture));
        lastMiniMapRefreshDayCount = WorldSave.getCurrentSave().getWorld().getCurrentDay();
    }

    public void enter() {
        ui.fitToUICanvas();
        console.setBounds(0, GuiBase.isAndroid() ? getHeight() : 0, getWidth(), getHeight() / 2);
        updateKeys();
        refreshMiniMap();
        avatar.setDrawable(new TextureRegionDrawable(Current.player().avatar()));
        Deck deck = AdventurePlayer.current().getSelectedDeck();

        switch (GameScene.instance().getAdventurePlayerLocation(false, false)) {
            case "capital":
            case "town":
                if (MapStage.getInstance().isInMap()) {
                    int rep = TileMapScene.instance().getPointOfInterestChanges().getMapReputation();
                    String reputationText = TileMapScene.instance().rootPoint.getDisplayName() + "\n" + Forge.getLocalizer().getMessage("advReputation") + ": " + (rep > 0 ? "[GREEN]" : rep < 0 ? "[RED]" : "[WHITE]") + rep + "[/]";
                    if (fromWorldMap) {
                        // Round 567 (the user's log showed three "Orazca / Reputation: 6"): the town greeting is a banner,
                        // not news - shown, never logged.
                        addNotification(reputationText, false, false);
                        fromWorldMap = false;
                    }
                }
                break;
            case "dungeon":
            case "cave":
            case "sidebosseasy":
            case "sidebossmoderate":
            case "sidebosshard":
            case "castle":
                if (fromWorldMap) {
                    addNotification(TileMapScene.instance().rootPoint.getDisplayName());
                    fromWorldMap = false;
                }
                break;
            default:
                break;
        }

        if (deck == null || deck.isEmpty() || deck.getMain().toFlatList().size() < 30) {
            deckActor.setColor(Color.RED);
        } else {
            deckActor.setColor(menuActor.getColor());
        }
        updateBGM();
        //unequip and reequip abilities
        updateAbility();
        restorePlayerCollision();
        if (openMapActor != null) {
            boolean hasTarget = Current.player().getNavigationTarget() != null
                    || Current.player().getQuests().stream().anyMatch(adq -> adq.getTargetPOI() != null);
            openMapActor.setText("[%80]" + (hasTarget ? "[+GPS] " : "") + Forge.getLocalizer().getMessageorUseDefault("lblMap", "Map"));
            openMapActor.layout();
        }
        if (MapStage.getInstance().isInMap())
            updateBookmarkActor(MapStage.getInstance().getChanges().isBookmarked());
        updateEnemyCounter();
        avatarGroup.setZIndex(ui.getChildren().size);
        keepBannerOnTop(); // round 329
    }

    void updateKeys() {
        String keys = "";
        keys += AdventurePlayer.current().hasItem("Red Key") ? "[+RedKey]\n" : "[+Dot]\n";
        keys += AdventurePlayer.current().hasItem("Green Key") ? "[+GreenKey]\n" : "[+Dot]\n";
        keys += AdventurePlayer.current().hasItem("Blue Key") ? "[+BlueKey]\n" : "[+Dot]\n";
        keys += AdventurePlayer.current().hasItem("Black Key") ? "[+BlackKey]\n" : "[+Dot]\n";
        keys += AdventurePlayer.current().hasItem("White Key") ? "[+WhiteKey]\n" : "[+Dot]\n";
        keys += AdventurePlayer.current().hasItem("Strange Key") ? "[+StrangeKey]" : "[+Dot]";
        keyCollection.setText(keys);
    }

    /**
     * Round 791: inside a cave, dungeon or lair, while the plates show (Alt, R3 or the Units toggle), the top-left corner
     * says how long the place has on the map - "Fades in 12 days", "Leaves when cleared", "Fades when you leave". Read
     * four times a second: nothingLeftInPlace() walks the level's actors. The corner is clear inside a place in both
     * layouts - the minimap that holds it on the world map (hud_landscape/hud_portrait "map", 0-80) is hidden in maps,
     * the landscape bar starts at x=108 and the portrait bar is at the bottom.
     */
    private void updateFadeLabel() {
        boolean show = MapStage.getInstance().isInMap() && forge.adventure.util.TfrPlates.shown();
        if (show) {
            long now = System.currentTimeMillis();
            if (fadeShown == null || now - fadeReadAt > 250) {
                fadeReadAt = now;
                forge.adventure.pointofintrest.PointOfInterest root = TileMapScene.instance().rootPoint;
                String line = forge.adventure.util.TfrPlates.fadeLine(forge.adventure.util.DungeonRotation.fadeDays(root,
                        root != null && MapStage.getInstance().nothingLeftInPlace()));
                line = line == null ? "" : "[%100]" + line;
                if (!line.equals(fadeShown)) {
                    fadeShown = line;
                    fadeText.setText(line);
                    fadeText.pack();
                }
            }
            show = !fadeShown.isEmpty();
        } else {
            fadeShown = null;
        }
        fadeText.setVisible(show);
        fadeBack.setVisible(show);
        if (!show)
            return;
        // the plates' box round the band of letters (TfrPlates.BAND_LO/HI), 3 units from the corner
        float th = fadeText.getHeight(), lo = th * 0.42f, hi = th * 0.9f;
        float x = 5f, y = getHeight() - 4.5f - hi;
        // the landscape button bar starts at x=108 on the top row: a line long enough to reach it ("Fades when you
        // leave") goes under the bar instead (portrait's bar is at the bottom)
        if (Forge.isLandscapeMode() && menuActor.getY() > getHeight() / 2f && x + fadeText.getWidth() + 2f > menuActor.getX() - 1f)
            y = menuActor.getY() - 3.5f - hi;
        fadeText.setPosition(x, y);
        fadeBack.setBounds(x - 2f, y + lo - 1.5f, fadeText.getWidth() + 4f, hi - lo + 3f);
        fadeBack.toFront();
        fadeText.toFront();
    }

    public void updateEnemyCounter() {
        if (MapStage.getInstance().isInMap() && AdventureQuestController.instance().hasClearQuestActive()) {
            int remaining = MapStage.getInstance().getRemainingEnemyCount();
            enemyCounterText.setText(Forge.getLocalizer().getMessage("lblRemainingEnemies", String.valueOf(remaining)));
            enemyCounterText.setVisible(true);
            enemyCounterBackground.setVisible(true);

            float paddingX = 4f;
            float paddingY = 1.5f;
            float margin = 2f;
            float textWidth = enemyCounterText.getPrefWidth();
            float textHeight = Math.max(enemyCounterText.getPrefHeight(), 12f);
            float bgWidth = textWidth + paddingX * 2f;
            float bgHeight = textHeight + paddingY * 2f;

            float bgX = getWidth() - bgWidth - margin;
            float bgY = margin;

            enemyCounterBackground.setBounds(bgX, bgY, bgWidth, bgHeight);
            enemyCounterText.setBounds(bgX + paddingX, bgY + paddingY, textWidth, textHeight);
        } else {
            enemyCounterText.setVisible(false);
            enemyCounterBackground.setVisible(false);
        }
    }

    private void hideHiddenEnemyChevrons() {
        for (NavArrowActor chevron : hiddenEnemyChevrons) {
            chevron.setVisible(false);
        }
    }

    private NavArrowActor getChevronActor(int index) {
        while (hiddenEnemyChevrons.size <= index) {
            NavArrowActor chevron = new NavArrowActor();
            chevron.setTouchable(Touchable.disabled);
            chevron.setVisible(false);
            hiddenEnemyChevrons.add(chevron);
            addActor(chevron);
        }
        return hiddenEnemyChevrons.get(index);
    }

    private void positionChevron(NavArrowActor chevron, EnemySprite enemy, int index) {
        playerProjectedCoordinates.set(MapStage.getInstance().player.getX() + MapStage.getInstance().player.getWidth() * 0.5f,
                MapStage.getInstance().player.getY() + MapStage.getInstance().player.getHeight() * 0.5f, 0f);
        MapStage.getInstance().getCamera().project(playerProjectedCoordinates, 0f, 0f, Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        chevronStageCoordinates.set(playerProjectedCoordinates.x, playerProjectedCoordinates.y);
        screenToStageCoordinates(chevronStageCoordinates);

        chevronNavigation.set(enemy.pos()).sub(MapStage.getInstance().player.pos());
        if (chevronNavigation.isZero(0.01f)) {
            chevronNavigation.set(1f, 0f);
        } else {
            chevronNavigation.nor();
        }

        Vector2 side = new Vector2(-chevronNavigation.y, chevronNavigation.x);
        int lane = index / 2;
        float spread = (index % 2 == 0 ? 1f : -1f) * lane * 9f;
        float offsetFromPlayer = 18f;
        float pointerX = chevronStageCoordinates.x + chevronNavigation.x * offsetFromPlayer + side.x * spread;
        float pointerY = chevronStageCoordinates.y + chevronNavigation.y * offsetFromPlayer + side.y * spread;

        chevron.navTargetAngle = chevronNavigation.angleDeg();
        chevron.setPosition(pointerX, pointerY);
        chevron.setVisible(true);
    }

    private void updateHiddenEnemyChevrons() {
        if (!Config.instance().getSettingData().drawChevronsToHiddenEnemiesInClearQuest
                || hidden
                || !MapStage.getInstance().isInMap()
                || !AdventureQuestController.instance().hasClearQuestActive()
                || MapStage.getInstance().getRemainingEnemyCount() <= 0) {
            hideHiddenEnemyChevrons();
            return;
        }

        int chevronIndex = 0;
        for (EnemySprite enemy : MapStage.getInstance().enemies) {
            if (!enemy.hidden || enemy.getStage() == null || enemy.defeatDialog != null) {
                continue;
            }
            NavArrowActor chevron = getChevronActor(chevronIndex);
            positionChevron(chevron, enemy, chevronIndex);
            chevronIndex++;
        }

        while (chevronIndex < hiddenEnemyChevrons.size) {
            hiddenEnemyChevrons.get(chevronIndex++).setVisible(false);
        }
    }

    void clearAbility() {
        for (TextraButton button : abilityButtonMap) {
            button.remove();
        }
        abilityButtonMap.clear();
        for (RewardActor preview : abilityPreviews) {
            preview.removeTooltip();
        }
        abilityPreviews.clear();
    }

    void updateAbility() {
        clearAbility();
        for (ItemData worn : AdventurePlayer.current().getEquippedAbilities()) // round 340: Ability1, 2 and 3
            setAbilityButton(worn);
        float w = 45f;
        float x = getWidth() - w; // engine merge 12.16 (upstream #13269): the right edge at any UI Scaling (was 426 / 216)
        float y = Forge.isLandscapeMode() ? 10f : 60f;
        float h = 35f;
        // Round 160 (code review): round 158 hid these inside town maps in showHideMap(), but
        // HudScene.enter() calls this right after and rebuilt them visible - so the hiding never
        // showed. The rule lives here too now.
        boolean abilitiesUsable = !MapStage.getInstance().isInMap();
        for (TextraButton button : abilityButtonMap) {
            button.getColor().a = opacity;
            button.setSize(w, h);
            button.setPosition(x, y);
            y += h + 15f;
            button.setVisible(abilitiesUsable);
            addActor(button);
        }
    }

    void setAbilityButton(ItemData data) {
        if (data != null) {
            // Round 349: displayIconName - the Yin-Yang rune shows its dark half while the light half is out.
            TextraButton button = Controls.newTextButton("[%90][+" + data.displayIconName() + "][+Shards][BLACK]" + data.shardsNeeded, () -> {
                if (console.isVisible())
                    return;
                if (Forge.advFreezePlayerControls)
                    return;
                boolean isInPoi = MapStage.getInstance().isInMap();
                if (!(isInPoi && data.usableInPoi || !isInPoi && data.usableOnWorldMap))
                    return;
                if (data.shardsNeeded > Current.player().getShards())
                    return;
                Current.player().addShards(-data.shardsNeeded);
                ConsoleCommandInterpreter.getInstance().useItem(data); // round 331: a no-op use refunds the shards
                AdventureQuestController.instance().updateItemUsed(data);
            }, "menu");
            // upstream #12879: the item card on hover. Round 1049 merge: not on a plane with TFR's hover tips, whose
            // own tip on this button (TfrHudTips.ability below) would open over it
            if (!forge.adventure.util.TfrTips.enabled()) {
                RewardActor preview = new RewardActor(new Reward(data), false, null, false);
                preview.addTooltipTo(button);
                abilityPreviews.add(preview);
            }
            abilityButtonMap.add(button);
            forge.adventure.util.TfrHudTips.ability(button, data); // TFR round 993: its item's name and effect on hover
        }
    }

    public void updateBGM() {
        if (MapStage.getInstance().isInMap()) {
            switch (GameScene.instance().getAdventurePlayerLocation(false, false)) {
                case "capital":
                case "town":
                    changeBGM(MusicPlaylist.TOWN);
                    break;
                case "dungeon":
                case "cave":
                case "sidebosseasy":
                case "sidebossmoderate":
                case "sidebosshard":
                    changeBGM(MusicPlaylist.CAVE);
                    break;
                case "castle":
                    changeBGM(MusicPlaylist.CASTLE);
                    break;
                default:
                    break;
            }
        }
        else
            switch (GameScene.instance().getAdventurePlayerLocation(false, false)) {
                case "green":
                    changeBGM(MusicPlaylist.GREEN);
                    break;
                case "red":
                    changeBGM(MusicPlaylist.RED);
                    break;
                case "blue":
                    changeBGM(MusicPlaylist.BLUE);
                    break;
                case "black":
                    changeBGM(MusicPlaylist.BLACK);
                    break;
                case "white":
                    changeBGM(MusicPlaylist.WHITE);
                    break;
                case "waste":
                    changeBGM(MusicPlaylist.COLORLESS);
                    break;
                default:
                    break;
            }
    }

    private static final EnumSet<MusicPlaylist> PLAYLIST_OVERWORLD = EnumSet.of(MusicPlaylist.WHITE, MusicPlaylist.BLUE, MusicPlaylist.BLACK, MusicPlaylist.RED, MusicPlaylist.GREEN, MusicPlaylist.COLORLESS);

    void changeBGM(MusicPlaylist playlist) {
        MusicPlaylist currentPlaylist = SoundSystem.instance.getCurrentPlaylist();
        if (playlist == currentPlaylist) {
            return;
        }
        //If we're going from an interior to an exterior or vice versa, skip the fade out.
        if(PLAYLIST_OVERWORLD.contains(playlist) != PLAYLIST_OVERWORLD.contains(currentPlaylist)) {
            if(SoundSystem.instance.getShelvedPlaylist() == playlist)
                fadeTransition = 0.2f; // Resuming from the middle - do a little bit of fade in to reduce the abruptness.
            else
                fadeTransition = 1f; // Playing from the start, no fade needed.
            SoundSystem.instance.setBackgroundMusic(playlist, true);
            fadeAudio(fadeTransition * fadeDialog);
            targetPlaylist = null;
        }
        else //Otherwise, fade from one to the other.
            targetPlaylist = playlist;
    }

    //Fade for transitioning between playlists.
    MusicPlaylist targetPlaylist = null;
    float fadeTransition = 1f;

    //Fade for dimming background music while a character with dialog is talking.
    float fadeDialog = 1f;
    float targetFadeDialog = 1f;

    public void fadeAudio(float value) {
        SoundSystem.instance.fadeModifier(value);
    }

    @Override
    public void act(float delta) {
        super.act(delta);

        updateBGM();

        updateAudioFades(delta);

        boolean onOverworld = !MapStage.getInstance().isInMap();
        if (!onOverworld && escapeLocked() != escapeLockShown) // round 724: a chase started or ended
            refreshEscapeButtons();
        forge.adventure.util.TfrAchievements.primeTrophyArt(); // round 729: once per load, the trophies' card images
        // Round 727: a TFR achievement's "Achievement Earned" dialog waits for a free moment on the map or the world - no
        // dialog open (it would replace that dialog's content), the player in control, no console.
        if (forge.adventure.util.TfrAchievements.hasPendingPopup() && !dialogOnlyInput && !console.isVisible()
                && !Forge.advFreezePlayerControls) {
            Scene scene = Forge.getCurrentScene();
            GameStage stage = onOverworld ? WorldStage.getInstance() : MapStage.getInstance();
            if ((scene instanceof forge.adventure.scene.GameScene || scene instanceof forge.adventure.scene.TileMapScene)
                    && !stage.isDialogOnlyInput() && !stage.isPaused())
                forge.adventure.util.TfrAchievements.showPendingPopup(stage);
        }
        boolean showWaitToggle = onOverworld && WorldSave.getCurrentSave().getWorld().isDayNightCycleEnabled();
        waitCheckBox.setVisible(showWaitToggle);
        speedCheckBox.setVisible(showWaitToggle);
        // Keep the boxes in sync when WorldStage changes either flag itself - it clears the wait
        // when the player moves, and clears both on load (round 188).
        // setProgrammaticChangeEvents avoids re-triggering our own ChangeListener.
        syncCheckBox(waitCheckBox, WorldStage.getInstance().isWaitingForTime());
        // Round 188: the speed box was never synced, only written. GameHUD is a singleton too, so
        // its tick survived the load that reset the flag and the box stayed ticked over a clock
        // running at normal speed - the display disagreeing with the game either way is the bug.
        syncCheckBox(speedCheckBox, WorldStage.getInstance().isFastTimeEnabled());
        // TFR round 992: the multiplier beside the box while it is ticked.
        speedTag.setVisible(showWaitToggle && speedCheckBox.isChecked() && forge.adventure.util.TfrLabels.on());
        if (speedTag.isVisible())
            speedTag.setPosition(speedCheckBox.getX() + speedCheckBox.getPrefWidth() + 3,
                    speedCheckBox.getY() + (speedCheckBox.getHeight() - speedTag.getHeight()) / 2);
    }

    /** Show {@code value} without firing the box's own ChangeListener back at WorldStage. */
    private static void syncCheckBox(CheckBox box, boolean value) {
        if (box.isChecked() == value)
            return;
        box.setProgrammaticChangeEvents(false);
        box.setChecked(value);
        box.setProgrammaticChangeEvents(true);
    }

    private void updateAudioFades(float delta) {
        boolean fadeChanged = false;

        //If the targetPlaylist is set, we'll fade out the BGM, switch over, and fade back in.
        if (targetPlaylist != null) {
            fadeTransition -= delta * 1.5f;
            if (fadeTransition < -0.3) {
                SoundSystem.instance.setBackgroundMusic(targetPlaylist, true);
                targetPlaylist = null;
            }
            fadeChanged = true;
        }
        else if(fadeTransition < 1f) {
            fadeTransition = Math.min(1f, Math.max(fadeTransition + delta * 1.5f, 0.2f));
            fadeChanged = true;
        }

        if (fadeDialog < targetFadeDialog) {
            fadeDialog = Math.min(fadeDialog + delta * 0.5f, targetFadeDialog);
            fadeChanged = true;
        } else if (fadeDialog > targetFadeDialog) {
            fadeDialog = Math.max(fadeDialog - delta * 0.5f, targetFadeDialog);
            fadeChanged = true;
        }
        if(fadeChanged) {
            fadeAudio(Math.max(0f, fadeTransition) * fadeDialog);
        }
    }

    public void fadeIn() {
        targetFadeDialog = 1f;
    }

    public void fadeOut() {
        targetFadeDialog = 0.1f;
    }

    private void openDeck() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        Forge.switchScene(DeckSelectScene.instance());
    }

    private void openInventory() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        WorldSave.requestPreview();
        Forge.switchScene(InventoryScene.instance());
    }

    private void exitToWorldMap() {
        if (console.isVisible())
            return;
        if (!MapStage.getInstance().isInMap()) //prevent showing this dialog to WorldMap
            return;
        if (Forge.advFreezePlayerControls)
            return;
        if (MapStage.getInstance().refusedForPendingResult("the exit to the world map")) // round 971 (Fable P2-9)
            return;
        if (escapeBlocked("exit")) // round 724
            return;
        dialog.getButtonTable().clear();
        dialog.getContentTable().clear();
        dialog.clearListeners();
        TextraButton YES = Controls.newTextButton(Forge.getLocalizer().getMessage("lblYes"), this::exitDungeonCallback);
        TextraButton NO = Controls.newTextButton(Forge.getLocalizer().getMessage("lblNo"), this::hideDialog);
        TypingLabel L = Controls.newTypingLabel(Forge.getLocalizer().getMessageorUseDefault("lblExitToWoldMap", "Exit to the World Map?"));
        L.setWrap(true);
        L.skipToTheEnd();
        dialog.getButtonTable().add(YES).width(60f);
        dialog.getButtonTable().add(NO).width(60f);
        dialog.getContentTable().add(L).width(120f);
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    private void bookmark() {
        if (console.isVisible())
            return;
        if (!MapStage.getInstance().isInMap())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        if (escapeBlocked("bookmark")) // round 724
            return;
        if (MapStage.getInstance().isInMap()) {
            if (MapStage.getInstance().getChanges().isBookmarked()) {
                MapStage.getInstance().getChanges().setIsBookmarked(false);
                PointOfInterestMapSprite mapSprite = WorldStage.getInstance().getMapSprite(GameScene.instance().getMapPOI());
                if (mapSprite != null) {
                    MapStage.getInstance().getChanges().save();
                    mapSprite.setBookmarked(false, mapSprite.getPointOfInterest());
                    updateBookmarkActor(false);
                }
            } else {
                MapStage.getInstance().getChanges().setIsBookmarked(true);
                PointOfInterestMapSprite mapSprite = WorldStage.getInstance().getMapSprite(GameScene.instance().getMapPOI());
                if (mapSprite != null) {
                    MapStage.getInstance().getChanges().save();
                    mapSprite.setBookmarked(true, mapSprite.getPointOfInterest());
                    updateBookmarkActor(true);
                }
            }
        }
    }

    private void updateBookmarkActor(boolean value) {
        if (bookmarkActor == null)
            return;
        bookmarkActor.setText(escapeLocked() ? ESCAPE_LOCKED_TEXT : "[%120][+" + (value ? "Bookmark" : "Unmark") + "]");
    }

    // Round 724 (the user: "grey out the F4/exit button where escape is blocked and show a short message if pressed"):
    // a map with preventEscape (the story maps, Tibalt's floor) ignored F4, L2, the exit button and the bookmark button
    // without a word while both buttons looked usable. Now the two icons show the HUD's disabled cross there (the world
    // map's look), and a press says why. A grey tint was tried first: in a map the HUD is translucent (40%) and the
    // grey icon was all but invisible over bright ground. The buttons stay enabled - a disabled one swallows the click
    // (UIActor.onButtonPress), and the press is what shows the notice. The notice is held back for ESCAPE_NOTICE_GAP
    // so repeated presses do not stack banners.
    // Round 725 (the user: "even the story dungeons you can now use F4 if you're not being chased"): TFR's own maps no
    // longer carry preventEscape - each had a walk-out route, and F4 leaves by the same exitDungeon() - so in TFR the
    // chase below is the only lock. The preventEscape branch stays for other planes' maps that still set it.
    private static final String ESCAPE_LOCKED_TEXT = "\u2613";
    private static final long ESCAPE_NOTICE_GAP = 6000L;
    private long escapeNoticeAt;

    // The same cross while an enemy of the map chases the player (MapStage.getChasingEnemy()); act() repaints the two
    // icons the frame a chase starts or ends.
    private boolean escapeLockShown;

    private static boolean escapeLocked() {
        MapStage map = MapStage.getInstance();
        return map.isInMap() && (!map.canEscape() || map.getChasingEnemy() != null);
    }

    /** Round 724: MapStage.loadMap() calls this once it has read the map's preventEscape; act() when a chase starts or ends. */
    public void refreshEscapeButtons() {
        if (!MapStage.getInstance().isInMap())
            return;
        escapeLockShown = escapeLocked();
        setDisabled(exitToWorldMapActor, false, escapeLockShown ? ESCAPE_LOCKED_TEXT : "[%120][+ExitToWorldMap]", "\u2613");
        updateBookmarkActor(MapStage.getInstance().getChanges().isBookmarked());
    }

    /** True, with the banner and a log line, when the map does not let the player leave or bookmark right now. */
    private boolean escapeBlocked(String button) {
        MapStage map = MapStage.getInstance();
        String message;
        if (!map.canEscape()) {
            System.out.println("[TFR-Escape] blocked in " + map.getLoadedMapName() + " (" + button + ")");
            message = "There is no slipping away from here - find the way out.";
        } else {
            EnemySprite chasing = map.getChasingEnemy();
            if (chasing == null)
                return false;
            System.out.println("[TFR-Escape] blocked: " + chasing.getName() + " #" + chasing.getId() + " chasing in "
                    + map.getLoadedMapName() + " (" + button + ")");
            message = "You can't slip away while " + chasing.getDisplayName() + " is on your heels.";
        }
        long now = com.badlogic.gdx.utils.TimeUtils.millis();
        if (now - escapeNoticeAt >= ESCAPE_NOTICE_GAP) {
            escapeNoticeAt = now;
            addNotification(message, false, false);
        }
        return true;
    }

    private void exitDungeonCallback() {
        MapStage.getInstance().onBeginLeavingDungeon();
        hideDialog(true);
    }

    private void hideDialog() {
        hideDialog(false);
    }

    private void menu() {
        if (console.isVisible())
            return;
        if (Forge.advFreezePlayerControls)
            return;
        gameStage.openMenu();
    }

    private void setDisabled(Actor actor, boolean value, String enabled, String disabled) {
        if (actor instanceof TextraButton) {
            ((TextraButton) actor).setDisabled(value);
            ((TextraButton) actor).setText(((TextraButton) actor).isDisabled() ? disabled : enabled);
        }
    }

    private void setAlpha(Actor actor, boolean visible) {
        if (actor != null) {
            if (visible)
                actor.addAction(Actions.alpha(1f, 0.5f));
            else
                actor.addAction(Actions.alpha(actor == mapGroup ? 0f : 0.4f, 0.5f));
        }
    }

    public void showHideMap(boolean visible) {
        transluscent = !visible;
        setAlpha(mapGroup, visible);
        mapGroup.setVisible(visible);
        // under the minimap, or up in its empty corner inside a location
        openMapActor.setY((visible ? miniMap.getY() : miniMap.getTop()) - openMapActor.getHeight());
        setAlpha(hudGroup, visible);
        setAlpha(menuGroup, visible);
        setAlpha(avatarGroup, visible);

        setDisabled(exitToWorldMapActor, !MapStage.getInstance().isInMap(), "[%120][+ExitToWorldMap]", "\u2613");
        setDisabled(bookmarkActor, !MapStage.getInstance().isInMap(), "[%120][+Bookmark]", "\u2613");
        worldStandingsActor.setVisible((isTerritoryControlEnabled() || ColorReputation.isEnabled()) && !MapStage.getInstance().isInMap());

        // Round 158 (user: "When in a town, hide the item slot holding the torch... you can't use
        // it there"). Ability items are world-map actions - a Torch widens overworld vision, a rune
        // teleports - and none of them do anything inside a town map, so the buttons only advertise
        // something that cannot be pressed. Hidden outright rather than greyed: the slot is empty
        // of meaning in town, not merely unavailable.
        boolean abilitiesUsable = !MapStage.getInstance().isInMap();
        for (TextraButton button : abilityButtonMap) {
            button.setVisible(visible && abilitiesUsable);
            setAlpha(button, visible && abilitiesUsable);
        }
        opacity = visible ? 1f : 0.4f;
    }

    public void setHUDOpacity(boolean translucent) {
        if (translucent) {
            if (!MapStage.getInstance().isInMap())
                return; //WorldStage opacity issue
            setAlpha(hudGroup, false);
            setAlpha(menuGroup, false);
            setAlpha(avatarGroup, false);
            for (TextraButton button : abilityButtonMap) {
                setAlpha(button, false);
            }
            transluscent = true;
        } else {
            setAlpha(hudGroup, true);
            setAlpha(menuGroup, true);
            setAlpha(avatarGroup, true);
            for (TextraButton button : abilityButtonMap) {
                setAlpha(button, true);
            }
            transluscent = false;
        }
    }

    /** Round 989 (TfrHud): the HUD is in its hidden view (a double tap on the avatar). */
    public boolean isHudHidden() {
        return hidden;
    }

    public void showHideHUD(boolean hide) {
        if (hide) {
            hudGroup.addAction(Actions.fadeOut(0.5f));
            menuGroup.addAction(Actions.fadeOut(0.5f));
            if (!MapStage.getInstance().isInMap()) {
                mapGroup.addAction(Actions.fadeOut(0.5f));
                mapGroup.addAction(Actions.visible(false));
            }
            if (MapStage.getInstance().isInMap())
                avatarGroup.addAction(Actions.alpha(0.4f, 0.5f));
            hidden = true;
        } else {
            float alpha = MapStage.getInstance().isInMap() ? 0.4f : 1f;
            avatarGroup.addAction(Actions.alpha(alpha, 0.5f));
            hudGroup.addAction(Actions.alpha(alpha, 0.5f));
            menuGroup.addAction(Actions.alpha(alpha, 0.5f));
            if (!MapStage.getInstance().isInMap()) {
                mapGroup.addAction(Actions.fadeIn(0.5f));
                mapGroup.addAction(Actions.visible(true));
            }
            hidden = false;
        }
    }

    void toggleConsole() {
        console.toggle();
        if (console.isVisible()) {
            clearAbility();
            console.setZIndex(ui.getChildren().size);
        } else {
            updateAbility();
        }
    }

    @Override
    public boolean keyUp(int keycode) {
        ui.pressUp(keycode);
        if (keycode == backClosedDialog) { // round 491: that press closed a dialog - its release opens no menu
            backClosedDialog = -1;
            return super.keyUp(keycode);
        }

        Button pressedButton = ui.buttonPressed(keycode);
        if (pressedButton != null) {
            pressedButton.fire(eventTouchUp);
        }

        return super.keyUp(keycode);
    }

    @Override
    public boolean keyDown(int keycode) {
        if (dialogOnlyInput) {
            return dialogInput(keycode);
        }
        // Round 491: a town's or the world's own dialog (a building's window, a gate, a notice) closes on Esc / Back
        // through its closing button, instead of the HUD's Esc-bound menu button opening over it.
        if (KeyBinding.Back.isPressed(keycode) && closeDialogOnBack(keycode))
            return true;
        ui.pressDown(keycode);
        if (keycode == Input.Keys.F9 || keycode == Input.Keys.F10) {
            toggleConsole();
            return true;
        }
        if (KeyBinding.Back.isPressed(keycode)) {
            if (console.isVisible()) {
                toggleConsole();
                return true;
            }
        }
        if (console.isVisible())
            return true;
        Button pressedButton = ui.buttonPressed(keycode);
        if (pressedButton != null) {
            pressedButton.fire(eventTouchDown);
        }
        return super.keyDown(keycode);
    }

    /**
     * Round 516 (code review of round 491): Esc / Back on an open dialog - the HUD's own first, then the town's or the
     * world's - presses its closing button (Controls.pressDialogClose). HudScene calls this BEFORE it hands a key to
     * MapStage.dialogInput, which takes every key while a town dialog, or a HUD dialog (hudIsShowingDialog), is up and
     * only knows Up/Down/Use - so round 491's close never ran in a town or on the HUD's own dialogs. True while a dialog
     * is open: one with no closing button (a story choice) keeps the key, so the Esc-bound menu never opens over it.
     */
    public boolean closeDialogOnBack(int keycode) {
        if (console.isVisible())
            return false;
        com.badlogic.gdx.scenes.scene2d.ui.Dialog open = null;
        if (dialogOnlyInput) {
            open = dialog;
        } else {
            GameStage shown = MapStage.getInstance().isInMap() ? MapStage.getInstance() : WorldStage.getInstance();
            if (shown.isDialogOnlyInput())
                open = shown.getDialog();
        }
        if (open == null)
            return false;
        forge.adventure.util.Controls.pressDialogClose(open);
        backClosedDialog = keycode; // its release must not fire the Esc-bound menu button
        return true;
    }

    /** Round 516: a release HudScene kept for a dialog (a closed window reopened its parent) still clears the marker. */
    public void releaseBack(int keycode) {
        if (keycode == backClosedDialog)
            backClosedDialog = -1;
    }

    private boolean dialogInput(int keycode) {
        if (dialogOnlyInput) {
            if (KeyBinding.Up.isPressed(keycode)) {
                selectPreviousDialogButton();
            }
            if (KeyBinding.Down.isPressed(keycode)) {
                selectNextDialogButton();
            }
            if (KeyBinding.Use.isPressed(keycode)) {
                performTouch(this.getKeyboardFocus());
            }
            if (KeyBinding.Back.isPressed(keycode) // round 491: the HUD's own dialogs close on Esc too
                    && forge.adventure.util.Controls.pressDialogClose(dialog))
                backClosedDialog = keycode;
        }
        return true;
    }

    private void performTouch(Actor actor) {
        if (actor == null)
            return;
        actor.fire(eventTouchDown);
        Timer.schedule(new Timer.Task() {
            @Override
            public void run() {
                actor.fire(eventTouchUp);
            }
        }, 0.10f);
    }

    public void setDebug(boolean b) {
        debugMap = b;
    }

    public boolean isDebugMap() {
        return debugMap;
    }

    public void playerIdle() {
        if (MapStage.getInstance().isInMap()) {
            MapStage.getInstance().startPause(1f);
            MapStage.getInstance().getPlayerSprite().stop();
        } else {
            WorldStage.getInstance().startPause(1f);
            WorldStage.getInstance().getPlayerSprite().stop();
        }
    }

    private void showDialog() {
        playerIdle();
        dialogButtonMap.clear();
        for (int i = 0; i < dialog.getButtonTable().getCells().size; i++) {
            dialogButtonMap.add((TextraButton) dialog.getButtonTable().getCells().get(i).getActor());
        }
        dialog.show(this, Actions.show());
        dialog.setPosition((this.getWidth() - dialog.getWidth()) / 2, (this.getHeight() - dialog.getHeight()) / 2);
        dialogOnlyInput = true;
        gameStage.hudIsShowingDialog(true);
        MapStage.getInstance().hudIsShowingDialog(true);
        if (Forge.hasExternalInput() && !dialogButtonMap.isEmpty())
            this.setKeyboardFocus(dialogButtonMap.first());
    }

    private void hideDialog(boolean exitDungeon) {
        //move exit dungeon code here to ensure the hide animation is finished before exiting to worldmap
        dialog.hide(Actions.sequence(Actions.sizeTo(dialog.getOriginX(), dialog.getOriginY(), 0.3f), Actions.hide(), new Action() {
            @Override
            public boolean act(float v) {
                if (exitDungeon) {
                    MapStage.getInstance().exitDungeon(false, false);
                    setDisabled(exitToWorldMapActor, true, "[%120][+ExitToWorldMap]", "\u2613");
                    setDisabled(bookmarkActor, true, "[%120][+Bookmark]", "\u2613");
                }
                return true;
            }
        }));

        dialogOnlyInput = false;
        gameStage.hudIsShowingDialog(false);
        MapStage.getInstance().hudIsShowingDialog(false);
    }

    private void selectNextDialogButton() {
        if (dialogButtonMap.size < 2)
            return;
        if (!(this.getKeyboardFocus() instanceof Button)) {
            this.setKeyboardFocus(dialogButtonMap.first());
            return;
        }
        for (int i = 0; i < dialogButtonMap.size; i++) {
            if (this.getKeyboardFocus() == dialogButtonMap.get(i)) {
                i += 1;
                i %= dialogButtonMap.size;
                this.setKeyboardFocus(dialogButtonMap.get(i));
                return;
            }
        }
    }

    private void selectPreviousDialogButton() {
        if (dialogButtonMap.size < 2)
            return;
        if (!(this.getKeyboardFocus() instanceof Button)) {
            this.setKeyboardFocus(dialogButtonMap.first());
            return;
        }
        for (int i = 0; i < dialogButtonMap.size; i++) {
            if (this.getKeyboardFocus() == dialogButtonMap.get(i)) {
                i -= 1;
                if (i < 0)
                    i = dialogButtonMap.size - 1;
                this.setKeyboardFocus(dialogButtonMap.get(i));
                return;
            }
        }
    }

    class ConsoleToggleListener extends ActorGestureListener {
        public ConsoleToggleListener() {
            getGestureDetector().setLongPressSeconds(0.6f);
        }

        @Override
        public boolean longPress(Actor actor, float x, float y) {
            if (GuiBase.isAndroid())
                toggleConsole();
            return super.longPress(actor, x, y);
        }

        @Override
        public void tap(InputEvent event, float x, float y, int count, int button) {
            if (console.isVisible())
                return;
            if (count > 1 && button == 0)
                showHideHUD(!hidden);
            else if (button == 0)
                setHUDOpacity(!transluscent);
            super.tap(event, x, y, count, button);
        }
    }

    void flicker(CharacterSprite sprite) {
        if (sprite.getCollisionHeight() == 0f) {
            SequenceAction flicker = new SequenceAction(Actions.fadeOut(0.25f), Actions.fadeIn(0.25f), Actions.fadeOut(0.25f), Actions.fadeIn(0.25f), new Action() {
                @Override
                public boolean act(float v) {
                    Timer.schedule(new Timer.Task() {
                        @Override
                        public void run() {
                            sprite.resetCollisionHeight();
                        }
                    }, 0.5f);
                    return true;
                }
            });
            sprite.addAction(flicker);
        }
    }

    void restorePlayerCollision() {
        flicker(MapStage.getInstance().getPlayerSprite());
        flicker(WorldStage.getInstance().getPlayerSprite());
    }

    public void addNotification(String text) {
        addNotification(text, false);
    }

    /** Round 915: a banner the notice log does not keep (JournalScene.altClick). */
    public void showBanner(String text) {
        addNotification(text, false, false);
    }

    /** Round 915: a dialog of the HUD's own, or the console, has the input (JournalScene.altClick). */
    public boolean holdsInput() {
        return dialogOnlyInput || console.isVisible();
    }

    /**
     * authoredMarkup=true is the opt-in escape hatch from the tint-BLACK rule below, for messages
     * whose text is FULLY authored by the caller (no quest payloads, no player-named content with
     * tokens): the label is tinted WHITE so inline color tags work, and the caller MUST therefore
     * open with a color tag (e.g. "[BLACK]...") because untagged glyphs would render white on the
     * paper background. The global white-tint variant of this was tried and reverted (see the
     * comment in the body) - per-message opt-in exists precisely so ordinary notifications keep
     * the safe black tint.
     */
    public void addNotification(String text, boolean authored) {
        addNotification(text, authored, true);
    }

    /** Round 567: {@code log} false shows the banner without adding it to the notice log (the town greeting). */
    private void addNotification(String text, boolean authored, boolean log) {
        String[] notice = normalizeNotice(text, authored);
        forge.adventure.agent.AgentBridge.noteNotification(notice[0]); // round 161: the agent reads these too
        if (log)
            logNotice(notice);
        noticeQueue.add(notice);
        if (!noticeShowing)
            showNextNotices();
    }

    /** Round 549 (Dove on Discord: "They get backed up so far with all the EXP gain notifications ... didn't show the
     *  EXP"): a notice for the log only - no banner. The Power gains go here. */
    public void logNotification(String text, boolean authored) {
        String[] notice = normalizeNotice(text, authored);
        forge.adventure.agent.AgentBridge.noteNotification(notice[0]);
        logNotice(notice);
    }

    /** Round 713 (the user: "stop Power lines crowding the 20 slots"): a Power gain for the log only, kept apart from
     *  the NOTICE_LOG_SIZE count - the newest POWER_LOG_SIZE of them stay, in time order among the rest. */
    public void logPowerNotification(String text) {
        String[] notice = normalizeNotice(text, true);
        forge.adventure.agent.AgentBridge.noteNotification(notice[0]);
        logNotice(new String[]{notice[0], notice[1] + POWER_KIND});
    }

    // Round 549 (Dove: "They get backed up so far ... Would be nice if they cycled faster, showed more then one of a time";
    // the user: "I'd be 2 or 3 caves/POI down then get them from the ones I visited a while ago ... speed up when the
    // notices show up so they feel more timely"). Every notice was a 15-second action on the pane - 2 s in, 10 s held, 3 s
    // out - queued after the one before, so ten notices took two and a half minutes. Now our own queue: a banner slides in
    // in 0.4 s, holds NOTICE_HOLD alone or NOTICE_HOLD_BUSY while more wait, fades in 0.6 s, and takes up to
    // NOTICES_AT_ONCE waiting notices of the same tint in one go.
    private static final float NOTICE_IN = 0.4f, NOTICE_HOLD = 5f, NOTICE_HOLD_BUSY = 2.5f, NOTICE_OUT = 0.6f;
    private static final int NOTICES_AT_ONCE = 3;
    private static final int NOTICE_LOG_SIZE = 20;
    // Round 713: Power gains are kept apart from the 20 (logPowerNotification) - their own newest 10, marked by this
    // suffix on the entry's tint ("wp"), so round 711's saved entries (text, tint, day) read unchanged.
    private static final int POWER_LOG_SIZE = 10;
    private static final String POWER_KIND = "p";
    private static final int NOTICE_LOG_VISIBLE = 6; // round 567: entries shown before the log scrolls
    private static final float LOG_BUTTON_W = 26f;
    /** Round 719: the Units button - "Units" is two letters longer than "Log". */
    private static final float PLATES_BUTTON_W = 32f;
    private final java.util.ArrayDeque<String[]> noticeQueue = new java.util.ArrayDeque<>(); // {text, "w" | "b"}
    private final java.util.ArrayDeque<String[]> noticeLog = new java.util.ArrayDeque<>(); // {text, tint, day}, newest first
    private boolean noticeShowing;

    /** A banner's text with its colors taken out: [#hex] and named color tags become [BLACK], [WHITE] (icons) stays. */
    static String plainInk(String text) {
        if (text == null)
            return null;
        return text.replaceAll("\\[#[0-9A-Fa-f]{3,8}\\]", "[BLACK]")
                .replaceAll("\\[(?!WHITE\\]|BLACK\\])[A-Z][A-Z_]*\\]", "[BLACK]");
    }

    private void logNotice(String[] notice) {
        int day = WorldSave.getCurrentSave() != null && WorldSave.getCurrentSave().getWorld() != null
                ? WorldSave.getCurrentSave().getWorld().getCurrentDay() : 0;
        noticeLog.addFirst(new String[]{notice[0], notice[1], String.valueOf(day)});
        trimNoticeLog();
    }

    private static boolean isPowerEntry(String[] entry) {
        return entry[1].endsWith(POWER_KIND);
    }

    /** Round 713: the oldest entries past each kind's own cap go - NOTICE_LOG_SIZE notices, POWER_LOG_SIZE Power gains. */
    private void trimNoticeLog() {
        int notices = 0, power = 0;
        for (java.util.Iterator<String[]> it = noticeLog.iterator(); it.hasNext(); ) { // newest first
            String[] entry = it.next();
            if (isPowerEntry(entry) ? ++power > POWER_LOG_SIZE : ++notices > NOTICE_LOG_SIZE)
                it.remove();
        }
    }

    // Round 711 (the user: "the log did not record my reputation gain, dungeon clean-out. I'm not sure if it recorded my
    // Tournament win"): both had posted, but the log lived in memory only - every load (WorldStage.load ->
    // clearNotifications) and every restart emptied it. It travels in the save now, as WorldStage's "noticeLog" key:
    // three strings per entry (text, tint, day), newest first. A save without the key loads with an empty log.

    /** The log as WorldStage.save() stores it: text, tint, day for each entry, newest first. */
    public java.util.ArrayList<String> exportNoticeLog() {
        java.util.ArrayList<String> flat = new java.util.ArrayList<>();
        for (String[] entry : noticeLog)
            java.util.Collections.addAll(flat, entry[0], entry[1], entry[2]);
        return flat;
    }

    /** WorldStage.load(): the saved log back, after clearNotifications(); null (an older save) leaves it empty. */
    public void restoreNoticeLog(java.util.List<String> flat) {
        noticeLog.clear();
        if (flat != null)
            for (int i = 0; i + 2 < flat.size(); i += 3)
                noticeLog.addLast(new String[]{flat.get(i), flat.get(i + 1), flat.get(i + 2)});
        trimNoticeLog();
        System.out.println("[TFR-Notices] log restored from the save - " + noticeLog.size() + " entr"
                + (noticeLog.size() == 1 ? "y" : "ies"));
    }

    /** Round 711: a town's reputation change for the log only, no banner - the gains that said nothing before (a quest's
     *  or a dialog's reward, a beaten attacker of the player's town). {@code why} may be empty. */
    public void logReputation(String poiId, int delta, int now, String why) {
        if (delta == 0)
            return;
        String town = forge.adventure.util.DungeonSources.displayNameOf(poiId);
        String line = (town == null ? "Local" : town) + " " + (delta > 0 ? "+" : "") + delta + " "
                + forge.adventure.util.ResourceGlyphs.reputation() + " (now " + now + ")"
                + (why == null || why.isEmpty() ? "." : " - " + why + ".");
        System.out.println("[TFR-Notices] reputation: " + line.replace("[+Reputation]", "reputation"));
        logNotification(line, false);
    }

    /** The next banner: the oldest waiting notice and up to NOTICES_AT_ONCE - 1 more of the same tint behind it. */
    private void showNextNotices() {
        String[] first = noticeQueue.poll();
        if (first == null) {
            noticeShowing = false;
            return;
        }
        noticeShowing = true;
        StringBuilder text = new StringBuilder(first[0]);
        int count = 1;
        while (count < NOTICES_AT_ONCE && !noticeQueue.isEmpty() && noticeQueue.peek()[1].equals(first[1])) {
            text.append("\n[ ]").append(noticeQueue.poll()[0]); // [ ] - each notice starts from plain formatting
            count++;
        }
        final boolean whiteTint = "w".equals(first[1]);
        // Round 635 (the user: "Let's not color code the popups, just the log"): the banner reads in plain ink - every
        // color tag becomes [BLACK]; [WHITE] stays, as it only ever frames an icon glyph ([WHITE][+Gold][BLACK]). The
        // notice log keeps the colors (round 594's town tints and the rest).
        final String shown = whiteTint ? plainInk(text.toString()) : text.toString();
        System.out.println("[TFR-Notices] banner of " + count + " notice" + (count == 1 ? "" : "s") + ", " + noticeQueue.size()
                + " waiting");
        Action preconfigureNotification = new Action() {
            @Override
            public boolean act(float delta) {
                keepBannerOnTop(); // round 329
                notificationText.setWrap(false);
                notificationText.setText(shown);
                notificationText.setColor(whiteTint ? Color.WHITE : Color.BLACK);
                notificationText.setWidth(Math.min(notificationText.getPrefWidth(), Forge.isLandscapeMode() ? getWidth() * 0.25f : gamehud.getX() - 20)); // round 978: upstream #12678, the portrait banner stops short of the HUD panel
                notificationText.setWrap(true);
                notificationText.layout();
                notificationPane.setSize(notificationText.getWidth() + 10, notificationText.getPrefHeight() + 20);
                notificationPane.setPosition(5, Forge.isLandscapeMode() ? -notificationPane.getHeight() : getHeight());
                notificationPane.getColor().a = 1f;
                notificationPane.layout();
                notificationText.layout();
                return true;
            }
        };
        Action hold = new Action() { // held until NOTICE_HOLD, or NOTICE_HOLD_BUSY once another notice waits
            private float elapsed;

            @Override
            public boolean act(float delta) {
                elapsed += delta;
                return elapsed >= (noticeQueue.isEmpty() ? NOTICE_HOLD : NOTICE_HOLD_BUSY);
            }
        };
        Action slideIn = Forge.isLandscapeMode()
                ? Actions.moveTo(5, noticeLogButton.getY() + noticeLogButton.getHeight() + 2, NOTICE_IN)
                : Actions.moveToAligned(5, getHeight(), Align.topLeft, NOTICE_IN);
        notificationPane.clearActions();
        notificationPane.addAction(Actions.sequence(preconfigureNotification, slideIn, hold,
                Actions.alpha(0f, NOTICE_OUT), Actions.sizeTo(0, 0), Actions.run(this::showNextNotices)));
    }

    /** Round 868: a notice's day as the HUD clock shows it - "W1 D3" for day 10 - not the absolute day number. */
    private static String logDayLabel(String day) {
        try {
            int d = Integer.parseInt(day);
            return "W" + forge.adventure.world.World.weekOf(d) + " D" + (Math.floorMod(d - 1, 7) + 1);
        } catch (NumberFormatException e) {
            return "Day " + day;
        }
    }

    /** Round 549: the Log button - the last NOTICE_LOG_SIZE notices, newest first, each with its day, on the banners'
     *  own paper so they read as they did. */
    private void openNoticeLog() {
        if (console.isVisible())
            return;
        GameStage stage = MapStage.getInstance().isInMap() ? MapStage.getInstance() : WorldStage.getInstance();
        if (stage.isDialogOnlyInput())
            return;
        com.badlogic.gdx.scenes.scene2d.ui.Dialog dialog = stage.getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        float width = Forge.isLandscapeMode() ? 250f : 230f;
        // Round 713: Power gains are kept apart from the count (trimNoticeLog), and the header says so.
        TextraLabel title = Controls.newTextraLabel("[GOLD]Notices[] [%80](the last " + NOTICE_LOG_SIZE + ", plus "
                + POWER_LOG_SIZE + " Power)");
        dialog.getContentTable().add(title).padBottom(3f).row();
        com.badlogic.gdx.scenes.scene2d.ui.Table rows = new com.badlogic.gdx.scenes.scene2d.ui.Table();
        if (noticeLog.isEmpty())
            rows.add(Controls.newTextraLabel("[%85]Nothing yet.")).width(width - 12f).left().row();
        // Round 745 (the user: "The log needs a little alignment tweak"): the 70% day label sat at the top of its row, above
        // the 85% message's line. It drops by the two scales' line-height difference, less the descent, onto the
        // message's first baseline.
        float dayDrop = Math.max(0f, (Controls.newTextraLabel("[%85]Day").getPrefHeight()
                - Controls.newTextraLabel("[%70]Day").getPrefHeight()) * 0.75f);
        for (String[] entry : noticeLog) {
            TextraLabel day = Controls.newTextraLabel("[%70]" + logDayLabel(entry[2]));
            day.setColor(Color.BLACK);
            TextraLabel line = Controls.newTextraLabel("[%85]" + entry[0]);
            line.setColor(entry[1].startsWith("w") ? Color.WHITE : Color.BLACK); // round 713: "wp" is a Power gain
            line.setWrap(true);
            rows.add(day).left().top().padTop(dayDrop).padRight(4f);
            rows.add(line).width(width - 52f).left().padBottom(4f).row();
        }
        ScrollPane pane = new ScrollPane(rows, Controls.getSkin().get("paper", ScrollPane.ScrollPaneStyle.class));
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        rows.pack();
        // Round 567 (the user: "I don't think is should be bigger than 6 entries, after that you need to scroll"): the box
        // is as tall as the first NOTICE_LOG_VISIBLE entries, the rest scroll; never taller than the screen allows.
        float visible = 0f;
        for (int r = 0; r < Math.min(NOTICE_LOG_VISIBLE, rows.getRows()); r++)
            visible += rows.getRowHeight(r);
        float cap = Forge.isLandscapeMode() ? 160f : 320f;
        dialog.getContentTable().add(pane).width(width).height(Math.min(cap, visible + 24f)).row();
        pane.addListener(new com.badlogic.gdx.scenes.scene2d.InputListener() { // the wheel scrolls the list, not the map under it
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1 && pane.getStage() != null)
                    pane.getStage().setScrollFocus(pane);
            }
        });
        dialog.getButtonTable().add(Controls.newTextButton("Close", stage::hideDialog)).width(width / 2f).row();
        dialog.setKeepWithinStage(true);
        stage.showDialog();
        int power = 0;
        for (String[] entry : noticeLog)
            power += isPowerEntry(entry) ? 1 : 0;
        System.out.println("[TFR-Notices] log opened - " + noticeLog.size() + " entr" + (noticeLog.size() == 1 ? "y" : "ies")
                + " (" + power + " Power, " + (noticeLog.size() - power) + " notices)"); // round 713
    }

    /** A notice's text as shown, and its tint ("w" white with its own color tags, "b" black). */
    private String[] normalizeNotice(String text, boolean authored) {
        // Round 549 (the user, of "Defeated at Von Gant's Fortress - 2 attempts remaining ...": "The bold font on this is
        // hard to read"): bold [*] smears on the paper (rounds 136/146/192 already took it out of three messages) - out of
        // every notice, quest texts included.
        if (text != null)
            text = text.replace("[*]", "");
        boolean authoredMarkup = authored;
        // Round 367 (the user's screenshot: "Received [gold] 500." with the coin drawn solid black): the black tint below
        // multiplies into icon glyphs too. A plain message whose ONLY markup is icons ([+Gold], [+Shards] ...) is safe to
        // show as authored markup - black text, each icon [WHITE] - since it carries no reset tag to snap to white.
        if (!authoredMarkup && text != null && text.contains("[+")
                && !text.replaceAll("\\[\\+[A-Za-z0-9_]+\\]", "").contains("[")) {
            text = "[BLACK]" + text.replaceAll("(\\[\\+[A-Za-z0-9_]+\\])", "[WHITE]$1[BLACK]");
            authoredMarkup = true;
        }
        // Round 331 (VeggieShark on Discord, v1.14: "the message font is white now, which is a bit unreadable. Black
        // would seem better?" - the legend-sighting banner): three callers took the WHITE tint without opening with a
        // color tag, so their whole text drew white on the paper (the contract above). The callers are fixed, and
        // an untagged text under the white tint now opens black itself, so no future caller can repeat it.
        // A color tag is [NAME] or [#hex]; a size ([%..]), icon ([+..]) or style tag opening the text is not one.
        if (authoredMarkup && text != null && !text.matches("(?s)^\\[[#A-Za-z].*")) {
            System.out.println("[TFR-Banner] untagged text under the white tint, opened [BLACK]: " + text);
            text = "[BLACK]" + text;
        }
        // Deliberately the plain tint-BLACK approach for an ordinary notice: a [BLACK]-markup-prefix + WHITE-tint variant
        // was tried (to let inline color tags like [RED] through - black tint MULTIPLIES glyph colors, erasing them) and
        // REVERTED: real notification payloads (quest objective texts) carry their own style/reset tokens, and any reset
        // mid-string snapped the remainder back to white - a reported regression ("some of the text colors changed...
        // from black to white"). Inline COLOR therefore cannot work in tint-BLACK notifications; fully-authored messages
        // can opt in to WHITE tint via addNotification(text, true) - see that overload's comment.
        return new String[]{text == null ? "" : text, authoredMarkup ? "w" : "b"};
    }

    /**
     * Round 329 (a player's report, Android: "the news banners for quest completion are behind the portrait and map
     * windows"). The banner pane was added to the HUD before the map, the HUD panel, the menu and the portrait - and
     * enter() re-fronts the portrait - so it slid in UNDER them; in portrait mode it drops in at the top-left, right
     * where they sit (upstream's own miniMapPlayer check in draw() already assumed the banner covers the minimap).
     * It draws above them now, tap-through; the touchpad stays above the banner so the player can move under one.
     */
    private void keepBannerOnTop() {
        notificationPane.toFront();
        if (GuiBase.isAndroid())
            touchpad.toFront();
    }

    public boolean isShowingNotification() {
        return notificationPane.hasActions();
    }

    public void clearNotifications() {
        // ROUND 151 BUG FIX (user playtest: "I got several older Quest notifications... something
        // leaked through from my new games I was testing"). Every notification is a ~15 second
        // Action SEQUENCE queued on the pane, and resetting the label never touched the queue - so
        // seven new games' worth of banners were still waiting to play when the old save loaded.
        notificationPane.clearActions();
        noticeQueue.clear(); // round 549: our own queue - and the log, which belonged to the game before
        noticeLog.clear();
        noticeShowing = false;
        notificationText.setText("");
        notificationPane.setBounds(5, Forge.isLandscapeMode() ? -notificationText.getPrefHeight() : getHeight(), getWidth() * 0.4f, 25);
        notificationPane.setStyle(Controls.getSkin().get("paper", ScrollPane.ScrollPaneStyle.class));
        notificationPane.getColor().a = 0f;
    }

    public Batch getBatch() {
        return gameStage.getBatch();
    }

    @Override
    public void dispose() {
        Forge.safeDispose(miniMapTexture, miniMapToolTipTexture, miniMapToolTipPixmap);
        super.dispose();
    }

}
