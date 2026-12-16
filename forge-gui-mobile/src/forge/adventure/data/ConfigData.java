package forge.adventure.data;

import com.badlogic.gdx.utils.ObjectMap;

/**
 * Data class that will be used to read Json configuration files
 * BiomeData
 * contains general information about the game
 */
public class ConfigData {
    public int screenWidth;
    public int screenHeight;
    public String skin;
    public String font;
    public String fontColor;
    public int minDeckSize;
    public int maxNumberOfDecks;
    public float playerBaseSpeed;
    public String[] colorIds;
    public String[] colorIdNames;
    public String[] starterEditions;
    public String[] starterEditionNames;
    public ObjectMap<String, ObjectMap<String, String>> starterDecksByEdition;
    public DifficultyData[] difficulties;
    public RewardData legalCards;
    public String[] restrictedCards;
    // Round 387: restricted_cards.json commanderOnlyCards (merged into restrictedCards as well) - util/CommanderCards.
    public String[] commanderOnlyCards;
    public String[] restrictedEditions;
    // Round 410: MTG Arena's digital-only sets (round 395's block), kept apart so the player's Settings can let them in -
    // Config folds them into restrictedEditions at load unless SettingData.allowDigitalOnlyCards is on.
    public String[] digitalOnlyEditions;
    public String[] restrictedBlocks;
    public String[] restrictedTokens;
    public String[] allowedEditions;
    public boolean ignoreExcludedSets = false;
    public boolean vintageOnlyEditions = false;
    public String[] restrictedEvents;
    public String[] allowedEvents;
    public String[] allowedJumpstart;
    public String defaultBasicLandSet = "JMP";
    public boolean enableGeneticAI = true;
    /** Round 130 (user decision 2026-09-06, from a v1.03 tester report): suppress upstream's
     *  Hard/Insane "genetic" deck substitutions for this plane. Default FALSE so Shandalar and
     *  every other stock plane keep upstream behavior unchanged; only The Forsaken Realms turns
     *  it on. Two substitutions are covered, both reached through EnemyData.generateDeck()'s
     *  canUseGeneticAI (which is `useGeneticAI && life > 16`, and useGeneticAI is itself
     *  `enableGeneticAI && (custom deck || Hard/Insane)`):
     *  <ul>
     *  <li>the LDA branch - with the player's "Generate LDA Decks" setting on, the enemy's own
     *  deck is discarded for a random archetype deck rolled 50% Standard / 40% Modern / 10%
     *  LEGACY. 1,415 of this plane's 1,787 enemies have catalog life > 16, including all 117
     *  Mythics and every hand-built legend deck, so on Insane most of the roster was liable to
     *  throw away the deck it was authored with. A Legacy archetype list is where the tester's
     *  "Mana Vault / Mana Crypt turn 1 then ten turns of doing nothing" came from: the AI cannot
     *  pilot those combo/prison decks.</li>
     *  <li>the CardUtil.getDeck() branch - an enemy whose deck entry is a .json TEMPLATE (67
     *  references here, 19 of them on life>16 enemies) gets a random precon/theme deck instead of
     *  its template. A .dck path returns before that branch, so hand-built decks were always
     *  safe.</li>
     *  </ul>
     *  Not covered, deliberately: DuelScene's genetic fallback for a MISSING deck file, which is
     *  an error path and should stay, and Chaos/fantasy mode, which is a different flag. */
    public boolean disableGeneticDeckOverrides = false;
    public String chaosDeckFormat;
    public boolean usePriceListPrices = true;
    public boolean fogOfWarEnabled = false;
    // Round 300 (user: "do the 2x renderer"): texels per world tile for the overworld GROUND. World positions stay in
    // world.json's tileSize; the terrain is composed and baked at tileSize x this, so a tile set drawn at 32 px per
    // tile shows at full detail. 16 px sheets are enlarged pixel-exact at load and look exactly as before. 1 = stock.
    public int terrainScale = 1;
    // MOD_SCOPE #87 (2026-09-03): at War, entering an AI town offers Attack (a random roamer from
    // that color's pool, starting with its basic land tapped) instead of only being barred.
    public boolean warTownAssaultEnabled = false;
    // Round 101 (user spec 2026-09-03): the player starts with NOTHING; the five Ring Cities hand over the
    // difficulty's starting gold / shards / wood / stone / items during the tutorial (grantRingGift action).
    public boolean ringGiftStart = false;
    public boolean dayNightCycleEnabled = false;
    public boolean townReconstructionEnabled = false;
    public boolean territoryControlEnabled = false;
    public boolean colorReputationEnabled = false;
    public boolean resourceSpawnsEnabled = false;
    /** Round 478: the lost-treasure hunts (util/TreasureHunt) - obelisks, map fragments, the dig, the guardians. */
    public boolean treasureHuntEnabled = false;
    /** Round 717: TFR's own achievements (util/TfrAchievements) - kept per player profile, trophy only. */
    public boolean tfrAchievementsEnabled = false;
    /** Round 726: the Notices log teases a player who keeps reloading after lost duels (util/ReloadJab). */
    public boolean reloadJabEnabled = false;
    /** Round 1113: Iron-man runs (util/Ironman) - a New Game / New Game+ choice; the run owns one slot and only the game saves it. */
    public boolean ironmanEnabled = false;
    /** Round 484: towns being pillaged by raiders from nearby dungeons (util/TownPillage). */
    public boolean pillageEnabled = false;
    /** Round 760: town specialties (util/TownSpecialties) - games started, or taken into New Game+, on round 760 or later. */
    public boolean townSpecialtiesEnabled = false;
    /** Round 774: realm milestones (util/RealmMilestones) - games started, or taken into New Game+, on round 774 or later. */
    public boolean realmMilestonesEnabled = false;
    /** Round 493: Ascendance, the player's level (util/Ascendance) - read when a run starts (New Game, New Game+). */
    public boolean ascendanceEnabled = false;
    public boolean dungeonRotationEnabled = false;
    public boolean sideQuestTimerEnabled = false;
    public boolean resourceLootVarietyEnabled = false;
    // Time- and venue-gated Armory item rarity (user spec 2026-08-31) - see the plane's
    // "config tables/armory_rarity.json". Plane-opt-in like every other mod feature: stock planes
    // keep the flat Common 60 / Uncommon 30 / Rare 8 / Mythic 2 roll.
    public boolean armoryRarityGatingEnabled = false;
    // Roaming-spawn duplicate limiting (user report 2026-09-01: "I found 3 instances where there
    // were multiples of the exact same enemy. There was 3 Khenra Warriors close to each other").
    // Plane-opt-in: stock planes keep the unconstrained weighted pick, which really can hand out
    // the same enemy several rolls in a row. See WorldStage.pickNonClusteringEnemy().
    public boolean spawnDuplicateLimitEnabled = false;
    public boolean editionProgressionEnabled = false;
    // 2026-08-12 review: these three shipped without flags and leaked into stock planes
    // (Shandalar's Equipment/*Items shops matched isArmoryShop, common-town multi-name shop
    // lists exposed the type re-roll, and the common capitals' arena objects exposed the
    // upgrade economy). Same opt-in rule as every flag above: false here, true only in
    // "The Forsaken Realms"/config.json.
    public boolean armoryGuardsEnabled = false;
    public boolean shopTypeRerollEnabled = false;
    public boolean arenaUpgradesEnabled = false;
    // User-editable CSV content tables ("config tables/" in the plane folder) that can exclude
    // specific expansions/items/enemies from the game - see ContentFilterTables.java.
    public boolean contentFilterTablesEnabled = false;
    // Show each enemy's difficulty tier appended to its displayed name, e.g. "Red Wizard (Adept)"
    // (user spec 2026-08-13) - display-only, see EnemyData.getTieredDisplayName(). Same opt-in
    // rule as every flag above: false here, true only in "The Forsaken Realms"/config.json.
    public boolean showEnemyTierInName = false;
    // Round 719: hold Alt (R3 on a controller, the HUD's Units toggle on touch) and every enemy in sight wears an info
    // plate - its rank, and its colors and starting life as far as the player has battled it (util/TfrPlates).
    public boolean enemyInfoPlatesEnabled = false;
    // Round 897: the Realm Journal - the character sheet's page of the creatures and legends met, their decks, and the
    // Field Guide trophy (util/RealmJournal, scene/JournalScene).
    public boolean realmJournalEnabled = false;
    // Round 813: the Temple's Wrath - with a Temple in the Capitol, the week's most-killed color is hunted the next week:
    // its land's spawns roll a bracket ahead and its foes pay a bounty (util/WrathHunt; numbers in TuningData wrath*).
    public boolean wrathHuntEnabled = false;
    // Round 723: the Adventure screens' labels and buttons in the duel screen's clean font (util/TfrFonts), with a
    // Font: Clean/Pixel choice in Settings. Off here, so a stock plane keeps LanaPixel.
    public boolean cleanFontEnabled = false;
    // Per-race starting expansions (user spec 2026-08-12) - see RaceEditionData. When a race has
    // an entry here, it replaces the flat starterEditions first-N seeding; races without an
    // entry (and planes without this array) fall back to starterEditions.
    public RaceEditionData[] raceEditions;
    // Shop-type blueprints (user spec 2026-08-30): card shop TYPES must be unlocked before the
    // rebuild/re-assign chooser will offer them. Opt-in like every flag above - a plane leaving
    // this false behaves exactly as before, with every type freely available.
    public boolean shopBlueprintsEnabled = false;
    // Per-race starting shop types - see RaceShopData. Combined with the color trio derived from
    // the new game's chosen color, this forms the player's starting unlock set.
    public RaceShopData[] raceShops;
    // Which color-numbered shops the starting-color grant hands out (user decision 2026-08-30:
    // pick Black -> start with Black1/3/5, the COMMON tier trio; the even/uncommon trio and the
    // plain <Color> rare shop then become blueprint targets - a clean weak-to-strong ladder).
    // Data-driven so the ladder can be retuned without a rebuild. Each suffix is appended to the
    // capitalised color name.
    public String[] startingColorShopSuffixes = {"1", "3", "5"};
    // Blueprint purchase price by the shop's own tier, in SHARDS (user spec 2026-08-30).
    public int blueprintShardCostCommon = 20;
    public int blueprintShardCostUncommon = 40;
    public int blueprintShardCostRare = 100;
    public int blueprintShardCostMythic = 200; // round 350: the Capitol's Mythic tier
    // Standalone-game identity (MOD_SCOPE.md #89): the plane's own version string, appended to
    // the engine version on the start menu when set; and a one-time welcome popup shown on the
    // first map entry of a save (a new game starts inside the spawn dungeon, so new players see
    // it there). Both null/absent on stock planes - no behavior change for them.
    public String modVersion;
    public String welcomePopupText;
    // Optional URL rendered as a real "Join us on Discord" button on the welcome popup
    // (2026-08-26 user request: "Can the Discord link be an actual hyper link?") - opens the
    // system browser via Gdx.net.openURI, which also works on Android for the planned mobile
    // release. Null/absent on stock planes - no button.
    public String welcomePopupLink;
    // Round 386: the welcome page's Game Guide & FAQ button opens the plane's GUIDE.html on a computer; this URL is where
    // it goes otherwise (Android) or when the file is missing. Null = no button there.
    public String welcomeGuideLink;
    // Round 756: the developer's tip page (Ko-fi) - the play-time support asks and the Settings row (util/SupportPrompt).
    // Null = neither, and no play time is counted.
    public String supportLink;
    // Round 782: the PC update notice (util/UpdateNotice) - updateCheckUrl is asked once per launch for the newest release
    // (GitHub's releases/latest JSON, a "tfr-vX.YZ" tag_name), releasePageUrl is where its button goes. Both null on
    // stock planes - no check, no notice. Desktop only; Android keeps its in-app updater.
    public String updateCheckUrl;
    public String releasePageUrl;
    // Start-menu version label overhaul (2026-08-22, user spec): the label now shows the last
    // upstream Forge snapshot merged (engineBuildVersion, e.g. "2.0.15-SNAPSHOT-08.19" - stays
    // static across TFR-only rounds, only bumped when a new engine merge happens) alongside
    // modVersion and modVersionDate (the TFR build's own version/date, bumped every round). Falls
    // back to Forge.getDeviceAdapter().getVersionString() if unset - see StartScene.java.
    public String engineBuildVersion;
    public String modVersionDate;
    // Weighted overworld-spawn tier system (user spec 2026-08-23): week-based progression toward
    // higher tiers, a territory/reputation modifier, and per-enemy kill-decay - see
    // SpawnTierWeighting.java. Same opt-in rule as every flag above: false here, true only in
    // "The Forsaken Realms"/config.json.
    public boolean weightedSpawnTiersEnabled = false;
    /** Chance that a cave hosts one arena-exclusive champion in place of an ordinary roamer, rolled
     *  once per cave on first entry and remembered (user spec 2026-09-07: "let's say 25% for one of
     *  them to appear... This also gives caves a more dangerous proposition"). See
     *  CaveChampions.java. Same opt-in rule as every flag above - 0 here (feature off), 0.25 only
     *  in "The Forsaken Realms"/config.json. */
    public float caveChampionChance = 0f;
    // Functioning Neutral Towns (user spec 2026-08-24): at world-gen, a handful of the neutral
    // ("Waste Town") POIs are seeded as already-functioning instead of ruined - real shops, no
    // rubble, gated to EditionProgression's existing NEUTRAL shard (not the player's unlocked
    // editions, unlike a player-paid town restoration). See TownRestoration.NEUTRAL_SEEDED_FLAG
    // and TownRestoration.seedFunctioningNeutralTowns(). Same opt-in rule as every flag above: false here,
    // true only in "The Forsaken Realms"/config.json.
    public boolean functioningNeutralTownsEnabled = false;
    // Desktop default only; saved player choices take precedence on every platform.
    public boolean enableExtraBattleBackgroundsByDefault;
    // Round 856 (the 10.28 merge): upstream's #12467 gives every boss with no "ai" of its own the Hardest AI profile.
    // True keeps such a boss on the player's AI setting, as before the merge (DuelScene.selectAI). False = upstream.
    public boolean bossAiFollowsSetting = false;
    // Round 932 (Fable P2-4): the Spellsmith charges a pull before the card shows and the card is kept (no Decline).
    // False = stock: the card shows first, Accept pays, Decline costs 10%.
    public boolean spellsmithPaysFirst = false;
    // Round 945: the plane is Adventure only - the game always starts in the adventure (a stored "Classic" startup
    // choice is ignored) and every switch to Classic is refused with a [TFR-Classic] line (Forge.isClassicLocked).
    // The start menu's Classic button is gone through the plane's own ui/start_menu*.json. False = stock.
    public boolean adventureOnly = false;
    // Engine merge 12.16: upstream #13350 places, on every load, each listed place an older world has none of. True = never:
    // the plane leaves places out of a world on purpose (level-gated, rotation reserve, retired). False = stock.
    public boolean keepWorldPlacesOnLoad = false;
    // Round 957: a playlist with tracks in the plane's music/<playlist>/ folder plays them AND common's
    // (SoundSystem.findMusicFiles), so the plane adds music without copying the stock tracks. False = stock: the plane's
    // folder replaces common's.
    public boolean planeMusicAddsToCommon = false;
    // Round 954 (a Reddit player: nearby Inns nearly all offered the same draft or sealed set): an AI color town's Inn
    // deals Draft/Sealed from that town's color shard + the neutral shard + the player's unlocked sets, the shard its
    // shops use (EditionProgression.innEventEditionCodes). Player towns and the Capitol are unchanged; neutral towns see innNeutralNearestColor.
    // False = every AI and neutral Inn draws from unlocked + neutral alone (the 2026-08-12 rule).
    public boolean innColorShardEvents = false;
    // Round 954: Draft/Sealed blocks are picked evenly among every legal block. False = stock's tier roll first
    // (AdventureEventData.selectSetPool: 30% Standard only, 30% Pioneer, 20% Modern, 20% Vintage).
    public boolean innUniformBlockPick = false;
    // Round 954: an Inn dealing a Draft/Sealed event skips blocks that share a set with an event showing at the Inns of
    // the N nearest other towns; when every legal block is taken, any of them. 0 = off (stock).
    public int innSpreadNearbyTowns = 0;
    // Round 954 (follow-up): with innColorShardEvents on, a neutral town's Inn (a working Waste town) also deals from
    // the color shard of the nearest AI color town or capital (AdventureEventData.nearestAiColor). False = neutral
    // towns' Inns keep unlocked + neutral.
    public boolean innNeutralNearestColor = false;
    // Round 992 (the tooltip audit's label list): visible text where a hover tip can't reach - the Abandon Quest confirm
    // names its reputation cost, Repair its price, deck slots their card count, a greyed Armory Re-roll its days left, and
    // the Speed-Up box its multiplier while on. False = stock text.
    public boolean tfrHelpLabels = false;
    // Round 993: hover tips (util/TfrTips, TFR 2's Tfr2Tips ported) on the world-map HUD, New Game and Settings, and the
    // "Show tooltips: Auto / On / Off" setting (SettingData.tfrTooltips). False = no tips and no setting row (stock).
    public boolean tfrTooltips = false;
    // Round 1097 (the user picked "Fix plus two-step undo"; TFR 2's duel-undo, 068bf9c6551): in a duel, Settings' Single
    // step keeps 2 steps back and allows 2 undos a turn, the game thread draws on a random stream of its own (another
    // thread's draw no longer clears Undo), and the prompt bar shows a gold "Undo (2)" (util/DuelUndo). False = Forge's
    // undo: one step, the shared stream, the round button.
    public boolean duelUndoTwoSteps = false;
    // Round 1103 (logs-1128: new players conceding every duel at full life): in week 1 the concede confirm says what a
    // concession costs, with a "Keep playing" button (util/ConcedeConfirm). False = stock's "Concede Game?" words.
    public boolean weekOneConcedeConfirm = false;
    // Round 1105 (a player on Discord: auto-yields that persist across sessions): duel auto-yields and "Always Yes/No"
    // trigger choices are kept per ability in the save ("duelYields"), emptied for a new game and New Game+
    // (util/DuelYields). False = Settings' "Auto-Yields and Triggers" mode, stock.
    public boolean duelYieldsPerSave = false;
    // Shards to reroll an offered inn event before joining it. 0 disables rerolls.
    public int eventRerollPrice;
    public EffectData globalEffect;
    public ModifierData[] modifiers; //Optional rules the player can turn on at new game.

}
