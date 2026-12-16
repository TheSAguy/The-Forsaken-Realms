package forge.adventure.scene;

import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.scenes.scene2d.Action;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.utils.Array;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.ArenaData;
import forge.adventure.data.EnemyData;
import forge.adventure.data.RewardData;
import forge.adventure.data.WorldData;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.IAfterMatch;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.util.*;
import forge.adventure.world.WorldSave;
import forge.deck.Deck;
import forge.gui.FThreads;
import forge.screens.TransitionScreen;
import forge.util.ScreenUtil;

import java.util.Random;

/**
 * Displays the rewards of a fight or a treasure
 */
public class ArenaScene extends UIScene implements IAfterMatch {
    private static ArenaScene object;
    private final float gridSize;
    private ArenaData arenaData;
    private final TextraButton startButton;

    public static ArenaScene instance() {
        if (object == null)
            object = new ArenaScene();
        return object;
    }

    private final TextraButton doneButton;
    private final TextraLabel goldLabel;
    /** Round 221: where ui/arena.json put the gold label, restored whenever the fee is shown - the
     *  weekly-lock text borrows a wider, right-aligned box (see loadArenaData). */
    private final float goldLabelHomeX, goldLabelHomeWidth;

    private final Group arenaPlane;
    private final Table arenaTable;
    private final Random rand = new Random();

    final Sprite fighterSpot;
    final Sprite lostOverlay;
    final Sprite up;
    final Sprite upWin;
    final Sprite side;
    final Sprite sideWin;
    final Sprite edge;
    final Sprite edgeM;
    final Sprite edgeWin;
    final Sprite edgeWinM;
    boolean enable = true;
    boolean arenaStarted = false;
    Dialog startDialog, concedeDialog;

    // Arena Level 2 upgrade + Normal/Challenging toggle, moved from a pre-entry MapStage gating
    // dialog into the Arena screen itself (user request 2026-08-11: "have the Upgrade be an
    // option inside the arena interface vs. a gating menu... a button for switching between
    // Normal vs. Challenging"). Collision now enters straight into this scene (Normal mode,
    // MapStage's "arena" case) instead of stopping at a chooser dialog first; the raw JSON for
    // both pools is stashed here (rather than parsed ArenaData) so the toggle can re-parse
    // whichever pool it's switching TO on demand, same as the old dialog's two callbacks did.
    private MapStage arenaMapStage;
    private int arenaObjectId = -1;
    private String regularArenaJson, challengeArenaJson;
    private boolean challengeMode = false;
    private final TextraButton arenaUpgradeButton, arenaModeToggleButton;

    // Deck Tester (user spec 2026-08-11, MOD_SCOPE.md #20): a 3rd Arena option, Level 2 only -
    // player picks 2 of their own saved decks, pilots one themselves, the AI pilots the other, as
    // a single ordinary duel (no bracket, no rewards, no reputation effect - see
    // launchDeckTester()'s own comment). Separate from the Upgrade/toggle buttons above since it's
    // available WHENEVER level >= 2, not mutually exclusive with the mode toggle - both show at
    // once at Level 2, so this gets its own row rather than sharing a position.
    private final TextraButton deckTesterButton;
    /** Round 216: Capitol Arena Level 2 - duel an enemy holding one of your Bronze Coins. */
    private final TextraButton coinChallengeButton;
    /** Set while a Coin Challenge duel is in flight, so setWinner() knows this is not a bracket. */
    private boolean coinChallengeMatch = false;
    /** The enemy being Coin-Challenged, so a win knows whose coin to reclaim. */
    private String coinChallengeFoe = null;
    /** Round 742: the Coin Challenge foe's name as DuelScene records the duel (the sprite's getName()). */
    private String coinChallengeRecordName = null;
    // True only while a Deck Tester duel is in flight - setWinner() (the IAfterMatch callback
    // DuelScene invokes on this scene once ANY duel launched while ArenaScene was active ends,
    // bracket or not) checks this FIRST and skips all bracket-manipulation logic when set, since
    // a Deck Tester match has nothing to do with the current bracket's fighters/rounds state.
    private boolean deckTesterMatch = false;

    // Explicit width for the 3 wide programmatic buttons above (round 5 off-screen fix) - see the
    // constructor's own comment for why doneButton's 48-unit width was never a safe size
    // reference. 220 leaves a wide margin before the gold/start buttons at x=380 (canvas is 480
    // wide total, per ui/arena.json) while still comfortably fitting the longest label
    // ("Switch to Challenging Arena") at the [%80] scale applied where text is set.
    private static final float ARENA_WIDE_BUTTON_WIDTH = 220f;
    // Deck Tester's button, sharing a row with the toggle instead of its own row (round 7 fix) -
    // see the constructor's own comment for the space math.
    private static final float ARENA_DECK_TESTER_BUTTON_WIDTH = 140f;
    /** Round 216: with the Coin Challenge added, the Level 2 row carries THREE buttons instead of
     *  two. The usable strip runs from doneButton's x (5) to the gold/start cluster at x=380, so
     *  three equal thirds with 8-unit gaps is 117 each - matching the user's own mockup. The
     *  Level 1 upgrade button keeps ARENA_WIDE_BUTTON_WIDTH: it is alone on its row. */
    private static final float ARENA_TRIPLE_BUTTON_WIDTH = 117f;
    private static final float ARENA_TRIPLE_BUTTON_GAP = 8f;
    // Round 186: how much of a fighter spot a bracket portrait may fill. The Spot sprite is 20x20
    // and the 646 hand-drawn 16x16 Avatar regions were built to sit inside it with a 2px border,
    // so 0.8 reproduces the original layout EXACTLY and only ever shrinks something larger.
    private static final float ARENA_PORTRAIT_FILL = 0.8f;

    private ArenaScene() {
        super(Forge.isLandscapeMode() ? "ui/arena.json" : "ui/arena_portrait.json");
        fighterSpot = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "Spot");
        lostOverlay = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "Lost");
        up = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "Up");
        upWin = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "UpWin");
        side = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "Side");
        sideWin = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "SideWin");
        edge = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "Edge");
        edgeM = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "EdgeFlip");
        edgeM.setFlip(true, false);
        edgeWin = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "EdgeWin");
        edgeWinM = Config.instance().getAtlasSprite(Paths.ARENA_ATLAS, "EdgeWinFlip");
        edgeWinM.setFlip(true, false);
        gridSize = fighterSpot.getRegionWidth();

        goldLabel = ui.findActor("gold");
        ui.onButtonPress("done", () -> {
            if (!enable)
                return;
            if (!arenaStarted)
                ArenaScene.this.done();
            else
                showAreYouSure();
        });
        ui.onButtonPress("start", this::startButton);
        doneButton = ui.findActor("done");
        goldLabelHomeX = goldLabel.getX();
        goldLabelHomeWidth = goldLabel.getWidth();
        ScrollPane pane = ui.findActor("arena");
        arenaPlane = new Table();
        arenaTable = new Table();
        pane.setActor(arenaPlane);

        startButton = ui.findActor("start");

        // Arena Level 2 upgrade + Normal/Challenging toggle (2026-08-11) - programmatic buttons,
        // not added to the shared ui/arena.json (every plane's Arena loads it), same pattern
        // RewardScene's guardsButton/upgradeButton already use. Positioned above the done button,
        // stacked (upgrade above toggle) - at most one is ever visible at a time (upgrade before
        // Level 2, toggle after), so they never actually overlap on screen.
        //
        // BUG FIX (2026-08-11, round 5 - user report: "Upgrade / switch Arena button is off the
        // screen on the left"): this screen's whole canvas is only 480x270 (ui/arena.json), and
        // "done" is a tiny 48-wide button pinned at x=5. The original formula right-aligned each
        // wide button's RIGHT edge to doneButton's right edge (doneButton.getX() + doneButton.
        // getWidth() - thisButton.getWidth()) - fine for a button narrower than doneButton, but at
        // 2.2x doneButton's width that puts the LEFT edge at 5 + 48 - 105.6 = -52.6, well past the
        // left edge of the canvas. Left-aligning to doneButton.getX() instead keeps the whole
        // button on-screen (there's ~325 units of genuinely open space between doneButton's right
        // edge at 53 and the gold/start buttons starting at x=380) - and a fixed, explicit width
        // (ARENA_WIDE_BUTTON_WIDTH) replaces the doneButton-relative multiplier, since doneButton's
        // own 48-unit width was never a meaningful size reference for these much longer labels.
        // Round 221 (user, with a screenshot: "Center the 3 buttons on the Arena Lvl2. Currently they
        // seem aligned to the left"). This row sits ABOVE done/gold/start with nothing beside it, so
        // it is centered on the stage's own width rather than hung off doneButton's x. Clamped to
        // doneButton's x for the portrait stage (270 wide), where the 367-unit row cannot fit.
        // The lone Level 1 upgrade button is centered the same way so the two levels agree.
        // Round 263 (user, testing on a 2160x3840 phone: "The new Coin Duel in the Arena needs
        // tweaking"). Round 221 left the portrait case as "a known pre-existing overflow, not made
        // worse"; on a real phone it is Coin Challenge starting at x=255 on a 270-wide stage and
        // running a hundred units past the edge. Thirds of the portrait width would be 81 units and
        // would truncate "Switch to Challenging Arena", so when the row does not fit it WRAPS: the
        // long toggle takes the full width on its own row, the two short labels share the row under
        // it. 16 units of extra height on a 445-unit canvas, and no label loses room.
        float buttonHeight = doneButton.getHeight() * 0.8f;
        float rowY = doneButton.getY() + doneButton.getHeight() + 10f;
        float tripleRowWidth = 3f * ARENA_TRIPLE_BUTTON_WIDTH + 2f * ARENA_TRIPLE_BUTTON_GAP;
        float margin = doneButton.getX();
        float usableWidth = stage.getWidth() - 2f * margin;
        boolean wrapRow = tripleRowWidth > usableWidth;
        float tripleRowLeft = Math.max(margin, (stage.getWidth() - tripleRowWidth) / 2f);
        float wideLeft = Math.max(margin, (stage.getWidth() - ARENA_WIDE_BUTTON_WIDTH) / 2f);
        // Wrapped: the toggle alone on the upper row, Deck Tester and Coin Challenge sharing the
        // lower one. Unwrapped: the original three-across row, unchanged.
        float pairWidth = (usableWidth - ARENA_TRIPLE_BUTTON_GAP) / 2f;
        float toggleWidth = wrapRow ? usableWidth : ARENA_TRIPLE_BUTTON_WIDTH;
        float toggleX = wrapRow ? margin : tripleRowLeft;
        float toggleY = wrapRow ? rowY + buttonHeight + 4f : rowY;
        float shortWidth = wrapRow ? pairWidth : ARENA_TRIPLE_BUTTON_WIDTH;
        float testerX = wrapRow ? margin : tripleRowLeft + ARENA_TRIPLE_BUTTON_WIDTH + ARENA_TRIPLE_BUTTON_GAP;
        float coinX = wrapRow ? margin + pairWidth + ARENA_TRIPLE_BUTTON_GAP
                : tripleRowLeft + 2f * (ARENA_TRIPLE_BUTTON_WIDTH + ARENA_TRIPLE_BUTTON_GAP);

        arenaUpgradeButton = Controls.newTextButton("[%80]Upgrade to Level 2 (" + EconomyBuildings.costLabel(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0) + ")", this::promptUpgradeArena);
        arenaUpgradeButton.setSize(Math.min(ARENA_WIDE_BUTTON_WIDTH, usableWidth), buttonHeight);
        arenaUpgradeButton.setPosition(wideLeft, rowY);
        arenaUpgradeButton.setVisible(false);
        ui.addActor(arenaUpgradeButton);

        arenaModeToggleButton = Controls.newTextButton("", this::toggleArenaMode);
        // Round 216: a third button joined this row, so the three share it in equal thirds.
        arenaModeToggleButton.setSize(toggleWidth, buttonHeight);
        arenaModeToggleButton.setPosition(toggleX, toggleY);
        arenaModeToggleButton.setVisible(false);
        ui.addActor(arenaModeToggleButton);

        // Deck Tester button - same row as the toggle, immediately to its right (2026-08-11, round
        // 7 - user report: the earlier "separate row above" placement overlapped the bracket-tree
        // view). arenaUpgradeButton/arenaModeToggleButton never show at the same time as each other
        // (mutually exclusive by level), and deckTesterButton is only ever visible when the toggle
        // COULD be (both need level >= 2) - never alongside arenaUpgradeButton (level < 2) - so this
        // row never has more than 2 buttons in it. Narrower than the other two (140 vs 220): "Deck
        // Tester" is a short label, and this leaves the ~145 units of space actually available
        // between the toggle's right edge (5+220=225, plus a 10-unit gap) and the gold/start
        // buttons starting at x=380.
        deckTesterButton = Controls.newTextButton("[%80]Deck Tester", this::promptDeckTester);
        deckTesterButton.setSize(shortWidth, buttonHeight);
        deckTesterButton.setPosition(testerX, rowY);
        deckTesterButton.setVisible(false);
        ui.addActor(deckTesterButton);

        // Round 216 (user spec): third button on the same row - duel an enemy still holding one of
        // your Bronze Challenge Coins to win it back.
        coinChallengeButton = Controls.newTextButton("[%80]Coin Challenge", this::promptCoinChallenge);
        coinChallengeButton.setSize(shortWidth, buttonHeight);
        coinChallengeButton.setPosition(coinX, rowY);
        coinChallengeButton.setVisible(false);
        ui.addActor(coinChallengeButton);
    }

    /** Entry point for MapStage's "arena" collision case (2026-08-11) - replaces the old pre-entry
     *  gating dialog (EconomyBuildings.openArenaEntryDialog()): straight into this scene, always
     *  Normal mode first. challengeJson is null wherever this arena has no "arenaChallenge" tmx
     *  property (every arena but the player Capitol's) - the toggle button just never appears. */
    public void enterArenaBuilding(MapStage stage, int objectId, String regularJson, String challengeJson) {
        arenaMapStage = stage;
        arenaObjectId = objectId;
        regularArenaJson = regularJson;
        challengeArenaJson = challengeJson;
        challengeMode = false;
        ArenaData data = JSONStringLoader.parse(ArenaData.class, regularArenaJson, "");
        loadArenaData(data, WorldSave.getCurrentSave().getWorld().getRandom().nextLong(), false);
        rememberArenaOnMapFlags(); // round 226: the mini-map's Reputation view reads these
    }

    /** Ad-hoc entry point for a bracket with no MapStage/building behind it (2026-08-26, Chest's
     *  Illegal Arena Match - user report: "There is an upgrade button on the Arena interface.
     *  Remove that (NOT in Player city, just the Chest Illegal Arena Match)"). This scene is a
     *  singleton, and loadArenaData() itself never calls refreshArenaBuildingButtons() (only the
     *  Start-button flow and done() do) - so a caller that skips enterArenaBuilding() entirely
     *  (as ChestEvents does) would otherwise inherit whatever arenaMapStage/button visibility was
     *  left over from the player's LAST real Capitol arena visit. Explicitly clears that context
     *  and re-evaluates the buttons before returning, so Upgrade/Toggle/DeckTester are correctly
     *  hidden for this run regardless of prior state. */
    public void loadArenaDataStandalone(ArenaData data, long seed) {
        arenaMapStage = null;
        arenaObjectId = -1;
        challengeArenaJson = null;
        loadArenaData(data, seed, false);
        // Round 134: loadArenaData() clears these; the Chest's arena is the one standalone bracket
        // that pays the Capitol way, so re-flag it after the load.
        capitolPayoutBracket = true;
        chestArenaBracket = true;
        refreshArenaBuildingButtons();
    }

    private int arenaBuildingLevel() {
        if (arenaMapStage == null || arenaMapStage.getChanges() == null || arenaObjectId < 0)
            return 1;
        return arenaMapStage.getChanges().getBuildingLevel(arenaObjectId);
    }

    /** Round 125: the tier-weighted Arena's shares of a seat, in percent. */
    private static final int WEIGHTED_ADEPT = 50, WEIGHTED_MASTER = 35, WEIGHTED_ARCHMAGE = 15;

    /** Round 125: one bracket seat of the tier-weighted Arena (Adept 50% / Master 35% / Archmage
     *  15%). A target tier with no names in this pool falls through to the next-closest tier
     *  that has some; null only if all three are empty (the caller then uses the plain pick).
     *  <p>
     *  Round 728: {@code adeptCut} percentage points come off the Adept share (last week's tournament wins), the freed
     *  share going to Master and Archmage in proportion (35:15). The seat's roll is the day's draw as before, plus a
     *  fraction from {@code oddsDraw} so the half-point shares come out exact. With no cut the thresholds are whole
     *  numbers, so the fraction is not drawn and the field is round 532's. A seat keeps its roll, so a cut only ever moves
     *  it up a tier. */
    private EnemyData pickTierWeighted(java.util.List<EnemyData> adept, java.util.List<EnemyData> master, java.util.List<EnemyData> archmage,
                                       Random draw, Random oddsDraw, int adeptCut, int seat) {
        int roll = draw.nextInt(100);
        double at = adeptCut > 0 ? roll + oddsDraw.nextDouble() : roll;
        double adeptEnd = WEIGHTED_ADEPT - adeptCut;
        double masterEnd = adeptEnd + WEIGHTED_MASTER + adeptCut * (double) WEIGHTED_MASTER / (WEIGHTED_MASTER + WEIGHTED_ARCHMAGE);
        int target = at < adeptEnd ? 1 : at < masterEnd ? 2 : 3;
        if (adeptCut > 0) {
            int uncut = roll < WEIGHTED_ADEPT ? 1 : roll < WEIGHTED_ADEPT + WEIGHTED_MASTER ? 2 : 3;
            if (target != uncut)
                System.out.println("[TFR-ArenaOdds] seat " + (seat + 1) + ": roll " + String.format(java.util.Locale.ROOT, "%.2f", at)
                        + " -> " + TIER_NAMES[target] + ", " + TIER_NAMES[uncut] + " without last week's wins");
        }
        java.util.List<java.util.List<EnemyData>> order = target == 1 ? java.util.Arrays.asList(adept, master, archmage)
                : target == 2 ? java.util.Arrays.asList(master, adept, archmage)
                : java.util.Arrays.asList(archmage, master, adept);
        for (java.util.List<EnemyData> bucket : order)
            if (!bucket.isEmpty())
                return bucket.get(draw.nextInt(bucket.size()));
        return null;
    }

    /** Is the arena the player walked into one of the AI capitals' (the POI the current map
     *  belongs to is a "capital" that is not the player's own Capitol)? A captured AI capital
     *  is player-owned and takes the level-1 gate instead (see loadArenaData()). */
    private boolean isAiCapitalArena() {
        forge.adventure.pointofintrest.PointOfInterest root = TileMapScene.instance().rootPoint;
        return root != null && root.getData() != null && "capital".equals(root.getData().type)
                && !TownRestoration.isCurrentTownCapitol();
    }

    /** Shows/hides the upgrade and toggle buttons for the current level/mode/match state - called
     *  after load, after upgrading, and after a match starts/ends (never offer either mid-match). */
    private void refreshArenaBuildingButtons() {
        // Stock planes' capitals (common/maps/map/main_story/*_capital.tmx) carry arena objects
        // too, so without this gate Shandalar players got the mod's upgrade economy (2026-08-12
        // review finding; CLAUDE.md opt-in ground rule). Flag off = plain stock arena.
        // AI-capitals ownership gate (2026-08-13, user spec: "let's have those be game default...
        // don't add anything new to them") - same isCurrentTownPlayerOwned check RewardScene's
        // Armory buttons already got in the 2026-08-13 round for the identical exploit shape (see
        // TownRestoration.isCurrentTownPlayerOwned's own comment). Without it, arenaUpgradesEnabled
        // being plane-wide meant the player could pay to upgrade an AI capital's own Arena too.
        if (!hasArenaBuildingButtons()) {
            arenaUpgradeButton.setVisible(false);
            arenaModeToggleButton.setVisible(false);
            deckTesterButton.setVisible(false);
            coinChallengeButton.setVisible(false);
            return;
        }
        boolean midMatch = arenaStarted || roundsWon != 0;
        int level = arenaBuildingLevel();
        rememberArenaOnMapFlags(); // round 226: an upgrade bought on this screen reaches the map at once
        arenaUpgradeButton.setVisible(!midMatch && level < 2);
        // Text refreshed here too (round 4, difficulty price multiplier), not just at
        // construction - the label was previously baked in once from the raw constant.
        arenaUpgradeButton.setText("[%80]Upgrade to Level 2 (" + EconomyBuildings.costLabel(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0) + ")");
        // Greyed out when unaffordable (2026-08-26 user request: "Grey our the upgrade button if
        // you can't afford the upgrade") - promptUpgradeArena() already re-checks this itself
        // before spending, but nothing previously reflected it in the button's own visual state.
        arenaUpgradeButton.setDisabled(!EconomyBuildings.canAffordCost(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0));
        boolean toggleAvailable = !midMatch && level >= 2 && challengeArenaJson != null;
        arenaModeToggleButton.setVisible(toggleAvailable);
        if (toggleAvailable)
            arenaModeToggleButton.setText(challengeMode ? "[%80]Switch to Normal Arena" : "[%80]Switch to Challenging Arena");
        // Deck Tester (user spec 2026-08-11: "only be available at Arena lvl2") - independent of
        // challengeArenaJson (unlike the toggle above), since deck testing has nothing to do with
        // whether this arena even has a Challenge pool.
        deckTesterButton.setVisible(!midMatch && level >= 2);
        // Round 216 (user spec): same Level 2 gate as the Deck Tester, and "greyed out if no enemy
        // has any of your bronze coins". Visible-but-disabled rather than hidden, so the feature is
        // discoverable before the player has ever lost a coin - otherwise nothing would ever hint
        // that paying a coin can be undone.
        coinChallengeButton.setVisible(!midMatch && level >= 2);
        coinChallengeButton.setDisabled(Current.player().coinRansomHolders().isEmpty());
    }

    /**
     * Round 742 (the user: "facing an opponent in the Arena should not count as the first time you meet them"): an arena
     * win, already in the win/loss record (DuelScene.recordStatistics ran just before this callback), is tallied apart
     * so no "first win" rule counts it (PlayerStatistic.fieldWins) - the first overworld or dungeon win still pays.
     */
    private void noteArenaWin(String enemyName, String what) {
        if (enemyName == null)
            return;
        Current.player().getStatistic().recordArenaWin(enemyName);
        System.out.println("[TFR-Arena] " + what + ": beat " + enemyName + " - arena win " 
                + Current.player().getStatistic().arenaWins(enemyName) + ", wins outside the arena "
                + Current.player().getStatistic().fieldWins(enemyName) + " (first wins are kept for those)");
    }

    /** The gate above: the player's own arena on a plane with arena upgrades - the only place the building's buttons
     *  ever show. Round 743: drawArena() reads it too, to keep the bracket clear of them. */
    private boolean hasArenaBuildingButtons() {
        return arenaMapStage != null && Config.instance().getConfigData().arenaUpgradesEnabled
                && arenaMapStage.getChanges() != null
                && TownRestoration.isCurrentTownPlayerOwned(arenaMapStage.getChanges());
    }

    /**
     * Round 743 (the user: "You can't see the bars at the bottom because of the buttons. This is true for both the
     * regular and level 2 arenas."): the room the bracket pane leaves at its bottom so the bottom row of portraits and
     * their tier bars (round 532, hung under each spot) end above the building's button row. Kept while a bracket runs
     * too, when the buttons hide, so the bracket never jumps. 0 where the buttons never show (the capitals' arenas stay
     * centered as before). Level 1 shows only the upgrade button, on the lower row; Level 2 the toggle row as well,
     * which wraps above the other two on a portrait stage.
     */
    private float buttonRowReserve(ScrollPane pane) {
        if (!hasArenaBuildingButtons())
            return 0f;
        Actor[] row = arenaBuildingLevel() < 2 ? new Actor[]{arenaUpgradeButton}
                : new Actor[]{arenaModeToggleButton, deckTesterButton, coinChallengeButton};
        float top = 0f;
        for (Actor button : row)
            top = Math.max(top, button.getY() + button.getHeight());
        // The tier bar hangs 3 grid pixels under the spot; 3 more keep it off the button's frame.
        float clearance = gridSize * 6f / 20f;
        return Math.max(0f, top + clearance - pane.getY());
    }

    private void promptUpgradeArena() {
        if (arenaMapStage == null || arenaMapStage.getChanges() == null)
            return;
        // Defense-in-depth (2026-08-13, AI-capital gate) - arenaUpgradeButton is already hidden
        // at AI capitals via refreshArenaBuildingButtons()'s own playerOwnedTown check, this
        // guards against any other path (e.g. controller/gamepad focus) still invoking it.
        if (!TownRestoration.isCurrentTownPlayerOwned(arenaMapStage.getChanges()))
            return;
        // 2026-08-12 cost table: Arena upgrade is 300 stone + 300 wood.
        if (!EconomyBuildings.canAffordCost(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0))
            return;
        showDialog(createGenericDialog("", "Upgrade this Arena to Level 2 for "
                        + EconomyBuildings.costLabel(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0)
                        + "?\nUnlocks the Challenging Arena.",
                Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"), () -> {
                    removeDialog();
                    EconomyBuildings.payCost(0, EconomyBuildings.ARENA_UPGRADE_WOOD, EconomyBuildings.ARENA_UPGRADE_STONE, 0);
                    arenaMapStage.getChanges().setBuildingLevel(arenaObjectId, 2);
                    refreshArenaBuildingButtons();
                }, this::removeDialog));
    }

    private void toggleArenaMode() {
        if (arenaStarted || roundsWon != 0)
            return; // safety net - the button is hidden mid-match, but a queued click shouldn't slip through
        challengeMode = !challengeMode;
        String json = challengeMode ? challengeArenaJson : regularArenaJson;
        if (json == null) {
            challengeMode = !challengeMode; // no pool for the target mode - revert silently
            return;
        }
        ArenaData data = JSONStringLoader.parse(ArenaData.class, json, "");
        loadArenaData(data, WorldSave.getCurrentSave().getWorld().getRandom().nextLong(), challengeMode);
    }

    /** Deck Tester's 3 modes (renamed/split 2026-08-13, user spec). PLAYER_VS_AI is the original
     *  mode (was labeled "Coin Flip") - the player pilots one deck, the AI pilots the other.
     *  AI_VS_AI_WATCH is the existing "Simulated" mode, renamed for clarity now that a second
     *  AI-vs-AI mode exists. AI_VS_AI_NO_WATCH is new - both decks AI-piloted, run headlessly in
     *  the background (no scene switch, no visible duel) for a player-chosen number of games, with
     *  only the final win/loss tally shown - see DeckTesterSimulator. */
    private enum DeckTesterMode {
        PLAYER_VS_AI,
        AI_VS_AI_WATCH,
        AI_VS_AI_NO_WATCH
    }

    /** Deck Tester step 1 (user spec 2026-08-11, MOD_SCOPE.md #20): "which deck will YOU pilot" -
     *  lists every non-empty saved deck slot as a button. Built fresh each open, same convention
     *  as EconomyBuildings' Manage Guards dialog (buildManageGuardsDialog()). */
    /** Round 216 (user spec): "When you click on it, it will list the enemies that has coins."
     *  <p>
     *  Each row shows the foe and what stands between the player and the attempt - already
     *  challenged this week, or not enough gold - rather than silently refusing, because the whole
     *  point of this round's other half is that a refusal the player cannot see reads as a bug. */
    private void promptCoinChallenge() {
        if (arenaMapStage == null || arenaStarted || roundsWon != 0 || !enable)
            return;
        java.util.List<String> holders = Current.player().coinRansomHolders();
        if (holders.isEmpty()) {
            // The button is greyed for this, but setDisabled() does not detach the handler - the
            // same trap the entry fee and the Capitol toll were both caught by.
            showDialog(createGenericDialog("Coin Challenge",
                    "No one is holding any of your Bronze Challenge Coins.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        int fee = Config.instance().getTuningData().coinChallengeFeeFor(
                Current.player().getDifficultyData().name);
        // Round 241 (user: "Up 'coin duel' cost, Easy, no change. Normal +5 Shards, Hard +10 shards, Insane +15
        // shards"): shards on top of the gold. Like the gold, checked here AND in launchCoinChallenge().
        int shardFee = Config.instance().getTuningData().coinChallengeShardFeeFor(
                Current.player().getDifficultyData().name);
        String price = coinChallengePrice(fee, shardFee);
        int week = WorldSave.getCurrentSave().getWorld().getCurrentWeek();

        Dialog dialog = new Dialog("Coin Challenge", Controls.getSkin());
        TypingLabel label = Controls.newTypingLabel("Win back a Bronze Challenge Coin. Entry " + price
                + " - one attempt per opponent each week. No ante, and losing costs nothing more.");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        for (String foe : holders) {
            int lastWeek = Current.player().coinChallengeWeek(foe);
            boolean usedThisWeek = lastWeek == week;
            boolean tooPoor = Current.player().getGold() < fee || Current.player().getShards() < shardFee;
            String suffix = usedThisWeek ? " (next week)" : tooPoor ? " (need " + price + ")" : "";
            TextraButton row = Controls.newTextButton("[%80]" + foe + suffix, () -> {
                removeDialog();
                launchCoinChallenge(foe);
            });
            row.setDisabled(usedThisWeek || tooPoor);
            dialog.getButtonTable().add(row).width(240f).row();
        }
        dialog.getButtonTable().add(Controls.newTextButton(
                Forge.getLocalizer().getMessage("lblCancel"), this::removeDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog(dialog);
    }

    /** Round 241: the Coin Challenge's price as cost text - the gold fee, plus the shard fee on the
     *  difficulties that charge one. */
    private static String coinChallengePrice(int goldFee, int shardFee) {
        return "[+GoldCoin] " + goldFee + (shardFee > 0 ? "  [+Shards] " + shardFee : "");
    }

    /** Round 216: one duel against a named coin holder. Same single-duel shell the Deck Tester uses
     *  (ArenaScene is the IAfterMatch, setWinner() routes it), but against the real enemy and its
     *  real deck - the point is to beat the foe who took the coin, not a stand-in.
     *  <p>
     *  The fight carries noAnte and the defeat gold penalty is waived up front, so per the spec a
     *  loss costs exactly the entry fee. Rewards are stripped: the coin IS the prize, and paying a
     *  normal loot table on top would make this the cheapest card faucet in the game. Round 220:
     *  launched with isArena, so a win shifts no color reputation - same as a bracket fight. */
    private void launchCoinChallenge(String foe) {
        if (arenaMapStage == null || arenaStarted || roundsWon != 0 || !enable || foe == null)
            return;
        // Re-checked here rather than trusting the menu: setDisabled() does not gate clicks, and
        // the week can tick over while a dialog sits open.
        if (!Current.player().owesCoinRansom(foe)) {
            showDialog(createGenericDialog("Coin Challenge", foe + " no longer holds a coin of yours.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        int week = WorldSave.getCurrentSave().getWorld().getCurrentWeek();
        if (Current.player().coinChallengeWeek(foe) == week) {
            showDialog(createGenericDialog("Coin Challenge",
                    "You have already challenged " + foe + " this week.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        int fee = Config.instance().getTuningData().coinChallengeFeeFor(
                Current.player().getDifficultyData().name);
        int shardFee = Config.instance().getTuningData().coinChallengeShardFeeFor(
                Current.player().getDifficultyData().name); // round 241
        if (Current.player().getGold() < fee || Current.player().getShards() < shardFee) {
            showDialog(createGenericDialog("Coin Challenge",
                    "You need " + coinChallengePrice(fee, shardFee) + " to challenge " + foe + ".",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        EnemyData base = WorldData.getEnemy(foe);
        if (base == null) {
            // The mark is keyed by name; a catalog that no longer has that name cannot be fought.
            System.out.println("[TFR-CoinChallenge] no enemy named \"" + foe + "\" in the catalog"
                    + " - cannot stage the challenge");
            showDialog(createGenericDialog("Coin Challenge", foe + " cannot be found to challenge.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        EnemyData challengeData = new EnemyData(base);
        challengeData.noAnte = true;
        challengeData.rewards = new RewardData[0];
        EnemySprite challenger = new EnemySprite(challengeData);

        Current.player().takeGold(fee);
        if (shardFee > 0)
            Current.player().takeShards(shardFee); // round 241
        Current.player().suppressNextDefeatGoldLoss();
        Current.player().recordCoinChallenge(foe, week);
        coinChallengeMatch = true;
        coinChallengeFoe = foe;
        coinChallengeRecordName = challenger.getName(); // round 742
        enable = false;
        System.out.println("[TFR-CoinChallenge] challenging " + foe + " for a Bronze Coin - fee "
                + fee + " gold + " + shardFee + " shards (" + Current.player().getDifficultyData().name + "), week " + week
                + ", noAnte, defeat gold loss waived, arena-flagged (no reputation shift)");
        refreshArenaBuildingButtons();
        DuelScene duelScene = DuelScene.instance();
        // Round 220 (post-v1.10 review; user: "include the reputation exclusion"): isArena = true.
        // DuelScene's isArena gates exactly three things - the color-reputation shift on a win
        // (afterGameEnd), the loss dialog's Bronze Coin ransom offer, and the flag setWinner()
        // receives - and all three are right for this fight. It is bought at the arena and can be
        // repeated weekly against a foe the player already knows they can beat, so it must not be a
        // reputation lever, exactly as the bracket is not; the ransom offer is moot (noAnte, and this
        // foe already holds a coin); and this scene's setWinner() ignores the flag. The win/loss
        // record and the kill decay still register, as they do for a bracket fight - it is a real
        // duel against the real enemy on the player's own deck.
        duelScene.initDuels(WorldStage.getInstance().getPlayerSprite(), challenger, true, null);
        FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(new TransitionScreen(() ->
                Forge.switchScene(duelScene),
                ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "",
                Current.player().avatar(), challenger.getAtlasPath(),
                Current.player().getName(), challenger.getName())));
    }

    private void promptDeckTester() {
        if (arenaMapStage == null || arenaStarted || roundsWon != 0 || !enable)
            return;
        int deckCount = AdventurePlayer.current().getDeckCount();
        boolean anyDeck = false;
        for (int i = 0; i < deckCount; i++) {
            if (!Current.player().isEmptyDeck(i)) {
                anyDeck = true;
                break;
            }
        }
        if (!anyDeck) {
            showDialog(createGenericDialog("Deck Tester", "You have no saved decks to test with yet.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
            return;
        }
        // Mode choice (user spec, 2026-08-13, renamed/extended 2026-08-13): "Player vs. AI" is the
        // original mode - the player picks one deck to pilot themselves and one for the AI to
        // pilot. "AI vs. AI - Watch" - both decks are AI-piloted, a fully-automated matchup the
        // player watches play out. "AI vs. AI - No Watch" - same, but run headlessly in the
        // background for several games in a row with just a final tally shown.
        Dialog modeDialog = new Dialog("Deck Tester", Controls.getSkin());
        TypingLabel modeLabel = Controls.newTypingLabel("Choose a mode:");
        modeLabel.setWrap(true);
        modeLabel.skipToTheEnd();
        modeDialog.getContentTable().add(modeLabel).width(250f).row();
        modeDialog.getButtonTable().add(Controls.newTextButton("[%80]Player vs. AI", () -> {
            removeDialog();
            promptDeckTesterFirstDeck(DeckTesterMode.PLAYER_VS_AI);
        })).width(240f).row();
        modeDialog.getButtonTable().add(Controls.newTextButton("[%80]AI vs. AI - Watch", () -> {
            removeDialog();
            promptDeckTesterFirstDeck(DeckTesterMode.AI_VS_AI_WATCH);
        })).width(240f).row();
        modeDialog.getButtonTable().add(Controls.newTextButton("[%80]AI vs. AI - No Watch", () -> {
            removeDialog();
            promptDeckTesterFirstDeck(DeckTesterMode.AI_VS_AI_NO_WATCH);
        })).width(240f).row();
        modeDialog.getButtonTable().add(Controls.newTextButton(Forge.getLocalizer().getMessage("lblCancel"), this::removeDialog)).width(240f).row();
        modeDialog.setKeepWithinStage(true);
        showDialog(modeDialog);
    }

    /** Deck Tester step 1 (all 3 modes) - pick the first deck. "Player vs. AI" frames it as "the
     *  deck YOU will pilot" (unchanged wording from before the mode choice existed); both AI-vs-AI
     *  modes frame it neutrally since neither seat is player-controlled. */
    private void promptDeckTesterFirstDeck(DeckTesterMode mode) {
        int deckCount = AdventurePlayer.current().getDeckCount();
        Dialog dialog = new Dialog("Deck Tester", Controls.getSkin());
        TypingLabel label = Controls.newTypingLabel(mode == DeckTesterMode.PLAYER_VS_AI ? "Choose the deck YOU will pilot:" : "Choose the first deck:");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        for (int i = 0; i < deckCount; i++) {
            if (Current.player().isEmptyDeck(i))
                continue;
            int firstDeckIndex = i;
            String name = Current.player().getDeck(i).getName();
            dialog.getButtonTable().add(Controls.newTextButton(name, () -> {
                removeDialog();
                promptDeckTesterSecondDeck(firstDeckIndex, mode);
            })).width(240f).row();
        }
        dialog.getButtonTable().add(Controls.newTextButton(Forge.getLocalizer().getMessage("lblCancel"), this::removeDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog(dialog);
    }

    /** Deck Tester step 2 - pick the second deck. No exclusion of firstDeckIndex - a same-deck
     *  mirror test is a legitimate use case, not a mistake to guard against. */
    private void promptDeckTesterSecondDeck(int firstDeckIndex, DeckTesterMode mode) {
        int deckCount = AdventurePlayer.current().getDeckCount();
        Dialog dialog = new Dialog("Deck Tester", Controls.getSkin());
        TypingLabel label = Controls.newTypingLabel(mode == DeckTesterMode.PLAYER_VS_AI ? "Choose the deck the AI will pilot:" : "Choose the second deck:");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        for (int i = 0; i < deckCount; i++) {
            if (Current.player().isEmptyDeck(i))
                continue;
            int secondDeckIndex = i;
            String name = Current.player().getDeck(i).getName();
            dialog.getButtonTable().add(Controls.newTextButton(name, () -> {
                removeDialog();
                switch (mode) {
                    case PLAYER_VS_AI:
                        launchDeckTester(firstDeckIndex, secondDeckIndex);
                        break;
                    case AI_VS_AI_WATCH:
                        launchDeckTesterSimulated(firstDeckIndex, secondDeckIndex);
                        break;
                    case AI_VS_AI_NO_WATCH:
                        promptMatchCount(firstDeckIndex, secondDeckIndex);
                        break;
                }
            })).width(240f).row();
        }
        dialog.getButtonTable().add(Controls.newTextButton(Forge.getLocalizer().getMessage("lblCancel"), this::removeDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog(dialog);
    }

    /** "AI vs. AI - No Watch" step 3 (new, user spec 2026-08-13) - how many games to run. */
    private void promptMatchCount(int deckAIndex, int deckBIndex) {
        Dialog dialog = new Dialog("Deck Tester", Controls.getSkin());
        TypingLabel label = Controls.newTypingLabel("How many matches?");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        for (int count : new int[]{5, 10, 20}) {
            dialog.getButtonTable().add(Controls.newTextButton(count + " matches", () -> {
                removeDialog();
                launchDeckTesterBatch(deckAIndex, deckBIndex, count);
            })).width(240f).row();
        }
        dialog.getButtonTable().add(Controls.newTextButton(Forge.getLocalizer().getMessage("lblCancel"), this::removeDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog(dialog);
    }

    /** "AI vs. AI - No Watch" step 4 (new, user spec 2026-08-13) - runs `count` independent games
     *  headlessly via DeckTesterSimulator (no HostedMatch/DuelScene/MatchController at all, so no
     *  scene switch and no spectator pacing tax - see that class's own doc comment), showing a
     *  live-updating progress dialog and a final win/loss tally. `enable=false` for the duration -
     *  mirrors the same gate a real duel gets via deckTesterMatch/enable, but reset directly in
     *  the completion callback below instead of through setWinner()/IAfterMatch, since a headless
     *  batch never goes through DuelScene at all and setWinner() will never fire for it. */
    private void launchDeckTesterBatch(int deckAIndex, int deckBIndex, int count) {
        Deck deckA = Current.player().getDeck(deckAIndex);
        Deck deckB = Current.player().getDeck(deckBIndex);
        String nameA = deckA.getName();
        String nameB = deckB.getName();
        enable = false;

        Dialog progressDialog = new Dialog("Deck Tester", Controls.getSkin());
        TextraLabel progressLabel = Controls.newTextraLabel("Simulating matches... (0/" + count + " complete)");
        progressDialog.getContentTable().add(progressLabel).width(250f).row();
        // End Test (user spec, follow-up to the 2026-08-13 freeze fix): lets the player abort a
        // batch that's taking too long (a genuinely slow/large AI deck, not just the createGame()
        // hang that fix addressed) instead of waiting out the worst case. The click listener is
        // wired at construction (TextraButton has no post-hoc setter), but the Handle it needs to
        // cancel doesn't exist until runBatch() returns below - so it closes over a one-element
        // holder array instead, filled in once runBatch() hands back its Handle.
        final DeckTesterSimulator.Handle[] handleHolder = new DeckTesterSimulator.Handle[1];
        TextraButton endTestButton = Controls.newTextButton("End Test", () -> {
            if (handleHolder[0] != null)
                handleHolder[0].cancel();
        });
        progressDialog.getButtonTable().add(endTestButton).width(240f).row();
        progressDialog.setKeepWithinStage(true);
        showDialog(progressDialog);

        handleHolder[0] = DeckTesterSimulator.runBatch(nameA, deckA, nameB, deckB, count,
                completed -> progressLabel.setText("Simulating matches... (" + completed + "/" + count + " complete)"),
                result -> {
                    removeDialog();
                    enable = true;
                    boolean endedEarly = result.completed < result.total;
                    String resultText = nameA + " won " + result.deckAWins + "\n"
                            + nameB + " won " + result.deckBWins
                            + (result.draws > 0 ? "\nDraws/timeouts: " + result.draws : "")
                            + (endedEarly ? "\n(ended early - " + result.completed + "/" + result.total + " games ran)" : "");
                    showDialog(createGenericDialog("Deck Tester Results", resultText,
                            Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, this::removeDialog));
                });
    }

    /** Launches an ordinary duel where the AI pilots a specific one of the PLAYER's own saved
     *  decks (via the new EnemyData.fixedDeck field) while the player pilots another of their own
     *  saved decks (via a temporary selected-deck-slot swap, restored immediately after
     *  initDuels() has synchronously copied it - see EnemyData.fixedDeck's own comment for why
     *  this doesn't need to persist any longer than that). No ante, no rewards, no bracket - this
     *  is purely for the player to test decks against each other, not to progress the Arena run. */
    private void launchDeckTester(int playerDeckIndex, int aiDeckIndex) {
        EnemyData base = WorldData.getEnemy("Doppelganger");
        if (base == null)
            return;
        EnemyData testerData = new EnemyData(base);
        testerData.copyPlayerDeck = false;
        testerData.fixedDeck = Current.player().getDeck(aiDeckIndex);
        testerData.nameOverride = "Deck Tester";
        testerData.noAnte = true;
        testerData.rewards = new RewardData[0];
        EnemySprite testerEnemy = new EnemySprite(testerData);

        int originalSlot = Current.player().getSelectedDeckIndex();
        Current.player().setSelectedDeckSlot(playerDeckIndex);
        deckTesterMatch = true;
        enable = false;
        DuelScene duelScene = DuelScene.instance();
        duelScene.initDuels(WorldStage.getInstance().getPlayerSprite(), testerEnemy, false, null);
        Current.player().setSelectedDeckSlot(originalSlot);
        FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(new TransitionScreen(() ->
                Forge.switchScene(duelScene),
                ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                testerEnemy.getAtlasPath(), Current.player().getName(), testerEnemy.getName())));
    }

    /** Deck Tester "Simulated" mode (user spec, 2026-08-13) - both decks AI-piloted, a watchable
     *  auto-played match instead of the player piloting one side. Identical shell trick as
     *  launchDeckTester() above (a "Doppelganger" EnemyData clone with a fixedDeck), the only
     *  difference is DuelScene.initDuels()'s new aiControlsPlayerSide=true - the temporary
     *  selected-deck-slot swap is still needed since that's still how the "player" seat's deck
     *  gets sourced, it's just AI-controlled now rather than human-controlled. No ante, no
     *  rewards, no bracket - purely for comparing two decks against each other. */
    private void launchDeckTesterSimulated(int deckAIndex, int deckBIndex) {
        EnemyData base = WorldData.getEnemy("Doppelganger");
        if (base == null)
            return;
        EnemyData testerData = new EnemyData(base);
        testerData.copyPlayerDeck = false;
        testerData.fixedDeck = Current.player().getDeck(deckBIndex);
        testerData.nameOverride = "Deck Tester";
        testerData.noAnte = true;
        testerData.rewards = new RewardData[0];
        EnemySprite testerEnemy = new EnemySprite(testerData);

        int originalSlot = Current.player().getSelectedDeckIndex();
        Current.player().setSelectedDeckSlot(deckAIndex);
        deckTesterMatch = true;
        enable = false;
        DuelScene duelScene = DuelScene.instance();
        duelScene.initDuels(WorldStage.getInstance().getPlayerSprite(), testerEnemy, false, null, true);
        Current.player().setSelectedDeckSlot(originalSlot);
        FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(new TransitionScreen(() ->
                Forge.switchScene(duelScene),
                ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                testerEnemy.getAtlasPath(), Current.player().getName(), testerEnemy.getName())));
    }

    private void showAreYouSure() {
        if (concedeDialog == null) {
            concedeDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblConcedeTitle"),
                    "\n" + Forge.getLocalizer().getMessage("lblConcedeCurrentGame"),
                    Forge.getLocalizer().getMessage("lblYes"),
                    Forge.getLocalizer().getMessage("lblNo"), () -> {
                        this.lose();
                        removeDialog();
                    }, this::removeDialog);
        }
        showDialog(concedeDialog);
    }

    private void lose() {
        doneButton.setText("[%80][+Exit]");
        doneButton.layout();
        startButton.setDisabled(true);
        arenaStarted = false;
        // Round 586 (the user: "if you play and lose, the roster should reset again for the day"): the next visit draws
        // a new field (dailyBracketSeed). A loss or a concession; a win closes the venue for the week anyway.
        if (bracketVenue != null) {
            int losses = WorldSave.getCurrentSave().getWorld().addArenaLoss(bracketVenue);
            System.out.println("[TFR-ArenaTier] bracket lost at " + bracketVenue + " - loss " + losses
                    + " today, the next visit draws a new field");
            bracketVenue = null;
        }
        AdventureQuestController.instance().updateArenaComplete(false);
        AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
    }

    private void startDialog() {
        if (startDialog == null) {
            startDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblStart"),
                    Forge.getLocalizer().getMessage("lblStartArena"), Forge.getLocalizer().getMessage("lblYes"),
                    Forge.getLocalizer().getMessage("lblNo"), () -> {
                        this.startArena();
                        removeDialog();
                    }, this::removeDialog);
        }
        showDialog(startDialog);
    }

    private void startButton() {
        if (!enable)
            return;
        // Round 141: refuse the click, not just grey the button - setDisabled() leaves the handler
        // attached, and a silent no-op here would read as a broken button.
        if (roundsWon == 0 && weeklyArenaLocked()) {
            notifyWeeklyArenaLocked();
            return;
        }
        if (roundsWon == 0) {
            startDialog();
        } else {
            startRound();
        }
    }

    int roundsWon = 0;

    private void startArena() {
        // Same setDisabled()-doesn't-gate-clicks trap the Capital toll had (2026-08-30 negative
        // gold report - see WorldStage.showCapitalTollDialog and AdventurePlayer.takeGold): the
        // only affordability check for the entry fee was startButton.setDisabled() in
        // loadArenaData(), which greys the button without detaching its handler. Re-checked here,
        // at the point the fee is actually taken, so a still-live click cannot start a run the
        // player cannot pay for.
        if (arenaData != null && arenaData.entryFee > Current.player().getGold()) {
            System.out.println("[TFR-Gold] Arena start refused - entry fee " + arenaData.entryFee
                    + " exceeds player gold " + Current.player().getGold());
            return;
        }
        // Round 141: last gate before the fee is taken, so no path can charge for a run this venue
        // is closed for.
        if (weeklyArenaLocked()) {
            notifyWeeklyArenaLocked();
            return;
        }
        enable = false;
        goldLabel.setVisible(false);
        arenaStarted = true;
        startButton.setText("[%80][+OK]");
        startButton.layout();
        doneButton.setText("[%80][+Exit]");
        doneButton.layout();
        Forge.setCursor(null, Forge.magnifyToggle ? "1" : "2");
        Current.player().takeGold(arenaData.entryFee);
        refreshArenaBuildingButtons(); // hide Upgrade/toggle for the duration of the run
        startRound();
    }

    @Override
    public void setWinner(boolean winner, boolean isArena) {
        // Deck Tester (2026-08-11) - DuelScene.afterGameEnd() invokes this IAfterMatch callback
        // after ANY duel launched while ArenaScene was the active scene, bracket or not. A Deck
        // Tester match has no bracket state (fighters/enemies/roundsWon are whatever the last real
        // Arena run left them at, possibly empty) - skip the bracket logic entirely and just
        // restore the screen.
        if (deckTesterMatch) {
            deckTesterMatch = false;
            enable = true;
            refreshArenaBuildingButtons();
            return;
        }
        // Round 216: a Coin Challenge is a single duel with no bracket behind it - same shape as the
        // Deck Tester above. Winning returns the coin; losing costs only the entry fee already paid
        // (the gold penalty was waived before the duel, and the fight carries noAnte).
        if (coinChallengeMatch) {
            String foe = coinChallengeFoe;
            String recordName = coinChallengeRecordName;
            coinChallengeMatch = false;
            coinChallengeFoe = null;
            coinChallengeRecordName = null;
            if (winner)
                noteArenaWin(recordName, "Coin Challenge"); // round 742
            // Round 220 (post-v1.10 review): the waiver is one-shot and only defeated() consumes it -
            // and defeated() runs from MapStage/WorldStage.setWinner(), never from this scene. So on
            // THIS path nobody consumes it, win or lose, and round 216 cleared it on the loss branch
            // only: a WON challenge left it armed, and the player's next ordinary defeat that session
            // cost no gold. Cleared unconditionally, before either outcome is handled.
            Current.player().clearSuppressDefeatGoldLoss();
            if (winner && foe != null) {
                // Round 221 (user, after winning one back: "Let's make the normal reward screen when I
                // get my coin back a card with the coin on it"). Same loot page the bracket payout and
                // every ordinary win use: appendCoinRansomReward() clears the mark and appends the
                // coin as an Item tile, granted when the page is dismissed - so the reclaim is SEEN.
                // Round 216's direct grant survives only as that method's own fallback (a missing
                // items.json entry), in which case the page has nothing to show and the corner
                // notification says it instead.
                Array<Reward> loot = new Array<>();
                boolean paid = Current.player().appendCoinRansomReward(loot, foe);
                System.out.println("[TFR-CoinChallenge] beat " + foe + " -> "
                        + (loot.size > 0 ? "Bronze Coin on the loot page"
                            : paid ? "Bronze Coin reclaimed (direct grant - the loot tile could not be built)"
                                   : "NOT reclaimed - the mark was already gone"));
                enable = true;
                refreshArenaBuildingButtons();
                if (loot.size > 0) {
                    RewardScene.instance().loadRewards(loot, RewardScene.Type.Loot, null);
                    Forge.switchScene(RewardScene.instance());
                } else {
                    GameHUD.getInstance().addNotification(paid
                            ? "You won your Bronze Challenge Coin back from " + foe + "."
                            : foe + " no longer held your coin.");
                }
                return;
            } else {
                System.out.println("[TFR-CoinChallenge] lost to " + foe + " - coin stays with them,"
                        + " no gold penalty beyond the entry fee");
                GameHUD.getInstance().addNotification(foe + " keeps your Bronze Challenge Coin."
                        + " You can challenge them again next week.");
            }
            enable = true;
            refreshArenaBuildingButtons();
            return;
        }
        enable = false;
        Array<ArenaRecord> winners = new Array<>();
        Array<EnemySprite> winnersEnemies = new Array<>();
        for (int i = 0; i < fighters.size - 2; i += 2) {
            boolean leftWon = resolveAiMatch(enemies.get(i).getData(), enemies.get(i + 1).getData());
            if (leftWon) {
                winners.add(fighters.get(i));
                winnersEnemies.add(enemies.get(i));
                moveFighter(fighters.get(i).actor, true);
                markLostFighter(fighters.get(i + 1).actor);
            } else {
                markLostFighter(fighters.get(i).actor);
                moveFighter(fighters.get(i + 1).actor, false);
                winners.add(fighters.get(i + 1));
                winnersEnemies.add(enemies.get(i + 1));
            }
        }
        if (winner) {
            markLostFighter(fighters.get(fighters.size - 2).actor);
            moveFighter(fighters.get(fighters.size - 1).actor, false);
            winners.add(fighters.get(fighters.size - 1));
            roundsWon++;
            // The player's opponent this round is always the LAST enemy (see startRound()) -
            // remembered for the Challenge Arena's last-defeated-foe card drop in done().
            lastDefeatedEnemyData = enemies.get(enemies.size - 1).getData();
            defeatedThisBracket.add(lastDefeatedEnemyData); // round 133: one themed card per round won
            // Round 311: a beaten champion's deck, as it just played - done() pays one Rare from it.
            if (lastDefeatedEnemyData.spawnRate <= 0 && lastDefeatedEnemyData.rewards != null
                    && lastDefeatedEnemyData.rewards.length > 0)
                beatenChampions.add(new BeatenChampion(lastDefeatedEnemyData.getName(), Current.latestDeck()));
            // Bronze Coin ransom (user request 2026-09-01): note the foe now, pay the coin out in
            // done() with the rest of the bracket's loot. Only recorded - owesCoinRansom() is
            // re-checked at payout time, so a name noted here that somehow stops being owed
            // simply pays nothing.
            //
            // Keyed on the SPRITE's getName(), not lastDefeatedEnemyData.getName(): the mark was
            // written by DuelScene from `enemy.getName()`, which returns a map-authored
            // nameOverride when one is present and only falls through to EnemyData's name
            // otherwise. Arena enemies do not carry overrides today, so the two agree - but
            // reading it off the sprite means they cannot silently diverge later, and a
            // mismatched key here would fail by never returning the coin.
            String beatenName = enemies.get(enemies.size - 1).getName();
            noteArenaWin(beatenName, "bracket round " + roundsWon); // round 742
            if (Current.player().owesCoinRansom(beatenName)
                    && !coinRansomFoesBeaten.contains(beatenName, false)) {
                coinRansomFoesBeaten.add(beatenName);
                // Noted now, paid in done(). Logged at BOTH ends (user request 2026-09-02) because
                // the two are separated by the rest of the bracket - if the coin never arrives,
                // this line tells you whether the problem was noticing the foe or paying out.
                System.out.println("[TFR-ArenaCoin] noted " + beatenName + " holds a Bronze Coin"
                        + " - beaten in round " + roundsWon + "/" + arenaData.rounds
                        + ", pending payout at bracket end (" + coinRansomFoesBeaten.size
                        + " pending)");
            }
        } else {
            markLostFighter(fighters.get(fighters.size - 1).actor);
            moveFighter(fighters.get(fighters.size - 2).actor, true);
            winners.add(fighters.get(fighters.size - 2));
            lose();
        }

        fighters = winners;
        enemies = winnersEnemies;
        if (roundsWon >= arenaData.rounds) {
            arenaStarted = false;
            startButton.setDisabled(true);
            doneButton.setText("[%80][+Exit]");
            doneButton.layout();
            AdventureQuestController.instance().updateArenaComplete(true);
            AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
            forge.adventure.util.Ascendance.onArenaBracketWon(); // round 493
        }
        if (!Forge.isLandscapeMode())
            drawArena();//update
    }

    /**
     * Decide an AI-vs-AI bracket match. True when the LEFT side advances.
     * <p>
     * Round 190, user: "currently normal arena is a 50/50 chance for AI vs. AI. Let's make that
     * 60/40 for the higher ranked opponent." It was never a flat coin flip - the original roll was
     * {@code rand.nextInt(lifeLeft + lifeRight) < lifeLeft}, i.e. weighted by life, which lands
     * near 50/50 only because two arena foes usually have similar life.
     * <p>
     * So the tier rule applies only where there IS a higher rank to favour, and an equal-tier
     * pairing keeps that original life-weighted roll rather than being flattened to a true coin
     * flip - it is the better tiebreaker of the two, and it is what the bracket has always done.
     */
    private boolean resolveAiMatch(EnemyData left, EnemyData right) {
        int leftRank = EnemyData.tierRank(left.tier);
        int rightRank = EnemyData.tierRank(right.tier);
        if (leftRank != rightRank) {
            int favored = Math.max(0, Math.min(100, Config.instance().getTuningData().arenaHigherTierWinPercent));
            int chanceLeftWins = leftRank > rightRank ? favored : 100 - favored;
            boolean leftWon = rand.nextInt(100) < chanceLeftWins;
            System.out.println("[TFR-ArenaSim] " + left.getName() + " (" + EnemyData.tierDisplayName(left.tier)
                    + ") vs " + right.getName() + " (" + EnemyData.tierDisplayName(right.tier)
                    + "): higher tier favoured " + favored + "% -> "
                    + (leftWon ? left.getName() : right.getName()) + " advances");
            return leftWon;
        }
        // Equal tier: the original life-weighted roll. Guarded because nextInt(0) throws, and two
        // enemies both at 0 life is a data error rather than something to crash the bracket on.
        int matchHP = left.life + right.life;
        if (matchHP <= 0)
            return rand.nextBoolean();
        return rand.nextInt(matchHP) < left.life;
    }

    private void moveFighter(Actor actor, boolean leftPlayer) {
        Image spotImg = new Image(upWin);
        double stepsToTheSide = Math.pow(2, roundsWon);
        float widthDiff = actor.getWidth() - spotImg.getWidth();
        spotImg.setPosition(actor.getX() + widthDiff / 2, actor.getY() + gridSize + widthDiff / 2);
        arenaPlane.addActor(spotImg);
        for (int i = 0; i < stepsToTheSide; i++) {
            Image leftImg;
            if (i == 0)
                leftImg = new Image(leftPlayer ? edgeWin : edgeWinM);
            else
                leftImg = new Image(sideWin);
            leftImg.setPosition(actor.getX() + (i * (leftPlayer ? 1 : -1)) * gridSize + widthDiff / 2, actor.getY() + gridSize * 2 + widthDiff / 2);
            arenaPlane.addActor(leftImg);
        }
        if (Forge.isLandscapeMode()) {
            actor.toFront();
            for (int i = 0; i < fighters.size; i++) { // round 532: the tier bar climbs with its portrait
                ArenaRecord record = fighters.get(i);
                if (record.actor == actor && record.tierBar != null) {
                    record.tierBar.toFront();
                    record.tierBar.addAction(Actions.sequence(Actions.moveBy(0f, gridSize * 2f, 1),
                            Actions.moveBy((float) (gridSize * stepsToTheSide * (leftPlayer ? 1 : -1)), 0f, 1)));
                }
            }
            actor.addAction(Actions.sequence(Actions.moveBy(0f, gridSize * 2f, 1), Actions.moveBy((float) (gridSize * stepsToTheSide * (leftPlayer ? 1 : -1)), 0f, 1), new Action() {
                @Override
                public boolean act(float v) {
                    enable = true;
                    return true;
                }
            }));
        } else {
            enable = true;
        }
    }

    /** "WU" -> {"white","blue"} etc., matching the color-name strings the arena reward tables'
     *  own "colors" entries use (see CardPredicate). Null for empty/colorless - no color filter,
     *  so a colorless foe's drop can be any rare+, artifacts included. */
    private static String[] colorNamesFor(String colorLetters) {
        if (colorLetters == null || colorLetters.isEmpty())
            return null;
        java.util.List<String> names = new java.util.ArrayList<>();
        for (char c : colorLetters.toUpperCase().toCharArray()) {
            switch (c) {
                case 'W': names.add("white"); break;
                case 'U': names.add("blue"); break;
                case 'B': names.add("black"); break;
                case 'R': names.add("red"); break;
                case 'G': names.add("green"); break;
            }
        }
        return names.isEmpty() ? null : names.toArray(new String[0]);
    }

    private void markLostFighter(Actor fighter) {
        Image lost = new Image(lostOverlay);
        float widthDiff = fighter.getWidth() - lost.getWidth();
        float heightDiff = fighter.getHeight() - lost.getHeight();
        lost.setPosition(fighter.getX() + widthDiff / 2, fighter.getY() + heightDiff / 2);
        arenaPlane.addActor(lost);
    }

    /**
     * Shrink a bracket portrait to fit its fighter spot, keeping its aspect ratio.
     * <p>
     * Round 186. The bracket only ever CENTRED a fighter in its 20x20 spot - it never sized one -
     * which was invisible while every Avatar region in the game was 16x16. The 2026-09-11 art
     * import brought in portraits up to 195x195 (the_maimed_demon_king), so 208 of the 960 Avatar
     * regions are now larger than the spot and a bracket drew them at full size, one enemy face
     * swallowing half the board.
     * <p>
     * Deliberately local to the bracket: the duel screen takes the same Sprite through a different
     * path (DuelScene puts it straight into FSkin's avatar map), so duel portraits keep the full
     * resolution the import was done for.
     */
    private void fitToFighterSpot(Actor fighter) {
        float w = fighter.getWidth();
        float h = fighter.getHeight();
        if (w <= 0f || h <= 0f)
            return;
        float max = gridSize * ARENA_PORTRAIT_FILL;
        if (w <= max && h <= max)
            return;  // the 16x16 originals are already inside the spot - leave them untouched
        float scale = Math.min(max / w, max / h);
        fighter.setSize(w * scale, h * scale);
    }

    boolean started = false;

    private void startRound() {
        if (started)
            return;
        started = true;
        DuelScene duelScene = DuelScene.instance();
        EnemySprite enemy = enemies.get(enemies.size - 1);
        FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(new TransitionScreen(() -> {
            started = false;
            duelScene.initDuels(WorldStage.getInstance().getPlayerSprite(), enemy, true, null);
            MapStage map = MapStage.getInstance();
            duelScene.setEffectLayers(map.getBiomeEffect(), map.getDungeonEffect(), map.ignoresGlobalEffect());
            Forge.switchScene(duelScene);
        }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(), enemy.getAtlasPath(), Current.player().getName(), enemy.getTieredDisplayName())
                .withEnemyStatKey(enemy.getName())));
    }

    /**
     * Raw names of coin-holding enemies the player has beaten in the bracket currently running.
     * The mark itself is deliberately NOT cleared when the round is won - only in done(), where
     * the coin is actually paid out (user request 2026-09-01: "For Arena matches, add it to the
     * final arena payout"). Clearing early would lose the coin outright for a player who wins the
     * round and then quits the arena without collecting, since the bracket's rewards are assembled
     * once, at the end. Cleared at the start of every bracket so a previous run's names cannot
     * leak into this one's payout.
     */
    private final Array<String> coinRansomFoesBeaten = new Array<>();

    public boolean start() {
        return true;
    }

    /**
     * Round 136: keep at most {@code max} Item rewards, the most valuable ones, and drop the rest.
     * Ties and items missing from the catalog sort last but keep their relative order, so the
     * result is stable. Everything that is not an Item - gold, cards, shards - is untouched.
     */
    private void capArenaItems(Array<Reward> data, int max) {
        Array<Integer> itemIndexes = new Array<>();
        for (int i = 0; i < data.size; i++) {
            if (data.get(i).getType() == Reward.Type.Item)
                itemIndexes.add(i);
        }
        if (itemIndexes.size <= max)
            return;
        // Sort a copy of the indexes by the item's own catalog cost, most valuable first.
        java.util.List<Integer> byValue = new java.util.ArrayList<>();
        for (Integer idx : new Array.ArrayIterator<>(itemIndexes))
            byValue.add(idx);
        byValue.sort((a, b) -> {
            int costA = data.get(a).getItem() == null ? -1 : data.get(a).getItem().cost;
            int costB = data.get(b).getItem() == null ? -1 : data.get(b).getItem().cost;
            return Integer.compare(costB, costA);
        });
        java.util.Set<Integer> keep = new java.util.HashSet<>(byValue.subList(0, max));
        StringBuilder kept = new StringBuilder();
        StringBuilder dropped = new StringBuilder();
        for (Integer idx : byValue) {
            forge.adventure.data.ItemData item = data.get(idx).getItem();
            String label = (item == null ? "(unknown)" : item.name + " " + item.cost);
            (keep.contains(idx) ? kept : dropped).append(label).append("; ");
        }
        // Remove from the back so the earlier indexes stay valid.
        for (int i = data.size - 1; i >= 0; i--) {
            if (data.get(i).getType() == Reward.Type.Item && !keep.contains(i))
                data.removeIndex(i);
        }
        System.out.println("[TFR-ArenaPayout] item cap: " + itemIndexes.size + " rolled -> keeping the "
                + max + " most valuable [" + kept + "], dropped [" + dropped + "]");
    }


    /**
     * Round 135: the weekly-win ledger key for the arena currently loaded, or null for a bracket
     * that is not location-bound (the Chest's Illegal Arena is a one-off world event with no POI
     * behind it, and the Deck Tester is not a tournament at all).
     * <p>
     * The five AI capitals key off their own POI id, so each is its own location. The player's own
     * arena splits by MODE rather than by building level, which is what makes "level 1 and level 2
     * player arenas are their own location" true in practice: level 2 is exactly the Challenging
     * pool, and a level-2 arena toggled back to Normal is still the level-1 tournament.
     */
    private String weeklyArenaKey() {
        if (arenaMapStage == null || TileMapScene.instance().rootPoint == null)
            return null;
        return weeklyArenaKeyFor(TileMapScene.instance().rootPoint.getID(), challengeMode);
    }

    /** Round 226: the ledger key for one venue. Shared with MapViewScene's Reputation view, so the
     *  map's countdown and the arena's own lock can never key differently. */
    public static String weeklyArenaKeyFor(String poiId, boolean challenge) {
        return poiId + (challenge ? ":L2" : ":L1");
    }

    /** Round 226, retimed in round 287: whole days until the weekly arena allowance resets. The
     *  week now runs days 1-7, 8-14, ... (World.getCurrentWeek), so the allowance returns on days
     *  8, 15, 22 and the countdown is 7 - ((day - 1) mod 7). floorMod for the same day-0 reason the
     *  week itself uses floorDiv. This MUST track getCurrentWeek(): if the two disagree the arena
     *  tells the player a number of days that is not when it actually reopens. */
    public static int daysUntilWeeklyReset(forge.adventure.world.World world) {
        return 7 - Math.floorMod(world.getCurrentDay() - 1, 7);
    }

    /** Round 226: 0 when this venue is open to the player right now, otherwise the days until it
     *  reopens. The same test weeklyArenaLocked() applies: a recorded win in the CURRENT week. */
    public static int weeklyLockDaysLeft(forge.adventure.world.World world, String poiId, boolean challenge) {
        if (world == null || poiId == null)
            return 0;
        Integer wonOn = world.getArenaWinWeek().get(weeklyArenaKeyFor(poiId, challenge));
        return wonOn != null && wonOn == world.getCurrentWeek() ? daysUntilWeeklyReset(world) : 0;
    }

    /** Round 226: map flags on a PLAYER holding's changes, so the mini-map can tell that its arena is
     *  in use - and whether it has the Level 2 Challenging venue - without knowing the arena's map
     *  object id. mapFlags already persist with the town, so this adds no save field. */
    public static final String ARENA_SEEN_FLAG = "arenaSeen";
    public static final String ARENA_LEVEL2_FLAG = "arenaLevel2";

    /** Round 226: note this arena on its town's mapFlags - see the two constants above. Player
     *  holdings only, and only on planes that have the arena upgrade economy at all. */
    private void rememberArenaOnMapFlags() {
        if (arenaMapStage == null || arenaMapStage.getChanges() == null
                || !Config.instance().getConfigData().arenaUpgradesEnabled
                || !TownRestoration.isCurrentTownPlayerOwned(arenaMapStage.getChanges()))
            return;
        java.util.Map<String, Byte> flags = arenaMapStage.getChanges().getMapFlags();
        flags.put(ARENA_SEEN_FLAG, (byte) 1);
        if (arenaBuildingLevel() >= 2)
            flags.put(ARENA_LEVEL2_FLAG, (byte) 1);
    }

    /**
     * Round 141 (user correction 2026-09-07): "The player should not be able to 'Enter' the arena,
     * if they have won in the current week. So they can't play at all if they have won."
     * <p>
     * Round 135 read the spec as gating the PAYOUT, which let a player still enter, pay the fee and
     * fight for nothing. The lock now sits on entry instead, in the three places that matter: the
     * button's enabled state, the click handler (setDisabled() greys a button without detaching its
     * handler - the same trap the entry-fee check and the Capitol toll were both caught by), and
     * startArena() where the fee is actually taken. done()'s own check stays as a backstop.
     */
    private boolean weeklyArenaLocked() {
        String weeklyKey = weeklyArenaKey();
        if (weeklyKey == null)
            return false;
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        Integer wonOn = world.getArenaWinWeek().get(weeklyKey);
        return wonOn != null && wonOn == world.getCurrentWeek();
    }

    /** Round 216: whole days until this arena's weekly win allowance resets. Delegates, so the
     *  round-287 retiming (weeks run 1-7, resets on 8/15/22) is stated in exactly one place. */
    private int weeklyArenaDaysLeft() {
        return daysUntilWeeklyReset(WorldSave.getCurrentSave().getWorld());
    }

    /** Shared refusal message, so the button, the click and the fee point all say the same thing. */
    private void notifyWeeklyArenaLocked() {
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        int daysLeft = weeklyArenaDaysLeft();
        System.out.println("[TFR-ArenaWeekly] " + weeklyArenaKey() + ": entry refused, already won in week "
                + world.getCurrentWeek() + " (day " + world.getCurrentDay() + ")");
        GameHUD.getInstance().addNotification("You have already won this arena's tournament this week."
                + " It reopens in " + daysLeft + (daysLeft == 1 ? " day." : " days."));
    }

    public boolean done() {
        GameHUD.getInstance().getTouchpad().setVisible(false);
        Forge.switchToLast();
        // Round 135 (user spec): one tournament WIN per location per week. Entering and fighting
        // are never blocked - only a completed bracket's payout is, and only after this location
        // has already paid one out in the current week. A partial run (rounds won, bracket lost)
        // is not a tournament win, so it neither consumes the week's allowance nor is blocked by
        // it. Weeks run days 1-7, 8-14, ... (World.weekOf, rounds 287-288), so the allowance returns
        // the moment the week number ticks over, on day 8, 15, 22.
        boolean fullBracketWin = arenaData != null && roundsWon == arenaData.rounds;
        String weeklyKey = weeklyArenaKey();
        if (fullBracketWin && weeklyKey != null) {
            forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
            int week = world.getCurrentWeek();
            Integer wonOn = world.getArenaWinWeek().get(weeklyKey);
            if (wonOn != null && wonOn == week) {
                System.out.println("[TFR-ArenaWeekly] " + weeklyKey + ": already won a tournament in week "
                        + week + " (day " + world.getCurrentDay() + ") - payout suppressed");
                GameHUD.getInstance().addNotification("You have already taken this arena's prize this week."
                        + " Come back after the week turns.");
                coinRansomFoesBeaten.clear();
                defeatedThisBracket.clear();
                beatenChampions.clear(); // round 311
                return true;
            }
            world.recordArenaWin(weeklyKey, week); // round 728: the win it replaces counts toward next week's odds
            System.out.println("[TFR-ArenaWeekly] " + weeklyKey + ": tournament win recorded for week "
                    + week + " (day " + world.getCurrentDay() + ") - next payout here from week " + (week + 1));
            // Round 713 (the user: "Add all four Notices gaps: arena wins/champion ..."): the win said nothing before -
            // the loot screen paid it and the log never knew.
            forge.adventure.pointofintrest.PointOfInterest venue = TileMapScene.instance().rootPoint;
            // Round 715: and what the win costs every other arena's draw for the rest of the week.
            int weekWins = arenaWinsThisWeek(world, null);
            forge.adventure.util.TfrAchievements.onArenaWon(weekWins); // round 718: Grand Circuit
            System.out.println("[TFR-ArenaChampion] " + weeklyKey + ": win " + weekWins + " of week " + week
                    + " - other arenas draw at least " + weekWins + " Archmage(s) until day " + (world.getCurrentDay() + daysUntilWeeklyReset(world)));
            GameHUD.getInstance().addNotification("Arena tournament won" + (venue == null ? "" : " at " + venue.getDisplayName())
                    + (challengeMode ? " (Challenging)" : "") + "! Other arenas this week draw at least " + weekWins
                    + (weekWins == 1 ? " Archmage." : " Archmages."));
        }
        if (roundsWon != 0) {
            Array<Reward> data = new Array<>();
            for (int i = 0; i < roundsWon; i++) {
                for (int j = 0; j < arenaData.rewards[i].length; j++) {
                    Array<Reward> rolled = arenaData.rewards[i][j].generate(false, null, true);
                    // Round 629: a set piece the player already owns gives way to one of the same set they lack.
                    forge.adventure.util.ItemSets.preferUnownedSetPieces(rolled, arenaData.rewards[i][j].itemNames,
                            forge.util.MyRandom.getRandom());
                    data.addAll(rolled);
                }
            }
            // Round 311 (user: "Beating a 'Champion' there, should not trigger the Champion reward payout. Just a
            // Rare card from their deck. And only the ones you defeat."): the champion bounty that stood here paid
            // EVERY arena-only enemy in a won bracket its whole reward list - the ones the simulation knocked out
            // before the player met them included (the user's level-2 run: Twister of Time and Elf Queen Guay, never
            // fought, ~23 cards and 3,000 gold between them). Now each champion the player actually beats hands over
            // one Rare from the deck it played, whether or not the bracket is won; their own lists pay out where they
            // roam instead (RoamingChampions).
            for (BeatenChampion champion : beatenChampions) {
                Reward rare = champion.rareFromDeck();
                if (rare != null)
                    data.add(rare);
                System.out.println("[TFR-ArenaChampion] " + champion.name + " beaten: "
                        + (rare != null ? "one " + rare.getCard().getRarity() + " from its deck - " + rare.getCard().getName()
                                : "its deck held nothing to give (" + champion.deck.size() + " card(s))"));
                // Round 713: one line per champion beaten, bracket won or not (the payout above already is).
                GameHUD.getInstance().addNotification("Arena champion " + champion.name + " beaten"
                        + (rare != null ? " - " + rare.getCard().getName() + " from its deck." : "."));
            }
            // Last-defeated-foe drop (user spec 2026-08-12, Challenge only): "you get 1 card
            // (rare+) from the last duel you win... + regular rewards" - a Rare-or-Mythic card
            // in the beaten enemy's colors, so every champion in the pool has a themed drop
            // comparable to the 5 arena-exclusive champions' signature bounty. Applies to the
            // last round WON even on a partial run (lose round 2 -> the drop is themed to the
            // round-1 opponent).
            // Round 133 (user spec 2026-09-07, after a single level-1 Capitol win paid out six
            // items): the Player Capitol level-1 and AI-capital brackets pay ONE rare+ card per
            // round won, themed to the enemy beaten in THAT round - so losing round 3 still leaves
            // you the cards from rounds 1 and 2. The gold comes from the round tables (200/150/150,
            // cumulative 200/350/500) and the single win item is the last table's guaranteed entry;
            // every probabilistic item roll was removed from those six maps in the same round.
            // Mutually exclusive with the Challenge drop below - tierWeighted requires !isChallenge.
            if (capitolPayoutBracket || challengePayoutBracket) {
                // Round 134: the level-2 Challenging bracket caps Mythics at two across the whole
                // payout (user spec). Counted from the cards actually produced, not from the roll,
                // and once the cap is reached the remaining draws ask for Rare only.
                int mythics = 0;
                for (EnemyData foe : new Array.ArrayIterator<>(defeatedThisBracket)) {
                    if (foe == null)
                        continue;
                    boolean capped = challengePayoutBracket && mythics >= 2;
                    RewardData themed = new RewardData();
                    themed.type = "card";
                    themed.count = 1;
                    themed.rarity = capped ? new String[]{"Rare"} : new String[]{"Rare", "Mythic Rare"};
                    String[] foeColors = colorNamesFor(foe.colors);
                    if (foeColors != null)
                        themed.colors = foeColors;
                    Array<Reward> themedCards = themed.generate(false, null, true);
                    for (Reward r : new Array.ArrayIterator<>(themedCards)) {
                        if (r.getCard() != null && r.getCard().getRarity() == forge.card.CardRarity.MythicRare)
                            mythics++;
                    }
                    data.addAll(themedCards);
                }
                // Round 134 (user spec): "the probability to get a common from the wider item pool.
                // 0.3 per round, from rounds 2 on, with a max of 1 additional common item." Rolled
                // here rather than as reward-table entries because the tables cannot express a cap
                // across rounds - each entry rolls independently. The Chest's arena takes the same
                // shape at better odds and one rarity band up.
                String bonusItem = null;
                if (capitolPayoutBracket) {
                    float chance = chestArenaBracket ? 0.4f : 0.3f;
                    String band = chestArenaBracket ? "Uncommon" : "Common";
                    for (int round = 2; round <= roundsWon && bonusItem == null; round++) {
                        if (forge.util.MyRandom.getRandom().nextFloat() < chance) {
                            RewardData bonus = new RewardData();
                            bonus.type = "item";
                            bonus.count = 1;
                            bonus.itemRarity = band;
                            Array<Reward> rolled = bonus.generate(false, null, true);
                            if (rolled.size > 0) {
                                data.addAll(rolled);
                                bonusItem = band;
                            }
                        }
                    }
                }
                System.out.println("[TFR-ArenaPayout] " + (challengePayoutBracket ? "Level-2 Challenging"
                        : chestArenaBracket ? "Chest Illegal Arena" : "Capitol/AI")
                        + " bracket: " + roundsWon + " round(s) won -> " + defeatedThisBracket.size
                        + " themed rare+ card(s)" + (challengePayoutBracket ? " (mythics " + mythics + "/2 cap)" : "")
                        + " + the round tables' gold"
                        + (roundsWon == arenaData.rounds ? " + the guaranteed win item" : "")
                        + (bonusItem != null ? " + 1 bonus " + bonusItem + " item" : " + no bonus item"));
            }
            if (challengeMode && lastDefeatedEnemyData != null) {
                RewardData foeDrop = new RewardData();
                foeDrop.type = "card";
                foeDrop.count = 1;
                foeDrop.rarity = new String[]{"Rare", "Mythic Rare"};
                String[] foeColors = colorNamesFor(lastDefeatedEnemyData.colors);
                if (foeColors != null)
                    foeDrop.colors = foeColors;
                data.addAll(foeDrop.generate(false, null, true));
            }
            // Round 136 (user clarification 2026-09-07): "Any Arena rewards should never exceed 2
            // items. That's the max that can be won. If there are more than 2 in the pool at the
            // end, take the highest two as the reward." Applied to the assembled loot from EVERY
            // source at once - the round tables, the champion bounty and the bonus roll - because
            // only the total is capped, not any one of them. Level 1, the AI capitals and the
            // Chest arena already topped out at two (one guaranteed win item plus one bonus roll);
            // it is level 2 that needed this, where four tiers rolled per round across three
            // rounds plus the guaranteed item could reach thirteen.
            //
            // Deliberately BEFORE the Bronze Coin reclaim below: that coin is the player's own
            // item being returned after an ante ransom, not loot won here, and dropping it to
            // honour a loot cap would destroy it permanently.
            capArenaItems(data, 2);
            // Bronze Coin ransom reclaim (user request 2026-09-01), paid with the bracket's own
            // loot rather than silently at the moment the round was won. Placed AFTER every other
            // table so the coin reads as a distinct extra rather than getting lost mid-page.
            for (String foe : new Array.ArrayIterator<>(coinRansomFoesBeaten)) {
                boolean paid = Current.player().appendCoinRansomReward(data, foe);
                System.out.println("[TFR-ArenaCoin] bracket payout: " + foe + " -> "
                        + (paid ? "Bronze Coin added to the loot page"
                                : "NOT paid - the mark was already gone (check [TFR-CoinRansom])"));
            }
            if (coinRansomFoesBeaten.isEmpty())
                System.out.println("[TFR-ArenaCoin] bracket payout: no coin-holding foes were"
                        + " beaten this bracket - nothing owed");
            coinRansomFoesBeaten.clear();
            RewardScene.instance().loadRewards(data, RewardScene.Type.EventReward, null); // round 385: upstream 09.30
            Forge.switchScene(RewardScene.instance());
        } else {
            // roundsWon == 0: no reward screen is shown at all, so there is nowhere to put a coin.
            // Nothing is lost - the marks were never cleared, so the coins stay claimable on a
            // future win. Just drop the notes so they cannot leak into the next bracket.
            if (!coinRansomFoesBeaten.isEmpty())
                System.out.println("[TFR-ArenaCoin] bracket ended with 0 rounds won - dropping "
                        + coinRansomFoesBeaten.size + " pending note(s) UNPAID. The ransom marks"
                        + " themselves are untouched, so those coins stay claimable on a later win.");
            coinRansomFoesBeaten.clear();
        }
        return true;
    }

    @Override
    public void act(float delta) {
        stage.act(delta);
    }


    Array<EnemySprite> enemies = new Array<>();
    Array<ArenaRecord> fighters = new Array<>();
    /** Round 311: the champions (spawnRate 0, carrying rewards) the player has beaten in the running bracket, each
     *  with the deck it played - done() pays one Rare from every one of them. */
    private final java.util.List<BeatenChampion> beatenChampions = new java.util.ArrayList<>();

    static final class BeatenChampion { // package-visible for BeatenChampionBanTest (round 1137)
        final String name;
        final java.util.List<forge.item.PaperCard> deck = new java.util.ArrayList<>();

        /** The deck's cards, as an overworld payout's pool: no basic lands, no restricted editions. */
        BeatenChampion(String name, Deck played) {
            this.name = name;
            if (played == null || played.getMain() == null)
                return;
            String[] editions = Config.instance().getConfigData().restrictedEditions;
            java.util.function.Predicate<forge.item.PaperCard> restricted = editions == null ? card -> false
                    : forge.item.PaperCardPredicates.onlyPrintedInEditions(editions);
            for (forge.item.PaperCard card : played.getMain().toFlatList()) {
                if (card == null || card.getRules().getType().isBasicLand() || restricted.test(card))
                    continue;
                deck.add(card);
            }
        }

        /** One Rare from the deck - a Mythic when it holds no Rare, else its rarest card; null for an empty deck. */
        Reward rareFromDeck() {
            forge.item.PaperCard card = rarestAllowed(name, deck, forge.adventure.util.CommanderCards.restricted(),
                    forge.util.MyRandom.getRandom());
            return card == null ? null : new Reward(card, true);
        }

        /** Round 1137 (logs-1216 P3-68: 3ccfa9a6's Recaller of Ancestry paid a Mox Emerald): the rarest card of the
         *  deck that is not on the ban list (restrictedCards, the commander-only group merged in), by name, so the
         *  next rarest card is paid. The champion still plays its own deck; only the payout skips the card, as the
         *  world map's deck loot does (EnemySprite.withoutBannedCards, round 775). One line when a card is skipped. */
        static forge.item.PaperCard rarestAllowed(String champion, java.util.List<forge.item.PaperCard> deck,
                java.util.Set<String> banned, java.util.Random random) {
            java.util.List<forge.item.PaperCard> best = new java.util.ArrayList<>();
            java.util.TreeSet<String> skipped = new java.util.TreeSet<>();
            int bestRank = -1;
            for (forge.item.PaperCard card : deck) {
                if (banned != null && banned.contains(card.getName())) {
                    skipped.add(card.getName());
                    continue;
                }
                int rank = rankOf(card.getRarity());
                if (rank > bestRank) {
                    best.clear();
                    bestRank = rank;
                }
                if (rank == bestRank)
                    best.add(card);
            }
            if (!skipped.isEmpty())
                System.out.println("[TFR-RestrictedCards] " + champion + ": kept " + skipped.size()
                        + " banned card(s) out of the arena champion's payout (" + String.join(", ", skipped)
                        + ") - the champion still plays them");
            if (best.isEmpty())
                return null;
            return best.get(random.nextInt(best.size()));
        }

        private static int rankOf(forge.card.CardRarity rarity) {
            if (rarity == forge.card.CardRarity.Rare)
                return 4;
            if (rarity == forge.card.CardRarity.MythicRare)
                return 3;
            if (rarity == forge.card.CardRarity.Uncommon)
                return 2;
            if (rarity == forge.card.CardRarity.Common)
                return 1;
            return 0;
        }
    }
    // The opponent beaten in the player's most recent round win - drives the Challenge Arena's
    // "1 rare+ card from the last duel you win" drop (user spec 2026-08-12).
    EnemyData lastDefeatedEnemyData = null;
    /** Round 133: every opponent the player has beaten in the bracket currently running, in round
     *  order. The Capitol/AI-capital payout pays ONE rare+ card themed to EACH of them (user spec
     *  2026-09-07: "Lose round 3 - 350g & rare+ card from defeated enemy from round 1 & 2"), where
     *  the older Challenge drop pays a single card themed to the last one only. */
    private final Array<EnemyData> defeatedThisBracket = new Array<>();
    /** Round 133/134: true for the "Capitol table" payout - one rare+ card per round won themed to
     *  that round's opponent, plus (round 134) a single bonus Common item rolled at 0.3 from round
     *  two on. Covers the AI capitals, the Player Capitol's Normal arena at ANY building level (a
     *  level-2 arena in Normal mode plays the level-1 tables, so it should pay the level-1 way too
     *  - round 133 gated this on level < 2 and left that case with gold but no cards), and the
     *  Chest's standalone Illegal Arena. */
    private boolean capitolPayoutBracket = false;
    /** Round 134: the Player Capitol's level-2 CHALLENGING arena. Same per-round themed cards, but
     *  capped at two Mythics across the bracket (user spec) and no bonus-Common roll - its own
     *  four item tiers already carry that weight. */
    private boolean challengePayoutBracket = false;
    /** Round 134: the Chest's Illegal Arena "follows Player Level 1 Arena, but a slightly higher
     *  probability for better items" (user spec) - its bonus roll is 0.4 for an Uncommon rather
     *  than 0.3 for a Common. */
    private boolean chestArenaBracket = false;
    Actor player;

    public void loadArenaData(ArenaData data, long seed) {
        loadArenaData(data, seed, false);
    }

    /** Round 532: the seed of a building's bracket today - the world, the venue (weeklyArenaKey: the place and the mode),
     *  the arena object and level, and the day. Round 586: and the brackets lost there today, so a loss draws a new
     *  field, fixed again until the next loss or the next day. */
    private long dailyBracketSeed(boolean playerOwned) {
        forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
        String venue = weeklyArenaKey();
        long seed = world.getSeed() * 1_000_003L + world.getCurrentDay();
        seed = seed * 31L + (venue == null ? 0 : venue.hashCode());
        seed = seed * 31L + arenaObjectId;
        seed = seed * 31L + (playerOwned ? arenaBuildingLevel() : 0);
        int losses = world.getArenaLossesToday(lossVenueKey());
        // java.util.Random's first draws barely move when its seed moves by a little - adding the count kept the first
        // seat's enemy in the agent test - so a loss scrambles the whole seed. No loss: the round-532 seed, unchanged.
        return losses == 0 ? seed : mix64(seed + losses * 0x9E3779B97F4A7C15L);
    }

    /** Round 586: MurmurHash3's 64-bit finalizer - every input bit moves about half the output bits. */
    private static long mix64(long z) {
        z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
        z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
        return z ^ (z >>> 33);
    }

    /** Round 586: the arena building this bracket is fought at, as World's today's-losses key - the venue and the object. */
    private String lossVenueKey() {
        return weeklyArenaKey() + "#" + arenaObjectId;
    }

    /** Round 586: set when a building's bracket is drawn (null for one with no building behind it) - lose() records the
     *  loss there. */
    private String bracketVenue;

    // Round 532 (the user: "Can we add 4 small bars at the bottom of each portrait showing their level. Long Gold one for
    // Archmage, Slightly shorter Silver for Master, Even shorter, brown for Adept, and a short red line for Apprentice"):
    // a bar on the bottom edge of each enemy's frame, two rows (light over dark) so it reads on the frame's tan edge.
    // Widths in spot pixels (the Spot is 20): Apprentice, Adept, Master, Archmage.
    private static final int[] TIER_BAR_WIDTH = {4, 8, 12, 16};
    private static final int[][] TIER_BAR_COLORS = {{0xe04838ff, 0x902018ff}, {0xb07038ff, 0x6c4020ff},
            {0xe6e8f0ff, 0x9496a8ff}, {0xffd84aff, 0xc08c18ff}};
    // Rebuilt with each bracket (disposed in loadArenaData): a Pixmap-made texture is not managed, so none outlives it.
    private final com.badlogic.gdx.graphics.Texture[] tierBarTextures = new com.badlogic.gdx.graphics.Texture[4];

    private Image tierBar(String tier) {
        int rank = Math.max(0, Math.min(3, EnemyData.tierRank(tier)));
        int w = TIER_BAR_WIDTH[rank];
        if (tierBarTextures[rank] == null) {
            com.badlogic.gdx.graphics.Pixmap pixmap = new com.badlogic.gdx.graphics.Pixmap(w, 2, com.badlogic.gdx.graphics.Pixmap.Format.RGBA8888);
            pixmap.setColor(TIER_BAR_COLORS[rank][0]);
            pixmap.drawLine(0, 0, w - 1, 0);
            pixmap.setColor(TIER_BAR_COLORS[rank][1]);
            pixmap.drawLine(0, 1, w - 1, 1);
            tierBarTextures[rank] = new com.badlogic.gdx.graphics.Texture(pixmap);
            pixmap.dispose();
        }
        Image bar = new Image(tierBarTextures[rank]);
        float unit = gridSize / 20f;
        bar.setSize(w * unit, 2 * unit);
        return bar;
    }

    /** Round 532: an enemy's tier bar, centered a pixel under the spot its portrait sits in - on the dark ground, where
     *  all four colors read (on the frame's own tan edge the brown and silver all but vanished). */
    private void placeTierBar(ArenaRecord record) {
        if (record.tierBar == null)
            return;
        Actor fighter = record.actor;
        float spotX = fighter.getX() - (gridSize - fighter.getWidth()) / 2f;
        float spotY = fighter.getY() - (gridSize - fighter.getHeight()) / 2f;
        record.tierBar.setPosition(spotX + (gridSize - record.tierBar.getWidth()) / 2f,
                spotY - record.tierBar.getHeight() - gridSize / 20f);
        arenaPlane.addActor(record.tierBar);
    }

    /** Round 525: the chance one coin holder joins the player's arena bracket - by how many can: 1 -> 50%, 2 -> 75%,
     *  3 or more -> always. */
    private static final float[] COIN_FOE_CHANCE = {0f, 0.5f, 0.75f, 1f};

    /** Round 525: the enemy holding one of the player's Bronze Coins who joins this bracket, or null. Holders the content
     *  filter excludes or the roster no longer has cannot; in the Level-2 (Challenging) bracket only Masters and
     *  Archmages can, as for its pool (round 475). */
    private EnemyData pickCoinRansomFoe(boolean masterPlusOnly, Random draw) {
        java.util.List<String> holders = Current.player().coinRansomHolders();
        if (holders.isEmpty())
            return null;
        java.util.List<EnemyData> eligible = new java.util.ArrayList<>();
        for (String name : holders) {
            EnemyData data = WorldData.getEnemy(name);
            if (data == null || !ContentFilterTables.isEnemyIncluded(name))
                continue;
            if (masterPlusOnly && EnemyData.tierRank(data.tier) < 2)
                continue;
            eligible.add(data);
        }
        float chance = COIN_FOE_CHANCE[Math.min(eligible.size(), COIN_FOE_CHANCE.length - 1)];
        float roll = draw.nextFloat();
        EnemyData picked = eligible.isEmpty() || roll >= chance ? null : eligible.get(draw.nextInt(eligible.size()));
        System.out.println("[TFR-ArenaCoin] coin holders: " + eligible.size() + " can join of " + holders.size() + " "
                + holders + (masterPlusOnly ? " (Level 2: Master+ only)" : "") + " - chance " + Math.round(chance * 100f)
                + "%, roll " + Math.round(roll * 100f) + " - " + (picked == null ? "none joins" : picked.getName() + " joins"));
        return picked;
    }

    /** Round 594 (the user: "On the Player Arena Lvl 2. At least 2 opponents needs to always be Archmages"). */
    private static final int LEVEL2_MIN_ARCHMAGES = 2;

    /**
     * Round 715 (the user: "in any given week, each time you win a Arena Tournament ... for any other Arena tournament you
     * participate in, there is at least 1 guaranteed Arch-mage in the draw ... This re-sets at the start of the next
     * week"): the tournaments won this week at venues other than {@code exceptKey}. Read from World.arenaWinWeek, which
     * already records the week of each venue's last win (round 135) and is saved, so a save from before this round counts
     * the wins it already holds and no new save field is needed. The player's arena counts its two modes apart, as the
     * weekly lock does.
     */
    public static int arenaWinsThisWeek(forge.adventure.world.World world, String exceptKey) {
        if (world == null)
            return 0;
        int week = world.getCurrentWeek();
        int wins = 0;
        for (java.util.Map.Entry<String, Integer> won : world.getArenaWinWeek().entrySet())
            if (won.getValue() != null && won.getValue() == week && !won.getKey().equals(exceptKey))
                wins++;
        return wins;
    }

    /** Round 728: percentage points off the lowest tier a bracket draws, for each arena tournament won last week. */
    private static final int LAST_WEEK_CUT_PER_WIN = 5;
    private static final String[] TIER_NAMES = {"Apprentice", "Adept", "Master", "Archmage"};

    /** Round 728: the arena tournaments won last week, at every venue - the 5 AI capitals and the player's two arena modes
     *  (World.arenaWinsInWeek). Inn tournaments are not arena wins and are not recorded there. */
    public static int arenaWinsLastWeek(forge.adventure.world.World world) {
        return world == null ? 0 : world.arenaWinsInWeek(world.getCurrentWeek() - 1);
    }

    /** Round 728: the line under the arena's title when last week's wins cut this draw's lowest tier; null hides it. Set
     *  with each bracket in loadArenaData. */
    private String lastWeekOddsHint = null;

    private static String lastWeekOddsHintText(int wins, String tierPlural, double from, double to) {
        return "[%80]" + wins + (wins == 1 ? " tournament" : " tournaments") + " won last week: " + tierPlural + " "
                + percent(from) + " -> " + percent(to) + " a seat";
    }

    /** Round 728: a share as "12.5%" or "35%". */
    private static String percent(double share) {
        double tenths = Math.round(share * 10) / 10.0;
        return (tenths == Math.rint(tenths) ? String.valueOf((long) tenths) : String.valueOf(tenths)) + "%";
    }

    /** Round 715: the Archmages this bracket was promised by the week's wins, for the line under the arena's title; 0 hides
     *  it. Set with each bracket in loadArenaData. */
    private int weeklyArchmageHint = 0;
    private int weeklyArchmageWins = 0;

    /**
     * Round 594: tops the player's Level-2 (Challenging) field up to LEVEL2_MIN_ARCHMAGES Archmages - the coin holder
     * counts when it is one - each extra one replacing a random non-Archmage seat (never the coin holder's), drawn from the
     * day's own random so the field stays fixed for the day. Archmages not already in the field go first. A pool without
     * an Archmage leaves the field as drawn.
     * <p>
     * Round 715: the minimum is a parameter (the week's tournament wins, and at least LEVEL2_MIN_ARCHMAGES at Level 2),
     * and the field's Archmage count is returned. A seat is only ever turned into an Archmage, never re-drawn, so a higher
     * minimum later in the day keeps every seat a lower one made.
     */
    private int ensureArchmages(EnemyData[] field, java.util.List<String> poolNames, int coinSlot, EnemyData coinFoe,
                                Random draw, int minimum, String label) {
        java.util.List<EnemyData> archmages = new java.util.ArrayList<>();
        for (String name : poolNames) {
            EnemyData pooled = WorldData.getEnemy(name);
            if (pooled != null && EnemyData.tierRank(pooled.tier) >= 3)
                archmages.add(pooled);
        }
        int count = 0;
        for (int i = 0; i < field.length; i++) {
            EnemyData seat = i == coinSlot ? coinFoe : field[i];
            if (seat != null && EnemyData.tierRank(seat.tier) >= 3)
                count++;
        }
        if (archmages.isEmpty()) {
            System.out.println("[TFR-ArenaTier] " + label + ": " + count + " Archmage(s) and none in the pool to add");
            return count;
        }
        int before = count;
        while (count < minimum) {
            java.util.List<Integer> seats = new java.util.ArrayList<>();
            for (int i = 0; i < field.length; i++)
                if (i != coinSlot && EnemyData.tierRank(field[i].tier) < 3)
                    seats.add(i);
            if (seats.isEmpty())
                break;
            java.util.Set<String> present = new java.util.HashSet<>();
            for (EnemyData seat : field)
                present.add(seat.getName());
            java.util.List<EnemyData> fresh = new java.util.ArrayList<>();
            for (EnemyData a : archmages)
                if (!present.contains(a.getName()))
                    fresh.add(a);
            java.util.List<EnemyData> from = fresh.isEmpty() ? archmages : fresh;
            int seat = seats.get(draw.nextInt(seats.size()));
            EnemyData added = from.get(draw.nextInt(from.size()));
            System.out.println("[TFR-ArenaTier] " + label + ": seat " + (seat + 1) + " " + field[seat].getName() + " ("
                    + EnemyData.tierDisplayName(field[seat].tier) + ") -> " + added.getName() + " (Archmage)");
            field[seat] = added;
            count++;
        }
        System.out.println("[TFR-ArenaTier] " + label + ": Archmages " + before + " -> " + count + " (at least " + minimum + ")");
        return count;
    }

    /** isChallenge (2026-08-11, Arena Level 2 Challenge mode, MOD_SCOPE.md #20): forces every
     *  fight in this run to best-of-1 regardless of each enemy's own EnemyData.gamesPerMatch -
     *  about a third of the Challenge pool (bosses/mini-bosses/Planeswalkers) default to
     *  gamesPerMatch=3 in enemies.json, and the user's spec was explicit that Challenge is
     *  best-of-1 across the board, same as Regular Arena's wizard pool already is by default. */
    public void loadArenaData(ArenaData data, long seed, boolean isChallenge) {
        // Keep the mode field in sync regardless of which entry path called us (toggle vs
        // direct challenge entry) - done()'s last-defeated-foe drop reads it after the run.
        challengeMode = isChallenge;
        startButton.setText("[%80][+OK]");
        startButton.layout();
        doneButton.setText("[%80][+Exit]");
        doneButton.layout();
        arenaData = data;
        //rand.setSeed(seed); allow to reshuffle arena enemies for now

        enemies.clear();
        fighters.clear();
        arenaPlane.clear();
        for (int i = 0; i < tierBarTextures.length; i++) { // round 532: the last bracket's bars went with the plane
            Forge.safeDispose(tierBarTextures[i]);
            tierBarTextures[i] = null;
        }
        beatenChampions.clear(); // round 311
        lastDefeatedEnemyData = null;
        defeatedThisBracket.clear(); // round 133
        roundsWon = 0;
        coinRansomFoesBeaten.clear();
        int numberOfEnemies = (int) (Math.pow(2f, data.rounds) - 1);


        // Content filter tables (user spec 2026-08-12): drop Include=N names from the pool, but
        // fall back to the UNFILTERED pool if that would empty it (user-confirmed choice) - an
        // empty pool would spin the while(null) resolution loop below forever.
        java.util.List<String> poolNames = new java.util.ArrayList<>();
        for (String name : data.enemyPool)
            if (ContentFilterTables.isEnemyIncluded(name))
                poolNames.add(name);
        if (poolNames.isEmpty()) {
            if (data.enemyPool.length > 0)
                System.out.println("[ContentFilter] arena pool fully excluded - falling back to unfiltered pool");
            poolNames = java.util.Arrays.asList(data.enemyPool);
        }

        // Round 125 (user spec 2026-09-06): "Only have Uncommon or above opponents in Arenas.
        // 50% Uncommon / 35% Master / 15% Archmage. This is for AI Capitol and Level 1 Player
        // Arenas (not the level 2 arena or random arenas in the wild)." Tier = EnemyData.tier
        // (Uncommon = Adept, Rare = Master, Mythic = Archmage; Common = Apprentice never fights
        // here). Gate: a Regular-mode bracket entered from a map building (arenaMapStage set -
        // the Chest's illegal arena arrives via loadArenaDataStandalone with none) that is
        // either an AI capital's arena or a player-owned arena still at building level 1. A
        // player arena upgraded to level 2 keeps the plain uniform pick in BOTH its modes, and
        // so does a pool with no Uncommon+ names at all. [TFR-ArenaTier] logs every bracket.
        boolean fromBuilding = arenaMapStage != null && arenaMapStage.getChanges() != null;
        boolean playerOwnedArena = fromBuilding && TownRestoration.isCurrentTownPlayerOwned(arenaMapStage.getChanges());
        boolean tierWeighted = !isChallenge && fromBuilding
                && (playerOwnedArena ? arenaBuildingLevel() < 2 : isAiCapitalArena());
        // Round 134: the payout scope is deliberately WIDER than the tier-weighting scope above -
        // a level-2 arena switched to Normal mode plays the level-1 tables, so it pays the level-1
        // way too. Challenge mode gets its own branch.
        capitolPayoutBracket = !isChallenge && fromBuilding && (playerOwnedArena || isAiCapitalArena());
        challengePayoutBracket = isChallenge && fromBuilding && playerOwnedArena;
        chestArenaBracket = false;
        // Round 475 (the user: "In the Player arena lvl 2, there should be no Apprentices or Adepts, only Master+"): the
        // player's Level-2 (Challenging) bracket draws only Masters and Archmages from its pool. Ranks as enemies.json
        // has them - a boss ranked Adept there (the praetors, Arzakon) sits this bracket out. A pool with no Master+
        // name keeps the whole pool rather than spin the pick loop below forever.
        if (challengePayoutBracket) {
            java.util.List<String> masterPlus = new java.util.ArrayList<>();
            for (String name : poolNames) {
                EnemyData pooled = WorldData.getEnemy(name);
                if (pooled != null && EnemyData.tierRank(pooled.tier) >= 2)
                    masterPlus.add(name);
            }
            System.out.println("[TFR-ArenaTier] Level-2 Challenging: Master+ only - " + masterPlus.size() + " of "
                    + poolNames.size() + " pool name(s)" + (masterPlus.isEmpty() ? " - none, the whole pool stays" : ""));
            if (!masterPlus.isEmpty())
                poolNames = masterPlus;
        }
        java.util.List<EnemyData> adeptPool = new java.util.ArrayList<>();
        java.util.List<EnemyData> masterPool = new java.util.ArrayList<>();
        java.util.List<EnemyData> archmagePool = new java.util.ArrayList<>();
        if (tierWeighted) {
            for (String name : poolNames) {
                EnemyData pooled = WorldData.getEnemy(name);
                if (pooled == null || pooled.tier == null)
                    continue;
                switch (pooled.tier) {
                    case "Uncommon": adeptPool.add(pooled); break;
                    case "Rare": masterPool.add(pooled); break;
                    case "Mythic": archmagePool.add(pooled); break;
                    default: break;
                }
            }
            if (adeptPool.isEmpty() && masterPool.isEmpty() && archmagePool.isEmpty())
                tierWeighted = false;
        }
        // Round 525 (the user: "For player Arena, If you have a Coin duel opponent, then have that opponent have a 50%
        // chance of joining a regular Arena match. If you have 2 Coin Opponents ... 75% that one of then would be one of
        // the competitors in the arena brackets. If you have 3+, it should be 100% ... For Arena level 2. Only a Master+ can
        // join."): in the player's own arena one enemy holding a Bronze Coin of the player's may take a bracket slot. Beating
        // them pays the coin back at the bracket's end, as for any holder (coinRansomFoesBeaten).
        // Round 532 (the user: "have the brackets be fixed for 1 day. Currently when you enter and leave and enter again,
        // its a totally new bracket of opponents. I want it to be fixed for 24 hours at a time"): a building's field is
        // drawn from a seed of the world, the venue and the day (dailyBracketSeed), so walking out and back in - or a
        // reload - meets the same opponents until the day turns. The coin holder draws from its own seed and every slot
        // draws its enemy even when a coin holder takes it, so a coin won back mid-day changes that one seat and no
        // other. The fights between other entrants (simulateFight) stay random.
        long daySeed = fromBuilding ? dailyBracketSeed(playerOwnedArena) : 0L;
        bracketVenue = fromBuilding && weeklyArenaKey() != null ? lossVenueKey() : null; // round 586
        Random draw = fromBuilding ? new Random(daySeed) : rand;
        Random coinDraw = fromBuilding ? new Random(daySeed * 31L + 17L) : rand;
        // Round 728 (the user: "For each arena tournament you've won the previous week, there is a 5% less chance to roll an
        // apprentice opponent in the current week", then "Go with option a on the arenas"): each tournament won last week
        // takes LAST_WEEK_CUT_PER_WIN percentage points off the lowest tier this bracket draws, floored at 0, and the freed
        // share goes up the tiers in proportion. The 5 AI capitals and the player's Level-1 arena draw no Apprentices
        // (round 125), so there it is the Adept share; the player's Level-2 arena in Normal mode picks from its whole pool,
        // so there it is the Apprentices'. The Level-2 Challenging bracket (Master+ only, round 475) and a bracket with no
        // building take no part (capitolPayoutBracket). Every venue's win counts, this one's included. Applied at the
        // draw, so the bracket shown before the fee carries it, and BEFORE round 715's Archmage guarantee: odds first, then
        // the guarantee. The cut draws from its own random (oddsDraw), so the day's draw is untouched: with no wins last
        // week the field is exactly round 532's.
        lastWeekOddsHint = null;
        int lastWeekWins = capitolPayoutBracket ? arenaWinsLastWeek(WorldSave.getCurrentSave().getWorld()) : 0;
        Random oddsDraw = new Random(mix64(daySeed ^ 0x2545F4914F6CDD1DL));
        int adeptCut = 0;
        int lowRank = -1;
        double lowKeep = 1;
        java.util.List<EnemyData> aboveLow = new java.util.ArrayList<>();
        if (lastWeekWins > 0) {
            String oddsVenue = weeklyArenaKey() + " (week " + WorldSave.getCurrentSave().getWorld().getCurrentWeek() + ")";
            if (tierWeighted) {
                adeptCut = Math.min(WEIGHTED_ADEPT, lastWeekWins * LAST_WEEK_CUT_PER_WIN);
                double toMaster = adeptCut * (double) WEIGHTED_MASTER / (WEIGHTED_MASTER + WEIGHTED_ARCHMAGE);
                System.out.println("[TFR-ArenaOdds] " + oddsVenue + ": " + lastWeekWins + " tournament win(s) last week -> Adept "
                        + percent(WEIGHTED_ADEPT) + " -> " + percent(WEIGHTED_ADEPT - adeptCut) + ", Master " + percent(WEIGHTED_MASTER)
                        + " -> " + percent(WEIGHTED_MASTER + toMaster) + ", Archmage " + percent(WEIGHTED_ARCHMAGE) + " -> "
                        + percent(WEIGHTED_ARCHMAGE + adeptCut - toMaster) + " (weighted)");
                lastWeekOddsHint = lastWeekOddsHintText(lastWeekWins, "Adepts", WEIGHTED_ADEPT, WEIGHTED_ADEPT - adeptCut);
            } else {
                java.util.List<EnemyData> named = new java.util.ArrayList<>();
                for (String name : poolNames) {
                    EnemyData pooled = WorldData.getEnemy(name);
                    if (pooled != null) {
                        named.add(pooled);
                        int rank = EnemyData.tierRank(pooled.tier);
                        lowRank = lowRank < 0 ? rank : Math.min(lowRank, rank);
                    }
                }
                for (EnemyData pooled : named)
                    if (EnemyData.tierRank(pooled.tier) > lowRank)
                        aboveLow.add(pooled);
                if (aboveLow.isEmpty()) {
                    System.out.println("[TFR-ArenaOdds] " + oddsVenue + ": " + lastWeekWins
                            + " tournament win(s) last week - one tier in the pool, odds unchanged");
                } else {
                    double lowShare = 100.0 * (named.size() - aboveLow.size()) / named.size();
                    double cutShare = Math.max(0, lowShare - lastWeekWins * LAST_WEEK_CUT_PER_WIN);
                    lowKeep = cutShare / lowShare;
                    String tier = TIER_NAMES[Math.max(0, Math.min(3, lowRank))];
                    System.out.println("[TFR-ArenaOdds] " + oddsVenue + ": " + lastWeekWins + " tournament win(s) last week -> "
                            + tier + " " + percent(lowShare) + " -> " + percent(cutShare) + " a seat ("
                            + (named.size() - aboveLow.size()) + " of " + named.size() + " pool names; a cut seat is drawn again from the "
                            + aboveLow.size() + " above)");
                    lastWeekOddsHint = lastWeekOddsHintText(lastWeekWins, tier + "s", lowShare, cutShare);
                }
            }
        }
        EnemyData coinFoe = playerOwnedArena ? pickCoinRansomFoe(challengePayoutBracket, coinDraw) : null;
        int coinFoeSlot = coinFoe == null ? -1 : coinDraw.nextInt(numberOfEnemies);
        if (coinFoe != null)
            System.out.println("[TFR-ArenaCoin] " + coinFoe.getName() + " takes bracket slot " + (coinFoeSlot + 1) + " of "
                    + numberOfEnemies + (coinFoeSlot == numberOfEnemies - 1 ? " - the player's first opponent" : ""));
        StringBuilder bracketLog = new StringBuilder();
        // Round 594: the field is drawn first, slot by slot as before (the same draws, so the same field for the day), so
        // the Level-2 bracket can be topped up with Archmages before the seats are built.
        EnemyData[] field = new EnemyData[numberOfEnemies];
        for (int i = 0; i < numberOfEnemies; i++) {
            EnemyData enemyData = tierWeighted ? pickTierWeighted(adeptPool, masterPool, archmagePool, draw, oddsDraw, adeptCut, i) : null;
            while (enemyData == null)
                enemyData = WorldData.getEnemy(poolNames.get(draw.nextInt(poolNames.size())));
            // Round 728: a plain pick's lowest-tier seat stays with the cut share's odds; otherwise it is drawn again from
            // the higher tiers' names, which shares the freed odds among them in proportion.
            if (lowKeep < 1 && EnemyData.tierRank(enemyData.tier) == lowRank && oddsDraw.nextDouble() >= lowKeep) {
                EnemyData redrawn = aboveLow.get(oddsDraw.nextInt(aboveLow.size()));
                System.out.println("[TFR-ArenaOdds] seat " + (i + 1) + ": " + enemyData.getName() + " ("
                        + EnemyData.tierDisplayName(enemyData.tier) + ") -> " + redrawn.getName() + " ("
                        + EnemyData.tierDisplayName(redrawn.tier) + ")");
                enemyData = redrawn;
            }
            field[i] = enemyData;
        }
        // Round 715: each tournament won this week at another venue promises one Archmage in this field, clamped to its
        // seats. Applied at the draw, so the bracket shown before the fee already carries it, and a win elsewhere later
        // the same day turns more of this venue's seats into Archmages on the next visit (the rest of the field stays).
        // The wins live in no seed, so with none the field is exactly round 532's. A bracket with no building behind it
        // (the Chest's Illegal Arena) is not a weekly venue and takes no part.
        weeklyArchmageHint = 0;
        weeklyArchmageWins = 0;
        String venueKey = fromBuilding ? weeklyArenaKey() : null;
        int weekWins = venueKey == null ? 0 : arenaWinsThisWeek(WorldSave.getCurrentSave().getWorld(), venueKey);
        int floor = challengePayoutBracket ? LEVEL2_MIN_ARCHMAGES : 0;
        int wanted = Math.min(Math.max(floor, weekWins), numberOfEnemies);
        if (weekWins > 0) {
            forge.adventure.world.World world = WorldSave.getCurrentSave().getWorld();
            System.out.println("[TFR-ArenaChampion] " + venueKey + ": " + weekWins + " tournament win(s) elsewhere in week "
                    + world.getCurrentWeek() + " (day " + world.getCurrentDay() + ") -> at least " + wanted + " Archmage(s) of "
                    + numberOfEnemies + " seats" + (challengePayoutBracket ? " (Level 2 floor " + LEVEL2_MIN_ARCHMAGES + ")" : ""));
        }
        if (wanted > 0) {
            int got = ensureArchmages(field, poolNames, coinFoeSlot, coinFoe, draw, wanted,
                    challengePayoutBracket ? "Level-2" : "Champion");
            if (weekWins > floor) {
                weeklyArchmageWins = weekWins;
                weeklyArchmageHint = Math.min(wanted, got);
            }
        }
        for (int i = 0; i < numberOfEnemies; i++) {
            EnemyData enemyData = i == coinFoeSlot ? coinFoe : field[i];
            bracketLog.append(i > 0 ? ", " : "").append(enemyData.getName()).append(" (").append(EnemyData.tierDisplayName(enemyData.tier)).append(')');
            // Arena matches disable ante (user spec 2026-08-11) - clone rather than mutate the
            // shared roster EnemyData, same pattern the Capitol-defense duel uses for its own
            // one-off gamesPerMatch override, so this enemy's non-Arena appearances are unaffected.
            EnemyData arenaEnemyData = new EnemyData(enemyData);
            arenaEnemyData.noAnte = true;
            if (isChallenge)
                arenaEnemyData.gamesPerMatch = 1;
            EnemySprite enemy = new EnemySprite(arenaEnemyData);
            enemies.add(enemy);
            ArenaRecord record = new ArenaRecord(new Image(enemy.getAvatar()), enemyData.getDisplayName()); // round 701
            record.tierBar = tierBar(enemyData.tier);
            fighters.add(record);
        }
        System.out.println("[TFR-ArenaTier] " + (tierWeighted ? "weighted Adept 50 / Master 35 / Archmage 15" : "plain pool pick")
                + " challenge=" + isChallenge + " fromBuilding=" + fromBuilding + " playerOwned=" + playerOwnedArena
                + " level=" + arenaBuildingLevel() + " aiCapital=" + isAiCapitalArena() + " pool=" + poolNames.size()
                + (fromBuilding ? " day=" + WorldSave.getCurrentSave().getWorld().getCurrentDay() + " (fixed for the day"
                        + (bracketVenue == null ? "" : ", losses today " + WorldSave.getCurrentSave().getWorld().getArenaLossesToday(bracketVenue))
                        + ")" : "")
                + " bracket: " + bracketLog);
        fighters.add(new ArenaRecord(new Image(Current.player().avatar()), Current.player().getName()));
        player = fighters.get(fighters.size - 1).actor;

        goldLabel.setText("[+GoldCoin] " + data.entryFee);
        // Round 221: back to the json's box - the lock text below may have widened it last time.
        goldLabel.setX(goldLabelHomeX);
        goldLabel.setWidth(goldLabelHomeWidth);
        goldLabel.setAlignment(com.badlogic.gdx.utils.Align.left);
        goldLabel.layout();
        goldLabel.setVisible(true);

        // Round 141: a venue that has already paid out this week is closed, not merely
        // unrewarding - see weeklyArenaLocked(). The player's arena splits by MODE, so switching
        // Normal <-> Challenging is still a different venue and unlocks the button again.
        boolean weeklyLocked = weeklyArenaLocked();
        // Round 216 (user: "the player might not know why and needs to know how many more days till
        // he can compete again"). notifyWeeklyArenaLocked() already said both - but only on a click,
        // and only as a transient toast. The label beside the start button now carries it too, so
        // the reason is on screen before the player touches anything.
        if (weeklyLocked) {
            int daysLeft = weeklyArenaDaysLeft();
            // Round 221 (user screenshot: "Won this week (" with the rest under the start button).
            // The json gives the fee a 48-unit box right beside a 48-unit button, and the lock text
            // is three times that. Widen the box LEFT into the empty strip between Done and Start
            // and right-align it, so the text ENDS where the fee used to and never reaches the
            // button; where that strip is too short for the full sentence (portrait) use the
            // short form instead of clipping.
            float rightEdge = startButton.getX() - 4f;
            float leftLimit = doneButton.getX() + doneButton.getWidth() + 4f;
            float lockWidth = Math.min(220f, rightEdge - leftLimit);
            // Round 743: one size - a "[%]" after the "(" reset the scale, so "2 days)" came out larger.
            String lockText = lockWidth >= 150f
                    ? "[%80]Won this week (" + daysLeft + (daysLeft == 1 ? " day)" : " days)")
                    : "[%80]Won (" + daysLeft + "d)";
            goldLabel.setText(lockText);
            goldLabel.setWidth(lockWidth);
            goldLabel.setX(rightEdge - lockWidth);
            goldLabel.setAlignment(com.badlogic.gdx.utils.Align.right);
            goldLabel.layout();
        }
        startButton.setDisabled(data.entryFee > Current.player().getGold() || weeklyLocked);
        if (weeklyLocked)
            System.out.println("[TFR-ArenaWeekly] " + weeklyArenaKey() + ": entry locked for week "
                    + WorldSave.getCurrentSave().getWorld().getCurrentWeek());
        int currentSpots = numberOfEnemies + 1;
        int gridWidth = currentSpots * 2;
        int gridHeight = data.rounds + 1;
        arenaPlane.setSize(gridWidth * gridSize, gridHeight * gridSize * 2);
        int fighterIndex = 0;
        for (int x = 0; x < gridWidth; x++) {
            for (int y = 0; y < gridHeight; y++) {
                if (x % Math.pow(2, y + 1) == Math.pow(2, y)) {
                    if (y == 0) {
                        if (fighterIndex < fighters.size) {
                            Actor fighter = fighters.get(fighterIndex).actor;
                            fitToFighterSpot(fighter);
                            float widthDiff = gridSize - fighter.getWidth();
                            float heightDiff = gridSize - fighter.getHeight();
                            fighter.setPosition(x * gridSize + widthDiff / 2, y * gridSize * 2 + heightDiff / 2);
                            arenaPlane.addActor(fighter);
                            fighterIndex++;
                        }
                    }
                    Image spotImg = new Image(fighterSpot);
                    spotImg.setPosition(x * gridSize, y * gridSize * 2);
                    arenaPlane.addActor(spotImg);

                    if (y != gridHeight - 1) {
                        Image upImg = new Image(up);
                        upImg.setPosition(x * gridSize, y * gridSize * 2 + gridSize);
                        arenaPlane.addActor(upImg);
                    }
                    if (y != 0) {
                        for (int i = 0; i < Math.pow(2, (y - 1)); i++) {
                            Image leftImg;
                            Image rightImg;
                            if (i == Math.pow(2, (y - 1)) - 1) {
                                leftImg = new Image(edge);
                                rightImg = new Image(edgeM);
                            } else {
                                leftImg = new Image(side);
                                rightImg = new Image(side);
                            }
                            leftImg.setPosition((x - (i + 1)) * gridSize, y * gridSize * 2);
                            rightImg.setPosition((x + (i + 1)) * gridSize, y * gridSize * 2);
                            arenaPlane.addActor(leftImg);
                            arenaPlane.addActor(rightImg);
                        }
                    }
                }
            }
        }
        for (int i = 0; i < fighters.size; i++) // round 532: over the frames, so added last
            placeTierBar(fighters.get(i));
        drawArena();
        refreshArenaBuildingButtons();
    }

    /** Round 715: the line under the arena's title when the week's wins brought Archmages into this draw. */
    private String weeklyArchmageHintText() {
        return "[%80]" + weeklyArchmageWins + (weeklyArchmageWins == 1 ? " tournament" : " tournaments")
                + " won this week: at least " + weeklyArchmageHint + (weeklyArchmageHint == 1 ? " Archmage" : " Archmages")
                + " in this draw";
    }

    void drawArena() {
        //center the arenaPlane
        ScrollPane pane = ui.findActor("arena");
        if (pane != null) {
            pane.clear();
            arenaTable.clear();
            float reserve = buttonRowReserve(pane); // round 743
            arenaTable.padBottom(reserve);
            if (reserve > 0f)
                System.out.println("[TFR-ArenaLayout] bracket kept " + Math.round(reserve) + " units above the pane's bottom"
                        + " for the building's buttons (pane " + Math.round(pane.getHeight()) + " tall, "
                        + (Forge.isLandscapeMode() ? "landscape" : "portrait") + ")");
            if (Forge.isLandscapeMode()) {
                arenaTable.add(Controls.newTextraLabel("[;][%150]" + GameScene.instance().getAdventurePlayerLocation(true, true) + " Arena")).top();
                arenaTable.row();
                if (weeklyArchmageHint > 0) {
                    arenaTable.add(Controls.newTextraLabel(weeklyArchmageHintText())).top();
                    arenaTable.row();
                }
                if (lastWeekOddsHint != null) { // round 728
                    arenaTable.add(Controls.newTextraLabel(lastWeekOddsHint)).top();
                    arenaTable.row();
                }
                arenaTable.add(arenaPlane).width(arenaPlane.getWidth()).height(arenaPlane.getHeight());
                pane.setActor(arenaTable);
            } else {
                arenaTable.add(Controls.newTextraLabel("[;][%150]" + GameScene.instance().getAdventurePlayerLocation(true, true) + " Arena")).colspan(3).top();
                arenaTable.row();
                if (weeklyArchmageHint > 0) {
                    arenaTable.add(Controls.newTextraLabel(weeklyArchmageHintText())).colspan(3).top();
                    arenaTable.row();
                }
                if (lastWeekOddsHint != null) { // round 728
                    arenaTable.add(Controls.newTextraLabel(lastWeekOddsHint)).colspan(3).top();
                    arenaTable.row();
                }
                int size = fighters.size;
                int pv = 0;
                for (int x = 0; x < size; x++) {
                    ArenaRecord record = fighters.get(x);
                    int divider = size == 1 ? 2 : size == 2 ? 3 : size;
                    arenaTable.add(record.actor).pad(20, 5, 20, 5).size(pane.getWidth() / divider);
                    pv++;
                    if (pv == 1) {
                        if (size > 1)
                            arenaTable.add(Controls.newTextraLabel("[%135]VS")).padLeft(5).padRight(5);
                        else {
                            arenaTable.row();
                            arenaTable.add(Controls.newTextraLabel("[%135]Winner!")).padLeft(5).padRight(5);
                        }
                    }
                    if (pv == 2) {
                        arenaTable.row();
                        pv = 0;
                    }

                }
                pane.setActor(arenaTable);
            }
        }
    }

    class ArenaRecord {
        Actor actor;
        String name;
        Image tierBar; // round 532: the enemy's tier, under its portrait; null for the player

        ArenaRecord(Actor a, String n) {
            actor = a;
            name = n;
        }
    }
}
