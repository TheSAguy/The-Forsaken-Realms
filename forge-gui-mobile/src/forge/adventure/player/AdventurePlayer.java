package forge.adventure.player;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;
import com.github.tommyettinger.textra.TextraLabel;
import com.google.common.collect.Lists;

import forge.Forge;
import forge.adventure.data.*;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.scene.AdventureDeckEditor;
import forge.adventure.scene.DeckEditScene;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.*;
import forge.adventure.world.WorldSave;
import forge.card.ColorSet;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckProxy;
import forge.deck.DeckSection;
import forge.item.InventoryItem;
import forge.item.PaperCard;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.util.ItemPool;
import forge.util.MyRandom;

import java.io.Serializable;
import java.util.*;
import java.util.function.Predicate;

/**
 * Class that represents the player (not the player sprite)
 */
public class AdventurePlayer implements Serializable, SaveFileContent {
    // Save compatibility: pinned 2026-09-03 (round 90) at the value derived from the v1.04 class shape so save compatibility no longer depends on the class not changing.
    private static final long serialVersionUID = -1789065646640642258L;

    public static final int MIN_DECK_COUNT = 10;
    // this is a purely arbitrary limit, could be higher or lower; just meant as some sort of reasonable limit for the user
    private int maxDeckCount = 20;
    // Player profile data.
    private String name;
    private int heroRace;
    private int avatarIndex;
    private boolean isFemale;
    private ColorSet colorIdentity = ColorSet.WUBRG;

    // Deck data
    private Deck deck;
    private final ArrayList<Deck> decks = new ArrayList<>(MIN_DECK_COUNT);
    private int selectedDeckIndex = 0;
    // Roaming guards (MOD_SCOPE #116, round 145). Lives on the player rather than on World because
    // a guard holds the player's own cards and is hired with the player's own gold. Persisted field
    // by field through RoamingGuards.save/load - no new serializable class enters the save.
    private final ArrayList<forge.adventure.data.RoamingGuardData> roamingGuards = new ArrayList<>();
    // Round 148: the recorded weekly resource tally behind the balance sheet's "everything else"
    // lines. Same treatment as the guards above - a plain holder, persisted field by field, so no
    // new serializable class enters the save.
    private final forge.adventure.util.ResourceLedger.Book ledger = new forge.adventure.util.ResourceLedger.Book();
    private final DifficultyData difficultyData = new DifficultyData();

    // Commander mode
    private AdventureModes adventureMode;
    private final Map<String, String> modifiers = new LinkedHashMap<>(); //Chosen modifier names and their settings.

    // Game data.
    private float worldPosX;
    private float worldPosY;
    private int gold = 0;
    private int maxLife = 20;
    private int life = 20;
    private int shards = 0;
    private int wood = 0;
    private int stone = 0;
    // Currently-applied town-count max-life bonus (mod feature, see TownRestoration.
    // updateTownLifeBonus(): +1 per 5 owned towns, +1 for the Capitol). Tracked so ownership
    // changes apply only the DELTA to maxLife - recomputing is always safe/idempotent.
    private int townLifeBonus = 0;
    private int ringLifeBonus = 0; // round 100: +1 per visited Ring City while neutral/player-held
    // Player reputation with the 5 AI colors (MOD_SCOPE.md #1), keyed "white"/"blue"/"black"/
    // "red"/"green". Stored in INTERNAL HALF-POINTS (user-facing value x2) so that multicolor
    // fights' half-strength effects stay exact integers and the 5 values always sum to exactly
    // zero - see ColorReputation for the rules and the display conversion.
    private final Map<String, Integer> colorReputationHalfPoints = new HashMap<>();
    // Color reputation (MOD_SCOPE.md #1) Partner-tier Inn overheal: true while an auto-granted
    // maxLife+2 top-up (from entering a Partner-tier color's town/capital) is still "unused".
    // Cleared - dropping life back down to maxLife if it's still above it - by the next duel
    // (DuelScene.GameEnd(), the same universal funnel that clears blessing below) or by entering
    // any other town/capital (TileMapScene.enter()), whichever comes first. Deliberately NOT the
    // same mechanism as the pre-existing paid potionOfFalseLife() - that one has no flag and is
    // untouched by this, so a manually-purchased false-life buff keeps its old behavior exactly.
    private boolean partnerOverhealActive = false;
    private EffectData blessing; //Blessing to apply for next battle.
    private final PlayerStatistic statistic = new PlayerStatistic();
    private final Map<String, Byte> questFlags = new HashMap<>();
    private final Map<String, Byte> characterFlags = new HashMap<>();
    // Round 336: uses left per item with a `uses` count (the Bonfire kit), keyed by item name - see usesLeft().
    private final Map<String, Integer> itemUses = new HashMap<>();
    private final Map<String, Byte> tutorialFlags = new HashMap<>();
    private final Set<Integer> questsThatResetDungeons = new HashSet<>();

    private final ArrayList<ItemData> inventoryItems = new ArrayList<>();
    // Round 163 (MOD_SCOPE #118): the Armory storage - wearables the player has put aside for the roaming
    // guards. One per character; saved as an ItemData[] exactly like the inventory above. Every move in or
    // out goes through forge.adventure.util.ArmoryStorage, so an item is never in two places at once.
    private final ArrayList<ItemData> armoryStorage = new ArrayList<>();
    // Round 582: cards waiting at a building until the player collects them (forge.adventure.util.HeldCards) - the
    // Temple's weekly offerings (and how many weeks they come from) and the roaming guards' Spoils of War.
    private final CardPool templeOffering = new CardPool();
    private int templeOfferingWeeks;
    private final CardPool guardSpoils = new CardPool();
    /** Round 695: side-quest template id -> the in-game day a job board last offered it (the offer cooldown). */
    private final HashMap<Integer, Integer> questOfferDays = new HashMap<>();
    private final Array<Deck> boostersOwned = new Array<>();
    private final HashMap<String, Long> equippedItems = new HashMap<>();
    private final ArrayList<HashMap<String, Long>> deckLoadouts = new ArrayList<>();
    private final List<AdventureQuestData> quests = new ArrayList<>();
    private final List<AdventureQuestData> unseenFinishedQuests = new ArrayList<>();
    private final List<AdventureEventData> events = new ArrayList<>();
    private String navigationTargetId;
    private PointOfInterest navigationTarget;
    private final Set<PaperCard> unsupportedCards = new HashSet<>();
    private final Predicate<PaperCard> isUnsupported = pc -> pc != null && pc.getRules() != null && pc.getRules().isUnsupported();
    private final Predicate<PaperCard> isValid = pc -> pc != null && pc.getRules() != null && !pc.getRules().isUnsupported();

    // Fantasy/Chaos mode settings.
    private boolean fantasyMode = false;
    private boolean announceFantasy = false;
    private boolean usingCustomDeck = false;
    private boolean announceCustom = false;
    private boolean announceExcludedStarterCards = false;

    // Bank building preferences (2026-08-13, user spec): control how weekly guard salaries and
    // Gold Mine income route between a town's bank and the player's own gold - see
    // EconomyBuildings.payGuardGold()/processDaysPassed(). Both default true.
    private boolean payGuardsFromBankFirst = true;
    private boolean goldMineDepositsToBankDirectly = true;

    // Signals
    final SignalList onLifeTotalChangeList = new SignalList();
    final SignalList onShardsChangeList = new SignalList();
    final SignalList onGoldChangeList = new SignalList();
    final SignalList onWoodChangeList = new SignalList();
    final SignalList onStoneChangeList = new SignalList();
    final SignalList onPlayerChangeList = new SignalList();
    final SignalList onEquipmentChange = new SignalList();
    final SignalList onBlessing = new SignalList();
    private PointOfInterestChanges currentLocationChanges;

    public AdventurePlayer() {
        clear();
    }

    // ===================== Shop-type blueprints (2026-08-30) =====================

    /** Every shop type this player has learned. EMPTY means "legacy save - treat everything as
     *  unlocked"; see the field's own comment and EconomyBuildings.isShopTypeUnlocked(). */
    public Set<String> getUnlockedShopTypes() {
        return unlockedShopTypes;
    }

    public boolean hasShopTypeUnlocked(String shopName) {
        return shopName != null && unlockedShopTypes.contains(shopName);
    }

    /** Learns a shop type. Returns false if it was already known, so callers can refuse to charge
     *  for a no-op and drop-sources can fall through to another reward. */
    public boolean unlockShopType(String shopName, String source) {
        if (shopName != null && shopName.startsWith("Ring"))
            return false; // round 106: the Ring Cities' shops cannot be learned as blueprints
        if (shopName == null || shopName.isEmpty() || !unlockedShopTypes.add(shopName))
            return false;
        System.out.println("[TFR-Blueprint] learned \"" + shopName + "\" via " + source
                + " - now knows " + unlockedShopTypes.size() + " shop type(s)");
        return true;
    }

    public String getStartingColorId() {
        return startingColorId;
    }

    /**
     * Seeds the starting shop types at character creation (user spec 2026-08-30): the chosen
     * color's COMMON trio (e.g. Black -> Black1/Black3/Black5, per config's
     * startingColorShopSuffixes) plus the race's two tribal shops from config's raceShops - 5 in
     * total. The even/uncommon trio and the plain {@code <Color>} rare shop are deliberately left
     * out; those are the blueprint ladder.
     * <p>
     * Color comes from the PICK, not from getColorIdentity(): this plane's constructed starter
     * decks are guild pairs, so the deck identity of a White pick is Azorius and would grant two
     * trios. A null color (Chaos/Precon/Custom, which all report White) simply skips the color
     * half rather than silently granting White's.
     */
    /**
     * The difficulty-scaled starting edition unlocks. Extracted from create() 2026-08-31 so New
     * Game+ can re-seed through the same code path instead of duplicating the table - a New Game+
     * previously carried the whole of the previous run's researched set into a fresh world, which
     * started Progressive Set Unlocks already finished.
     * <p>
     * Reads {@code this.difficultyData} (startingSets, name), so the caller must have applied the chosen difficulty
     * first. Clears the set itself, making it a no-op for create() (which arrives from clear()). {@code chosen} is the
     * new-game screen's picks (round 873; empty = all random); New Game+ passes null and draws at random.
     */
    private void seedStartingEditions(int race, java.util.List<String> chosen) {
        unlockedEditions.clear();
        if (Config.instance().getConfigData().editionProgressionEnabled) {
            // Round 879: a Doppelganger's unlocks come from its own four (raceSets), never straight from the whole pool
            String[] pool = raceSets != null ? raceSets.toArray(new String[0]) : startingSetPool(race);
            String raceName = HeroListData.getRawRaceName(race);
            if (pool != null && pool.length > 0) {
                java.util.List<String> shuffled = new java.util.ArrayList<>(java.util.Arrays.asList(pool));
                shuffled.remove("(All)"); // starterEditions carries this UI sentinel - not a set code
                int startingUnlockCount = Math.min(shuffled.size(), startingSetCount(this.difficultyData));
                // Round 873: the new-game screen's picks come first (only the race's own sets, no repeats, at most the
                // count); the random fill below tops them up, so no picks at all is exactly the old random draw.
                java.util.List<String> picked = new java.util.ArrayList<>();
                if (chosen != null)
                    for (String code : chosen)
                        if (code != null && shuffled.contains(code) && !picked.contains(code) && picked.size() < startingUnlockCount)
                            picked.add(code);
                unlockedEditions.addAll(picked);
                shuffled.removeAll(picked);
                java.util.Collections.shuffle(shuffled, MyRandom.getRandom());
                for (int i = 0; unlockedEditions.size() < startingUnlockCount && i < shuffled.size(); i++)
                    unlockedEditions.add(shuffled.get(i));
                // Diagnostic-only logging - greppable in forge.log as "[TFR-Research]".
                System.out.println("[TFR-Research] " + (chosen == null ? "New Game+" : "new game") + ", race=" + raceName
                        + ", difficulty=" + difficultyData.name + ", starting sets " + startingUnlockCount + " - chosen "
                        + picked + ", random " + (startingUnlockCount - picked.size()) + " -> starting unlocked editions: "
                        + unlockedEditions);
            }
        }
    }

    /** Round 873: the sets the new-game screen picked (codes; null or "" = any), taken by the next create() only. */
    private static java.util.List<String> chosenStartingSets;

    public static void setChosenStartingSets(java.util.List<String> codes) {
        chosenStartingSets = codes == null ? null : new java.util.ArrayList<>(codes);
    }

    /**
     * Round 879: the picks, and for a Doppelganger its four sets rolled now - the starter deck is built from them before
     * create() runs, and create() keeps them.
     */
    public static void setChosenStartingSets(java.util.List<String> codes, int race) {
        setChosenStartingSets(codes);
        pendingRaceSets = forge.adventure.util.EditionProgression.isAnySetRace(race) ? rollRaceSets(race, codes) : null;
    }

    /** Round 879: a Doppelganger's four sets between the new-game screen's Start and create(). */
    private static java.util.List<String> pendingRaceSets;

    /** Round 879: how many sets a race has - every raceEditions row lists four, and an anySet race rolls four. */
    public static final int RACE_SET_COUNT = 4;

    /**
     * Round 882: does a Doppelganger's box (0-based) start open, when {@code open} of its four do? The LEFTMOST ones open,
     * so box 4 locks first and box 1 is the last one left (the user's mockup). This is the one place that order lives:
     * {@code box >= RACE_SET_COUNT - open} flips it to the rightmost, and the new-game row's locks and the starting
     * unlocks both follow.
     */
    public static boolean raceSetStartsOpen(int box, int open) {
        return box < open;
    }

    /**
     * Round 879: a Doppelganger's four sets for one game. They stand for the other races' fixed four everywhere: the
     * starting unlocks, the starter deck, the sets kept out of the AI colors, race rewards and the player's own Inns.
     * Round 882: {@code chosen} is the four boxes in order, null for "Any" (New Game+ passes null: all random). A pick
     * keeps its box and an "Any" is rolled in its own, so the order of the result says which sets start open.
     */
    private static java.util.List<String> rollRaceSets(int race, java.util.List<String> chosen) {
        java.util.List<String> pool = new java.util.ArrayList<>(java.util.Arrays.asList(startingSetPool(race)));
        int poolSize = pool.size();
        String[] boxes = new String[RACE_SET_COUNT];
        java.util.List<String> picked = new java.util.ArrayList<>();
        if (chosen != null)
            for (int i = 0; i < RACE_SET_COUNT && i < chosen.size(); i++)
                if (chosen.get(i) != null && pool.contains(chosen.get(i)) && !picked.contains(chosen.get(i))) {
                    boxes[i] = chosen.get(i);
                    picked.add(chosen.get(i));
                }
        pool.removeAll(picked);
        java.util.Collections.shuffle(pool, MyRandom.getRandom());
        java.util.List<String> sets = new java.util.ArrayList<>();
        java.util.List<String> rolled = new java.util.ArrayList<>();
        java.util.Iterator<String> next = pool.iterator();
        for (String box : boxes) {
            if (box != null) {
                sets.add(box);
            } else if (next.hasNext()) {
                rolled.add(next.next());
                sets.add(rolled.get(rolled.size() - 1));
            }
        }
        System.out.println("[TFR-Research] " + HeroListData.getRawRaceName(race) + "'s four sets ("
                + (chosen == null ? "New Game+" : "new game") + "): chosen " + picked + ", random " + rolled
                + " from a pool of " + poolSize + " -> " + sets);
        return sets;
    }

    /** Round 882: the Doppelganger's sets that start open this game, in box order; the rest stay locked in its four. */
    private java.util.List<String> openRaceSets() {
        java.util.List<String> open = new java.util.ArrayList<>();
        int openCount = startingSetCount(this.difficultyData);
        for (int i = 0; i < raceSets.size(); i++)
            if (raceSetStartsOpen(i, openCount))
                open.add(raceSets.get(i));
        System.out.println("[TFR-Research] " + HeroListData.getRawRaceName(heroRace) + "'s four sets in box order " + raceSets
                + ": " + openCount + " open " + open);
        return open;
    }

    /** Round 879: a Doppelganger's four - the ones a new game just rolled, else the current player's, else null. */
    public static java.util.List<String> raceSetsFor(int race) {
        if (pendingRaceSets != null)
            return pendingRaceSets;
        AdventurePlayer player = current();
        return player != null && player.heroRace == race ? player.raceSets : null;
    }

    /** Round 879: a Doppelganger's four sets (null for every other race, and before a game exists). */
    public java.util.List<String> getRaceSets() {
        return raceSets;
    }

    /** The race's 4 sets (config.json raceEditions), every race's sets for the Doppelganger (round 879), or the
     *  plane's starterEditions for a race with no entry. */
    public static String[] startingSetPool(int race) {
        if (forge.adventure.util.EditionProgression.isAnySetRace(race))
            return forge.adventure.util.EditionProgression.anySetPool();
        String raceName = HeroListData.getRawRaceName(race);
        RaceEditionData[] raceEditions = Config.instance().getConfigData().raceEditions;
        if (raceName != null && raceEditions != null) {
            for (RaceEditionData entry : raceEditions) {
                if (entry != null && raceName.equalsIgnoreCase(entry.race)
                        && entry.editions != null && entry.editions.length > 0)
                    return entry.editions;
            }
        }
        return Config.instance().getConfigData().starterEditions;
    }

    /**
     * Round 872: how many starting sets a difficulty gives - its startingSets (config.json, or the "Starting sets"
     * custom difficulty knob), else the old table by the preset's place in config.json (Easy 4, Normal 3, Hard 2,
     * Insane 1), which is what a plane without the field still gets.
     */
    public static int startingSetCount(DifficultyData d) {
        if (d != null && d.startingSets > 0)
            return d.startingSets;
        int[] startingUnlockCountByDifficultyIndex = {4, 3, 2, 1};
        DifficultyData[] allDifficulties = Config.instance().getConfigData().difficulties;
        int difficultyIndex = 1; // default to Normal-equivalent if not found
        if (d != null && allDifficulties != null) {
            for (int i = 0; i < allDifficulties.length; i++) {
                if (d.name.equals(allDifficulties[i].name)) {
                    difficultyIndex = i;
                    break;
                }
            }
        }
        return startingUnlockCountByDifficultyIndex[Math.min(difficultyIndex, startingUnlockCountByDifficultyIndex.length - 1)];
    }

    private void seedStartingShopTypes(int raceIndex) {
        ConfigData config = Config.instance().getConfigData();
        if (config == null || !config.shopBlueprintsEnabled)
            return;
        // Self-contained so New Game+ can re-seed with the same code path. A no-op for create(),
        // which always arrives here from clear() with the set already empty.
        unlockedShopTypes.clear();

        if (startingColorId != null && !startingColorId.isEmpty()) {
            String colorName = colorNameForId(startingColorId);
            String[] suffixes = config.startingColorShopSuffixes;
            if (colorName != null && suffixes != null) {
                for (String suffix : suffixes)
                    unlockedShopTypes.add(colorName + suffix);
            }
        } else {
            // Permanent case, not just a legacy one: getStartingColorId() also returns null for
            // Chaos/Precon/CommanderPrecon/Custom, which all report a hardcoded White. Loud,
            // because "my color shops are missing" is otherwise invisible.
            System.out.println("[TFR-Blueprint] startingColorId is null or empty (save predates it, "
                    + "or a Chaos/Precon/Custom start) - seeding RACE tribal shops only, no color trio");
        }

        String raceName = forge.adventure.data.HeroListData.getRawRaceName(raceIndex);
        boolean raceMatched = false;
        if (raceName != null && config.raceShops != null) {
            for (forge.adventure.data.RaceShopData entry : config.raceShops) {
                if (entry == null || entry.race == null || !entry.race.equalsIgnoreCase(raceName))
                    continue;
                raceMatched = true;
                if (entry.shops != null)
                    unlockedShopTypes.addAll(Arrays.asList(entry.shops));
                break;
            }
        }
        // LOUD on an unmatched race, unlike raceEditions which silently falls through to a default
        // - a typo in a config race key would otherwise cost that race its whole tribal grant with
        // no visible symptom at all.
        if (!raceMatched && raceName != null)
            System.err.println("[TFR-Blueprint] no raceShops entry matches race \"" + raceName
                    + "\" - that race starts with no tribal shops. Check config.json raceShops keys.");

        System.out.println("[TFR-Blueprint] starting unlocks (color=" + startingColorId
                + ", race=" + raceName + "): " + new java.util.TreeSet<>(unlockedShopTypes));
    }

    /** "B" -> "Black" etc, matching the color-numbered shop naming in shops.json. Returns null
     *  for anything that is not one of the five single-letter mono colors. */
    private static String colorNameForId(String colorId) {
        if (colorId == null || colorId.length() != 1)
            return null;
        switch (Character.toUpperCase(colorId.charAt(0))) {
            case 'W': return "White";
            case 'U': return "Blue";
            case 'B': return "Black";
            case 'R': return "Red";
            case 'G': return "Green";
            default:  return null;
        }
    }

    /** Bronze Coin ante ransom (2026-08-29) - see coinRansomedEnemies. */
    public void payCoinRansom(String enemyName) {
        removeItem(BRONZE_COIN_ITEM);
        suppressDefeatGoldLoss = true;
        if (enemyName != null && !enemyName.isEmpty())
            coinRansomedEnemies.add(enemyName);
        System.out.println("[TFR-CoinRansom] paid a Bronze Challenge Coin to " + enemyName
                + " - ante recovered, defeat gold loss waived; marked for reclaim on a future win");
    }

    /**
     * Drops an unconsumed Bronze Coin gold-loss waiver (2026-09-01 release review).
     * <p>
     * Only one caller: a Capitol-defense loss ends the run through triggerCapitolDefeat() and
     * never reaches defeated(), so a coin paid on that duel left the flag armed. It survived into
     * the next loaded game in the same process and silently waived an unrelated defeat's gold
     * penalty. load() already clears the flag, so this only has to cover the in-process path.
     */
    public void clearSuppressDefeatGoldLoss() {
        suppressDefeatGoldLoss = false;
    }

    /** Does this enemy still hold a Bronze Coin the player paid them? */
    public boolean owesCoinRansom(String enemyName) {
        return enemyName != null && coinRansomedEnemies.contains(enemyName);
    }

    /** Round 216: every enemy currently holding one of the player's Bronze Coins, sorted for a
     *  stable menu order. Backs the Capitol Arena's Coin Challenge - the button is greyed out when
     *  this is empty and lists these names when it is not. */
    public java.util.List<String> coinRansomHolders() {
        java.util.List<String> names = new java.util.ArrayList<>(coinRansomedEnemies);
        java.util.Collections.sort(names);
        return names;
    }

    /** Round 216: waive the gold penalty for the NEXT defeat only.
     *  <p>
     *  The Coin Challenge is bought with its entry fee, and the user's spec is explicit that losing
     *  costs nothing further ("No Ante or gold loss if you lose (Besides the entry fee)"). This is
     *  the same one-shot flag {@link #payCoinRansom} arms, consumed by {@link #defeated()}; the
     *  caller must clear it again if the duel never happens. */
    public void suppressNextDefeatGoldLoss() {
        suppressDefeatGoldLoss = true;
    }

    /** Round 404: the player's wins over this enemy since it last beat them. */
    public int winStreak(String enemyName) {
        Integer n = enemyName == null ? null : enemyWinStreaks.get(enemyName);
        return n == null ? 0 : n;
    }

    /**
     * Round 404: a duel against this enemy ended - a win adds one to the streak, a loss (Bronze Coin or not) ends it.
     * The caller excludes what does not count: Inn tournaments, Deck Tester, the roaming guards' own fights.
     */
    public void recordWinStreak(String enemyName, boolean won) {
        if (enemyName == null || enemyName.isEmpty())
            return;
        int before = winStreak(enemyName);
        if (won)
            enemyWinStreaks.put(enemyName, before + 1);
        else
            enemyWinStreaks.remove(enemyName);
        int need = winStreakNeeded();
        int steps = winStreakSteps(enemyName);
        System.out.println("[TFR-WinStreak] " + enemyName + ": " + (won ? "won" : "lost") + " - streak " + before + " -> "
                + winStreak(enemyName) + " of " + (need > 0 ? need : "- (off on " + difficultyData.name + ")")
                + (steps > 0 ? " (it starts the next duel with "
                + String.join(", ", forge.adventure.util.Config.instance().getTuningData().winStreakStartCards)
                + (steps > 1 ? " x" + steps : "") + " in play)" : ""));
    }

    /**
     * Round 467 (the user: "If it's at 3 for Insane, then at 6, (So the 7th duel), add another land. (Give a new
     * message.) Then again at 9. (Duel 10). I don't think we need to go beyond that."): how many times this enemy starts
     * with TuningData.winStreakStartCards - one per full count of wins in a row (Insane 3, Normal 5, Hard 4), up to
     * winStreakMaxSteps. 0 = none (no streak yet, or Easy).
     */
    public int winStreakSteps(String enemyName) {
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        int need = winStreakNeeded();
        if (need <= 0 || tuning.winStreakStartCards == null || tuning.winStreakStartCards.length == 0)
            return 0;
        return Math.min(Math.max(1, tuning.winStreakMaxSteps), winStreak(enemyName) / need);
    }

    /** Round 465 (test cheat "winstreak"): set the wins in a row over one enemy; 0 or less clears it. */
    public void setWinStreak(String enemyName, int wins) {
        if (enemyName == null || enemyName.isEmpty())
            return;
        if (wins > 0)
            enemyWinStreaks.put(enemyName, wins);
        else
            enemyWinStreaks.remove(enemyName);
    }

    /** Round 465 (the user: the message "should only appear once per creature ... it should show, but not again on duel
     *  5"): true only for the first duel the streak starts this enemy with its extra cards - the streak exactly at the
     *  difficulty's count. A loss resets the streak, so a new streak tells the player again. Round 467: and on the first
     *  duel of each further step (Insane: 3, 6 and 9 wins), never past the last. */
    public boolean winStreakJustReached(String enemyName) {
        int need = winStreakNeeded();
        int steps = winStreakSteps(enemyName);
        return steps > 0 && winStreak(enemyName) == steps * need;
    }

    /** Round 915: the cards this enemy starts its next duel with for its streak, moved here from DuelScene so the Journal
     *  shows the duel's own number. Round 467: the cards once per step (Insane: one at 3 wins, two at 6, three from 9). */
    public String[] winStreakCards(String enemyName) {
        int steps = winStreakSteps(enemyName);
        if (steps <= 0)
            return new String[0];
        String[] once = forge.adventure.util.Config.instance().getTuningData().winStreakStartCards;
        String[] cards = new String[once.length * steps];
        for (int step = 0; step < steps; step++)
            System.arraycopy(once, 0, cards, step * once.length, once.length);
        return cards;
    }

    /** Round 915: those cards as the player reads them, "Wastes" or "2 Wastes": the duel's notice and the Journal. */
    public String winStreakCardNames(String enemyName) {
        int steps = winStreakSteps(enemyName);
        java.util.List<String> names = new java.util.ArrayList<>();
        for (String c : forge.adventure.util.Config.instance().getTuningData().winStreakStartCards)
            names.add((steps > 1 ? steps + " " : "") + (c.contains("|") ? c.substring(0, c.indexOf('|')) : c));
        return String.join(", ", names);
    }

    /** Round 404: does this enemy start its next duel with TuningData.winStreakStartCards? Not on Easy. */
    public boolean winStreakReached(String enemyName) {
        return winStreakSteps(enemyName) > 0; // round 467: the steps decide
    }

    /** Round 405: the wins in a row this game's difficulty needs (Normal 5, Hard 4, Insane 3); 0 = off (Easy). */
    public int winStreakNeeded() {
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        return tuning == null || difficultyData == null ? 0 : tuning.winStreakWinsFor(difficultyData.name);
    }

    /** Round 411: NOTORIETY - the player's wins in a row against anyone (saved; New Game+ and a new game clear it).
     *  Round 753: a score - +1 a win, -notorietyLossPenalty a loss, floor 0; the saved field keeps its name. */
    public int notorietyStreak() {
        return notorietyStreak;
    }

    /** Round 613: the win-ratio tilt's record, oldest first ('W' / 'L'). */
    public String recentDuels() {
        return recentDuels == null ? "" : recentDuels;
    }

    /** Round 613: one more duel on the record; the oldest falls off past the window. */
    private void recordRecentDuel(boolean won) {
        int window = forge.adventure.util.SpawnTierWeighting.winRatioWindow();
        String record = recentDuels() + (won ? "W" : "L");
        recentDuels = record.length() > window ? record.substring(record.length() - window) : record;
        forge.adventure.util.ReloadJab.keepRecentDuels(recentDuels); // round 902: a reload must not rewind it
        forge.adventure.util.SpawnTierWeighting.logWinRatio(won ? "won" : "lost");
    }

    /** Round 902, ReloadJab.onLoaded: this world's record as kept outside the save. */
    public void restoreRecentDuels(String record) {
        recentDuels = record;
    }

    /** Round 613, console "winratio W L": set the record to W wins and L losses (spread evenly), for testing. */
    public String cheatSetRecentDuels(int wins, int losses) {
        recentDuels = forge.adventure.util.SpawnTierWeighting.spread(Math.max(0, wins), Math.max(0, losses));
        forge.adventure.util.ReloadJab.keepRecentDuels(recentDuels); // round 902
        return forge.adventure.util.SpawnTierWeighting.describeWinRatio();
    }

    /**
     * Round 772 (the user: "Disable Notoriety system option. By default unchecked"; then "Let's turn off all effects"):
     * the adventure Settings' "Disable Notoriety" (SettingData.notorietyDisabled). While it is on, Notoriety puts no Walls
     * on the table, no bonus life, no spawn tilt, no rank-gate step and no dungeon upgrades - every reader of the score
     * asks this first. The score itself keeps counting, so turning it back on brings the level already earned.
     */
    public static boolean notorietyDisabled() {
        Boolean own = forge.adventure.util.CustomDifficulty.rule("notorietyDisabled"); // round 825: the save's own
        if (own != null)
            return own;
        forge.adventure.data.SettingData settings = forge.adventure.util.Config.instance().getSettingData();
        return settings != null && settings.notorietyDisabled;
    }

    /** Round 411: the notoriety level the current streak buys - 0 none, 1 = 0/1 Wall, ... capped at the wall lists. */
    public int notorietyLevel() {
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        if (tuning == null || tuning.notorietyWinsPerLevel <= 0)
            return 0;
        int cap = tuning.notorietyWallsPlain == null ? 0 : tuning.notorietyWallsPlain.length;
        return Math.min(cap, notorietyStreak / tuning.notorietyWinsPerLevel);
    }

    /**
     * Round 411: a duel the player fought ended (the duels round 404 counts) - a win adds one to notoriety, a loss
     * (Bronze Coin or not) clears it. Round 753 (the user approved "a loss costs one Notoriety level (5 wins) instead of
     * a reset"; players threw a duel to a weak enemy to clear the Walls before a dungeon): a loss takes
     * TuningData.notorietyLossPenalty off instead, never below 0, so notoriety is a score, not wins in a row.
     */
    public void recordNotoriety(boolean won) {
        recordRecentDuel(won); // round 613: the same duels feed the win-ratio tilt
        int before = notorietyStreak;
        int levelBefore = notorietyLevel();
        notorietyStreak = won ? before + 1 : Math.max(0, before - notorietyLossPenalty());
        System.out.println("[TFR-Notoriety] " + (won ? "won" : "lost") + " - notoriety " + before + " -> "
                + notorietyStreak + ", level " + levelBefore + " -> " + notorietyLevel()
                + (difficultyData != null ? " (" + difficultyData.name + ")" : ""));
        logNotorietyStage(before, levelBefore);
    }

    /** Round 795: the counted mid-duel quits (ReloadJab) this save has paid for; the world's count is kept outside it. */
    public int notorietyQuitsPaid() {
        return notorietyQuitsPaid;
    }

    /**
     * Round 795 (the user: "a mid-duel quit that is judged as counted also takes Notoriety -5 on the next load (no gold
     * or life)"): ReloadJab's load passes this world's count of counted quits; each one this save has not paid for yet
     * takes notorietyLossPenalty off, floor 0, as a lost duel does. Notoriety only - not the win-ratio tilt, gold, life
     * or rewards. The paid count is saved, so a close without saving and a reload of the same save pays again from the
     * same score (not lost, not doubled). Returns the Notices text, or null when nothing changed on screen. Round 801:
     * the count also holds counted reloads after a loss that cost Notoriety; {@code head} names which ("Left mid-duel",
     * "Reloaded after a loss").
     */
    public String payNotorietyQuits(int worldQuits, String head) {
        int owed = worldQuits - notorietyQuitsPaid;
        if (owed < 0) // the profile's count went down (its file was removed): this save follows it from here
            System.out.println("[TFR-Notoriety] mid-duel quits: this save paid " + notorietyQuitsPaid + ", the world counts "
                    + worldQuits + " - follows the world from here");
        notorietyQuitsPaid = worldQuits;
        if (owed <= 0)
            return null;
        int before = notorietyStreak;
        int levelBefore = notorietyLevel();
        notorietyStreak = (int) Math.max(0L, before - (long) notorietyLossPenalty() * owed);
        System.out.println("[TFR-Notoriety] " + head.toLowerCase() + " x" + owed + " - notoriety " + before + " -> " + notorietyStreak
                + ", level " + levelBefore + " -> " + notorietyLevel()
                + (difficultyData != null ? " (" + difficultyData.name + ")" : ""));
        java.util.List<String> lines = notorietyStageLines(before, levelBefore, head, true);
        for (String line : lines)
            System.out.println("[TFR-Notoriety] log: " + line);
        return lines.isEmpty() ? null : String.join(" ", lines);
    }

    /** Round 753: what a lost duel takes off notoriety (TuningData.notorietyLossPenalty; 0 or less = a full reset). */
    private int notorietyLossPenalty() {
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        int penalty = tuning == null ? 0 : tuning.notorietyLossPenalty;
        return penalty > 0 ? penalty : Integer.MAX_VALUE;
    }

    /**
     * Round 594 (the user, of the notice log: "Let's add on there when you reach each stage of Notoriety"): a log line,
     * no banner, for each level reached (with the Walls it puts in play), each bonus wall reached, and the streak's end
     * once it had a level.
     */
    private void logNotorietyStage(int before, int levelBefore) {
        for (String line : notorietyStageLines(before, levelBefore, "Duel lost", false)) {
            System.out.println("[TFR-Notoriety] log: " + line);
            forge.adventure.stage.GameHUD.getInstance().logNotification(line, false);
        }
    }

    /** Round 795: the stage lines; {@code lostHead} opens the loss line, {@code lossAlways} shows it below level 1 too. */
    private java.util.List<String> notorietyStageLines(int before, int levelBefore, String lostHead, boolean lossAlways) {
        java.util.List<String> lines = new java.util.ArrayList<>();
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        if (tuning == null)
            return lines;
        int level = notorietyLevel();
        if (level > levelBefore && tuning.notorietyWallsPlain != null) {
            java.util.List<String> walls = new java.util.ArrayList<>();
            for (int index : tuning.notorietyWallIndexes(Math.min(level, tuning.notorietyWallsPlain.length)))
                walls.add(wallSize(tuning.notorietyWallsPlain[index]) + " Wall");
            int minRank = tuning.notorietyMinRankFor(difficultyData == null ? null : difficultyData.name);
            String who = minRank <= 0 ? "every foe starts" : minRank == 1 ? "Adepts and stronger start"
                    : minRank == 2 ? "Masters and Archmages start" : "Archmages start";
            lines.add("Notoriety " + notorietyStreak + " - level " + level + ": " + who + " with a " // round 753: a score
                    + String.join(" and a ", walls) + ".");
        }
        if (tuning.notorietyBonusWallWins != null)
            for (int i = 0; i < tuning.notorietyBonusWallWins.length; i++) {
                int wins = tuning.notorietyBonusWallWins[i];
                if (before < wins && notorietyStreak >= wins) {
                    int percent = tuning.notorietyBonusWallLifePercent != null && i < tuning.notorietyBonusWallLifePercent.length
                            ? tuning.notorietyBonusWallLifePercent[i] : 0;
                    String bonus = tuning.notorietyBonusWalls != null && i < tuning.notorietyBonusWalls.length
                            ? tuning.notorietyBonusWalls[i] : "";
                    lines.add("Notoriety " + wins + ": every foe also starts with a "
                            + (bonus.contains("flying") ? "flying " : "") + wallSize(bonus) + " Wall"
                            + (percent > 0 ? " and +" + percent + "% life." : "."));
                }
            }
        // Round 799: the deck card's step (NotorietyDeckCard.gate: by difficulty, one level sooner at a 95% win ratio).
        String deckCardLine = forge.adventure.util.NotorietyDeckCard.noticeLine(before, notorietyStreak);
        if (deckCardLine != null)
            lines.add(deckCardLine);
        // Round 753: a loss takes notoriety down, not to 0 - the line says by how much (once it had a level).
        if (notorietyStreak < before && (levelBefore > 0 || lossAlways)) {
            java.util.List<String> gone = new java.util.ArrayList<>(); // the bonus walls this loss took away (45+, 50+)
            if (tuning.notorietyBonusWallWins != null)
                for (int wins : tuning.notorietyBonusWallWins)
                    if (before >= wins && notorietyStreak < wins)
                        gone.add(wins + "+");
            lines.add(lostHead + " - Notoriety " + before + " -> " + notorietyStreak + " (-" + (before - notorietyStreak) + ")"
                    + (notorietyStreak == 0 ? ": word of you dies down."
                    : notorietyLevel() < levelBefore ? ", level " + levelBefore + " -> " + notorietyLevel() + "." : ".")
                    + (gone.isEmpty() ? "" : " Foes lose the " + String.join(" and ", gone) + " Wall"
                    + (gone.size() > 1 ? "s" : "") + " and their life."));
        }
        // Round 772: Notoriety off in Settings - the level and bonus lines say nothing reaches the table; a loss says it is off.
        if (notorietyDisabled() && !lines.isEmpty()) {
            boolean lost = notorietyStreak < before;
            lines.clear();
            lines.add(lost ? lostHead + " - Notoriety " + before + " -> " + notorietyStreak + " (off in Settings)."
                    : "Notoriety " + notorietyStreak + " - level " + level + " (off): no Walls or stronger foes while"
                    + " Notoriety is off in Settings.");
        }
        return lines;
    }

    /** Round 594: "1/2" from a Wall token script name such as tfr_wall2_reach_1_2. */
    private static String wallSize(String script) {
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("_(\\d+)_(\\d+)$").matcher(script == null ? "" : script);
        return m.find() ? m.group(1) + "/" + m.group(2) : "?";
    }

    /** Round 411: test cheat - set the streak outright. */
    public void setNotorietyStreak(int wins) {
        notorietyStreak = Math.max(0, wins);
        System.out.println("[TFR-Notoriety] cheat: notoriety set to " + notorietyStreak + ", level " + notorietyLevel());
    }

    /**
     * Round 411: the Wall token scripts an enemy of this tier starts the duel with - none below notoriety level 1, for
     * a rank below this difficulty's notorietyMinRank, or with no list. Plain for Apprentice/Adept, reach for a Master,
     * flying for an Archmage; the level picks the size (level 1 = the 0/1). Round 429: past the first wall's last
     * level a second wall joins it (TuningData.notorietyWallIndexes). Round 445: the bonus walls (45 and 50 wins) join
     * for every rank, whatever the difficulty's notorietyMinRank.
     */
    public java.util.List<String> notorietyWallsFor(forge.adventure.data.EnemyData enemy) {
        java.util.List<String> scripts = new java.util.ArrayList<>();
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        int level = notorietyLevel();
        if (tuning == null || enemy == null || level <= 0 || notorietyDisabled()) // round 772: off in Settings
            return scripts;
        int rank = forge.adventure.data.EnemyData.tierRank(enemy.tier);
        String[] walls = tuning.notorietyWallsForRank(rank);
        if (rank >= tuning.notorietyMinRankFor(difficultyData == null ? null : difficultyData.name)
                && walls != null && walls.length > 0)
            for (int index : tuning.notorietyWallIndexes(Math.min(level, walls.length)))
                scripts.add(walls[index]);
        if (tuning.notorietyBonusWalls != null && tuning.notorietyBonusWallWins != null)
            for (int i = 0; i < Math.min(tuning.notorietyBonusWalls.length, tuning.notorietyBonusWallWins.length); i++)
                if (notorietyStreak >= tuning.notorietyBonusWallWins[i])
                    scripts.add(tuning.notorietyBonusWalls[i]);
        return scripts;
    }

    /**
     * Round 446: the extra starting life, in percent, the bonus walls reached so far give an enemy - every rank, the
     * same duels the walls go to (TuningData.notorietyBonusWallLifePercent, summed: 45+ = 25, 50+ = 50).
     */
    public int notorietyBonusLifePercent() {
        forge.adventure.data.TuningData tuning = forge.adventure.util.Config.instance().getTuningData();
        if (tuning == null || notorietyLevel() <= 0 || notorietyDisabled() || tuning.notorietyBonusWallWins == null
                || tuning.notorietyBonusWallLifePercent == null)
            return 0;
        int percent = 0;
        for (int i = 0; i < Math.min(tuning.notorietyBonusWallWins.length, tuning.notorietyBonusWallLifePercent.length); i++)
            if (notorietyStreak >= tuning.notorietyBonusWallWins[i])
                percent += Math.max(0, tuning.notorietyBonusWallLifePercent[i]);
        return percent;
    }

    /** Round 216: the week this enemy was last Coin-Challenged, or -1 if never. */
    public int coinChallengeWeek(String enemyName) {
        Integer week = enemyName == null ? null : coinChallengeWeeks.get(enemyName);
        return week == null ? -1 : week;
    }

    /** Round 216: record a Coin Challenge against this enemy in the given week (user spec: "You can
     *  only challenge each enemy once a week"). Recorded when the duel STARTS, win or lose - the
     *  attempt is what the week's allowance buys. */
    public void recordCoinChallenge(String enemyName, int week) {
        if (enemyName == null || enemyName.isEmpty())
            return;
        coinChallengeWeeks.put(enemyName, week);
        System.out.println("[TFR-CoinChallenge] " + enemyName + " challenged in week " + week
                + " - next attempt against them from week " + (week + 1));
    }

    /** Beating a marked enemy returns the coin. Returns true if one was actually reclaimed.
     *  <p>
     *  Grants the item immediately and silently. As of 2026-09-01 this is only the FALLBACK for
     *  {@link #appendCoinRansomReward} - every ordinary win routes the coin through a loot tile
     *  instead, because a silent add is exactly what the user could not see happening
     *  ("I beat a snail and got my bronze coin back, so that worked. But there was nothing that
     *  told me i got it back"). Kept because losing the coin outright is far worse than showing
     *  it undramatically. */
    public boolean reclaimCoinRansom(String enemyName) {
        if (!owesCoinRansom(enemyName))
            return false;
        coinRansomedEnemies.remove(enemyName);
        addItem(BRONZE_COIN_ITEM);
        System.out.println("[TFR-CoinRansom] reclaimed a Bronze Challenge Coin from " + enemyName
                + " (direct grant - no loot screen on this path)");
        return true;
    }

    /**
     * Beating a marked enemy returns the coin AS LOOT (user request 2026-09-01): "We need to give
     * it as a reward. Part of the loot at the end of the battle... A little card with the bronze
     * coin on it". Appends a {@link Reward.Type#Item} tile for the Bronze Challenge Coin and
     * clears the mark; returns true if a coin was appended.
     * <p>
     * The grant now happens when the loot screen is dismissed rather than the instant the duel
     * ends - identical to how Gold, Shards, Cards and (since round 66) Wood/Stone have always
     * behaved, driven by {@code RewardScene.clearGenerated()} -> {@link #addReward}. Clearing the
     * mark and appending the tile happen together here so the two can never disagree.
     * <p>
     * If the item lookup ever fails (a renamed/removed items.json entry) this falls back to the
     * old direct grant rather than dropping the coin on the floor, and says so in the log. Losing
     * a coin the player is owed is a strictly worse failure than showing it without ceremony.
     *
     * @param rewards   the loot array being assembled for this win; nothing happens if null
     * @param enemyName the RAW enemy name (the same key the mark was written under - never the
     *                  tiered display name)
     */
    public boolean appendCoinRansomReward(Array<Reward> rewards, String enemyName) {
        if (!owesCoinRansom(enemyName))
            return false;
        ItemData coin = ItemListData.getItem(BRONZE_COIN_ITEM);
        if (rewards == null || coin == null) {
            System.out.println("[TFR-CoinRansom] cannot show " + BRONZE_COIN_ITEM
                    + " as loot (rewards=" + (rewards == null ? "null" : "ok")
                    + ", item=" + (coin == null ? "MISSING FROM items.json" : "ok")
                    + ") - falling back to a direct grant");
            return reclaimCoinRansom(enemyName);
        }
        coinRansomedEnemies.remove(enemyName);
        rewards.add(new Reward(coin));
        System.out.println("[TFR-CoinRansom] reclaimed a Bronze Challenge Coin from " + enemyName
                + " - added to this win's loot (granted when the reward screen is dismissed)");
        return true;
    }

    public static final String BRONZE_COIN_ITEM = "Bronze Challenge Coin";
    public static final String SILVER_COIN_ITEM = "Silver Challenge Coin";
    /** The gold coin's data name really is just "Challenge Coin" - no colour word (world/items.json). */
    public static final String GOLD_COIN_ITEM = "Challenge Coin";
    /** Round 247: the rune in the skip-intro kit (quest 28), handed over by grantRingGift("all") - world/items.json. */
    public static final String HOMEWARD_RUNE_ITEM = "Homeward rune";
    // The loadout every run is meant to begin with (user spec 2026-08-31): 1 gold, 1 silver,
    // 3 bronze. One coin per event format - gold a free draft, silver a free sealed, bronze a
    // free Jumpstart - plus the bronze surplus that doubles as ante ransom.
    private static final int START_GOLD_COINS = 1;
    private static final int START_SILVER_COINS = 1;
    private static final int START_BRONZE_COINS = 3;

    /**
     * Tops the challenge-coin purse back up to a full starting loadout, granting only what is
     * MISSING (user spec 2026-08-31: "If you don't have 1 Gold, 1 Silver and 3 Bronze, you should
     * be given the coins till you have that... so this way you always start with 1 Gold, 1 Silver
     * and 3 Bronze for a Game Start").
     * <p>
     * Top-up rather than grant-outright, so a player who hoarded coins through the previous run
     * keeps the surplus instead of having it clipped back to three. Additive and idempotent -
     * running it twice grants nothing the second time.
     * <p>
     * Called at the New Game+ reset (SaveLoadScene), and since round 247 by the skip-intro gift
     * (grantRingGift("all")), which used to pay the coins outright on top of that reset's top-up.
     * The tutorial path's coins come in Llanowar's kit (grantRingGift("items")), which skips them
     * in New Game+.
     */
    public void topUpChallengeCoins() {
        topUpChallengeCoins("[TFR-NewGamePlus]");
    }

    /**
     * Round 400 (the user: "The 'Keep Items and Equipment' - yes/no, should not affect the 5 starting coins. You should
     * always start with those and only the 5 coins regardless of what the player currently has coin wise"). New Game+
     * starts every run with exactly 1 Challenge, 1 Silver and 3 Bronze coins: whatever was carried - in the bag or the
     * Armory's storage - goes, then the starting five are handed over. Replaces the 2026-08-31 top-up's "a hoarded surplus
     * survives" for New Game+; the skip-intro and Llanowar kits still only top up, and find nothing missing.
     */
    public void resetChallengeCoins() {
        int removed = 0;
        for (String coin : new String[]{GOLD_COIN_ITEM, SILVER_COIN_ITEM, BRONZE_COIN_ITEM}) {
            removed += (int) inventoryItems.stream().filter(i -> i != null && coin.equalsIgnoreCase(i.name)).count();
            removed += (int) armoryStorage.stream().filter(i -> i != null && coin.equalsIgnoreCase(i.name)).count();
            inventoryItems.removeIf(i -> i != null && coin.equalsIgnoreCase(i.name));
            armoryStorage.removeIf(i -> i != null && coin.equalsIgnoreCase(i.name));
        }
        int granted = topUpChallengeCoins("[TFR-NewGamePlus]");
        System.out.println("[TFR-NewGamePlus] challenge coins: " + removed + " carried coin(s) left behind, the starting "
                + granted + " handed over (" + START_GOLD_COINS + " Challenge, " + START_SILVER_COINS + " Silver, "
                + START_BRONZE_COINS + " Bronze)");
    }

    /** Round 247: the same top-up under the caller's log tag; returns how many coins it handed over. */
    public int topUpChallengeCoins(String logTag) {
        return grantMissingCoins(logTag, GOLD_COIN_ITEM, START_GOLD_COINS)
                + grantMissingCoins(logTag, SILVER_COIN_ITEM, START_SILVER_COINS)
                + grantMissingCoins(logTag, BRONZE_COIN_ITEM, START_BRONZE_COINS);
    }

    private int grantMissingCoins(String logTag, String itemName, int target) {
        int have = countItem(itemName);
        int missing = target - have;
        if (missing <= 0) {
            System.out.println(logTag + " " + itemName + ": have " + have + "/" + target
                    + " - nothing to grant");
            return 0;
        }
        for (int i = 0; i < missing; i++)
            addItem(itemName);
        System.out.println(logTag + " " + itemName + ": had " + have + ", granted "
                + missing + " -> " + countItem(itemName) + "/" + target);
        return missing;
    }

    public PlayerStatistic getStatistic() {
        return statistic;
    }

    public int getDeckCount() { return decks.size(); }

    public ArrayList<forge.adventure.data.RoamingGuardData> getRoamingGuards() { return roamingGuards; }

    public forge.adventure.util.ResourceLedger.Book getLedger() { return ledger; }

    /**
     * Round 145: empty a deck slot outright, for handing that deck to a roaming guard. Emptying it
     * is not cosmetic - a populated slot whose cards have left the collection is exactly the
     * deck-list/card-pool desync that made the round-141 sell exploit possible.
     */
    public void clearDeck(int index) {
        if (index < 0 || index >= decks.size())
            return;
        decks.set(index, new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
        if (selectedDeckIndex == index)
            deck = decks.get(index);
    }

    /** Round 145: rebuild a deck slot from a stored card list, for giving a guard's deck back. */
    public void setDeck(int index, String name, String[] cardList) {
        if (index < 0 || index >= decks.size())
            return;
        Deck rebuilt = new Deck(name == null || name.isEmpty() ? Forge.getLocalizer().getMessage("lblEmptyDeck") : name);
        rebuilt.getMain().addAll(CardPool.fromCardList(Lists.newArrayList(cardList)));
        decks.set(index, rebuilt);
        if (selectedDeckIndex == index)
            deck = rebuilt;
    }

    public int getMaxDeckCount() { return maxDeckCount; }

    private void clearDecks() {
        roamingGuards.clear(); // round 145 - same reason the decks below are cleared
        forge.adventure.util.ResourceLedger.reset(ledger); // round 148 - a new game starts with an empty book
        decks.clear();
        for (int i = 0; i < MIN_DECK_COUNT; i++)
            decks.add(new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
        deck = decks.get(0);
        selectedDeckIndex = 0;
    }

    private void clear() {
        //Ensure sensitive gameplay data is properly reset between games.
        //Reset all properties HERE.
        levelHistory = ""; // round 939
        fantasyMode = false;
        announceFantasy = false;
        announceExcludedStarterCards = false;
        usingCustomDeck = false;
        adventureMode = null;
        modifiers.clear();
        blessing = null;
        partnerOverhealActive = false;
        payGuardsFromBankFirst = true;
        goldMineDepositsToBankDirectly = true;
        gold = 0;
        maxLife = 20;
        life = 20;
        shards = 0;
        wood = 0;
        stone = 0;
        townLifeBonus = 0;
        ringLifeBonus = 0;
        colorReputationHalfPoints.clear();
        maxDeckCount = 20;
        clearDecks();
        inventoryItems.clear();
        armoryStorage.clear(); // round 163
        templeOffering.clear(); // round 582
        templeOfferingWeeks = 0;
        guardSpoils.clear();
        questOfferDays.clear(); // round 695
        boostersOwned.clear();
        equippedItems.clear();
        deckLoadouts.clear();
        characterFlags.clear();
        itemUses.clear(); // round 336
        questFlags.clear();
        questsThatResetDungeons.clear();
        quests.clear();
        unseenFinishedQuests.clear();
        events.clear();
        setNavigationTarget(null);
        cards.clear();
        statistic.clear();
        newCards.clear();
        autoSellCards.clear();
        favoriteCards.clear();
        AdventureEventController.clear();
        AdventureQuestController.clear();
        unsupportedCards.clear();
        unlockedEditions.clear();
        raceSets = null; // round 879
        doppelLook = -1; // round 879 (follow-up): a new game starts in the true form
        coinRansomedEnemies.clear();
        coinChallengeWeeks.clear();
        enemyWinStreaks.clear(); // round 404
        notorietyStreak = 0; // round 411
        notorietyQuitsPaid = 0; // round 795
        recentDuels = ""; // round 613
        ascendance.reset(); // round 493
        unlockedShopTypes.clear();
        startingColorId = null;
        suppressDefeatGoldLoss = false;
        researchEditionInProgress = null;
        researchInProgress.clear();
        researchStartDay = -1;
        researchV2 = false; // round 751: create() and New Game+ turn it on; load() reads the save's own
        researchPoints.clear();
        researchFedNames.clear();
        townSpecialties = false; // round 760: create() and New Game+ turn it on; load() reads the save's own
        realmMilestones = null; // round 774: the same
    }

    static public AdventurePlayer current() {
        return WorldSave.getCurrentSave().getPlayer();
    }

    private final CardPool cards = new CardPool();

    public final ItemPool<PaperCard> newCards = new ItemPool<>(PaperCard.class);
    public final ItemPool<PaperCard> autoSellCards = new ItemPool<>(PaperCard.class);
    public final Set<PaperCard> favoriteCards = new HashSet<>();

    // Progressive Set Unlocks (MOD_SCOPE.md #4, editionProgressionEnabled) - editions THIS save's
    // own shops (Orazca/owned towns) can sell, separate from World.colorEditionShards (the AI/
    // world side - permanent per-color assignment, unaffected by player research). Starts
    // pre-seeded with difficulty-scaled core sets (see EditionProgression), grows via research at
    // the Lab. researchEditionInProgress/researchStartDay mirror the Archaeologist's single-timer
    // pattern - one edition being researched at a time, null/-1 = none active.
    private final Set<String> unlockedEditions = new HashSet<>();
    // Round 879: a Doppelganger's four sets, rolled at its start from every race's sets (saved; null for other races)
    private java.util.List<String> raceSets;
    // Round 879 (follow-up): the race whose look a Doppelganger wears after a win, -1 = its true form (util.Doppelganger)
    private int doppelLook = -1;
    private String researchEditionInProgress = null;
    // 2026-09-03 (user spec): several editions can be researched at once, each on its own timer
    // counted from its own start day. Insertion-ordered so the Lab lists them in start order.
    // researchEditionInProgress/researchStartDay above survive only to read pre-round-88 saves.
    private final java.util.LinkedHashMap<String, Integer> researchInProgress = new java.util.LinkedHashMap<>();
    private int researchStartDay = -1;
    // Round 751 - research v2 (util/ResearchMeter; the user: "Make research v2 ... new-game only; existing saves keep the
    // old systems", then "New game or NG+"). True for a game created, or taken into New Game+, on round 751 or later;
    // a save without the key loads as classic. Per set: the points fed, and the card names fed (a name's first copy
    // counts in full).
    private boolean researchV2 = false;
    private final java.util.Map<String, Float> researchPoints = new java.util.HashMap<>();
    private final java.util.Map<String, java.util.Set<String>> researchFedNames = new java.util.HashMap<>();
    // Round 760 - town specialties (util/TownSpecialties; the user: "New game or NG+ features"). True for a game created,
    // or taken into New Game+, on round 760 or later; a save without the key never sees a specialty.
    private boolean townSpecialties = false;
    // Round 774 - realm milestones (util/RealmMilestones; the user: "Approve, new games only"). Not null for a game
    // created, or taken into New Game+, on round 774 or later; saved as one "realmMilestones" string, absent before.
    private forge.adventure.util.RealmMilestones.State realmMilestones = null;
    // Round 822 - custom difficulty (util/CustomDifficulty): knob id -> value on top of the preset; empty = the preset.
    // Saved as one "customDifficulty" string, absent when empty. New Game+ keeps it.
    private final java.util.LinkedHashMap<String, String> customDifficulty = new java.util.LinkedHashMap<>();
    // Round 825: true for a save that keeps its own rules (Notoriety off, Ascendance leveling, the reload opt-out) -
    // created or taken into New Game+ on round 825 or later, or switched in Settings since; saved as "rulesPerSave".
    // Without it the rules are the profile's, as before (CustomDifficulty.rule).
    private boolean rulesPerSave = false;
    // Round 939: the levels this run has played, "Hard@0,Normal@34" (level @ the day it began) - written by the mid-game
    // Change level (CustomDifficulty.changeLevel); empty = never switched. Saved as "levelHistory", absent when empty.
    private String levelHistory = "";

    // Bronze Coin ante ransom (user spec 2026-08-29). Enemy NAMES the player has bought their
    // ante back from with a Bronze Challenge Coin; beating an enemy of that name later reclaims
    // the coin (user decision: on DEFEATING them, not merely meeting them again). Keyed by name
    // rather than instance for the same reason PlayerStatistic's win/loss record is - roaming
    // enemies are catalog entries respawned freely, so a name is the only durable identity.
    // Persisted with the same shape unlockedEditions above uses (stored as an ArrayList).
    private final Set<String> coinRansomedEnemies = new HashSet<>();
    // Round 216 (user spec: "You can only challenge each enemy once a week"): enemy name -> the week
    // number of the last Coin Challenge against them. Same name-keyed identity as
    // coinRansomedEnemies above and the same reason for it. Persisted as two parallel ArrayLists
    // (names, weeks) because SaveFileData stores lists, not maps - the same shape the set above uses,
    // just doubled. Entries are never pruned: once the coin is back the enemy drops out of
    // coinRansomedEnemies and the stale week is simply never consulted again.
    private final java.util.Map<String, Integer> coinChallengeWeeks = new java.util.HashMap<>();
    // Round 404 (the user: "if you have won them 3 times overall, without them beating you. Then the 4th+ they get
    // this"): enemy name -> the player's wins over it since it last beat them. Name-keyed like the two above (one
    // streak per enemy, whichever of its decks it brought), saved as two parallel lists, cleared by a New Game+.
    private final java.util.Map<String, Integer> enemyWinStreaks = new java.util.HashMap<>();
    // Round 411: notoriety - the player's wins in a row against anyone, saved as "notorietyStreak".
    private int notorietyStreak = 0;
    // Round 795: the counted mid-duel quits this save has paid Notoriety for (ReloadJab), saved as "notorietyQuitsPaid".
    private int notorietyQuitsPaid = 0;
    // Round 613: the win-ratio tilt's record - the player's last duels (notoriety's duels), oldest first, 'W' or 'L', at
    // most SpawnTierWeightData.winRatioWindow; saved as "recentDuels".
    private String recentDuels = "";
    // Round 493: Ascendance, the player's level (util/Ascendance) - saved under its own keys, off for older saves.
    private final forge.adventure.data.AscendanceState ascendance = new forge.adventure.data.AscendanceState();

    public forge.adventure.data.AscendanceState ascendance() {
        return ascendance;
    }
    // Shop-type blueprints (user spec 2026-08-30): the card shop TYPES this player has learned.
    // Seeded at character creation from the chosen color (its common trio) plus the race's two
    // tribal shops - 5 total - then grown by buying blueprints in AI shops and by rare drops.
    // Same persistence shape as coinRansomedEnemies/unlockedEditions (stored as an ArrayList).
    //
    // IMPORTANT - EMPTY MEANS "ALL UNLOCKED", NOT "NONE" (user decision 2026-08-30, feature is
    // New Game only). A save made before this feature loads with an empty set; treating that as
    // "nothing unlocked" would lock the chooser down to nothing on an existing playthrough, which
    // both kills the Re-assign button and can make a destroyed shop UNREBUILDABLE (the rebuild
    // menu's card-shop branch disappears when every tier filters empty). A new game always seeds
    // 5 types, so a legitimately-empty set only ever means "legacy save" - see
    // EconomyBuildings.isShopTypeUnlocked().
    private final Set<String> unlockedShopTypes = new HashSet<>();
    // The color picked on the new-game screen, e.g. "W"/"U"/"B"/"R"/"G", or null when the mode
    // does not really have one (Chaos/Precon/CommanderPrecon/Custom all report White otherwise).
    // Stored because NOTHING else preserves it: NewGameScene hands a ColorSet to
    // WorldSave.generateNewWorld(), which uses it ONLY to pick the starter deck and then discards
    // it. AdventurePlayer.colorIdentity is NOT a substitute - it is derived from the starter DECK,
    // and this plane's constructed starters are guild PAIRS (pick White, get Azorius), so it would
    // report two colors and hand out two trios.
    private String startingColorId = null;
    // Runtime-only, deliberately NOT saved: set when the ransom is paid, consumed by the very
    // next defeated() call a few frames later (the ante popup resolves before WorldStage/
    // MapStage.setWinner() runs). Nothing should carry it across a save/load.
    private transient boolean suppressDefeatGoldLoss = false;
    // Round 758: the gold the last defeated() took when that defeat killed the player (0 otherwise), for the death
    // dialog's "Lost [+Gold] N." line. Runtime-only, read once by GameStage.resetPlayerLocation().
    private transient int lastDeathGoldLost = 0;

    public void create(String n, Deck startingDeck, boolean male, int race, int avatar, boolean isFantasy,
                       boolean isUsingCustomDeck, DifficultyData difficultyData, AdventureModes adventureMode,
                       String startingColorId) {
        clear();
        forge.adventure.util.DuelYields.onNewRun("new game"); // round 1105: a new run starts with no duel auto-yields
        // Set AFTER clear() (which nulls it) and BEFORE seedStartingShopTypes() below reads it.
        this.startingColorId = startingColorId;
        this.adventureMode = adventureMode;
        announceFantasy = fantasyMode = isFantasy; //Set Chaos mode first.
        announceCustom = usingCustomDeck = isUsingCustomDeck;

        this.maxDeckCount = Config.instance().getConfigData().maxNumberOfDecks; // Get the MAX_DECK_COUNT from the config file
        // Sanity Check make sure the number is not insane and make sure it is at least 20
        this.maxDeckCount = Math.max(Math.min(this.maxDeckCount, 99), 20);

        clearDecks(); // Reset the empty decks to now already have the commander in the command zone.
        announceExcludedStarterCards = CardUtil.keepAllowedPrints(startingDeck);
        deck = startingDeck;
        decks.set(0, deck);

        cards.addAllFlat(deck.getAllCardsInASinglePool(true, true).toFlatList());

        this.difficultyData.startingLife = difficultyData.startingLife;
        this.difficultyData.startingMoney = difficultyData.startingMoney;
        this.difficultyData.startingDifficulty = difficultyData.startingDifficulty;
        this.difficultyData.name = difficultyData.name;
        this.difficultyData.spawnRank = difficultyData.spawnRank;
        this.difficultyData.enemyLifeFactor = difficultyData.enemyLifeFactor;
        this.difficultyData.sellFactor = difficultyData.sellFactor;
        this.difficultyData.shardSellRatio = difficultyData.shardSellRatio;
        this.difficultyData.goldLoss = difficultyData.goldLoss;
        this.difficultyData.lifeLoss = difficultyData.lifeLoss;
        // TFR round 932 (Fable P2-15): the preset's "Random loot rate" (stock left it out here, as round 400 found in
        // updateDifficulty), so every new game played at the default 1.0 whatever the new-game screen said.
        this.difficultyData.rewardMaxFactor = difficultyData.rewardMaxFactor;
        this.difficultyData.startingSets = difficultyData.startingSets; // round 872: read by seedStartingEditions below

        gold = ringGiftStart() ? 0 : difficultyData.startingMoney; // round 101: the Ring Cities hand the kit over
        name = n;
        heroRace = race;
        avatarIndex = avatar;
        isFemale = !male;

        setColorIdentity(DeckProxy.getColorIdentity(deck));
        // MOD_SCOPE.md #1: the chosen starter deck seeds the player's color reputation (+10 per
        // deck color, +5 its allies, -10 its enemies - zero-sum, no-op when the feature's config
        // flag is off or the deck is colorless). Deliberately here in create() only, NOT near the
        // other setColorIdentity() call sites - identity can change later (custom decks, dialog
        // actions), but the starting bonus is a one-time new-game seed.
        ColorReputation.applyStartingDeckBonus(colorIdentity);

        life = maxLife = difficultyData.startingLife;
        shards = ringGiftStart() ? 0 : difficultyData.startingShards;
        wood = ringGiftStart() ? 0 : difficultyData.startingWood;
        stone = ringGiftStart() ? 0 : difficultyData.startingStone;

        // Progressive Set Unlocks (MOD_SCOPE.md #4): difficulty-scaled starting unlocked
        // editions - Easy 4, Normal 3, Hard 2, Insane 1. Race-driven (user spec 2026-08-12,
        // "your starting race you pick has no effect... assign each race a unique expansion"):
        // the chosen race's 4 lore-assigned editions (ConfigData.raceEditions, keyed by the RAW
        // heroes.json race name) are the pool, and below-Easy difficulties get a RANDOM pick of
        // N from them - two Hard runs as the same race can start with different sets. Races
        // without an entry (or planes without the array) fall back to the flat starterEditions
        // list, picked randomly too for consistency. Same difficulty-index-lookup pattern
        // EconomyBuildings.difficultyPriceMultiplier() already uses.
        java.util.List<String> chosen = chosenStartingSets != null ? chosenStartingSets : new java.util.ArrayList<>();
        chosenStartingSets = null; // round 873: one new game's picks, never a later one's
        // Round 879: a Doppelganger keeps the four the Start rolled (its starter deck is built from them); a create()
        // without a Start rolls them here.
        if (forge.adventure.util.EditionProgression.isAnySetRace(race))
            raceSets = pendingRaceSets != null ? pendingRaceSets : rollRaceSets(race, chosen);
        pendingRaceSets = null;
        // Round 882: its boxes decide which of the four open, so they go in as the picks; the others stay locked.
        seedStartingEditions(race, raceSets != null ? openRaceSets() : chosen);
        // Round 751: a new game runs research v2 (on a plane with set unlocks).
        researchV2 = forge.adventure.util.ResearchMeter.planeEnabled();
        System.out.println("[TFR-Research] research system: " + (researchV2 ? "v2" : "classic") + " (new game)");
        // Round 760: a new game runs town specialties (on a plane that has them).
        townSpecialties = forge.adventure.util.TownSpecialties.planeEnabled();
        System.out.println("[TFR-Specialty] town specialties: " + (townSpecialties ? "on" : "off") + " (new game)");
        // Round 774: a new game has realm milestones (on a plane that has them).
        realmMilestones = forge.adventure.util.RealmMilestones.planeEnabled() ? new forge.adventure.util.RealmMilestones.State() : null;
        System.out.println("[TFR-Milestone] realm milestones: " + (realmMilestones != null ? "on" : "off") + " (new game)");

        // Shop-type blueprints (2026-08-30): 3 color shops + 2 race tribal shops. Placed here,
        // after heroRace is set above, since the race grant is keyed off it.
        seedStartingShopTypes(race);

        // Round 493: a new character starts at Ascendance 0 (round 497) - before the kit is worn, so the main-slot limit applies.
        forge.adventure.util.Ascendance.startRun(this, "New Game");

        for (String s : (ringGiftStart() ? new String[0] : difficultyData.startItems)) { // round 101: Llanowar hands the kit over
            ItemData i = ItemListData.getItem(s);
            if (i == null)
                continue;
            inventoryItems.add(i);
            wearStartItem(i); // round 362
        }

        onGoldChangeList.emit();
        onLifeTotalChangeList.emit();
        onShardsChangeList.emit();
        // Missing since Wood/Stone starting grants were added (2026-08-15 bug report: "did NOT
        // get the starting resources") - ResourceDisplayActor seeds its labels once from
        // GameHUD's own process-lifetime singleton construction, then only ever updates via these
        // signals; without them a fresh character's real (correctly-granted) wood/stone value
        // never reaches the HUD if that singleton was already built (e.g. testing a 2nd
        // character in the same session).
        onWoodChangeList.emit();
        onStoneChangeList.emit();
    }

    public void setSelectedDeckSlot(int slot) {
        setSelectedDeckSlot(slot, true);
    }
    public void setSelectedDeckSlot(int slot, boolean switchLoadout) {
        if (slot >= 0 && slot < getDeckCount()) {
            boolean bindLoadouts = Config.instance().getSettingData().bindEquipmentLoadoutsToDecks;
            if (switchLoadout && bindLoadouts && slot != selectedDeckIndex) {
                // Save current loadout to old deck
                ensureDeckLoadoutsSize();
                deckLoadouts.set(selectedDeckIndex, new HashMap<>(equippedItems));

                // Clear current equipment
                for (ItemData item : inventoryItems) {
                    if (item != null) {
                        item.isEquipped = false;
                    }
                }
                equippedItems.clear();

                // Restore loadout for new deck (if any)
                HashMap<String, Long> newLoadout = deckLoadouts.get(slot);
                if (newLoadout != null) {
                    for (Map.Entry<String, Long> entry : newLoadout.entrySet()) {
                        ItemData item = getItemFromInventory(entry.getValue());
                        if (item != null && !slotTakes(entry.getKey(), item)
                                && !newLoadout.containsKey(item.equipmentSlot) && !equippedItems.containsKey(item.equipmentSlot)) {
                            // Round 607: a loadout's helm (Neck -> Head) or pants (Boots -> Legs) moves with it.
                            item.isEquipped = true;
                            equippedItems.put(item.equipmentSlot, entry.getValue());
                            System.out.println("[TFR-ItemRefresh] deck loadout: " + item.name + " moved from " + entry.getKey()
                                    + " to " + item.equipmentSlot);
                            continue;
                        }
                        if (item != null && !slotTakes(entry.getKey(), item)) { // round 506: the item moved slots since
                            System.out.println("[TFR-ItemRefresh] deck loadout: " + item.name + " no longer goes in "
                                    + entry.getKey() + " - left off");
                            continue;
                        }
                        if (item != null) {
                            item.isEquipped = true;
                            equippedItems.put(entry.getKey(), entry.getValue());
                        }
                    }
                }
                // Round 493: a loadout saved before a lower limit (Ascendance off then on) wears only what fits.
                forge.adventure.util.Ascendance.enforceMainLimit(this, "deck loadout");
                forge.adventure.util.Ascendance.enforceCompanionLimit(this, "deck loadout"); // round 502

                onEquipmentChange.emit();
            }

            selectedDeckIndex = slot;
            deck = decks.get(selectedDeckIndex);
            setColorIdentity(DeckProxy.getColorIdentity(deck));
        }
    }

    /**
     * Makes New Game+ mean what the player expects it to mean (user spec 2026-08-31: "a NG+ should
     * basically be a new game, + your Cards, Equipment and resources").
     * <p>
     * New Game gets its per-run reset from clear() + create(). New Game+ deliberately calls
     * NEITHER - it loads an existing save and keeps the collection - so every per-run field that
     * is not carried progression was silently inheriting the previous run. The reported symptom
     * was the shop blueprints: unlockedShopTypes was never re-seeded, and on a save written before
     * that feature existed the empty set trips isShopTypeUnlocked()'s "legacy save = everything
     * unlocked" escape hatch, so the whole mechanic looked switched off.
     * <p>
     * <b>Do NOT simplify this into a clear() or create() call.</b> clear() wipes cards, decks,
     * inventory, equipment, boosters and every resource; it is survivable inside load() only
     * because load() immediately repopulates from the save file. Called from the NG+ path it would
     * destroy the run the player is trying to carry forward. Every reset here is therefore
     * deliberate and individually chosen.
     * <p>
     * Must be called AFTER updateDifficulty(), because the edition seed is difficulty-scaled, and
     * BEFORE EditionProgression.reservePlayerEditions(), which reads the re-seeded set.
     * <p>
     * One caveat worth knowing: clearing {@code events} discards an in-progress draft/sealed
     * tournament, including cards drafted but not yet banked. A New Game already accepts this, and
     * the entries point at POIs the regenerated world no longer has, so keeping them is not an
     * option - but starting a New Game+ mid-tournament does cost that draft.
     */
    public void resetForNewGamePlus() {
        System.out.println("[TFR-NewGamePlus] reset begin - race="
                + forge.adventure.data.HeroListData.getRawRaceName(heroRace)
                + ", startingColorId=" + startingColorId
                + ", difficulty=" + difficultyData.name
                + " | CARRYING " + cards.countAll() + " cards, " + decks.size() + " decks, "
                + inventoryItems.size() + " items, " + gold + " gold, " + shards + " shards, "
                + wood + " wood, " + stone + " stone");

        // ---- narrative / progression bookkeeping -------------------------------------------
        quests.clear();
        questFlags.clear();
        // Round 1105: New Game+ is a new run ("re-set for New runs", the main thread's call), so its duel auto-yields
        // start empty. To keep them into New Game+ instead, drop this line.
        forge.adventure.util.DuelYields.onNewRun("New Game+");
        // Before the newGamePlus flag below. Clears the one-shot grant flags - firstArmoryTorchGranted,
        // which would otherwise deny the new run its first Armory torch forever, and ringGiftGranted, so
        // a run that skips the intro is handed its starting kit again. (The quest 28 "Been here, done
        // that (New Game+)" branch this comment used to name was folded into "Skip the introduction" in
        // round 76.)
        // Round 253 (user: "I want to confirm that the player can only partake in one Jumpstart tournament. Even
        // if they do NG+, if they have done one before, they should not get another one."): jumpstartPlayed is the
        // ONE character flag that outlives a run. Round 118 made the Jumpstart gate once-per-run by setting it when
        // the event starts, but this wipe cleared it, so every New Game+ was offered another one. Read before the
        // clear, written back after the newGamePlus flag below.
        int jumpstartPlayed = getCharacterFlag("jumpstartPlayed");
        int innTournamentQuest = getCharacterFlag(INN_TOURNAMENT_QUEST_FLAG); // round 259, same rule
        characterFlags.clear();
        events.clear();
        AdventureQuestController.clear();
        AdventureEventController.clear();
        // Round 183 (code review E7): the income book starts empty, as for a new game (create() resets it) - a
        // save made before its first backwards roll carried the previous run's week.
        forge.adventure.util.ResourceLedger.reset(ledger);
        statistic.clear();
        setCharacterFlag("newGamePlus", 1);
        forge.adventure.util.TfrAchievements.onNewGamePlus(); // round 718: Once More, With Feeling
        if (jumpstartPlayed > 0) { // round 253: one Jumpstart per player, across every New Game+
            setCharacterFlag("jumpstartPlayed", jumpstartPlayed);
            System.out.println("[TFR-Jumpstart] New Game+ keeps jumpstartPlayed=" + jumpstartPlayed
                    + " - one Jumpstart tournament per player, not per run");
        }
        if (innTournamentQuest > 0) { // round 259: and one Inn-tournament nudge per player
            setCharacterFlag(INN_TOURNAMENT_QUEST_FLAG, innTournamentQuest);
            System.out.println("[TFR-MainQuest] New Game+ keeps " + INN_TOURNAMENT_QUEST_FLAG
                    + " - \"Participate in an Inn Tournament\" is once per player, not per run");
        }

        // ---- per-run combat / buff state ----------------------------------------------------
        blessing = null;
        partnerOverhealActive = false;
        // Bronze Coin ante marks are keyed by enemy NAME, and every one of those names still
        // exists in the new world's catalog - so carrying them would hand out free coins for
        // enemies this run never took one from. Round 216: the Coin Challenge's weekly
        // allowance is keyed the same way and is dropped for the same reason.
        coinRansomedEnemies.clear();
        coinChallengeWeeks.clear();
        // Round 842 (Fable review P2-5): the job boards' rest days (round 695) are old-run days - a quest offered on old
        // day 300 rested until day 310 of the new run, so after a long first run the boards offered only new quests.
        int questOfferDaysCleared = questOfferDays.size();
        questOfferDays.clear();
        enemyWinStreaks.clear(); // round 404: a new run's enemies have not learned your tricks yet
        notorietyStreak = 0; // round 411: nor heard of you
        notorietyQuitsPaid = 0; // round 795: a new world (a new seed) has no mid-duel quits yet
        recentDuels = ""; // round 613: a new run's record starts clean
        // Round 493 (the user: "Not 100% sure how NG+ will work, I think you start over"): back to Ascendance 0 - and a
        // New Game+ is how an older save gets Ascendance at all.
        forge.adventure.util.Ascendance.startRun(this, "New Game+");
        // Round 160 (code review): the roster rides into the new run (the guards still hold their
        // decks), but every DAY-based field pointed at the old calendar - a guard benched on old
        // day 250 was "hurt for 279 more days" in a world back on day 1, and no wage was billed
        // until old-run day 266. Missions and positions belong to a world that no longer exists.
        for (forge.adventure.data.RoamingGuardData guard : roamingGuards) {
            guard.hiredDay = 0;
            guard.lastPaidDay = 0;
            guard.downUntilDay = 0;
            guard.missionPoiId = "";
            guard.missionPillage = false; // round 490
            guard.returningHome = false;
            guard.deployed = false;
            guard.x = 0f;
            guard.y = 0f;
            guard.inDuel = false; // round 173: a fight from the old world is not this world's loss
        }

        // ---- gates a New Game re-rolls ------------------------------------------------------
        // The five values must sum to zero (see the field's own comment), so clear-then-reseed
        // through ColorReputation rather than zeroing entries by hand.
        colorReputationHalfPoints.clear();
        ColorReputation.applyStartingDeckBonus(colorIdentity);
        // A research timer in flight would survive into a world whose day counter is back to 1,
        // leaving a negative "days remaining" and every research button disabled for months.
        clearResearch();
        if (forge.adventure.util.EditionProgression.isAnySetRace(heroRace))
            raceSets = rollRaceSets(heroRace, null); // round 879: a new run, a new four for a Doppelganger
        doppelLook = -1; // round 879 (follow-up): and the true form again
        seedStartingEditions(heroRace, null); // round 872: the count follows the difficulty, the sets stay random
        // Round 751 (the user: "New game or NG+"): New Game+ starts the new run on research v2. Nothing carries over -
        // research in progress and researched sets were reset just above, as they always have been.
        if (!researchV2 && forge.adventure.util.ResearchMeter.planeEnabled()) {
            researchV2 = true;
            System.out.println("[TFR-Research] NG+: classic -> v2");
        }
        // Round 760: New Game+ starts the new run with town specialties (the new world's towns start unrestored).
        if (!townSpecialties && forge.adventure.util.TownSpecialties.planeEnabled()) {
            townSpecialties = true;
            System.out.println("[TFR-Specialty] NG+: town specialties on");
        }
        // Round 774: New Game+ starts the new run with realm milestones, from nothing (the new world's towns start
        // unrestored, so the peak and the boons start again).
        if (forge.adventure.util.RealmMilestones.planeEnabled()) {
            System.out.println("[TFR-Milestone] NG+: realm milestones " + (realmMilestones == null ? "on" : "reset (were "
                    + realmMilestones.summary() + ")"));
            realmMilestones = new forge.adventure.util.RealmMilestones.State();
        }
        seedStartingShopTypes(heroRace);

        // ONE line that proves or disproves the whole reset (user request 2026-09-02: verifying
        // New Game+ by playing it is slow and easy to get wrong, so make it greppable instead).
        // Every field the round-74 audit found leaking is printed with its POST-reset value, so a
        // single grep answers "did NG+ actually start a new run". Anything non-zero/non-empty in
        // the "should be clear" group is a leak from the previous run.
        System.out.println("[TFR-NewGamePlus] reset done"
                + " | RESEEDED shopTypes(" + unlockedShopTypes.size() + ")=" + new java.util.TreeSet<>(unlockedShopTypes)
                + " editions(" + unlockedEditions.size() + ")=" + new java.util.TreeSet<>(unlockedEditions)
                + " colorRepEntries=" + colorReputationHalfPoints.size() + "(reseeded from the deck)"
                + " | CLEARED characterFlags=" + characterFlags.size() + "(expect 1, plus any kept once-per-player flags)"
                + " events=" + events.size()
                + " coinRansomMarks=" + coinRansomedEnemies.size()
                + " questOfferDays=" + questOfferDays.size() + "(was " + questOfferDaysCleared + ")" // round 842
                + " blessing=" + (blessing == null ? "null" : "SET(LEAK)")
                + " partnerOverheal=" + partnerOverhealActive
                + " roamingGuardsCalendarReset=" + roamingGuards.size()
                + " | difficulty=" + difficultyData.name
                + " rewardMaxFactor=" + difficultyData.rewardMaxFactor
                + " startingLife=" + difficultyData.startingLife);
        forge.adventure.util.CustomDifficulty.onNewGamePlus(this); // round 825: an older save starts keeping its rules
        forge.adventure.util.CustomDifficulty.logActive("New Game+", this); // round 822: the overrides carry on
    }

    /**
     * Round 400 (the user's New Game+ choices: "1 - Cards Only, 2 - Cards and Current Resources on hand, 3 - Cards and
     * Current Resources and Invested resources", and "a 4th check, items yes/no. Default Yes"). Runs after
     * resetForNewGamePlus(). Without the resources, the purse is a new game's - empty when the Ring hands the starting kit
     * over (ringGiftStart: the kit's gold, shards, wood and stone arrive with it), else the difficulty's starting amounts.
     * With the resources, the purse IS the new run's: round 884's flag stops the kit paying its own on top (grantRingGift).
     * Without the items, the bag and every worn slot empty, and the kit hands the new game's equipment over again (its
     * New Game+ rule skips only what is still carried). Cards, decks and boosters stay.
     */
    public void applyNewGamePlusCarry(boolean keepResources, boolean keepItems) {
        DifficultyData cfg = difficultyData;
        DifficultyData[] all = forge.adventure.util.Config.instance().getConfigData().difficulties;
        if (all != null)
            for (DifficultyData d : all)
                if (d != null && d.name != null && d.name.equals(difficultyData.name)) { cfg = d; break; }
        cfg = forge.adventure.util.CustomDifficulty.withOverrides(customDifficulty, cfg); // round 822
        String kitAmounts = cfg.startingMoney + " gold, " + cfg.startingShards + " shards, " + cfg.startingWood + " wood, "
                + cfg.startingStone + " stone";
        if (keepResources) {
            // Round 884 (logs-1030 P3-1; the user: "New Game+ pays the starting kit only on 'cards only'"): 25 loops of
            // a carried purse stacked the kit in one sitting, with no fight needed. A flag, not a check at the grant: the
            // Ring Cities pay across a whole tutorial, so the rule has to live in the save.
            setCharacterFlag(NG_PLUS_KEPT_PURSE_FLAG, 1);
            System.out.println("[TFR-NewGamePlus] resources kept: purse " + gold + " gold, " + shards + " shards, " + wood
                    + " wood, " + stone + " stone - the Ring's starting kit pays none of its " + kitAmounts);
        } else {
            boolean kit = ringGiftStart();
            System.out.println("[TFR-NewGamePlus] cards only: " + gold + " gold, " + shards + " shards, " + wood + " wood, "
                    + stone + " stone left behind - " + (kit ? "the Ring's starting kit refills the purse" : "a new game's purse")
                    + " with " + kitAmounts);
            gold = kit ? 0 : cfg.startingMoney;
            shards = kit ? 0 : cfg.startingShards;
            wood = kit ? 0 : cfg.startingWood;
            stone = kit ? 0 : cfg.startingStone;
            onGoldChangeList.emit();
        }
        if (!keepItems) {
            System.out.println("[TFR-NewGamePlus] items left behind: " + inventoryItems.size() + " in the bag, "
                    + equippedItems.size() + " worn, " + armoryStorage.size() + " in the Armory's storage"
                    + " - the starting kit hands the new game's equipment over");
            inventoryItems.clear();
            equippedItems.clear();
            armoryStorage.clear();
            itemUses.clear(); // round 934 (Fable P3-3): a kit left behind takes its uses with it
            onEquipmentChange.emit();
        } else if (!armoryStorage.isEmpty()) {
            // The storage opens at the Capitol's Level 2 Armory, which a new run has to raise again - its contents
            // (and the released guards' gear, RoamingGuards.releaseAllForNewRun) come along in the bag.
            System.out.println("[TFR-NewGamePlus] the Armory's storage: " + armoryStorage.size()
                    + " item(s) moved into the bag - no Capitol Armory to open it from in the new run");
            for (ItemData item : armoryStorage) {
                if (item == null)
                    continue;
                item.isEquipped = false;
                inventoryItems.add(item);
            }
            armoryStorage.clear();
        }
        // Round 582: cards still waiting at the Temple or the Armory are the player's, and a New Game+ keeps the cards -
        // there is no Capitol to collect them from in the new run, so they join the collection.
        if (!templeOffering.isEmpty() || !guardSpoils.isEmpty()) {
            System.out.println("[TFR-NewGamePlus] uncollected cards: " + templeOffering.countAll() + " Temple, "
                    + guardSpoils.countAll() + " Spoils of War - added to the collection");
            addCards(templeOffering);
            addCards(guardSpoils);
            templeOffering.clear();
            templeOfferingWeeks = 0;
            guardSpoils.clear();
        }
        // Round 493: a run back at Ascendance 0 wears one main item - the rest of the kept gear goes in the bag.
        forge.adventure.util.Ascendance.enforceMainLimit(this, "New Game+");
    }

    public void updateDifficulty(DifficultyData diff) {
        // Round 822: a custom save keeps its overrides into New Game+, on whichever preset it picks (tuning knobs fill
        // every difficulty's column, so they already hold; the difficulty ones go on a copy of the new preset here).
        diff = forge.adventure.util.CustomDifficulty.withOverrides(customDifficulty, diff);
        // New Game+ bug fix (2026-08-25 user report: Insane NG+ started at 7 life instead of the
        // expected 9): New Game+ regenerates the world (town/Capitol ownership wiped by
        // WorldSave.clearChanges()+World.generateNew() in SaveLoadScene's NewGamePlus flow) but
        // this method is the only per-playthrough reset NG+ runs on the player object - it must
        // also clear the carried-over town-count life bonus (townLifeBonus), or the next
        // TownRestoration.updateTownLifeBonus() call (first town restored/Capitol founded/town
        // lost in the new world) silently subtracts the OLD playthrough's stale bonus from
        // maxLife/life. Mirrors the reset clear() already does for a fresh New Game.
        townLifeBonus = 0;
        levelHistory = ""; // round 939: the new run starts on its own level
        ringLifeBonus = 0;
        System.out.println("[TFR-NGPlusLife] updateDifficulty: reset townLifeBonus to 0, starting life now " + diff.startingLife);
        int lb = life, mb = maxLife;
        maxLife = diff.startingLife + getModifiersMaxLifeBonus(); // upstream #12963: a run modifier's max-life bonus (none on TFR's plane)
        logLife("updateDifficulty", lb, mb);
        this.difficultyData.startingShards = diff.startingShards;
        this.difficultyData.startingLife = diff.startingLife;
        this.difficultyData.startingMoney = diff.startingMoney;
        this.difficultyData.startingDifficulty = diff.startingDifficulty;
        this.difficultyData.name = diff.name;
        this.difficultyData.spawnRank = diff.spawnRank;
        this.difficultyData.enemyLifeFactor = diff.enemyLifeFactor;
        this.difficultyData.sellFactor = diff.sellFactor;
        this.difficultyData.shardSellRatio = diff.shardSellRatio;
        this.difficultyData.goldLoss = diff.goldLoss;
        this.difficultyData.lifeLoss = diff.lifeLoss;
        // rewardMaxFactor was the one field this method forgot (found 2026-08-31 in the New Game+
        // audit). It drives RewardData's random loot count and is shown on the new-game screen as
        // "Random loot rate", so a player who picked Insane for a New Game+ off an Easy save kept
        // Easy's loot rate for the whole run.
        this.difficultyData.rewardMaxFactor = diff.rewardMaxFactor;
        this.difficultyData.startingSets = diff.startingSets; // round 872: New Game+ seeds this many, at random
        resetToMaxLife();
    }

    public int getSelectedDeckIndex() {
        return selectedDeckIndex;
    }

    public DifficultyData getDifficultyData() {
        return difficultyData;
    }

    public Deck getSelectedDeck() {
        return deck;
    }

    public ArrayList<ItemData> getItems() {
        return inventoryItems;
    }

    /** Round 163: the Armory storage. Mutate it through forge.adventure.util.ArmoryStorage only. */
    public ArrayList<ItemData> getArmoryStorage() {
        return armoryStorage;
    }

    /** Round 582: the Temple's uncollected offerings. Mutate through forge.adventure.util.HeldCards only. */
    public CardPool getTempleOffering() {
        return templeOffering;
    }

    public int getTempleOfferingWeeks() {
        return templeOfferingWeeks;
    }

    public void setTempleOfferingWeeks(int weeks) {
        templeOfferingWeeks = weeks;
    }

    /** Round 582: the roaming guards' uncollected Spoils of War. Mutate through forge.adventure.util.HeldCards only. */
    public CardPool getGuardSpoils() {
        return guardSpoils;
    }

    /**
     * Round 124 (2026-09-06): the inventory is saved as serialized ItemData objects, so a balance change to an
     * item (the Torch's new 1-shard pulse, a reworded description, a changed effect) never reached an existing
     * save. After loading, every item still present in items.json takes the catalog's DEFINITION fields; the
     * per-instance state (longID, isEquipped, isCracked, and the saved equipmentSlot so equippedSlots keeps
     * matching) stays as saved. Items no longer in the catalog are left untouched. One [TFR-ItemRefresh] line.
     */
    private void refreshItemDefinitionsFromCatalog() {
        int refreshed = 0, changed = 0, unknown = 0;
        java.util.Set<String> changedNames = new java.util.TreeSet<>();
        java.util.Set<String> reslotted = new java.util.TreeSet<>(); // round 506
        // Round 163: the storage and every guard's gear take the catalog too - a balance change must
        // reach a stored or worn copy the same as one in the pack. Guards are loaded before this runs.
        java.util.List<ItemData> everywhere = new ArrayList<>(inventoryItems);
        everywhere.addAll(armoryStorage);
        for (forge.adventure.data.RoamingGuardData guard : roamingGuards)
            everywhere.addAll(guard.equipment);
        for (ItemData item : everywhere) {
            if (item == null || item.name == null)
                continue;
            ItemData catalog = ItemListData.getItem(item.name);
            if (catalog == null) {
                unknown++;
                continue;
            }
            boolean differs = item.shardsNeeded != catalog.shardsNeeded
                    || !java.util.Objects.equals(item.commandOnUse, catalog.commandOnUse)
                    || item.usableOnWorldMap != catalog.usableOnWorldMap
                    || item.usableInPoi != catalog.usableInPoi
                    || !java.util.Objects.equals(item.description, catalog.description)
                    || item.cost != catalog.cost
                    || !java.util.Objects.equals(item.rarity, catalog.rarity)
                    || !java.util.Objects.equals(item.iconName, catalog.iconName);
            item.effect = catalog.effect;
            item.description = catalog.description;
            item.iconName = catalog.iconName;
            item.questItem = catalog.questItem;
            item.excludeFromGeneralSale = catalog.excludeFromGeneralSale;
            item.cost = catalog.cost;
            item.rarity = catalog.rarity;
            item.usableOnWorldMap = catalog.usableOnWorldMap;
            item.usableInPoi = catalog.usableInPoi;
            item.commandOnUse = catalog.commandOnUse;
            item.shardsNeeded = catalog.shardsNeeded;
            item.dialogOnUse = catalog.dialogOnUse;
            item.easyCrackSave = catalog.easyCrackSave; // round 512
            // Round 512: a renamed item (ItemListData.RENAMED resolved its old name to the catalog's) takes the new name.
            if (catalog.name != null && !catalog.name.equals(item.name)) {
                System.out.println("[TFR-ItemRefresh] " + item.name + " is now " + catalog.name);
                item.name = catalog.name;
                changed++;
                changedNames.add(item.name);
            }
            // Round 506 (the user: the Left, Right and Boots mana items "re-distribute them to neck"): an item the
            // catalog moved to another slot takes it. A copy worn in the old slot comes off when the equipment loads
            // (slotTakes), a deck's loadout skips it, and a guard wearing two of one slot sends one back to storage.
            if (catalog.equipmentSlot != null && !catalog.equipmentSlot.equals(item.equipmentSlot)) {
                System.out.println("[TFR-ItemRefresh] " + item.name + " moved from " + item.equipmentSlot + " to "
                        + catalog.equipmentSlot);
                item.equipmentSlot = catalog.equipmentSlot;
                reslotted.add(item.name);
                changed++;
                changedNames.add(item.name);
            }
            refreshed++;
            if (differs) {
                changed++;
                changedNames.add(item.name);
            }
        }
        if (refreshed > 0 || unknown > 0)
            System.out.println("[TFR-ItemRefresh] " + refreshed + " inventory item(s) re-read from items.json, " + changed
                    + " with a changed definition " + changedNames
                    + (unknown > 0 ? ", " + unknown + " not in the catalog (kept as saved)" : ""));
        if (!reslotted.isEmpty())
            sendDuplicateGuardSlotsToStorage(reslotted);
    }

    /** Round 506: a guard wears one item per slot - one that a re-slotted item now shares a slot with keeps it, the
     *  re-slotted one goes back to the Armory storage. */
    /** Round 691: a withdrawn item (ItemListData.isWithdrawn - the stock "Cheat" pendant) leaves the pack, the Armory's
     *  storage and every guard's gear, with one load notice and no refund (the user's call). Runs before the worn slots
     *  load, so a worn copy finds no item and stays off; a deck loadout naming it skips it the same way. */
    private void removeWithdrawnItems() {
        java.util.Set<String> removed = new java.util.TreeSet<>();
        int count = removeWithdrawn(inventoryItems, removed) + removeWithdrawn(armoryStorage, removed);
        for (forge.adventure.data.RoamingGuardData guard : roamingGuards)
            count += removeWithdrawn(guard.equipment, removed);
        if (count == 0)
            return;
        System.out.println("[TFR-ItemRefresh] withdrawn item(s) removed: " + count + " x " + removed);
        loadNotices.add(String.join(", ", removed) + (removed.size() == 1 ? " was a test item and has"
                : " were test items and have") + " been removed from the game.");
    }

    private static int removeWithdrawn(java.util.List<ItemData> items, java.util.Set<String> removed) {
        int count = 0;
        for (java.util.Iterator<ItemData> it = items.iterator(); it.hasNext(); ) {
            ItemData item = it.next();
            if (item != null && ItemListData.isWithdrawn(item.name)) {
                removed.add(item.name);
                it.remove();
                count++;
            }
        }
        return count;
    }

    private void sendDuplicateGuardSlotsToStorage(java.util.Set<String> reslotted) {
        for (forge.adventure.data.RoamingGuardData guard : roamingGuards) {
            java.util.Set<String> taken = new java.util.HashSet<>();
            for (ItemData item : guard.equipment)
                if (item != null && item.equipmentSlot != null && !reslotted.contains(item.name))
                    taken.add(item.equipmentSlot);
            for (ItemData item : new ArrayList<>(guard.equipment)) {
                if (item == null || item.equipmentSlot == null || !reslotted.contains(item.name))
                    continue;
                if (taken.add(item.equipmentSlot))
                    continue;
                guard.equipment.remove(item);
                item.isEquipped = false;
                armoryStorage.add(item);
                System.out.println("[TFR-ItemRefresh] a " + guard.tier + " guard already wears a " + item.equipmentSlot
                        + " item - " + item.name + " back to the Armory storage");
                loadNotices.add(item.name + " moved to the " + item.equipmentSlot + " slot - a guard already wore one there,"
                        + " so it went back to the Armory storage.");
            }
        }
    }

    public ItemData getItemFromInventory(Long id) {
        if (id == null)
            return null;
        for (ItemData data : inventoryItems) {
            if (data == null)
                continue;
            if (id.equals(data.longID))
                return data;
        }
        return null;
    }

    public ItemData getEquippedItem(Long id) {
        if (id == null)
            return null;
        for (ItemData data : inventoryItems) {
            if (data == null)
                continue;
            if (id.equals(data.longID) && data.isEquipped)
                return data;
        }
        return null;
    }

    public Array<Deck> getBoostersOwned() {
        return boostersOwned;
    }

    public Deck getDeck(int index) {
        return decks.get(index);
    }

    public CardPool getCards() {
        return cards;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Boolean isFemale() {
        return isFemale;
    }
    
    public float getWorldPosX() {
        return worldPosX;
    }

    public float getWorldPosY() {
        return worldPosY;
    }

    public int getGold() {
        return gold;
    }

    /** [TFR-Life] diagnostic (user report 2026-09-02: life total wrong after a lost fight + Load).
     *  One line per life/maxLife mutation with before -> after, so forge.log alone can reconstruct
     *  the total. Standing [TFR-*] rule: hard-to-observe mechanics log as they are built. */
    private void logLife(String reason, int lifeBefore, int maxBefore) {
        System.out.println("[TFR-Life] " + reason + ": " + lifeBefore + "/" + maxBefore + " -> " + life + "/" + maxLife
                + " (townLifeBonus=" + townLifeBonus + ", partnerOverheal=" + partnerOverhealActive + ")");
    }

    public int getLife() {
        return life;
    }

    public AdventureModes getAdventureMode(){
        return adventureMode;
    }

    /** @return the chosen modifiers by name, each with its setting */
    public Map<String, String> getModifiers() {
        return Collections.unmodifiableMap(modifiers);
    }

    public void setModifiers(Map<String, String> chosen) {
        int oldMaxLifeBonus = getModifiersMaxLifeBonus();
        modifiers.clear();
        modifiers.putAll(chosen);
        gold = Math.min(gold, getMaxGold());
        onGoldChangeList.emit();
        changeMaxLifeAndLife(getModifiersMaxLifeBonus() - oldMaxLifeBonus);
    }

    private int getModifiersMaxLifeBonus() {
        return getActiveModifiers().stream().mapToInt(modifier -> modifier.maxLifeBonus).sum();
    }

    /** Takes the max life the chosen modifiers cost for losing a fight. */
    public void loseModifierMaxLife() {
        changeMaxLifeAndLife(-getActiveModifiers().stream().mapToInt(modifier -> modifier.maxLifeLostOnDefeat).sum());
    }

    /** Changes max life and life by the same amount, keeping both at 1 or more. */
    private void changeMaxLifeAndLife(int amount) {
        if (amount == 0)
            return;
        maxLife = Math.max(1, maxLife + amount);
        life = Math.max(1, life + amount);
        onLifeTotalChangeList.emit();
    }

    /** @return the most gold the chosen modifiers let the player hold, or Integer.MAX_VALUE when none sets a limit */
    private int getMaxGold() {
        return getActiveModifiers().stream().filter(modifier -> modifier.maxGold >= 0)
                .mapToInt(modifier -> modifier.maxGold).min().orElse(Integer.MAX_VALUE);
    }

    /** @return how much more gold the player can gain, or Integer.MAX_VALUE when no modifier limits it */
    public int getGoldRoom() {
        int max = getMaxGold();
        return max == Integer.MAX_VALUE ? max : Math.max(0, max - gold);
    }

    /** @return whether any chosen modifier has the rule */
    public boolean hasModifierRule(Predicate<ModifierData> rule) {
        return getActiveModifiers().stream().anyMatch(rule);
    }

    /** @return whether every chosen RarityLimit and ColorLimit modifier allows the card */
    public boolean modifiersAllowCard(PaperCard card) {
        return getActiveModifiers().stream().allMatch(modifier -> modifier.allowedCards(modifiers.get(modifier.name)).test(card));
    }

    /** @return the plane's modifiers that this run has turned on, in the plane's order */
    public List<ModifierData> getActiveModifiers() {
        List<ModifierData> active = new ArrayList<>();
        ModifierData[] all = Config.instance().getConfigData().modifiers;
        if (all == null)
            return active;
        for (ModifierData modifier : all) {
            if (modifiers.containsKey(modifier.name))
                active.add(modifier);
        }
        return active;
    }

    /** @return each chosen modifier with its setting and description, or its duel effect when it has no description */
    public String getModifiersDescription() {
        StringBuilder text = new StringBuilder();
        for (ModifierData modifier : getActiveModifiers()) {
            String value = modifier.describeValue(modifiers.get(modifier.name));
            text.append(modifier.name);
            if (!value.isEmpty())
                text.append(" (").append(value).append(")");
            text.append("\n");
            if (modifier.description != null)
                text.append(modifier.description).append("\n");
            else if (modifier.effect != null)
                text.append(modifier.effect.getEnemySideDescription());
        }
        return text.toString();
    }

    public boolean isCommanderMode() {
        return adventureMode != null && adventureMode.isCommanderLike();
    }

    public int getMaxLife() {
        return maxLife;
    }

    public int getShards() {
        return shards;
    }

    public int getWood() {
        return wood;
    }

    public int getStone() {
        return stone;
    }

    public @Null EffectData getBlessing() {
        return blessing;
    }

    public Collection<Long> getEquippedItems() {
        return equippedItems.values();
    }

    public ColorSet getColorIdentity() {
        return colorIdentity;
    }

    public String getColorIdentityLong() {
        return colorIdentity.toString();
    }

    public Collection<PaperCard> getUnsupportedCards() {
        return unsupportedCards;
    }


    //Setters
    public void setWorldPosX(float worldPosX) {
        this.worldPosX = worldPosX;
    }

    public void setWorldPosY(float worldPosY) {
        this.worldPosY = worldPosY;
    }

    public void setColorIdentity(String C) {
        colorIdentity = ColorSet.fromNames(C.toCharArray());
    }

    public void setColorIdentity(ColorSet set) {
        this.colorIdentity = set;
    }

    @Override
    public void load(SaveFileData data) {
        boolean migration = false;
        clear(); // Reset player data.
        // Round 145: roaming guards. Read early and unconditionally - clear() above empties the
        // roster, and a save predating the feature simply has no key, which load() treats as none.
        forge.adventure.util.RoamingGuards.load(data, roamingGuards);
        forge.adventure.util.ResourceLedger.load(data, ledger);
        // Round 822: the save's custom difficulty goes on top of the plane's settings before anything below reads them
        // (a save without one puts the plane's own values back - the last game may have been custom).
        customDifficulty.clear();
        rulesPerSave = data.containsKey("rulesPerSave") && data.readBool("rulesPerSave"); // round 825
        levelHistory = data.containsKey("levelHistory") ? data.readString("levelHistory") : ""; // round 939
        forge.adventure.util.DuelYields.load(data); // round 1105: this save's duel auto-yields (none when absent)
        if (data.containsKey(forge.adventure.util.CustomDifficulty.SAVE_KEY))
            customDifficulty.putAll(forge.adventure.util.CustomDifficulty.sanitize(forge.adventure.util.CustomDifficulty.decode(
                    data.readString(forge.adventure.util.CustomDifficulty.SAVE_KEY)), "load"));
        forge.adventure.util.CustomDifficulty.applyTuning(customDifficulty);
        this.statistic.load(data.readSubData("statistic"));
        this.difficultyData.startingLife = data.readInt("startingLife");
        // Support for old typo
        if (data.containsKey("staringMoney")) {
            this.difficultyData.startingMoney = data.readInt("staringMoney");
        } else {
            this.difficultyData.startingMoney = data.readInt("startingMoney");
        }
        this.difficultyData.startingDifficulty = data.readBool("startingDifficulty");
        this.difficultyData.name = data.readString("difficultyName");
        this.difficultyData.enemyLifeFactor = data.readFloat("enemyLifeFactor");
        this.difficultyData.sellFactor = data.readFloat("sellFactor");
        if (this.difficultyData.sellFactor == 0)
            this.difficultyData.sellFactor = 0.2f;

        //BEGIN SPECIAL CASES
        //Previously these were not being read from or written to save files, causing defaults to appear after reload
        //Pull from config if appropriate
        DifficultyData configuredDifficulty = null;
        for (DifficultyData candidate : Config.instance().getConfigData().difficulties) {
            if (candidate.name.equals(this.difficultyData.name)) {
                configuredDifficulty = candidate;
                break;
            }
        }

        // Round 548 (the user: "Change the card sell price to Hard 30%. Insane 20%"): the sell factor is the difficulty's
        // as the config has it now - a save carries the value from the day it was made, so a changed table never reached
        // an existing game.
        if (configuredDifficulty != null && configuredDifficulty.sellFactor > 0
                && configuredDifficulty.sellFactor != this.difficultyData.sellFactor) {
            System.out.println("[TFR-Sell] " + this.difficultyData.name + " sell factor " + this.difficultyData.sellFactor
                    + " -> " + configuredDifficulty.sellFactor + " (config.json)");
            this.difficultyData.sellFactor = configuredDifficulty.sellFactor;
        }
        if (configuredDifficulty != null && (this.difficultyData.shardSellRatio == data.readFloat("shardSellRatio") || data.readFloat("shardSellRatio") == 0))
            this.difficultyData.shardSellRatio = configuredDifficulty.shardSellRatio;
        else
            this.difficultyData.shardSellRatio = data.readFloat("shardSellRatio");
        if (configuredDifficulty != null && !data.containsKey("goldLoss"))
            this.difficultyData.goldLoss = configuredDifficulty.goldLoss;
        else
            this.difficultyData.goldLoss = data.readFloat("goldLoss");
        if (configuredDifficulty != null && !data.containsKey("lifeLoss"))
            this.difficultyData.lifeLoss = configuredDifficulty.lifeLoss;
        else
            this.difficultyData.lifeLoss = data.readFloat("lifeLoss");
        if (configuredDifficulty != null && !data.containsKey("spawnRank"))
            this.difficultyData.spawnRank = configuredDifficulty.spawnRank;
        else
            this.difficultyData.spawnRank = data.readInt("spawnRank");
        if (configuredDifficulty != null && !data.containsKey("rewardMaxFactor"))
            this.difficultyData.rewardMaxFactor = configuredDifficulty.rewardMaxFactor;
        else
            this.difficultyData.rewardMaxFactor = data.readFloat("rewardMaxFactor");
        // Round 934 (Fable P3-36): not saved, so the preset's, then the custom knob below - it kept the last new game's
        // value from this run, and TfrAchievements counts research against it.
        if (configuredDifficulty != null)
            this.difficultyData.startingSets = configuredDifficulty.startingSets;
        // Round 939: a run that changed level keeps the starting sets of the level it began on (the research count).
        if (!levelHistory.isEmpty())
            this.difficultyData.startingSets = forge.adventure.util.CustomDifficulty.startingSetsOf(this);
        // END SPECIAL CASES
        // Round 822: a custom save's own values win over the refreshes above (round 548's sell factor, the shard ratio).
        forge.adventure.util.CustomDifficulty.applyDifficulty(customDifficulty, this.difficultyData);
        forge.adventure.util.CustomDifficulty.logActive("load", this);

        name = data.readString("name");
        heroRace = data.readInt("heroRace");
        avatarIndex = data.readInt("avatarIndex");
        isFemale = data.readBool("isFemale");

        String _mode = data.readString("adventure_mode");
        if (_mode == null)
            adventureMode = AdventureModes.Standard;
        else
            adventureMode = AdventureModes.valueOf(_mode);

        if (data.containsKey("colorIdentity")) {
            String temp = data.readString("colorIdentity");
            if (temp != null)
                setColorIdentity(temp);
            else
                colorIdentity = ColorSet.WUBRG;
        } else
            colorIdentity = ColorSet.WUBRG;

        gold = data.readInt("gold");
        maxLife = data.readInt("maxLife");
        life = data.readInt("life");
        shards = data.containsKey("shards") ? data.readInt("shards") : 0;
        wood = data.containsKey("wood") ? data.readInt("wood") : 0;
        stone = data.containsKey("stone") ? data.readInt("stone") : 0;
        townLifeBonus = data.containsKey("townLifeBonus") ? data.readInt("townLifeBonus") : 0;
        // Round 112: ringLifeBonus was never persisted, so every load re-applied the full Ring City bonus on top
        // of a maxLife that already contained it (user on Insane reached 25). -1 marks a save from before this
        // fix; applyRingLifeBonus() adopts the current target without adding it again.
        ringLifeBonus = data.containsKey("ringLifeBonus") ? data.readInt("ringLifeBonus") : -1;
        System.out.println("[TFR-Life] load: " + life + "/" + maxLife + " (townLifeBonus=" + townLifeBonus + ", ringLifeBonus=" + ringLifeBonus + ")");
        partnerOverhealActive = data.containsKey("partnerOverhealActive") && data.readBool("partnerOverhealActive");
        // Default true for saves predating this feature (2026-08-13) - inverted containsKey guard.
        payGuardsFromBankFirst = !data.containsKey("payGuardsFromBankFirst") || data.readBool("payGuardsFromBankFirst");
        goldMineDepositsToBankDirectly = !data.containsKey("goldMineDepositsToBankDirectly") || data.readBool("goldMineDepositsToBankDirectly");
        colorReputationHalfPoints.clear();
        if (data.containsKey("colorReputationHalfPoints")) {
            Object obj = data.readObject("colorReputationHalfPoints");
            if (obj instanceof Map)
                colorReputationHalfPoints.putAll((Map<String, Integer>) obj);
        }
        worldPosX = data.readFloat("worldPosX");
        worldPosY = data.readFloat("worldPosY");

        if (data.containsKey("blessing")) {
            EffectData temp = (EffectData) data.readObject("blessing");
            if (temp != null)
                blessing = temp;
        }

        if (data.containsKey("inventory")) {
            try {
                ItemData[] inv = (ItemData[]) data.readObject("inventory");
                for (int i = 0; i < inv.length; i++) {
                    ItemData itemData = inv[i];
                    if (itemData != null) {
                        inventoryItems.add(itemData);
                    }
                }
            } catch (Exception ignored) {
                migration = true;
                // migrate from string..
                try {
                    String[] inv = (String[]) data.readObject("inventory");
                    // Prevent items with wrong names from getting through. Hell breaks loose if it causes null pointers.
                    // This only needs to be done on load.
                    for (int j = 0; j < inv.length; j++) {
                        String i = inv[j];
                        ItemData itemData = ItemListData.getItem(i);
                        if (itemData != null) {
                            inventoryItems.add(itemData);
                        } else {
                            System.err.printf("Cannot find item name %s\n", i);
                            // Allow official© permission for the player to get a refund. We will allow it this time.
                            // TODO: Divine retribution if the player refunds too much. Use the orbital laser cannon.
                            System.out.println("Developers have blessed you! You are allowed to cheat the cost of the item back!");
                        }
                    }
                } catch (Exception e) {
                    //shouldn't crash if coming from string...
                    e.printStackTrace();
                }
            }
        }
        // Round 163: the Armory storage, read the way the inventory is. A save from before it has none.
        if (data.containsKey("armoryStorage")) {
            try {
                ItemData[] stored = (ItemData[]) data.readObject("armoryStorage");
                for (ItemData item : stored)
                    if (item != null)
                        armoryStorage.add(item);
            } catch (Exception e) {
                System.err.println("[TFR-Armory] could not read the Armory storage from the save: " + e);
            }
        }
        // Round 582: the cards waiting at the Temple and the Armory. A save from before has none.
        if (data.containsKey("templeOffering"))
            templeOffering.addAll(CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("templeOffering"))));
        templeOfferingWeeks = data.containsKey("templeOfferingWeeks") ? data.readInt("templeOfferingWeeks") : 0;
        if (data.containsKey("guardSpoils"))
            guardSpoils.addAll(CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("guardSpoils"))));
        // Round 695: the job boards' offer cooldown, as id/day pairs. A save from before has none - nothing is resting.
        if (data.containsKey("questOfferDays")) {
            int[] pairs = (int[]) data.readObject("questOfferDays");
            for (int i = 0; i + 1 < pairs.length; i += 2)
                questOfferDays.put(pairs[i], pairs[i + 1]);
        }
        refreshItemDefinitionsFromCatalog(); // round 124: saved items take the catalog's current definition
        removeWithdrawnItems(); // round 691: before the worn slots load, so a worn copy is simply gone
        if (data.containsKey("equippedSlots") && data.containsKey("equippedItems")) {
            try {
                String[] slots = (String[]) data.readObject("equippedSlots");
                Long[] items = (Long[]) data.readObject("equippedItems");

                assert (slots.length == items.length);
                // Prevent items with wrong names. If it triggered in inventory, it'll trigger here as well.
                java.util.Set<String> movedOff = new java.util.TreeSet<>();
                for (int i = 0; i < slots.length; i++) {
                    ItemData itemData = getItemFromInventory(items[i]);
                    if (itemData != null && !slotTakes(slots[i], itemData) && reseat(itemData, slots)) {
                        // Round 607: the helms went from Neck to Head, the pants from Boots to Legs - a worn one stays
                        // worn, in its new slot (free in every save from before the slot existed).
                        System.out.println("[TFR-ItemRefresh] " + itemData.name + " was worn in " + slots[i]
                                + " - it is a " + itemData.equipmentSlot + " item now, still worn there");
                        continue;
                    }
                    if (itemData != null && !slotTakes(slots[i], itemData)) {
                        // Round 506: the item moved to another slot since this save (refreshItemDefinitionsFromCatalog)
                        // - it comes off; the player puts it on again in its new slot.
                        itemData.isEquipped = false;
                        movedOff.add(itemData.name);
                        System.out.println("[TFR-ItemRefresh] " + itemData.name + " was worn in " + slots[i]
                                + " - it is a " + itemData.equipmentSlot + " item now, taken off");
                        continue;
                    }
                    if (itemData == null && items[i] != null) // round 842: the dead id is dropped, as before - now said
                        System.out.println("[TFR-Equip] load: the id worn in " + slots[i] + " (" + items[i]
                                + ") has no item in the bag - dropped");
                    if (itemData != null) {
                        if (itemData.longID == null)
                            itemData = itemData.clone();
                        if (itemData.longID != null) {
                            itemData.isEquipped = true;
                            equippedItems.put(slots[i], itemData.longID);
                        } else {
                            itemData.isEquipped = false;
                            System.err.println("Missing ID: " + itemData.name);
                        }
                    }
                }
                if (!movedOff.isEmpty()) // round 506
                    loadNotices.add(String.join(", ", movedOff) + (movedOff.size() == 1 ? " has" : " have")
                            + " a new equipment slot and came off - put " + (movedOff.size() == 1 ? "it" : "them")
                            + " on again.");
            } catch (Exception ignored) {}
        }
        if (data.containsKey("boosters")) {
            Deck[] decks = (Deck[]) data.readObject("boosters");
            if (decks != null) {
                for (Deck d : decks) {
                    if (d != null && !d.isEmpty()) {
                        boostersOwned.add(d);
                    } else {
                        System.err.printf("Null or empty booster %s\n", d);
                        System.out.println("You have an empty booster pack in your inventory.");
                    }
                }
            } else {
                System.err.println("Deck[] is null! [boosters]");
            }
        }

        deck = new Deck(data.readString("deckName"));
        CardPool deckCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("deckCards")));
        deck.getMain().addAll(deckCards.getFilteredPool(isValid));
        unsupportedCards.addAll(deckCards.getFilteredPool(isUnsupported).toFlatList());
        if (data.containsKey("sideBoardCards")) {
            CardPool sideBoardCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("sideBoardCards")));
            deck.getOrCreate(DeckSection.Sideboard).addAll(sideBoardCards.getFilteredPool(isValid));
            unsupportedCards.addAll(sideBoardCards.getFilteredPool(isUnsupported).toFlatList());
        }
        if (data.containsKey("attractionDeckCards")) {
            CardPool attractionDeckCards = CardPool.fromCardList(List.of((String[]) data.readObject("attractionDeckCards")));
            deck.getOrCreate(DeckSection.Attractions).addAll(attractionDeckCards.getFilteredPool(isValid));
            unsupportedCards.addAll(attractionDeckCards.getFilteredPool(isUnsupported).toFlatList());
        }
        if (data.containsKey("contraptionDeckCards")) {//TODO: Generalize this. Can't we just serialize the whole deck?
            CardPool contraptionDeckCards = CardPool.fromCardList(List.of((String[]) data.readObject("contraptionDeckCards")));
            deck.getOrCreate(DeckSection.Contraptions).addAll(contraptionDeckCards.getFilteredPool(isValid));
            unsupportedCards.addAll(contraptionDeckCards.getFilteredPool(isUnsupported).toFlatList());
        }
        if (data.containsKey("commanderCards")) {
            CardPool commanderCards = CardPool.fromCardList(List.of((String[]) data.readObject("commanderCards")));
            deck.getOrCreate(DeckSection.Commander).addAll(commanderCards.getFilteredPool(isValid));
            unsupportedCards.addAll(commanderCards.getFilteredPool(isUnsupported).toFlatList());
        }
        if (data.containsKey("modifierNames") && data.containsKey("modifierValues")) {
            String[] names = (String[]) data.readObject("modifierNames");
            String[] values = (String[]) data.readObject("modifierValues");
            for (int i = 0; i < names.length; i++) {
                modifiers.put(names[i], values[i]);
            }
        }
        if (data.containsKey("characterFlagsKey") && data.containsKey("characterFlagsValue")) {
            String[] keys = (String[]) data.readObject("characterFlagsKey");
            Byte[] values = (Byte[]) data.readObject("characterFlagsValue");
            assert (keys.length == values.length);
            for (int i = 0; i < keys.length; i++) {
                characterFlags.put(keys[i], values[i]);
            }
        }
        itemUses.clear(); // round 336
        if (data.containsKey("itemUses")) {
            //noinspection unchecked
            itemUses.putAll((Map<String, Integer>) data.readObject("itemUses"));
        }

        // Round 274 (user: "Seeding innTournamentQuestGiven at load for saves whose statistics already show a
        // finished tournament - offered, please implement"). Round 259 made the Inn-tournament nudge once per
        // PLAYER by stamping a character flag when it is issued or found already resolved. A save written before
        // that round carries no flag, so its statistics are the only record that it happened - and
        // resetForNewGamePlus() clears the statistics, which means the evidence disappears exactly when the flag
        // is needed. Reading it here, while both are still in hand, is the one moment that works.
        //
        // Safe to run on every load, not just old saves: it only ever sets the flag that addQuest() would set
        // itself on the same evidence (`completedEventCount() > 0` means "already resolved"), so it cannot issue,
        // suppress or double-count anything a current save would not already have decided. After a New Game+ the
        // count is 0 and the flag was carried across the wipe, so this is a no-op there.
        //
        // Ordering: statistic.load() ran at the top of this method and characterFlags just above, so both are
        // populated. Set directly rather than through setCharacterFlag() - this is a migration of what the save
        // already implies, not a game event, and the setter is the hook other systems listen on.
        if (getCharacterFlag(INN_TOURNAMENT_QUEST_FLAG) == 0 && statistic != null
                && statistic.completedEventCount() > 0) {
            characterFlags.put(INN_TOURNAMENT_QUEST_FLAG, (byte) 1);
            System.out.println("[TFR-MainQuest] seeded " + INN_TOURNAMENT_QUEST_FLAG + " from this save's "
                    + statistic.completedEventCount() + " finished tournament(s) - the \"Participate in an Inn "
                    + "Tournament\" nudge is already resolved for this player and will not return in a New Game+");
        }

        if (data.containsKey("questFlagsKey") && data.containsKey("questFlagsValue")) {
            String[] keys = (String[]) data.readObject("questFlagsKey");
            Byte[] values = (Byte[]) data.readObject("questFlagsValue");
            assert (keys.length == values.length);
            for (int i = 0; i < keys.length; i++) {
                questFlags.put(keys[i], values[i]);
            }
        }
        if (data.containsKey("questsThatResetDungeons"))
            questsThatResetDungeons.addAll(Arrays.asList((Integer[]) data.readObject("questsThatResetDungeons")));
        if (data.containsKey("quests")) {
            quests.clear();
            Object[] q = (Object[]) data.readObject("quests");
            if (q != null) {
                for (Object itsReallyAQuest : q)
                    quests.add((AdventureQuestData) itsReallyAQuest);
            }
            // Round 235: a save made before the unset-flag fix may carry "Rescue the <Color> Captive" ticked
            // for a castle that was only ever FOUND. Both flag maps are loaded above, so the check is sound.
            for (AdventureQuestData quest : quests)
                quest.reopenStagesCompletedByUnsetFlag(this);
            // Round 244: a color-hunt quest taken before dungeon kills counted adopts the new rule.
            for (AdventureQuestData quest : quests)
                quest.adoptDungeonKillsForColorHunt();
        }
        navigationTargetId = data.readString("navigationTarget");
        if (data.containsKey("unseenFinishedQuests")) {
            Object[] q = (Object[]) data.readObject("unseenFinishedQuests");
            if (q != null) {
                for (Object quest : q)
                    unseenFinishedQuests.add((AdventureQuestData) quest);
            }
            trimUnseenFinishedQuests(); // TFR round 1049
        }
        if (data.containsKey("events")) {
            events.clear();
            Object[] q = (Object[]) data.readObject("events");
            if (q != null) {
                for (Object itsReallyAnEvent : q) {
                    events.add((AdventureEventData) itsReallyAnEvent);
                }
            }
        }

        // Set max deck count to either the value in the config or the current player deck count and then ensure it is bound by 20 and 99
        this.maxDeckCount = Math.min(Math.max(Math.max(data.containsKey("deckCount") ? data.readInt("deckCount") : 20, Config.instance().getConfigData().maxNumberOfDecks), 20), 99);


        // Load decks
        // Check if this save has dynamic deck count, use set-count load if not
        boolean hasDynamicDeckCount = data.containsKey("deckCount");
        if (hasDynamicDeckCount) {
            int dynamicDeckCount = data.readInt("deckCount");
            // In case the save had previously saved more decks than the current version allows (in case of the max being lowered)
            dynamicDeckCount = Math.min(maxDeckCount, dynamicDeckCount);
            for (int i = 0; i < dynamicDeckCount; i++){
                // The first x elements are pre-created
                if (i < MIN_DECK_COUNT) {
                    decks.set(i, new Deck(data.readString("deck_name_" + i)));
                }
                else {
                    decks.add(new Deck(data.readString("deck_name_" + i)));
                }
                CardPool mainCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("deck_" + i)));
                decks.get(i).getMain().addAll(mainCards.getFilteredPool(isValid));
                unsupportedCards.addAll(mainCards.getFilteredPool(isUnsupported).toFlatList());
                if (data.containsKey("sideBoardCards_" + i)) {
                    CardPool sideBoardCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("sideBoardCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Sideboard).addAll(sideBoardCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(sideBoardCards.getFilteredPool(isUnsupported).toFlatList());
                }
                if (data.containsKey("attractionDeckCards_" + i)) {
                    CardPool attractionCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("attractionDeckCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Attractions).addAll(attractionCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(attractionCards.getFilteredPool(isUnsupported).toFlatList());
                }
                if (data.containsKey("contraptionDeckCards_" + i)) {
                    CardPool contraptionCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("contraptionDeckCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Contraptions).addAll(contraptionCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(contraptionCards.getFilteredPool(isUnsupported).toFlatList());
                }
                if (data.containsKey("commanderCards_" + i)) {
                    CardPool commanderCards = CardPool.fromCardList(List.of((String[]) data.readObject("commanderCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Commander).addAll(commanderCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(commanderCards.getFilteredPool(isUnsupported).toFlatList());
                }
            }
            // In case we allow removing decks from the deck selection GUI, populate up to the minimum
            for (int i = dynamicDeckCount++; i < MIN_DECK_COUNT; i++) {
                decks.set(i, new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
            }
        // Legacy load
        } else {
            for (int i = 0; i < MIN_DECK_COUNT; i++) {
                if (!data.containsKey("deck_name_" + i)) {
                    if (i == 0) decks.set(i, deck);
                    else decks.set(i, new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
                    continue;
                }
                decks.set(i, new Deck(data.readString("deck_name_" + i)));
                CardPool mainCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("deck_" + i)));
                decks.get(i).getMain().addAll(mainCards.getFilteredPool(isValid));
                unsupportedCards.addAll(mainCards.getFilteredPool(isUnsupported).toFlatList());
                if (data.containsKey("sideBoardCards_" + i)) {
                    CardPool sideBoardCards = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("sideBoardCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Sideboard).addAll(sideBoardCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(sideBoardCards.getFilteredPool(isUnsupported).toFlatList());
                }
                if (data.containsKey("commanderCards_" + i)) {
                    CardPool commanderCards = CardPool.fromCardList(List.of((String[]) data.readObject("commanderCards_" + i)));
                    decks.get(i).getOrCreate(DeckSection.Commander).addAll(commanderCards.getFilteredPool(isValid));
                    unsupportedCards.addAll(commanderCards.getFilteredPool(isUnsupported).toFlatList());
                }
            }
        }

        // Load deck loadouts (equipment tied to each deck)
        for (int i = 0; i < getDeckCount(); i++) {
            HashMap<String, Long> loadout = null;
            if (data.containsKey("deckLoadout_slots_" + i) && data.containsKey("deckLoadout_items_" + i)) {
                try {
                    String[] loadoutSlots = (String[]) data.readObject("deckLoadout_slots_" + i);
                    Long[] loadoutItems = (Long[]) data.readObject("deckLoadout_items_" + i);
                    if (loadoutSlots.length == loadoutItems.length) {
                        loadout = new HashMap<>();
                        for (int j = 0; j < loadoutSlots.length; j++) {
                            loadout.put(loadoutSlots[j], loadoutItems[j]);
                        }
                    }
                } catch (Exception ignored) {}
            }
            deckLoadouts.add(loadout);
        }

        // Use false to skip loadout switching during load (equippedItems already loaded correctly above)
        setSelectedDeckSlot(data.readInt("selectedDeckIndex"), false);
        CardPool cardPool = CardPool.fromCardList(Lists.newArrayList((String[]) data.readObject("cards")));
        cards.addAll(cardPool.getFilteredPool(isValid));
        unsupportedCards.addAll(cardPool.getFilteredPool(isUnsupported).toFlatList());

        if (data.containsKey("newCards")) {
            InventoryItem[] items = (InventoryItem[]) data.readObject("newCards");
            for (InventoryItem item : items) {
                if (item instanceof PaperCard pc) {
                    if (isUnsupported.test(pc))
                        unsupportedCards.add(pc);
                    else
                        newCards.add(pc);
                }
            }
        }
        if (data.containsKey("noSellCards")) {
            // Legacy list of unsellable cards. Now done via CardRequest flags. Convert the corresponding cards.
            PaperCard[] items = (PaperCard[]) data.readObject("noSellCards");
            CardPool noSellPool = new CardPool();
            for (PaperCard pc : items) {
                if (isUnsupported.test(pc))
                    unsupportedCards.add(pc);
                else
                    noSellPool.add(pc);
            }
            for (Map.Entry<PaperCard, Integer> noSellEntry : noSellPool) {
                PaperCard item = noSellEntry.getKey();
                if (item == null)
                    continue;
                int totalCopies = cards.count(item);
                int noSellCopies = Math.min(noSellEntry.getValue(), totalCopies);
                if (!cards.remove(item, noSellCopies)) {
                    System.err.printf("Failed to update noSellValue flag - %s%n", item);
                    continue;
                }

                int remainingSellableCopies = totalCopies - noSellCopies;

                PaperCard noSellVersion = item.getNoSellVersion();
                cards.add(noSellVersion, noSellCopies);

                System.out.printf("Converted legacy noSellCards item - %s (%d / %d copies)%n", item, noSellCopies, totalCopies);

                // Also go through their decks and update cards there.
                for (Deck deck : decks) {
                    int inUse = 0;
                    for (Map.Entry<DeckSection, CardPool> section : deck) {
                        CardPool pool = section.getValue();
                        inUse += pool.count(item);
                        if(inUse > remainingSellableCopies) {
                            int toConvert = inUse - remainingSellableCopies;
                            pool.remove(item, toConvert);
                            pool.add(noSellVersion, toConvert);
                            System.out.printf("- Converted %d copies in deck - %s/%s%n", toConvert, deck.getName(), section.getKey());
                        }
                    }
                }

            }
        }
        if (data.containsKey("autoSellCards")) {
            PaperCard[] items = (PaperCard[]) data.readObject("autoSellCards");
            for (PaperCard pc : items) {
                if (isUnsupported.test(pc))
                    unsupportedCards.add(pc);
                else
                    autoSellCards.add(pc);
            }
        }
        if (data.containsKey("favoriteCards")) {
            PaperCard[] items = (PaperCard[]) data.readObject("favoriteCards");
            for (PaperCard pc : items) {
                if (isUnsupported.test(pc))
                    unsupportedCards.add(pc);
                else
                    favoriteCards.add(pc);
            }
        }

        fantasyMode = data.containsKey("fantasyMode") && data.readBool("fantasyMode");
        announceFantasy = data.containsKey("announceFantasy") && data.readBool("announceFantasy");
        usingCustomDeck = data.containsKey("usingCustomDeck") && data.readBool("usingCustomDeck");
        announceCustom = data.containsKey("announceCustom") && data.readBool("announceCustom");

        unlockedEditions.clear();
        if (data.containsKey("unlockedEditions")) {
            //noinspection unchecked
            unlockedEditions.addAll((java.util.List<String>) data.readObject("unlockedEditions"));
        }
        raceSets = null; // round 879: only a Doppelganger's save has them
        doppelLook = data.containsKey("doppelLook") ? data.readInt("doppelLook") : -1; // round 879 (follow-up)
        if (data.containsKey("raceSets")) {
            //noinspection unchecked
            raceSets = new ArrayList<>((java.util.List<String>) data.readObject("raceSets"));
        }
        // Bronze Coin ante ransom (2026-08-29). Absent on every pre-round-67 save - the
        // containsKey guard keeps those loading cleanly with an empty set (no marked enemies),
        // same forward-compatible shape unlockedEditions above uses.
        coinRansomedEnemies.clear();
        if (data.containsKey("coinRansomedEnemies")) {
            //noinspection unchecked
            coinRansomedEnemies.addAll((java.util.List<String>) data.readObject("coinRansomedEnemies"));
        }
        // Round 216: the Coin Challenge's once-a-week-per-enemy allowance, stored as two parallel
        // lists because SaveFileData has no map shape. Absent on every save before this round; the
        // containsKey guard loads those with an empty map, which simply means "nobody challenged
        // yet". Zipped defensively - a truncated pair is ignored rather than throwing mid-load.
        coinChallengeWeeks.clear();
        if (data.containsKey("coinChallengeNames") && data.containsKey("coinChallengeWeeks")) {
            //noinspection unchecked
            java.util.List<String> ccNames = (java.util.List<String>) data.readObject("coinChallengeNames");
            //noinspection unchecked
            java.util.List<Integer> ccWeeks = (java.util.List<Integer>) data.readObject("coinChallengeWeeks");
            if (ccNames != null && ccWeeks != null) {
                for (int i = 0; i < Math.min(ccNames.size(), ccWeeks.size()); i++) {
                    if (ccNames.get(i) != null && ccWeeks.get(i) != null)
                        coinChallengeWeeks.put(ccNames.get(i), ccWeeks.get(i));
                }
            }
        }
        // Round 404: the win streaks, the same two-list shape. Absent before this round - nobody is on a streak yet.
        enemyWinStreaks.clear();
        if (data.containsKey("winStreakNames") && data.containsKey("winStreakCounts")) {
            //noinspection unchecked
            java.util.List<String> wsNames = (java.util.List<String>) data.readObject("winStreakNames");
            //noinspection unchecked
            java.util.List<Integer> wsCounts = (java.util.List<Integer>) data.readObject("winStreakCounts");
            if (wsNames != null && wsCounts != null)
                for (int i = 0; i < Math.min(wsNames.size(), wsCounts.size()); i++)
                    if (wsNames.get(i) != null && wsCounts.get(i) != null)
                        enemyWinStreaks.put(wsNames.get(i), wsCounts.get(i));
        }
        // Round 411: notoriety. Absent before this round - every older save starts at 0 wins in a row.
        notorietyStreak = data.containsKey("notorietyStreak") ? Math.max(0, data.readInt("notorietyStreak")) : 0;
        // Round 795: absent before it - an older save has paid for no mid-duel quit.
        notorietyQuitsPaid = data.containsKey("notorietyQuitsPaid") ? Math.max(0, data.readInt("notorietyQuitsPaid")) : 0;
        // Round 613: the win-ratio record. A save from before it starts from its lifetime wins and losses, spread over the
        // window at the same ratio - its record already shows how the player fares.
        if (data.containsKey("recentDuels"))
            recentDuels = data.readString("recentDuels");
        else
            recentDuels = forge.adventure.util.SpawnTierWeighting.seedRecentDuels(statistic.totalWins(), statistic.totalLoss());
        forge.adventure.util.Ascendance.load(data, ascendance, difficultyData.name); // round 493: absent before it - off
        requestCompanionCheck(); // round 502: an older save may wear more companions than the limit allows
        // Shop-type blueprints (2026-08-30). Absent on every pre-round-71 save; the containsKey
        // guard leaves the set EMPTY there, which isShopTypeUnlocked() deliberately reads as
        // "legacy save, everything unlocked" rather than "nothing unlocked" - see the field.
        unlockedShopTypes.clear();
        if (data.containsKey("unlockedShopTypes")) {
            //noinspection unchecked
            unlockedShopTypes.addAll((java.util.List<String>) data.readObject("unlockedShopTypes"));
        }
        startingColorId = data.containsKey("startingColorId") ? data.readString("startingColorId") : null;
        if (startingColorId != null && startingColorId.isEmpty())
            startingColorId = null; // "" is the persisted form of null - see save()
        suppressDefeatGoldLoss = false;
        researchEditionInProgress = data.containsKey("researchEditionInProgress") ? data.readString("researchEditionInProgress") : null;
        researchStartDay = data.containsKey("researchStartDay") ? data.readInt("researchStartDay") : -1;
        researchInProgress.clear();
        if (data.containsKey("researchInProgressList")) {
            // "CODE:startDay;CODE:startDay" - see save()
            for (String entry : data.readString("researchInProgressList").split(";")) {
                int sep = entry.lastIndexOf(':');
                if (sep > 0)
                    try { researchInProgress.put(entry.substring(0, sep), Integer.parseInt(entry.substring(sep + 1))); }
                    catch (NumberFormatException ignored) { }
            }
        } else if (researchEditionInProgress != null) {
            researchInProgress.put(researchEditionInProgress, researchStartDay); // pre-round-88 single slot
        }
        // Round 751: research v2's flag and meters - "CODE|points" and "CODE|Card Name" lists (see save()). A save
        // without the flag is from before round 751 and keeps the classic research.
        researchV2 = data.containsKey("researchV2") && data.readBool("researchV2");
        // Round 760: town specialties - a save without the key is from before round 760 and never has them.
        townSpecialties = data.containsKey("townSpecialties") && data.readBool("townSpecialties");
        System.out.println("[TFR-Specialty] town specialties: " + (townSpecialties ? "on" : "off (an older save)") + " (loaded)");
        // Round 774: realm milestones - a save without the key is from before round 774 and never has them.
        realmMilestones = data.containsKey("realmMilestones")
                ? forge.adventure.util.RealmMilestones.State.decode(data.readString("realmMilestones")) : null;
        forge.adventure.util.RealmMilestones.logLoaded(realmMilestones);
        researchPoints.clear();
        researchFedNames.clear();
        if (data.containsKey("researchPointsList")) {
            //noinspection unchecked
            for (String entry : (java.util.List<String>) data.readObject("researchPointsList")) {
                int sep = entry.indexOf('|');
                if (sep > 0)
                    try { researchPoints.put(entry.substring(0, sep), Float.parseFloat(entry.substring(sep + 1))); }
                    catch (NumberFormatException ignored) { }
            }
        }
        if (data.containsKey("researchFedList")) {
            //noinspection unchecked
            for (String entry : (java.util.List<String>) data.readObject("researchFedList")) {
                int sep = entry.indexOf('|');
                if (sep > 0)
                    researchFedNames.computeIfAbsent(entry.substring(0, sep), k -> new HashSet<>()).add(entry.substring(sep + 1));
            }
        }
        System.out.println("[TFR-Research] research system: " + (researchV2 ? "v2 (" + researchPoints.size()
                + " set meter(s), " + researchInProgress.size() + " running)" : "classic") + " (loaded)");
        researchEditionInProgress = null;
        announceExcludedStarterCards = data.containsKey("announceExcludedStarterCards") && data.readBool("announceExcludedStarterCards");
        if (migration) {
            getCurrentGameStage().setExtraAnnouncement(Forge.getLocalizer().getMessage("lblDataMigrationMsg"));
        }

        RewardData.invalidateCardPool();
        onLifeTotalChangeList.emit();
        onShardsChangeList.emit();
        onGoldChangeList.emit();
        // Missing since Wood/Stone were introduced (2026-08-16 user report: "grabbed the stone in
        // the starting area... I have 0 stone"): the loaded value was read correctly above, but
        // GameHUD's ResourceDisplayActor is a process-lifetime singleton that only updates via
        // these signals - loading a save never refreshed its labels, so the display kept showing
        // whatever the PREVIOUS game state's wood/stone was (usually 0) while the real loaded
        // value sat invisible underneath. Same bug class create() was given emits for on
        // 2026-08-15; the load path was missed then.
        onWoodChangeList.emit();
        onStoneChangeList.emit();
        onBlessing.emit();
    }

    @Override
    public SaveFileData save() {
        SaveFileData data = new SaveFileData();

        data.store("statistic", this.statistic.save());
        data.store("startingLife", this.difficultyData.startingLife);
        data.store("startingMoney", this.difficultyData.startingMoney);
        data.store("startingDifficulty", this.difficultyData.startingDifficulty);
        data.store("difficultyName", this.difficultyData.name);
        data.store("enemyLifeFactor", this.difficultyData.enemyLifeFactor);
        data.store("sellFactor", this.difficultyData.sellFactor);
        data.store("shardSellRatio", this.difficultyData.shardSellRatio);
        data.store("goldLoss", this.difficultyData.goldLoss);
        data.store("lifeLoss", this.difficultyData.lifeLoss);
        data.store("spawnRank", this.difficultyData.spawnRank);
        data.store("rewardMaxFactor", this.difficultyData.rewardMaxFactor);

        data.store("name", name);
        data.store("heroRace", heroRace);
        data.store("avatarIndex", avatarIndex);
        data.store("isFemale", isFemale);
        data.store("colorIdentity", colorIdentity.getColor());

        data.store("adventure_mode", adventureMode.toString());

        data.store("fantasyMode", fantasyMode);
        data.store("announceFantasy", announceFantasy);
        data.store("usingCustomDeck", usingCustomDeck);
        data.store("announceCustom", announceCustom);
        data.store("announceExcludedStarterCards", announceExcludedStarterCards);

        data.storeObject("unlockedEditions", new ArrayList<>(unlockedEditions));
        if (raceSets != null)
            data.storeObject("raceSets", new ArrayList<>(raceSets)); // round 879
        if (doppelLook >= 0)
            data.store("doppelLook", doppelLook); // round 879 (follow-up)
        data.storeObject("coinRansomedEnemies", new ArrayList<>(coinRansomedEnemies));
        // Round 216: parallel lists, same index = same entry. Built from one entrySet pass so the
        // two can never fall out of step.
        ArrayList<String> coinChallengeNameList = new ArrayList<>();
        ArrayList<Integer> coinChallengeWeekList = new ArrayList<>();
        for (java.util.Map.Entry<String, Integer> entry : coinChallengeWeeks.entrySet()) {
            coinChallengeNameList.add(entry.getKey());
            coinChallengeWeekList.add(entry.getValue());
        }
        data.storeObject("coinChallengeNames", coinChallengeNameList);
        data.storeObject("coinChallengeWeeks", coinChallengeWeekList);
        ArrayList<String> winStreakNameList = new ArrayList<>(); // round 404
        ArrayList<Integer> winStreakCountList = new ArrayList<>();
        for (java.util.Map.Entry<String, Integer> entry : enemyWinStreaks.entrySet()) {
            winStreakNameList.add(entry.getKey());
            winStreakCountList.add(entry.getValue());
        }
        data.storeObject("winStreakNames", winStreakNameList);
        data.storeObject("winStreakCounts", winStreakCountList);
        data.store("notorietyStreak", notorietyStreak); // round 411
        data.store("notorietyQuitsPaid", notorietyQuitsPaid); // round 795
        data.store("recentDuels", recentDuels == null ? "" : recentDuels); // round 613
        forge.adventure.util.Ascendance.save(data, ascendance); // round 493
        data.storeObject("unlockedShopTypes", new ArrayList<>(unlockedShopTypes));
        // store() with a null String throws (writeUTF) - persist "" and read it back as null.
        data.store("startingColorId", startingColorId == null ? "" : startingColorId);
        StringBuilder researchList = new StringBuilder();
        for (java.util.Map.Entry<String, Integer> r : researchInProgress.entrySet())
            researchList.append(researchList.length() == 0 ? "" : ";").append(r.getKey()).append(':').append(r.getValue());
        data.store("researchInProgressList", researchList.toString());
        // Round 751: research v2 (see load()). Stored only by a v2 save, so a classic save's file is unchanged.
        if (rulesPerSave) // round 825: stored only by a save that keeps its own rules
            data.store("rulesPerSave", true);
        if (!levelHistory.isEmpty()) // round 939: stored only by a run that changed level
            data.store("levelHistory", levelHistory);
        forge.adventure.util.DuelYields.save(data); // round 1105: "duelYields", stored only when the list is not empty
        if (!customDifficulty.isEmpty()) // round 822: stored only by a custom save
            data.store(forge.adventure.util.CustomDifficulty.SAVE_KEY, forge.adventure.util.CustomDifficulty.encode(customDifficulty));
        if (townSpecialties) // round 760: stored only by a save that has them
            data.store("townSpecialties", true);
        if (realmMilestones != null) // round 774: the same
            data.store("realmMilestones", realmMilestones.encode());
        if (researchV2) {
            data.store("researchV2", true);
            ArrayList<String> pointsList = new ArrayList<>();
            for (java.util.Map.Entry<String, Float> e : researchPoints.entrySet())
                pointsList.add(e.getKey() + "|" + e.getValue());
            data.storeObject("researchPointsList", pointsList);
            ArrayList<String> fedList = new ArrayList<>();
            for (java.util.Map.Entry<String, java.util.Set<String>> e : researchFedNames.entrySet())
                for (String name : e.getValue())
                    fedList.add(e.getKey() + "|" + name);
            data.storeObject("researchFedList", fedList);
        }

        data.store("worldPosX", worldPosX);
        data.store("worldPosY", worldPosY);
        data.store("gold", gold);
        data.store("life", life);
        data.store("maxLife", maxLife);
        data.store("shards", shards);
        data.store("wood", wood);
        data.store("stone", stone);
        data.store("townLifeBonus", townLifeBonus);
        data.store("ringLifeBonus", Math.max(0, ringLifeBonus)); // round 112
        data.store("partnerOverhealActive", partnerOverhealActive);
        data.store("payGuardsFromBankFirst", payGuardsFromBankFirst);
        data.store("goldMineDepositsToBankDirectly", goldMineDepositsToBankDirectly);
        data.storeObject("colorReputationHalfPoints", new HashMap<>(colorReputationHalfPoints));
        data.store("deckName", deck.getName());

        data.storeObject("inventory", inventoryItems.toArray(new ItemData[0]));
        data.storeObject("armoryStorage", armoryStorage.toArray(new ItemData[0])); // round 163
        if (!templeOffering.isEmpty()) // round 582
            data.storeObject("templeOffering", templeOffering.toCardList("\n").split("\n"));
        data.store("templeOfferingWeeks", templeOfferingWeeks);
        if (!guardSpoils.isEmpty())
            data.storeObject("guardSpoils", guardSpoils.toCardList("\n").split("\n"));
        if (!questOfferDays.isEmpty()) { // round 695
            int[] pairs = new int[questOfferDays.size() * 2];
            int i = 0;
            for (Map.Entry<Integer, Integer> e : questOfferDays.entrySet()) {
                pairs[i++] = e.getKey();
                pairs[i++] = e.getValue();
            }
            data.storeObject("questOfferDays", pairs);
        }

        ArrayList<String> slots = new ArrayList<>();
        ArrayList<Long> items = new ArrayList<>();
        for (Map.Entry<String, Long> entry : equippedItems.entrySet()) {
            slots.add(entry.getKey());
            items.add(entry.getValue());
        }
        data.storeObject("equippedSlots", slots.toArray(new String[0]));
        data.storeObject("equippedItems", items.toArray(new Long[0]));

        data.storeObject("boosters", boostersOwned.toArray(Deck.class));

        data.storeObject("blessing", blessing);

        // Save character flags.
        ArrayList<String> characterFlagsKey = new ArrayList<>();
        ArrayList<Byte> characterFlagsValue = new ArrayList<>();
        for (Map.Entry<String, Byte> entry : characterFlags.entrySet()) {
            characterFlagsKey.add(entry.getKey());
            characterFlagsValue.add(entry.getValue());
        }
        data.storeObject("modifierNames", modifiers.keySet().toArray(new String[0]));
        data.storeObject("modifierValues", modifiers.values().toArray(new String[0]));
        data.storeObject("characterFlagsKey", characterFlagsKey.toArray(new String[0]));
        data.storeObject("characterFlagsValue", characterFlagsValue.toArray(new Byte[0]));
        data.storeObject("itemUses", new HashMap<>(itemUses)); // round 336

        // Save quest flags.
        ArrayList<String> questFlagsKey = new ArrayList<>();
        ArrayList<Byte> questFlagsValue = new ArrayList<>();
        for (Map.Entry<String, Byte> entry : questFlags.entrySet()) {
            questFlagsKey.add(entry.getKey());
            questFlagsValue.add(entry.getValue());
        }
        data.storeObject("questFlagsKey", questFlagsKey.toArray(new String[0]));
        data.storeObject("questFlagsValue", questFlagsValue.toArray(new Byte[0]));
        data.storeObject("questsThatResetDungeons", questsThatResetDungeons.toArray(new Integer[0]));
        data.storeObject("quests", quests.toArray());
        data.storeObject("unseenFinishedQuests", unseenFinishedQuests.toArray());
        if (navigationTargetId != null)
            data.store("navigationTarget", navigationTargetId);
        data.storeObject("events", events.toArray());

        data.storeObject("deckCards", deck.getMain().toCardList("\n").split("\n"));
        if (deck.get(DeckSection.Sideboard) != null)
            data.storeObject("sideBoardCards", deck.get(DeckSection.Sideboard).toCardList("\n").split("\n"));
        if (deck.get(DeckSection.Attractions) != null)
            data.storeObject("attractionDeckCards", deck.get(DeckSection.Attractions).toCardList("\n").split("\n"));
        if (deck.get(DeckSection.Contraptions) != null)
            data.storeObject("contraptionDeckCards", deck.get(DeckSection.Contraptions).toCardList("\n").split("\n"));
        if (deck.get(DeckSection.Commander) != null)
            data.storeObject("commanderCards", deck.get(DeckSection.Commander).toCardList("\n").split("\n"));

        // save decks dynamically
        forge.adventure.util.RoamingGuards.save(data, roamingGuards);
        forge.adventure.util.ResourceLedger.save(data, ledger);
        data.store("deckCount", getDeckCount());
        for (int i = 0; i < getDeckCount(); i++) {
            data.store("deck_name_" + i, decks.get(i).getName());
            data.storeObject("deck_" + i, decks.get(i).getMain().toCardList("\n").split("\n"));
            if (decks.get(i).get(DeckSection.Sideboard) != null)
                data.storeObject("sideBoardCards_" + i, decks.get(i).get(DeckSection.Sideboard).toCardList("\n").split("\n"));
            if (decks.get(i).get(DeckSection.Attractions) != null)
                data.storeObject("attractionDeckCards_" + i, decks.get(i).get(DeckSection.Attractions).toCardList("\n").split("\n"));
            if (decks.get(i).get(DeckSection.Contraptions) != null)
                data.storeObject("contraptionDeckCards_" + i, decks.get(i).get(DeckSection.Contraptions).toCardList("\n").split("\n"));
            if (decks.get(i).get(DeckSection.Commander) != null)
                data.storeObject("commanderCards_" + i, decks.get(i).get(DeckSection.Commander).toCardList("\n").split("\n"));
        }

        // Save deck loadouts (equipment tied to each deck)
        // First, save current equipment to current deck's loadout
        ensureDeckLoadoutsSize();
        deckLoadouts.set(selectedDeckIndex, new HashMap<>(equippedItems));
        for (int i = 0; i < getDeckCount(); i++) {
            HashMap<String, Long> loadout = i < deckLoadouts.size() ? deckLoadouts.get(i) : null;
            if (loadout != null) {
                ArrayList<String> loadoutSlots = new ArrayList<>();
                ArrayList<Long> loadoutItems = new ArrayList<>();
                for (Map.Entry<String, Long> entry : loadout.entrySet()) {
                    loadoutSlots.add(entry.getKey());
                    loadoutItems.add(entry.getValue());
                }
                data.storeObject("deckLoadout_slots_" + i, loadoutSlots.toArray(new String[0]));
                data.storeObject("deckLoadout_items_" + i, loadoutItems.toArray(new Long[0]));
            }
        }

        data.store("selectedDeckIndex", selectedDeckIndex);
        data.storeObject("cards", cards.toCardList("\n").split("\n"));

        data.storeObject("newCards", newCards.toFlatList().toArray(new PaperCard[0]));
        data.storeObject("autoSellCards", autoSellCards.toFlatList().toArray(new PaperCard[0]));
        data.storeObject("favoriteCards", favoriteCards.toArray(new PaperCard[0]));

        return data;
    }

    public String spriteName() {
        return HeroListData.instance().getHero(lookRace(), isFemale);
    }

    /** Round 591: the draw scale of spriteName()'s sheet - see HeroListData.getScale. */
    public float spriteScale() {
        return HeroListData.instance().getScale(lookRace());
    }

    public FileHandle sprite() {
        return Config.instance().getFile(HeroListData.instance().getHero(lookRace(), isFemale));
    }

    /** Round 879 (follow-up): the race whose map sprite the player wears - a Doppelganger's borrowed look, else its own.
     *  Only the sprite: the portrait, the race name and everything keyed on the race read heroRace. */
    private int lookRace() {
        return doppelLook >= 0 && HeroListData.getRawRaceName(doppelLook) != null ? doppelLook : heroRace;
    }

    /** Round 879 (follow-up): the borrowed look's race index, -1 = the true form. */
    public int getDoppelLook() {
        return doppelLook;
    }

    /** Round 879 (follow-up): puts on a look (-1 = the true form) and redraws the map sprite. */
    public void setDoppelLook(int look) {
        if (look == doppelLook)
            return;
        doppelLook = look;
        onPlayerChangeList.emit(); // PlayerSprite reloads spriteName() and its size
    }

    public TextureRegion avatar() {
        return HeroListData.instance().getAvatar(heroRace, isFemale, avatarIndex);
    }

    public String raceName() {
        return HeroListData.instance().getRaces().get(Current.player().heroRace);
    }

    public GameStage getCurrentGameStage() {
        if (MapStage.getInstance().isInMap())
            return MapStage.getInstance();
        return WorldStage.getInstance();
    }

    /**
     * Round 227: {@code iconName} if the label font really has an inline glyph of that name, else null.
     * <p>
     * A {@code [+name]} tag the font does not know is drawn as a stray "+" (round 225 learned that the
     * hard way). Gold, Life and Shards are regions of every plane's items.atlas; Wood and Stone exist
     * only in this plane's, which is why MapStage used to hand-block those two. Asking the font settles
     * it for every plane at once: a glyph that exists is shown, one that does not is left out.
     */
    public static String resolveStatusGlyph(String iconName) {
        if (iconName == null || iconName.isEmpty())
            return null;
        com.github.tommyettinger.textra.Font font = Controls.getTextraFont();
        if (font == null || font.nameLookup == null || !font.nameLookup.containsKey(iconName))
            return null;
        return iconName;
    }

    /** Round 881: a resource's floating gain - "[+Gold] +50" where the icon exists, the word only where it does not. */
    public void addResourceMessage(String iconName, String word, int count, float x, float y) {
        addStatusMessage(iconName, resolveStatusGlyph(iconName) != null ? "" : word, count, x, y);
    }

    public void addStatusMessage(String iconName, String message, Integer itemCount, float x, float y) {
        String symbol = itemCount == null || itemCount < 0 ? "" : " +";
        String glyph = resolveStatusGlyph(iconName); // round 227: only a glyph the font really has
        String icon = glyph == null ? "" : "[+" + glyph + "]";
        String count = itemCount == null ? "" : String.valueOf(itemCount);
        TextraLabel actor = Controls.newTextraLabel("[%95]" + icon + "[WHITE]" + symbol + count + " " + message);
        actor.setPosition(x, y);
        actor.addAction(Actions.sequence(
                Actions.parallel(Actions.moveBy(0f, 5f, 3f), Actions.fadeIn(2f)),
                Actions.hide(),
                Actions.removeActor())
        );
        // Round 129: addStatusMessage() on the stage, not addActor() - the stage tracks these so a
        // label still mid-animation when the player leaves the map can be dropped instead of
        // resuming over the next map (see GameStage.clearStatusMessages()).
        getCurrentGameStage().addStatusMessage(actor);
    }

    public void addCard(PaperCard card) {
        addCard(card, 1);
    }

    public void addCard(PaperCard card, int amount) {
        cards.add(card, amount);
        newCards.add(card, amount);
        // Research-threshold popup fires from here too, not just addReward() (2026-08-26 review
        // finding): ante wins, ante buy-backs, and the Chest artificer's duplicates all land
        // through this method - a threshold crossed on one of those paths would otherwise never
        // notify, and the stateless crossing test in addReward()'s hook could then never fire
        // for that edition again. addReward()'s Card branch adds to `cards` directly (not via
        // this method), so the two hooks can never double-fire for one grant.
        maybeNotifyResearchThreshold(card, amount);
    }

    public void addCards(ItemPool<PaperCard> cardPool) {
        cards.addAll(cardPool);
        newCards.addAll(cardPool);
    }

    public void addReward(Reward reward) {
        if (reward.isAlreadyGranted())
            return; // round 530: a reveal card (an obelisk's map piece, the Spade) - given before the card showed
        switch (reward.getType()) {
            case Card:
                cards.add(reward.getCard());
                newCards.add(reward.getCard());
                if (reward.isAutoSell()) {
                    autoSellCards.add(reward.getCard());
                    refreshEditor();
                }
                maybeNotifyResearchThreshold(reward.getCard(), 1);
                break;
            case Gold:
                addGold(reward.getCount());
                break;
            case Item:
                if (reward.getItem() != null) {
                    addItem(reward.getItem().name);
                    // Round 362: a starting-kit item handed over by the Ring gift goes straight on, like create()'s.
                    if (startKitToWear().remove(reward.getItem().name) && !inventoryItems.isEmpty())
                        wearStartItem(inventoryItems.get(inventoryItems.size() - 1));
                }
                break;
            case CardPack:
                if (reward.getDeck() != null) {
                    boostersOwned.add(reward.getDeck());
                }
                break;
            case Life:
                addMaxLife(reward.getCount());
                break;
            case Shards:
                addShards(reward.getCount());
                break;
            case Power: // round 517: a won duel's Power, paid when its card is collected
                forge.adventure.util.Ascendance.collectPower(reward.getCount(), reward.getPowerSource());
                break;
            // Mod addition (The Forsaken Realms, 2026-08-10): Stone as a Reward type.
            // Logged since 2026-08-27 - a playtest report ("reward screen vanished, not sure I
            // got anything") was unanswerable from the log without a grant line.
            case Stone:
                addStone(reward.getCount());
                System.out.println("[TFR-Reward] stone +" + reward.getCount() + " (reward grant)");
                break;
            // Mod addition (The Forsaken Realms, 2026-08-11): Wood as a Reward type.
            case Wood:
                addWood(reward.getCount());
                System.out.println("[TFR-Reward] wood +" + reward.getCount() + " (reward grant)");
                break;
            // Mod addition (The Forsaken Realms, 2026-08-31): shop-type blueprint. Idempotent -
            // the drop sites unlock the type BEFORE showing the reveal card so a player who closes
            // the reward screen without turning the card over can never lose it, which makes this
            // a no-op on the normal path and the real grant on any future path that only builds
            // the Reward.
            case Blueprint:
                unlockShopType(reward.getBlueprintShopName(), "reward card");
                break;
        }
    }

    // Research-threshold popup (user request 2026-08-25, spec: "add in a pop-up when you get new
    // cards and you reach a 10% threshold an an expansion - something like, you can now research
    // 'x' expansion at a research lab in the capitol"). Hooked into BOTH addReward()'s Card
    // branch (shop buys, loot screens, quest rewards, chest picks) AND addCard() (ante wins,
    // ante buy-backs, artificer duplicates) - together those cover every real card-pickup path;
    // bulk addCards() (starter-deck import) is deliberately NOT hooked, a fresh save's starting
    // cards shouldn't fire pickup popups. Stateless crossing detection (owned-after >= threshold AND
    // owned-before < threshold) rather than a persisted "already notified" set: counts only ever
    // cross the threshold once in normal play, no save-format change needed, and the rare
    // sell-below-then-recross duplicate popup is harmless. Same threshold formula and legal-pool
    // counting the Research Lab's own screen uses (ResearchScene.thresholdForEditionCode()).
    // Never allowed to break a card grant - hard try/catch around the whole convenience.
    private void maybeNotifyResearchThreshold(PaperCard card, int amountAdded) {
        try {
            if (card == null || forge.adventure.util.ResearchMeter.enabled(this))
                return; // round 751: research v2 has no threshold - its meters fill as cards are fed
            forge.adventure.world.World world = Current.world();
            if (world == null || !world.isEditionProgressionEnabled())
                return;
            String code = card.getEdition();
            if (code == null || hasUnlockedEdition(code) || isResearching(code))
                return;
            int threshold = forge.adventure.scene.ResearchScene.thresholdForEditionCode(code);
            if (threshold == Integer.MAX_VALUE)
                return;
            // Round 371: distinct legal-pool cards of the set (ResearchScene.discoveredByEdition), the research line's
            // own count - so only a card NEW to the collection (by name, in this set) can cross the threshold.
            int sameName = 0;
            for (Map.Entry<PaperCard, Integer> entry : cards)
                if (code.equals(entry.getKey().getEdition()) && card.getName().equals(entry.getKey().getName()))
                    sameName += entry.getValue();
            if (sameName > amountAdded)
                return; // already found before this pickup
            int owned = forge.adventure.scene.ResearchScene.discoveredByEdition(cards).getOrDefault(code, 0);
            if (owned == threshold) {
                forge.card.CardEdition edition = forge.model.FModel.getMagicDb().getEditions().get(code);
                String name = edition != null ? edition.getName() : code;
                System.out.println("[TFR-Research] threshold reached: " + code + " owned=" + owned + "/" + threshold);
                forge.adventure.stage.GameHUD.getInstance().addNotification(
                        "You can now research " + name + " (" + code + ") at your Capitol's Research Lab!");
            }
        } catch (Exception | OutOfMemoryError e) {
            // Round 926: this runs inside a won duel's payout, and it is only a notice. Skip it, once in the log.
            if (!researchNoticeFailed) {
                researchNoticeFailed = true;
                System.err.println("[TFR-Research] threshold notice skipped: " + e);
            }
        }
    }

    private static boolean researchNoticeFailed; // round 926: its log line once per launch

    private void refreshEditor() {
        requestEditorRefresh();
    }

    // Round 1027 (logs-1113 P3-28: an IndexOutOfBoundsException in ItemListView.getSelectedIndex on a background thread
    // as a research v2 reward screen closed). The editor's refresh() starts a NEW background thread per call; addReward
    // asked for one per auto-sell card, and sellAutoSellPile then cleared the pile on the GL thread while those threads
    // walked it, and asked for one more. Requests now fold into one refresh, posted after the current frame, so it runs
    // once, after the clear(). The stock call read the scene through getInstance(null), which nulled its backdrop and
    // built an editor when none existed; existingEditor() only reads it.
    static java.util.function.Consumer<Runnable> editorRefreshPoster = r -> {
        if (com.badlogic.gdx.Gdx.app == null)
            r.run(); // no app (a tool): nothing to wait for
        else
            com.badlogic.gdx.Gdx.app.postRunnable(r);
    };
    static Runnable editorRefreshTarget = () -> {
        AdventureDeckEditor editor = DeckEditScene.existingEditor();
        if (editor != null)
            editor.refresh();
    };
    private static int editorRefreshRequests;

    static void requestEditorRefresh() {
        synchronized (AdventurePlayer.class) {
            if (editorRefreshRequests++ > 0)
                return; // one is already posted for this frame
        }
        Runnable run = () -> {
            int n;
            synchronized (AdventurePlayer.class) {
                n = editorRefreshRequests;
                editorRefreshRequests = 0;
            }
            if (n > 1)
                System.out.println("[TFR-EditorRefresh] " + n + " refresh request(s) folded into 1");
            editorRefreshTarget.run();
        };
        editorRefreshPoster.accept(run);
    }

    // Round 230 (log review 2026-09-18: [TFR-DayTick] showed economy=~590ms on every 7th day and 1-3ms on
    // the others, identical week after week). Each SoundSystem.play() on this backend SLEEPS THE CALLING
    // THREAD for 30 ms before it plays (forge.sound.AudioClip: "30ms delay before an OpenAL voice can be
    // reused for the same sound"), and the calling thread here is the render thread. The payday paid every
    // producing building through giveGold/addShards/addWood/addStone - one sound, so one 30 ms sleep, per
    // building: 19 buildings = 570 ms of pure sleep, growing by 30 ms with every mine the player adds.
    // Batched bookkeeping opens this scope; the grant methods below stay silent inside it and the caller
    // plays ONE sound for the whole batch. Depth-counted so scopes may nest; GL thread only.
    private static int quietSfxDepth;
    private static int quietSfxSuppressed;

    public static void beginQuietSfx() {
        quietSfxDepth++;
    }

    /** Closes a scope opened by beginQuietSfx(). When the OUTERMOST scope closes, returns how many sounds
     *  were held back inside it (so the caller can play one for the lot); otherwise 0. */
    public static int endQuietSfx() {
        if (quietSfxDepth > 0)
            quietSfxDepth--;
        if (quietSfxDepth > 0)
            return 0;
        int suppressed = quietSfxSuppressed;
        quietSfxSuppressed = 0;
        return suppressed;
    }

    private static void playSfx(SoundEffectType type) {
        if (quietSfxDepth > 0) {
            quietSfxSuppressed++;
            return;
        }
        SoundSystem.instance.play(type, false);
    }

    /**
     * Round 836: a purse after a change - gold, shards, wood or stone held in [0, Integer.MAX_VALUE] through a long sum, so
     * an edited save near the top cannot wrap negative (which would break every {@code getGold() >= cost} gate) and an
     * overspend floors at 0. Logs {@code [TFR-Purse]} only when the clamp actually fires.
     */
    private static int purse(String what, int before, long change) {
        long wanted = before + change;
        if (wanted >= 0 && wanted <= Integer.MAX_VALUE)
            return (int) wanted;
        int kept = (int) Math.max(0, Math.min(Integer.MAX_VALUE, wanted));
        System.out.println("[TFR-Purse] " + what + " " + before + (change >= 0 ? " + " : " - ") + Math.abs(change) + " = "
                + wanted + " - clamped to " + kept);
        return kept;
    }

    private void addGold(int goldCount) {
        gold = Math.min(purse("gold", gold, goldCount), getMaxGold()); // round 836; upstream #12963's modifier gold cap (none on TFR's plane)
        onGoldChangeList.emit();
        if (goldCount > 0) // round 115: reward-path gold (dungeon drops, quest grants) was silent; overworld pickups use giveGold which already plays
            playSfx(SoundEffectType.CoinsDrop);
    }

    public void onShardsChange(Runnable o) {
        onShardsChangeList.add(o);
        o.run();
    }

    public void onLifeChange(Runnable o) {
        onLifeTotalChangeList.add(o);
        o.run();
    }

    public void onPlayerChanged(Runnable o) {
        onPlayerChangeList.add(o);
        o.run();
    }

    public void onEquipmentChanged(Runnable o) {
        onEquipmentChange.add(o);
        o.run();
    }

    public void onGoldChange(Runnable o) {
        onGoldChangeList.add(o);
        o.run();
    }

    public void onWoodChange(Runnable o) {
        onWoodChangeList.add(o);
        o.run();
    }

    public void onStoneChange(Runnable o) {
        onStoneChangeList.add(o);
        o.run();
    }

    public void onBlessing(Runnable o) {
        onBlessing.add(o);
        o.run();
    }

    public boolean fullHeal() {
        if (life < maxLife) {
            resetToMaxLife();
            return true;
        }
        return false;
    }

    public void resetToMaxLife() {
        int lb = life, mb = maxLife;
        life = maxLife;
        logLife("fullHeal", lb, mb);
        onLifeTotalChangeList.emit();
    }

    /** Round 852: buy False Life at this town's Inn for falseLifePrice(changes) - the price the button shows. */
    public boolean potionOfFalseLife(PointOfInterestChanges changes) {
        int price = falseLifePrice(changes);
        if (gold >= price && life == maxLife) {
            life = maxLife + 2;
            takeGold(price); // round 842 (Fable review P3-18): through the purse and the ledger, not a bare gold -=
            onLifeTotalChangeList.emit();
            System.out.println("[TFR-Inn] False Life bought for " + price + " gold (base " + falseLifeCost()
                    + ", town price x" + (changes == null ? 1f : changes.getTownPriceModifier()) + ")");
            return true;
        } else {
            System.out.println("Can't afford cost of false life " + price);
            System.out.println("Only has this much gold " + gold);
        }
        return false;
    }

    /** Round 852: False Life's price at an Inn - falseLifeCost() times the town's price modifier, the way the Inn's
     *  tournament fees and the shops price. The Inn's button shows it and potionOfFalseLife charges it (the button
     *  showed this but the charge took the bare cost: 248 shown, 250 taken). */
    public int falseLifePrice(PointOfInterestChanges changes) {
        float townPriceModifier = changes == null ? 1f : changes.getTownPriceModifier();
        return Math.round(falseLifeCost() * townPriceModifier);
    }

    public int falseLifeCost() {
        int ret = 200 + (int) (50 * getStatistic().winLossRatio());
        return ret < 0 ? 250 : ret;
    }

    public void heal(int amount) {
        int lb = life, mb = maxLife;
        life = Math.min(life + amount, maxLife);
        logLife("heal(" + amount + ")", lb, mb);
        onLifeTotalChangeList.emit();
    }

    public boolean isPartnerOverhealActive() {
        return partnerOverhealActive;
    }

    public boolean isPayGuardsFromBankFirst() {
        return payGuardsFromBankFirst;
    }

    public void setPayGuardsFromBankFirst(boolean val) {
        payGuardsFromBankFirst = val;
    }

    public boolean isGoldMineDepositsToBankDirectly() {
        return goldMineDepositsToBankDirectly;
    }

    public void setGoldMineDepositsToBankDirectly(boolean val) {
        goldMineDepositsToBankDirectly = val;
    }

    /** Color reputation (MOD_SCOPE.md #1): free top-up to maxLife+2 on entering a Partner-tier
     *  town/capital. Re-grants (refreshes back to maxLife+2) even if already active or already at
     *  maxLife+2, so re-entering doesn't stack past +2. */
    public void grantPartnerOverheal() {
        int lb = life, mb = maxLife;
        life = maxLife + 2;
        partnerOverhealActive = true;
        logLife("partnerOverheal", lb, mb);
        onLifeTotalChangeList.emit();
    }

    /** Drops an unused Partner overheal back down to maxLife. No-op if not active. */
    public void clearPartnerOverhealIfActive() {
        if (!partnerOverhealActive)
            return;
        int lb = life, mb = maxLife;
        life = Math.min(life, maxLife);
        partnerOverhealActive = false;
        logLife("partnerOverhealCleared", lb, mb);
        onLifeTotalChangeList.emit();
    }

    public void heal(float percent) {
        int lb = life, mb = maxLife;
        life = Math.min(life + (int) (maxLife * percent), maxLife);
        logLife("heal(" + percent + ")", lb, mb);
        onLifeTotalChangeList.emit();
    }

    /**
     * Round 396 (the user: "put in brackets, above the bronze coin, how much money you are about to lose ... Maybe
     * Save: xxxx Gold"): the gold a defeat would take right now, from the gold carried - what defeated() takes when no
     * Bronze Coin waives it. Changes nothing.
     */
    public int defeatGoldLossNow() {
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        int loss = tuning == null ? -1 : tuning.defeatGoldLoss(difficultyData.name, gold, defeatGoldMinWaived(tuning));
        if (loss < 0)
            loss = gold - (int) (gold - (gold * difficultyData.goldLoss));
        return Math.round(loss * forge.adventure.util.Ascendance.defeatLossFactor()); // round 494: Stubborn
    }

    /**
     * Round 785 (the user: "in week 1 a defeat on Hard takes only the 10%, no 150-gold minimum"): true while the
     * world is in its first defeatGoldLossMinWaivedWeeks weeks - the same week count as [TFR-EarlyLife] - so a lost duel
     * takes only the percentage. Every difficulty, since each has a minimum. 0 (the default) never waives it.
     */
    private boolean defeatGoldMinWaived(forge.adventure.data.TuningData tuning) {
        if (tuning == null || tuning.defeatGoldLossMinWaivedWeeks <= 0 || Current.world() == null)
            return false;
        return SpawnTierWeighting.currentWeek(Current.world()) <= tuning.defeatGoldLossMinWaivedWeeks;
    }

    public boolean defeated() {
        // Bronze Coin ante ransom (2026-08-29): paying the coin buys off the GOLD penalty only -
        // the life loss still applies, so a loss is never consequence-free. One-shot: consumed
        // here so it can never leak into a later, unrelated defeat.
        int goldBefore = gold;
        if (suppressDefeatGoldLoss) {
            suppressDefeatGoldLoss = false;
            System.out.println("[TFR-CoinRansom] defeat gold loss waived by Bronze Coin (gold kept: " + gold + ")");
            int kept = defeatGoldLossNow();
            if (kept > 0) // round 713: the log says what the coin saved
                forge.adventure.stage.GameHUD.getInstance().logNotification("Defeated - your Bronze Coin kept [+Gold] " + kept
                        + ".", false);
        } else {
            int lostGold = gold;
            // Round 177 (user request): a FLAT loss per difficulty - all of it if you carry less. Round 359: a
            // percentage of the gold carried with that flat amount as the minimum (TuningData.defeatGoldLoss);
            // the stock goldLoss when the plane's settings.json sets neither. Round 396: one formula with the preview.
            forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
            boolean minWaived = defeatGoldMinWaived(tuning);
            int loss = tuning == null ? -1 : tuning.defeatGoldLoss(difficultyData.name, gold, minWaived);
            gold = gold - defeatGoldLossNow();
            System.out.println("[TFR-DefeatGold] " + difficultyData.name + ": lost " + (lostGold - gold) + " of " + lostGold
                    + " gold (" + (loss >= 0 ? tuning.defeatGoldLossPercentFor(difficultyData.name) + "%, minimum "
                    + tuning.defeatGoldLossFor(difficultyData.name) + (minWaived ? " waived in week "
                    + SpawnTierWeighting.currentWeek(Current.world()) + " (round 785)" : "")
                    : "goldLoss " + difficultyData.goldLoss) + ")");
            forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.GOLD, gold - lostGold);
            // Round 713 (the user: "Add all four Notices gaps: ... gold lost on defeat"): log only - the defeat screen is
            // the moment; the log is where it is found again. The icon-only markup draws the coin in its colors.
            if (lostGold > gold)
                forge.adventure.stage.GameHUD.getInstance().logNotification("Defeated - lost [+Gold] " + (lostGold - gold)
                        + ".", false);
        }
        int lb = life, mb = maxLife;
        life = (int) (life - (maxLife * difficultyData.lifeLoss * forge.adventure.util.Ascendance.defeatLossFactor())); // round 494: Stubborn
        logLife("defeated(lifeLoss=" + difficultyData.lifeLoss + ")", lb, mb);
        onLifeTotalChangeList.emit();
        onGoldChangeList.emit();
        lastDeathGoldLost = life < 1 ? Math.max(0, goldBefore - gold) : 0; // round 758
        return life < 1;
        // If true, the player would have had 0 or less, and thus is actually "defeated" if the caller cares about it
    }

    /** Round 758: the gold the defeat that just killed the player took, then 0 - the death dialog reads it once. */
    public int takeLastDeathGoldLost() {
        int lost = lastDeathGoldLost;
        lastDeathGoldLost = 0;
        return lost;
    }

    public void win() {
        Current.player().addShards(1);
    }

    /** Round 100: mirrors applyTownLifeBonus for the Ring City life bonus. Returns the delta applied. */
    public int applyRingLifeBonus(int target) {
        if (ringLifeBonus < 0) { // round 112: pre-fix save - the bonus is already inside maxLife (applied in-session before it was saved)
            ringLifeBonus = target;
            System.out.println("[TFR-Life] ringLifeBonus: pre-round-112 save, adopting " + target + " as already applied (" + life + "/" + maxLife + ")");
            return 0;
        }
        int delta = target - ringLifeBonus;
        if (delta == 0)
            return 0;
        int lb = life, mb = maxLife;
        ringLifeBonus = target;
        maxLife += delta;
        if (delta > 0)
            life += delta;
        else
            life = Math.max(1, Math.min(life, maxLife));
        logLife("ringLifeBonus(target=" + target + ")", lb, mb);
        onLifeTotalChangeList.emit();
        return delta;
    }
    /** Round 101: "start with nothing" - the five Ring Cities hand the difficulty's starting kit over instead. */
    private static boolean ringGiftStart() {
        return forge.adventure.util.Config.instance().getConfigData().ringGiftStart;
    }
    /** Round 101: a Ring City's gift - kind is gold / shards / wood / stone / items / all (the difficulty's starting amounts). */
    public void grantRingGift(String kind) {
        if (difficultyData == null || kind == null)
            return;
        // Round 102: read the CONFIG difficulty - the player's own copy only carries life/money/factors
        // (round 101 shipped 1 shard and no wood/stone/items because of that), and hand the gift over as
        // reward cards with icons, exactly like a duel's loot (RewardScene), instead of silent adds.
        DifficultyData cfg = difficultyData;
        DifficultyData[] all = forge.adventure.util.Config.instance().getConfigData().difficulties;
        if (all != null)
            for (DifficultyData d : all)
                if (d != null && d.name != null && d.name.equals(difficultyData.name)) { cfg = d; break; }
        cfg = forge.adventure.util.CustomDifficulty.withOverrides(customDifficulty, cfg); // round 822: a custom starting kit
        String k = kind.trim().toLowerCase();
        boolean everything = "all".equals(k);
        // Round 884: a New Game+ that kept its resources gets none of the kit's (applyNewGamePlusCarry) - neither the Ring
        // Cities' four below nor the skip-intro grant. A custom kit's amounts are held back the same way.
        boolean purseKept = getCharacterFlag(NG_PLUS_KEPT_PURSE_FLAG) > 0;
        java.util.List<forge.adventure.data.RewardData> gifts = new java.util.ArrayList<>();
        if (!purseKept) {
            if (everything || "gold".equals(k))
                gifts.add(rewardOf("gold", cfg.startingMoney, null));
            if (everything || "shards".equals(k))
                gifts.add(rewardOf("shards", cfg.startingShards, null));
            if (everything || "wood".equals(k))
                gifts.add(rewardOf("wood", cfg.startingWood, null));
            if (everything || "stone".equals(k))
                gifts.add(rewardOf("stone", cfg.startingStone, null));
        }
        // Round 113 (user report 2026-09-04): a New Game+ run keeps its inventory and resetForNewGamePlus() already
        // tops the coin purse up to 1 gold / 1 silver / 3 bronze - Llanowar handing out five more was a double grant.
        // In NG+ the item gift skips the coins and only offers starting equipment the player does not already carry.
        boolean newGamePlus = getCharacterFlag("newGamePlus") > 0;
        if (everything || "items".equals(k)) {
            for (String s : cfg.startItems) {
                if (newGamePlus && countItem(s) > 0) {
                    System.out.println("[TFR-RingGift] New Game+: already carrying " + s + " - not granted again");
                    continue;
                }
                gifts.add(rewardOf("item", 1, s));
                startKitToWear().add(s); // round 362: worn when its reward card is collected (addReward)
            }
            if (!everything) { // the "all" (skip-intro) path already hands these out itself
                if (newGamePlus) {
                    System.out.println("[TFR-RingGift] New Game+: Challenge Coins kept from the previous run (purse topped up at reset) - not granted again");
                } else {
                    gifts.add(rewardOf("item", 3, "Bronze Challenge Coin"));
                    gifts.add(rewardOf("item", 1, "Challenge Coin"));
                    gifts.add(rewardOf("item", 1, "Silver Challenge Coin"));
                }
                setCharacterFlag("freeChallengeCoins", 1);
            }
        }
        if (everything) {
            // ROUND 151 BUG FIX (found in the user's playtest log, not reported: two of seven new games logged
            // "[TFR-RingGift] all ... granted directly" THREE TIMES, so those characters started with triple the
            // difficulty's gold, shards, wood, stone and items). This path grants unconditionally, so any repeat
            // call - an impatient second click on the skip-intro option, a re-entered dialog - simply pays again.
            // The starting kit is a once-per-character event by definition, so it is now flagged as one.
            // resetForNewGamePlus() clears characterFlags, so a legitimate NG+ run still receives it (the resources
            // only on "Cards only": round 884).
            if (getCharacterFlag("ringGiftGranted") > 0) {
                System.out.println("[TFR-RingGift] the starting kit was already granted to this character - repeat ignored");
                return;
            }
            setCharacterFlag("ringGiftGranted", 1);
            // Round 103: the skip-intro path runs inside the new-game intro dialog, where a RewardScene is switched
            // away before it can be collected (round-102 playtest: "no resources, items or life") - grant directly,
            // and count every Ring City as visited so the +1-life-per-city bonus applies as if the Ring was walked.
            if (!purseKept) { // round 884
                giveGold(cfg.startingMoney);
                addShards(cfg.startingShards);
                addWood(cfg.startingWood);
                addStone(cfg.startingStone);
            }
            int items = 0;
            for (String s : cfg.startItems) {
                // Round 247: the New Game+ rule of the "items" branch above holds here too - this loop used to
                // hand a carried starting item over a second time, right after that branch logged "not granted again".
                if (newGamePlus && countItem(s) > 0)
                    continue;
                ItemData i = ItemListData.getItem(s);
                if (i != null) {
                    inventoryItems.add(i);
                    wearStartItem(i); // round 362
                    items++;
                }
            }
            // Round 247 (user report: "I did a few NG+ and it seems I have double the coins. I did select skip
            // tutorial"). Quest 28's skip option paid its Homeward rune and its 1 gold / 1 silver / 3 bronze Challenge
            // Coins with plain addItem actions, on top of everything a New Game+ run carries - a purse that
            // resetForNewGamePlus() had already topped up. They are handed over here now, only what is missing: a
            // new character gets the whole kit, a New Game+ run keeps what it has, and a repeat call stops at the
            // ringGiftGranted flag above like the rest of the kit (the dialog's addItem actions never did).
            if (countItem(HOMEWARD_RUNE_ITEM) > 0)
                System.out.println("[TFR-RingGift] already carrying " + HOMEWARD_RUNE_ITEM + " - not granted again");
            else if (addItem(HOMEWARD_RUNE_ITEM))
                items++;
            items += topUpChallengeCoins("[TFR-RingGift]");
            int ringCities = 0;
            forge.adventure.world.World world = Current.world();
            if (world != null && world.getStarTownTiles() != null) {
                for (int[] tile : world.getStarTownTiles())
                    world.markRingVisited(tile[0], tile[1]);
                ringCities = world.getStarTownTiles().size();
            }
            forge.adventure.util.TownRestoration.updateRingLifeBonus(false);
            System.out.println("[TFR-RingGift] all (difficulty " + cfg.name + "): granted directly - "
                    + (purseKept ? "New Game+ kept its purse, resources not paid (gold " : "gold ") + cfg.startingMoney + ", shards "
                    + cfg.startingShards + ", wood " + cfg.startingWood + ", stone " + cfg.startingStone + (purseKept ? ")" : "") + ", items " + items
                    + ", Ring Cities counted as visited: " + ringCities + ", purse now gold " + gold + ", shards " + shards
                    + ", wood " + wood + ", stone " + stone);
            String resources = purseKept ? "" : "[WHITE][+Gold][BLACK] " + cfg.startingMoney + "  [WHITE][+Shards][BLACK] " + cfg.startingShards
                    + "  [WHITE][+Wood][BLACK] " + cfg.startingWood + "  [WHITE][+Stone][BLACK] " + cfg.startingStone + "  and ";
            forge.adventure.stage.GameHUD.getInstance().addNotification("[BLACK]The Ring's gifts: " + resources + items
                    + " item(s). [WHITE][+Life][BLACK] Max life +" + ringCities + ".", true); // round 107: authored markup - glyphs keep their colors, text black
            return;
        }
        com.badlogic.gdx.utils.Array<forge.adventure.util.Reward> rewards = new com.badlogic.gdx.utils.Array<>();
        for (forge.adventure.data.RewardData r : gifts)
            if (r.count > 0)
                rewards.addAll(r.generate(false, true));
        System.out.println("[TFR-RingGift] " + k + " (difficulty " + cfg.name + "): gold " + cfg.startingMoney + ", shards " + cfg.startingShards
                + ", wood " + cfg.startingWood + ", stone " + cfg.startingStone + ", start items " + cfg.startItems.length
                + " -> " + rewards.size + " reward card(s)");
        if (rewards.size == 0) {
            if ("items".equals(k)) // round 113: NG+ with nothing new to hand over - say so instead of a silent nothing
                forge.adventure.stage.GameHUD.getInstance().addNotification("[BLACK]Llanowar's gift: you already carry everything the Ring gives a newcomer.", true);
            else if (purseKept) { // round 884: this city's gift is a resource, and the kept purse replaces it
                System.out.println("[TFR-RingGift] " + k + ": New Game+ kept its purse, not paid - purse now gold " + gold
                        + ", shards " + shards + ", wood " + wood + ", stone " + stone);
                forge.adventure.stage.GameHUD.getInstance().addNotification("[BLACK]You brought your own resources: the Ring pays no [WHITE][+"
                        + k.substring(0, 1).toUpperCase() + k.substring(1) + "][BLACK] this run.", true);
            }
            return;
        }
        forge.adventure.scene.RewardScene.instance().loadRewards(rewards, forge.adventure.scene.RewardScene.Type.QuestReward, null);
        forge.Forge.switchScene(forge.adventure.scene.RewardScene.instance());
    }
    private static forge.adventure.data.RewardData rewardOf(String type, int count, String itemName) {
        forge.adventure.data.RewardData r = new forge.adventure.data.RewardData();
        r.type = type;
        r.count = count;
        r.itemName = itemName;
        return r;
    }
    public void addMaxLife(int count) {
        int lb = life, mb = maxLife;
        maxLife = Math.max(1, maxLife + count);
        life = Math.max(1, Math.min(life + count, maxLife)); // round 112: a negative amount (dungeon cost, console) can no longer push life below 1
        logLife("addMaxLife(" + count + ")", lb, mb);
        onLifeTotalChangeList.emit();
    }

    /**
     * Sets the town-count max-life bonus (mod feature, see TownRestoration.updateTownLifeBonus())
     * to the given target, applying only the difference from what's already applied. Gaining
     * bonus life also heals by the gain (same behavior as addMaxLife()); losing it clamps current
     * life down to the new max but never below 1. Returns the delta actually applied (0 = no
     * change).
     */
    public int applyTownLifeBonus(int target) {
        int delta = target - townLifeBonus;
        if (delta == 0)
            return 0;
        int lb = life, mb = maxLife;
        townLifeBonus = target;
        maxLife += delta;
        if (delta > 0)
            life += delta;
        else
            life = Math.max(1, Math.min(life, maxLife));
        logLife("townLifeBonus(target=" + target + ")", lb, mb);
        onLifeTotalChangeList.emit();
        return delta;
    }

    public void giveGold(int price) {
        takeGold(-price);
    }

    public void takeGold(int price) {
        // Floor at zero (2026-08-30, Android tester reported -167 gold). The immediate cause was
        // the Capital entry toll's pay button staying clickable while greyed (see
        // WorldStage.showCapitalTollDialog - fixed there too), but the reason it could turn into a
        // NEGATIVE BALANCE rather than a refused purchase is here: this was a bare `gold -= price`
        // with no floor, and there are ~20 call sites, several of which pay first and trust an
        // affordability check made elsewhere. A negative balance is never a legitimate game state -
        // it silently breaks every `getGold() >= cost` gate afterwards, so no shop, build or toll
        // works again until the player earns past the debt.
        // NOTE: addGold() routes through here as takeGold(-price), so the guard must only clamp
        // actual spends - a negative `price` is a credit and must pass through untouched.
        int goldBefore = gold;
        if (price > 0 && price > gold) {
            System.out.println("[TFR-Gold] refused overspend of " + price + " with only " + gold
                    + " - clamping to 0 (a caller skipped its affordability check)");
            gold = 0;
        } else {
            // round 836: a credit near the top caps at Integer.MAX_VALUE; upstream #12963's modifier gold cap (none on TFR's plane)
            gold = Math.min(purse("gold", gold, -(long) price), getMaxGold());
        }
        forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.GOLD, gold - goldBefore);
        onGoldChangeList.emit();
        //play sfx
        playSfx(SoundEffectType.CoinsDrop); // round 230: silent inside a quiet-sfx scope
    }

    public void addShards(int number) {
        takeShards(-number);
    }

    public void takeShards(int number) {
        int before = shards;
        shards = purse("shards", shards, -(long) number); // round 836
        forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.SHARDS, shards - before);
        onShardsChangeList.emit();
        //play sfx
        playSfx(SoundEffectType.TakeShard); // round 230
    }

    public void setShards(int number) {
        number = purse("shards", 0, number); // round 836: never below 0
        boolean changed = shards != number;
        if (changed) {
            forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.SHARDS, number - shards);
            shards = number;
            onShardsChangeList.emit();
        }
    }

    public void addWood(int number) {
        takeWood(-number);
        if (number > 0) // round 115: every pickup makes a sound, in dungeons too
            playSfx(SoundEffectType.CoinsDrop); // round 230
    }

    public void takeWood(int number) {
        int before = wood;
        wood = purse("wood", wood, -(long) number); // round 836
        forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.WOOD, wood - before);
        onWoodChangeList.emit();
    }

    public void addStone(int number) {
        takeStone(-number);
        if (number > 0) // round 115: every pickup makes a sound, in dungeons too
            playSfx(SoundEffectType.CoinsDrop); // round 230
    }

    public void takeStone(int number) {
        int before = stone;
        stone = purse("stone", stone, -(long) number); // round 836
        forge.adventure.util.ResourceLedger.moved(forge.adventure.util.ResourceLedger.STONE, stone - before);
        onStoneChangeList.emit();
    }

    // Color reputation (MOD_SCOPE.md #1) - values in INTERNAL HALF-POINTS, see the field's own
    // comment and ColorReputation (which owns all the rules; these are dumb storage accessors).
    public int getColorReputationHalfPoints(String color) {
        return colorReputationHalfPoints.getOrDefault(color, 0);
    }

    public void addColorReputationHalfPoints(String color, int halfPoints) {
        int before = getColorReputationHalfPoints(color);
        colorReputationHalfPoints.merge(color, halfPoints, Integer::sum);
        forge.adventure.util.ColorReputation.onStandingChanged(color, before, getColorReputationHalfPoints(color)); // round 713
    }

    public void addBlessing(EffectData bless) {
        blessing = bless;
        onBlessing.emit();
    }

    public void clearBlessing() {
        blessing = null;
        onBlessing.emit();
    }

    public boolean hasBlessing(String name) { //Checks for a named blessing.
        //It is not necessary to name all blessings, only the ones you'd want to check for.
        if (blessing == null) return false;
        return blessing.name.equals(name);
    }

    public boolean isFantasyMode() {
        return fantasyMode;
    }

    public boolean isUsingCustomDeck() {
        return usingCustomDeck;
    }

    public boolean hasAnnounceFantasy() {
        return announceFantasy;
    }

    public void clearAnnounceFantasy() {
        announceFantasy = false;
    }

    public boolean hasAnnounceCustom() {
        return announceCustom;
    }

    public void clearAnnounceCustom() {
        announceCustom = false;
    }

    public boolean hasAnnounceExcludedStarterCards() {
        return announceExcludedStarterCards;
    }

    public void clearAnnounceExcludedStarterCards() {
        announceExcludedStarterCards = false;
    }

    public boolean hasColorView() {
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.effect != null && data.effect.colorView) return true;
        }
        if (blessing != null) {
            return blessing.colorView;
        }
        return false;
    }

    public ItemData getRandomEquippedItem() {
        Array<ItemData> items = new Array<>();
        for (Long id : equippedItems.values()) {
            ItemData item = getEquippedItem(id);
            if (item == null)
                continue;
            if (isHardorInsaneDifficulty()) {
                items.add(item);
            } else {
                switch (item.equipmentSlot) {
                    // limit to these for easy and normal (round 607: the worn armor - Head and Legs too)
                    case "Boots", "Body", "Neck", "Head", "Legs" -> items.add(item);
                }
            }
        }
        return items.random();
    }

    public boolean hasEquippedItem() {
        for (Long id : equippedItems.values()) {
            ItemData item = getEquippedItem(id);
            if (item == null)
                continue;
            if (isHardorInsaneDifficulty()) {
                return true;
            } else {
                switch (item.equipmentSlot) {
                    // limit to these for easy and normal (round 607: Head and Legs too)
                    case "Boots", "Body", "Neck", "Head", "Legs" -> {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public ItemData getEquippedAbility1() {
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && "Ability1".equalsIgnoreCase(data.equipmentSlot)) {
                return data;
            }
        }
        return null;
    }

    /** Round 340: every worn ability, in slot order - Ability1, Ability2, Ability3 - for the HUD's buttons. */
    public java.util.List<ItemData> getEquippedAbilities() {
        java.util.List<ItemData> worn = new java.util.ArrayList<>();
        for (String slot : new String[]{"Ability1", "Ability2", "Ability3"}) {
            Long id = equippedItems.get(slot);
            ItemData data = id == null ? null : getEquippedItem(id);
            if (data != null)
                worn.add(data);
        }
        return worn;
    }

    public ItemData getEquippedAbility2() {
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && "Ability2".equalsIgnoreCase(data.equipmentSlot)) {
                return data;
            }
        }
        return null;
    }

    public int bonusDeckCards() {
        int result = 0;
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.effect != null && data.effect.cardRewardBonus > 0)
                result += data.effect.cardRewardBonus;
        }
        if (blessing != null) {
            if (blessing.cardRewardBonus > 0) result += blessing.cardRewardBonus;
        }
        return Math.min(result, 3);
    }

    public DifficultyData getDifficulty() {
        return difficultyData;
    }

    public boolean isHardorInsaneDifficulty() {
        return "Hard".equalsIgnoreCase(difficultyData.name) || "Insane".equalsIgnoreCase(difficultyData.name);
    }

    // ---- Progressive Set Unlocks (MOD_SCOPE.md #4) ----

    /** Tunable via config tables/settings.json (researchDays); falls back to 7. */
    public static int researchDays() {
        int d = Config.instance().getTuningData().researchDays;
        return d > 0 ? d : 7;
    }
    /** Round 551: a research's length for this character - researchDays(), less the Researcher perk's days, never under
     *  one. Read at every check, so a research running when the perk is taken finishes sooner too. */
    public static int effectiveResearchDays() {
        return Math.max(1, researchDays() - forge.adventure.util.Ascendance.researchDaysCut());
    }
    /** Tunable via config tables/settings.json (researchShardCost); falls back to 100. */
    public static int researchShardCost() {
        int c = Config.instance().getTuningData().researchShardCost;
        return c > 0 ? c : 100;
    }

    public int getHeroRace() {
        return heroRace;
    }

    public Set<String> getUnlockedEditions() {
        return unlockedEditions;
    }

    public boolean hasUnlockedEdition(String editionCode) {
        return unlockedEditions.contains(editionCode);
    }

    public void unlockEdition(String editionCode) {
        unlockedEditions.add(editionCode);
    }

    /** Editions currently being researched, in start order, mapped to their start day. */
    public java.util.Map<String, Integer> getResearchInProgress() {
        return java.util.Collections.unmodifiableMap(researchInProgress);
    }

    public boolean isResearching(String editionCode) {
        return researchInProgress.containsKey(editionCode);
    }

    public int getResearchDaysLeft(String editionCode, int currentDay) {
        Integer start = researchInProgress.get(editionCode);
        if (start == null)
            return -1;
        // Round 751: research v2's live clock - the meter's fill sets the length, so feeding shortens a running research.
        if (forge.adventure.util.ResearchMeter.enabled(this))
            return forge.adventure.util.ResearchMeter.daysLeft(this, editionCode, start, currentDay);
        return Math.max(0, effectiveResearchDays() - (currentDay - start));
    }

    public void startResearch(String editionCode, int currentDay) {
        researchInProgress.put(editionCode, currentDay);
        // Diagnostic-only logging - greppable in forge.log as "[TFR-Research]".
        System.out.println("[TFR-Research] started " + editionCode + " on day " + currentDay
                + " (completes day " + (currentDay + getResearchDaysLeft(editionCode, currentDay)) + "; "
                + researchInProgress.size() + " in progress)");
    }

    /** New Game+: research in progress and, round 751, research v2's meters belong to the run that ended. */
    public void clearResearch() {
        researchInProgress.clear();
        researchPoints.clear();
        researchFedNames.clear();
    }

    /** Round 751: this save runs research v2 (a game created, or taken into New Game+, on round 751 or later). */
    public boolean isResearchV2() {
        return researchV2;
    }

    /** Round 822: this save's custom difficulty overrides (knob id -> value), live - CustomDifficulty edits it. */
    public java.util.LinkedHashMap<String, String> getCustomDifficulty() {
        return customDifficulty;
    }

    /** Round 825: does this save keep its own rules (else the profile's)? */
    public boolean hasRulesPerSave() {
        return rulesPerSave;
    }

    public void setRulesPerSave(boolean on) {
        rulesPerSave = on;
    }

    /** Round 939: the levels this run has played ("Hard@0,Normal@34"), or "" when it never changed level. */
    public String getLevelHistory() {
        return levelHistory;
    }

    public void setLevelHistory(String history) {
        levelHistory = history == null ? "" : history;
    }

    /** Round 760: this save has town specialties (util/TownSpecialties). */
    public boolean hasTownSpecialties() {
        return townSpecialties;
    }

    /** Round 774: this save's realm milestones (util/RealmMilestones), or null - a save from before round 774. */
    public forge.adventure.util.RealmMilestones.State getRealmMilestones() {
        return realmMilestones;
    }

    /** Round 751: research v2's points per set (ResearchMeter). */
    public java.util.Map<String, Float> getResearchPoints() {
        return researchPoints;
    }

    /** Round 751: research v2's card names fed per set - a name's first copy counts in full (ResearchMeter). */
    public java.util.Map<String, java.util.Set<String>> getResearchFedNames() {
        return researchFedNames;
    }

    /** Round 751: the Lab's Sacrifice - copies leave the collection (and the auto-sell pile, when it held them) for
     *  research points, with no gold. Returns how many left. */
    public int removeCardsForResearch(PaperCard card, int amount) {
        int n = Math.min(amount, cards.count(card));
        if (n <= 0 || !cards.remove(card, n))
            return 0;
        trimAutoSellPile(card, "Lab sacrifice"); // round 932: past the deck's copies, not only past the owned count
        int extraNew = newCards.count(card) - cards.count(card);
        if (extraNew > 0)
            newCards.remove(card, extraNew);
        return n;
    }

    /**
     * Round 932 (Fable P2-1): the auto-sell pile holds at most the copies no deck uses (the deck editor's own rule). The
     * Lab sells and sacrifices from the collection, which the pile is part of, so after a Lab removal the pile could
     * hold copies that were now the deck's, and its next sale sold them. Trims the pile to owned less deck use.
     */
    public void trimAutoSellPile(PaperCard card, String why) {
        int over = autoSellCards.count(card) - Math.max(0, cards.count(card) - getCopiesUsedInDecks(card));
        if (over <= 0)
            return;
        autoSellCards.remove(card, over);
        System.out.println("[TFR-Research] auto-sell pile: " + over + "x " + card.getName() + " taken off (" + why
                + ") - owned " + cards.count(card) + ", in decks " + getCopiesUsedInDecks(card));
    }

    /**
     * Round 751 (the user: "Maybe all selling happens at the Research lab ... the auto sell will automatically sell at the
     * lab"): in a research v2 game the auto-sell pile sells where it is collected - the reward screen as it closes - not at
     * the next shop; each sale feeds its card's set (ResearchMeter). A classic save keeps selling the pile on shop entry.
     */
    public void sellAutoSellPile(String trigger) {
        if (!forge.adventure.util.ResearchMeter.enabled(this) || autoSellCards.isEmpty())
            return;
        for (PaperCard pc : new ArrayList<>(new java.util.LinkedHashSet<>(autoSellCards.toFlatList())))
            trimAutoSellPile(pc, "auto-sell guard"); // round 932: the pile never sells a copy a deck uses
        int count = autoSellCards.countAll();
        int goldBefore = gold;
        doBulkSell(autoSellCards);
        autoSellCards.clear();
        System.out.println("[TFR-Research] auto-sell (" + trigger + "): " + count + " card(s) sold for "
                + (gold - goldBefore) + " gold");
        refreshEditor();
    }

    /** Auto-completes a finished research (no separate "collect" step, unlike the Archaeologist's
     *  reward-flip flow - there's no physical loot here, just an unlock) - called both lazily
     *  (ResearchScene.enter()) and from the daily-tick hook (EconomyBuildings.processDaysPassed())
     *  so the edition becomes shoppable the moment the timer elapses, not only when the player
     *  happens to revisit the Lab. Idempotent - safe to call every day even with no research
     *  active. Round 764: research v2 also calls it from ResearchMeter.flush the moment feeding brings a
     *  running research to 0 days left, so it finishes then rather than on the next day tick. */
    public void checkResearchCompletion(int currentDay) {
        if (researchInProgress.isEmpty())
            return;
        completeFinishedResearch(researchInProgress, code -> getResearchDaysLeft(code, currentDay),
                done -> onResearchCompleted(done, currentDay), currentDay, AdventurePlayer::rebuildPoolAfterResearch);
    }

    /**
     * Round 1134 (logs-1210 P3-66, gnomedoom: 98 sets finished in one day tick, the desktop game froze 11.5 s): every
     * finished research gets its own effects ({@code onEach}), and the reward pool and printing index are rebuilt ONCE
     * after the loop ({@code rebuild}), only when at least one set finished. The rebuild ran once per set (70-155 ms
     * each, 10,575 ms for the 98). Nothing in {@code onEach} reads the pool: the pool's filters do not depend on the
     * unlocked sets, the Scientist draws from the whole card database, and the achievement counts unlocked sets.
     * Several editions at once (2026-09-03): each completes researchDays() after its OWN start.
     * @return how many sets finished
     */
    static int completeFinishedResearch(java.util.Map<String, Integer> inProgress,
            java.util.function.ToIntFunction<String> daysLeft, java.util.function.Consumer<String> onEach,
            int currentDay, Runnable rebuild) {
        int completed = 0;
        java.util.Iterator<java.util.Map.Entry<String, Integer>> it = inProgress.entrySet().iterator();
        while (it.hasNext()) {
            java.util.Map.Entry<String, Integer> r = it.next();
            if (daysLeft.applyAsInt(r.getKey()) > 0) // round 751: the save's own clock, v2 or classic
                continue;
            it.remove();
            onEach.accept(r.getKey());
            completed++;
        }
        if (completed > 0) {
            long started = System.nanoTime();
            rebuild.run();
            // Diagnostic-only logging - greppable in forge.log as "[TFR-Research]".
            System.out.println("[TFR-Research] research batch: " + completed + " set(s) completed on day " + currentDay
                    + " - pool and printing index rebuilt once in " + (System.nanoTime() - started) / 1000000 + " ms");
        }
        return completed;
    }

    /** One finished research's own effects (round 1134: the pool rebuild is no longer here, see completeFinishedResearch). */
    private void onResearchCompleted(String done, int currentDay) {
        forge.adventure.util.ResearchMeter.onCompleted(this, done); // round 751: an open set's meter is done
        // Diagnostic-only logging - greppable in forge.log as "[TFR-Research]".
        System.out.println("[TFR-Research] completed " + done + " on day " + currentDay
                + " - now unlocked (" + (unlockedEditions.size() + 1) + " total)");
        unlockedEditions.add(done);
        // Main-quest hook (2026-08-26, "Raise the Banner" - user decision: the objective
        // completes when the 7-day research actually FINISHES, not when it starts). The
        // matching quest stage must set worldMapOK:true AND anyPOI:true - completion can
        // fire from the daily overworld tick or lazily on ResearchScene.enter().
        setCharacterFlag("researchComplete", 1);
        System.out.println("[TFR-MainQuest] researchComplete -> 1");
        forge.adventure.util.Ascendance.onResearchComplete(done); // round 551: the Scientist perk
        forge.adventure.util.TfrAchievements.onResearchComplete(done); // round 718: Scholar of the Realm
    }

    /** After a batch of finished research: the reward pool, then the printing index (round 926: not on the next win). */
    private static void rebuildPoolAfterResearch() {
        RewardData.invalidateCardPool();
        forge.adventure.util.PrintingIndex.preload("after research");
    }

    public void renameDeck(String text) {
        deck = (Deck) deck.copyTo(text);
        decks.set(selectedDeckIndex, deck);
    }

    /** What a card sells for: cardBaseSellPrice, raised by the Appraiser perk (round 548). */
    public int cardSellPrice(PaperCard card) {
        int base = cardBaseSellPrice(card);
        float appraiser = forge.adventure.util.Ascendance.sellPriceFactor();
        return appraiser == 1f ? base : Math.round(base * appraiser);
    }

    /**
     * Round 932 (Fable P2-3, the user: a floor only where a pack really sells for a profit, never priced from its
     * contents): what a pack of this set's booster template would sell for on average - a "RareMythic" slot 1 in 8
     * mythic, a land 5, any other slot as a common - times the difficulty's sell factor and the Appraiser. Never the
     * pack's own cards, so the price says nothing about what is inside. 0 for a code with no template (a colored pack).
     * Round 991 (logs-1108c P3-13, the user: "A, fix the source"): each slot at its set's average for that rarity, each
     * card at what it would really sell for - its LIST price (CardUtil.getCardPrice) through cardSellPrice's own steps,
     * the classic town factor and the roundings included - not the flat rarity price; the restricted cards left out
     * (util/PackFloor). Alpha, Beta, Legends and Arabian Nights resold above
     * round 932's floor at a deep discount (0.390 of the list price). A set with no listed card is unchanged.
     */
    public int expectedPackSellPrice(String editionCode) {
        forge.card.CardEdition edition = editionCode == null ? null : forge.model.FModel.getMagicDb().getEditions().get(editionCode);
        if (edition == null || !edition.hasBoosterTemplate())
            return 0;
        // Each card at what it would sell for, through cardSellPrice's own steps and roundings (a non-foil card);
        // the list prices beside it for the log.
        float appraiser = forge.adventure.util.Ascendance.sellPriceFactor();
        forge.adventure.util.PackFloor.SetPrices sells = new forge.adventure.util.PackFloor.SetPrices(list -> {
            int base = baseSellPriceOfListPrice(list, false);
            return appraiser == 1f ? base : Math.round(base * appraiser);
        });
        forge.adventure.util.PackFloor.SetPrices prices = new forge.adventure.util.PackFloor.SetPrices();
        java.util.Set<String> restricted = CardUtil.getRestrictedCardNames();
        java.util.List<forge.card.CardEdition.EditionEntry> cards = edition.getCards();
        if (cards != null) {
            for (forge.card.CardEdition.EditionEntry e : cards) {
                if (e.rarity() == null || restricted.contains(e.name()))
                    continue;
                char r;
                switch (e.rarity()) {
                    case Common: r = 'C'; break;
                    case Uncommon: r = 'U'; break;
                    case Rare: r = 'R'; break;
                    case MythicRare: r = 'M'; break;
                    default: continue;
                }
                PaperCard card = forge.model.FModel.getMagicDb().getCommonCards().getCard(e.name(), editionCode);
                if (card == null)
                    continue;
                int list = CardUtil.getCardPrice(card);
                prices.add(r, list);
                sells.add(r, list);
            }
        }
        java.util.List<org.apache.commons.lang3.tuple.Pair<String, Integer>> slots = edition.getBoosterTemplate().getSlots();
        float listValue = forge.adventure.util.PackFloor.packValue(slots, prices);
        int sell = Math.round(forge.adventure.util.PackFloor.packValue(slots, sells));
        float townSell = currentLocationChanges == null || forge.adventure.util.ResearchMeter.enabled(this)
                ? 1f : 2.0f - currentLocationChanges.getTownPriceModifier();
        if (packFloorLogged.add(editionCode))
            System.out.println("[TFR-PackFloor] " + editionCode + ": list value " + Math.round(listValue)
                    + " (C " + Math.round(prices.common()) + ", U " + Math.round(prices.uncommon()) + ", R "
                    + Math.round(prices.rare()) + ", M " + Math.round(prices.mythic()) + "), sells for about " + sell
                    + " (sell " + difficultyData.sellFactor + ", town " + townSell + ")");
        return sell;
    }

    /** Round 991: the set codes whose pack floor was logged this session (one [TFR-PackFloor] line a set). */
    private static final java.util.Set<String> packFloorLogged = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /** Round 548: the sell price before the Appraiser perk - the base the ante's Buy Back is priced from, so the perk
     *  never makes buying a card back dearer. */
    public int cardBaseSellPrice(PaperCard card) {
        if (card.hasNoSellValue()) {
            return 0;
        }
        return baseSellPriceOfListPrice(CardUtil.getCardPrice(card), card.isFoil());
    }

    /** Round 991: cardBaseSellPrice's arithmetic from a list price, shared with the pack floor (expectedPackSellPrice). */
    private int baseSellPriceOfListPrice(int listPrice, boolean foil) {
        int basePrice = (int) (listPrice * difficultyData.sellFactor);

        if (foil) {
            basePrice += basePrice * 20 / 100;
        }

        // Round 751 (the user: "You also have one sell price"): a research v2 game sells at one price everywhere - no
        // town-reputation adjustment. A classic save keeps it.
        float townPriceModifier = currentLocationChanges == null || forge.adventure.util.ResearchMeter.enabled(this)
                ? 1f : currentLocationChanges.getTownPriceModifier();
        return Math.min((int) (basePrice * (2.0f - townPriceModifier)), getGoldRoom()); // upstream #12963: no sale past a modifier gold cap
    }

    /**
     * Sells a number of copies of a card.
     * @return the number of copies successfully sold.
     */
    public int sellCard(PaperCard card, Integer amount) {
        if (amount == null || amount < 1)
            return 0;

        int amountToSell = Math.min(amount, cards.count(card));
        int earned = performSale(card, amountToSell);

        if(earned > 0)
            giveGold(earned);
        if (amountToSell > 0) // round 966: one line per sale, so a jump in gold can be read from forge.log
            System.out.println("[TFR-Shop] sold " + amountToSell + "x " + card.getName() + " for " + earned + " gold (gold now " + gold + ")");
        return amountToSell;
    }

    /**
     * Sells all cards in the given card pool and adds the resulting amount of gold.
     * The given card pool will be emptied.
     */
    public void doBulkSell(ItemPool<PaperCard> cards) {
        int profit = 0;
        int sold = cards.countAll();
        forge.adventure.util.ResearchMeter.beginBatch(); // round 751: one feed line per set for the whole sale
        try {
            for (PaperCard cardToSell : cards.toFlatList()) {
                profit += AdventurePlayer.current().performSale(cardToSell, 1);
                cards.remove(cardToSell);
            }
        } finally {
            forge.adventure.util.ResearchMeter.endBatch(this, "a sale of " + sold + " card(s)");
        }
        giveGold(profit); //do this as one transaction so as not to get multiple copies of sound effect
        if (sold > 0) // round 966: one line for the whole bulk sale
            System.out.println("[TFR-Shop] sold " + sold + " card(s) for " + profit + " gold (gold now " + gold + ")");
    }

    /**
     * Removes a number of copies of a card from the player's inventory and returns the amount of gold they sold for.
     * Does *not* update the player's gold. Can be used as part of bulk-sell operations that update the amount all at once.
     */
    private int performSale(PaperCard card, int amount) {
        int amountToSell = Math.min(amount, cards.count(card));
        if(!cards.remove(card, amountToSell))
            return 0; //Failed to sell?
        forge.adventure.util.ResearchMeter.onSold(this, card, amountToSell); // round 751: a v2 sale feeds its set
        return cardSellPrice(card) * amountToSell;
    }

    public void removeItem(String name) {
        java.util.Optional<ItemData> held = inventoryItems.stream().filter(itemData -> name.equalsIgnoreCase(itemData.name)).findFirst();
        if (held.isPresent()) {
            removeItem(held.get());
            return;
        }
        // Round 170: hasItem()/countItem() count the Armory storage as owned, so a take-by-name must be
        // able to reach it too - otherwise a quest could check for an item and then fail to take it.
        armoryStorage.stream().filter(itemData -> itemData != null && name.equalsIgnoreCase(itemData.name)).findFirst()
                .ifPresent(armoryStorage::remove);
    }

    public void removeItem(ItemData item) {
        if (item == null)
            return;
        inventoryItems.remove(item);
        if (getEquippedItems().contains(item.longID) && !inventoryItems.contains(item)) {
            item.isEquipped = false;
            getEquippedItems().remove(item.longID);
            // Round 160 (code review): selling or deleting a WORN gauntlet used to leave whatever
            // sat in the slot it granted equipped, with no slot on the doll to take it off from.
            dropUngrantedSlots();
        }
    }

    /** Round 137: slot names currently unlocked by a worn item's grantsEquipmentSlot ("Left2",
     *  "Right2"). Empty for a character wearing neither gauntlet, which is every save before this. */
    public java.util.Set<String> grantedEquipmentSlots() {
        java.util.Set<String> granted = new java.util.HashSet<>();
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.grantsEquipmentSlot != null && !data.grantsEquipmentSlot.isEmpty())
                granted.add(data.grantsEquipmentSlot);
        }
        return granted;
    }

    /**
     * Round 383: does the paperdoll slot {@code slot} take this item? Its own slot, the twin a gauntlet grants
     * ("Left2" takes a "Left" item), and Ability3 takes what Ability2 does - slotCandidates()'s rule without the grant
     * check, for the inventory and armory filters: picking Ability3, Left2 or Right2 used to list nothing at all,
     * since no item names those slots as its own.
     */
    public static boolean slotTakes(String slot, ItemData item) {
        if (slot == null || item == null || item.equipmentSlot == null || item.equipmentSlot.isEmpty())
            return false;
        if (slot.equals(item.equipmentSlot) || slot.equals(item.equipmentSlot + "2"))
            return true;
        return "Ability3".equals(slot) && "Ability2".equalsIgnoreCase(item.equipmentSlot);
    }

    /** Round 137: the slots this item may occupy, in fill order - its own, then the granted twin. */
    private java.util.List<String> slotCandidates(ItemData item) {
        java.util.List<String> candidates = new java.util.ArrayList<>();
        candidates.add(item.equipmentSlot);
        String twin = item.equipmentSlot + "2";
        if (grantedEquipmentSlots().contains(twin))
            candidates.add(twin);
        // Round 340 (user: "add a second utility 2 spot, so you can equip two items at a time in that slot. i.e. torch
        // and bonfire"): every Ability2 item may also sit in Ability3, a slot that is always there (no grant needed).
        if ("Ability2".equalsIgnoreCase(item.equipmentSlot))
            candidates.add("Ability3");
        return candidates;
    }

    /**
     * Round 137: an extra slot only exists while the item granting it is worn, so taking that
     * gauntlet off has to take whatever was in the extra slot off with it - otherwise the item
     * stays flagged equipped, keeps applying its effects, and has no slot on the paperdoll to
     * unequip it from.
     */
    private void dropUngrantedSlots() {
        // Round 160 (code review): only Left2/Right2 are ever granted, so only those two can be
        // UNgranted. The old endsWith("2") test also matched Ability2, and equip() calls this right
        // after placing an item - so every Ability2 item was dropped in the same call that equipped
        // it, and the slot round 154 made visible could hold nothing. Looping until stable closes
        // the other gap: a gauntlet worn in a slot the OTHER gauntlet granted stops granting the
        // moment it is dropped, which a single pass over a snapshot of the granted set never saw.
        boolean changed = true;
        while (changed) {
            changed = false;
            java.util.Set<String> granted = grantedEquipmentSlots();
            for (String slot : new java.util.ArrayList<>(equippedItems.keySet())) {
                boolean grantable = "Left2".equals(slot) || "Right2".equals(slot);
                if (!grantable || granted.contains(slot))
                    continue;
                ItemData orphan = getEquippedItem(equippedItems.remove(slot));
                if (orphan != null)
                    orphan.isEquipped = false;
                changed = true;
                System.out.println("[TFR-EquipSlot] " + slot + " is no longer granted - unequipped "
                        + (orphan == null ? "(unknown item)" : orphan.name));
            }
        }
    }

    /** Round 502: why the last equip() was refused (the main-item or the companion limit) - Ascendance.refusalFor. */
    private transient String lastEquipRefusal;
    /** Round 506: what a load changed for the player to read (an item that moved slots came off) - shown by the HUD. */
    private final transient java.util.List<String> loadNotices = new java.util.ArrayList<>();

    /** Round 695: side-quest template id -> the in-game day a job board last offered it. Saved; empty on a new game. */
    public Map<Integer, Integer> questOfferDays() {
        return questOfferDays;
    }

    /** Round 506: the load's notices, once - AscendanceDisplayActor shows them when the save is on screen. */
    public java.util.List<String> takeLoadNotices() {
        java.util.List<String> notices = new java.util.ArrayList<>(loadNotices);
        loadNotices.clear();
        return notices;
    }
    /** Round 502: a save loaded or a run started - the HUD checks the companion limit once it is on screen. */
    private transient boolean companionCheckDue;

    public String lastEquipRefusal() {
        return lastEquipRefusal;
    }

    public void requestCompanionCheck() {
        companionCheckDue = true;
    }

    /** True once after requestCompanionCheck() - AscendanceDisplayActor runs Ascendance.enforceCompanionLimit then. */
    public boolean takeCompanionCheck() {
        boolean due = companionCheckDue;
        companionCheckDue = false;
        return due;
    }

    /**
     * Round 607: a saved item worn in a slot it no longer takes goes into its own slot instead, when the save worn nothing
     * there - the helms that moved from Neck to Head, the pants from Boots to Legs. The main-item count is unchanged (one
     * item, one slot). {@code savedSlots}: every slot the save wears something in.
     */
    private boolean reseat(ItemData item, String[] savedSlots) {
        String target = item.equipmentSlot;
        if (target == null || target.isEmpty() || equippedItems.containsKey(target)
                || java.util.Arrays.asList(savedSlots).contains(target))
            return false;
        if (item.longID == null)
            return false;
        item.isEquipped = true;
        equippedItems.put(target, item.longID);
        return true;
    }

    /** Round 502: the slots something is worn in. */
    public java.util.List<String> equippedSlots() {
        return new java.util.ArrayList<>(equippedItems.keySet());
    }

    /** @return false when Ascendance's main-slot limit refused the item (round 493 - the caller says why, through
     *  Ascendance.refusalFor) or the companion limit did (round 502); true for every equip and unequip that happened. */
    public boolean equip(ItemData item) {
        lastEquipRefusal = null;
        java.util.List<String> candidates = slotCandidates(item);
        // Already worn in one of its candidate slots? Then this is an unequip.
        for (String slot : candidates) {
            Long worn = equippedItems.get(slot);
            if (worn != null && worn.equals(item.longID)) {
                item.isEquipped = false;
                equippedItems.remove(slot);
                dropUngrantedSlots();
                onEquipmentChange.emit();
                return true;
            }
        }
        // Otherwise fill the first FREE candidate, falling back to displacing the base slot.
        // Round 493: a free MAIN slot only while the level allows one more main item - a gauntlet's Left2/Right2 never
        // counts (the user: "it's a special item. so it does give a bonus item slot"), so a free twin is still taken,
        // and swapping what is already worn never changes the count.
        String target = null;
        String refusal = null;
        for (String slot : candidates) {
            if (equippedItems.containsKey(slot))
                continue;
            String why = forge.adventure.util.Ascendance.equipRefusal(this, item, slot);
            if (why == null) {
                target = slot;
                break;
            }
            if (refusal == null)
                refusal = why;
        }
        if (target == null) {
            if (refusal != null && !equippedItems.containsKey(candidates.get(0))) {
                System.out.println("[TFR-Ascend] " + item.name + " not worn - " + refusal);
                lastEquipRefusal = refusal;
                return false;
            }
            target = candidates.get(0);
        }
        // Round 502: the companion limit - what is worn in the target slot comes off, so a companion for a companion is
        // always a fair swap.
        String companion = forge.adventure.util.Ascendance.companionRefusal(this, item, target);
        if (companion != null) {
            System.out.println("[TFR-Companion] " + item.name + " not worn in " + target + " - " + companion);
            lastEquipRefusal = companion;
            return false;
        }
        ItemData displaced = getEquippedItem(equippedItems.get(target));
        if (displaced != null && !displaced.longID.equals(item.longID))
            displaced.isEquipped = false; // round 137: it is off the doll, so it must not read as worn
        item.isEquipped = true;
        equippedItems.put(target, item.longID);
        dropUngrantedSlots();
        onEquipmentChange.emit();
        return true;
    }

    /** Round 493: take off whatever is worn in {@code slot}; its name, or null for an empty slot. */
    public String takeOffSlot(String slot) {
        Long id = equippedItems.get(slot);
        if (id == null)
            return null;
        ItemData item = getEquippedItem(id);
        equippedItems.remove(slot);
        if (item != null)
            item.isEquipped = false;
        dropUngrantedSlots();
        onEquipmentChange.emit();
        return item == null ? slot : item.name;
    }

    public Long itemInSlot(String key) {
        return equippedItems.get(key);
    }

    public float equipmentSpeed() {
        float factor = 1.0f;
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.effect != null && data.effect.moveSpeed > 0.0)  //Avoid negative speeds. It would be silly.
                factor *= data.effect.moveSpeed;
        }
        if (blessing != null) { //If a blessing gives speed, take it into account.
            if (blessing.moveSpeed > 0.0)
                factor *= blessing.moveSpeed;
        }
        return factor * forge.adventure.util.Ascendance.speedFactor(); // round 494: Swift Feet
    }

    /** Round 494: speed is cached by the player sprite on this signal - Ascendance's Swift Feet pick refreshes it. */
    public void refreshEquipmentEffects() {
        onEquipmentChange.emit();
    }

    // Torch (MOD_SCOPE.md, 2026-08-13): same equipped-item-effect-product pattern as
    // equipmentSpeed()/goldModifier() above. World.getVisionRadius() reads this every frame via
    // setPlayerTilePosition() while the player moves, so equip/unequip takes effect immediately -
    // no separate cache-invalidation call needed.
    public float visionRadiusMultiplier() {
        // Round 340 (user, on the second utility slot: "They won't stack, the effects"): the strongest light carried
        // counts, not the product - a Torch beside a Bonfire is x2, a Grand Torch beside either is x4.
        float factor = 1.0f;
        for (Long id : equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.effect != null && data.effect.visionRadiusMultiplier > 0.0)
                factor = Math.max(factor, data.effect.visionRadiusMultiplier);
        }
        return factor; // round 790: Far Sight left this product - it adds whole tiles in World.getVisionRadius()
    }

    public float goldModifier(boolean sale) {
        float factor = 1.0f;
        for (Long id: equippedItems.values()) {
            ItemData data = getEquippedItem(id);
            if (data != null && data.effect != null && data.effect.goldModifier > 0.0)  //Avoid negative modifiers.
                factor *= data.effect.goldModifier;
        }
        if (blessing != null) { //If a blessing gives speed, take it into account.
            if (blessing.goldModifier > 0.0)
                factor *= blessing.goldModifier;
        }
        if (sale) return Math.max(1.0f + (1.0f - factor), 2.5f);
        return Math.max(factor, 0.25f);
    }

    public float goldModifier() {
        return goldModifier(false);
    }

    /** Owned anywhere - the pack or the Armory storage (round 170: a stored item is still yours, the way
     *  the deck editor's sketchbooks are). Quest items cannot be stored, so quest checks are unaffected. */
    // Round 336: the Bonfire kit's fires left. -1 for an item without a `uses` count.
    public int usesLeft(ItemData item) {
        if (item == null || item.uses <= 0)
            return -1;
        Integer left = itemUses.get(item.name);
        return left == null ? item.uses : Math.max(0, left);
    }

    public boolean spendUse(ItemData item) {
        int left = usesLeft(item);
        if (left <= 0)
            return false;
        itemUses.put(item.name, left - 1);
        return true;
    }

    public void repairItem(ItemData item) {
        if (item != null && item.uses > 0)
            itemUses.put(item.name, item.uses);
    }

    public boolean hasItem(String name) {
        return inventoryItems.stream().anyMatch(itemData -> name.equalsIgnoreCase(itemData.name))
                || armoryStorage.stream().anyMatch(itemData -> itemData != null && name.equalsIgnoreCase(itemData.name));
    }

    public int countItem(String name) {
        return (int) inventoryItems.stream().filter(Objects::nonNull).filter(i -> i.name.equals(name)).count()
                + (int) armoryStorage.stream().filter(Objects::nonNull).filter(i -> i.name.equals(name)).count();
    }

    /**
     * Round 362 (QA: "Leather Boots start unequipped"). Nothing ever put the starting kit on - stock Forge's create()
     * only adds it to the inventory, and TFR's Ring gift (ringGiftStart) hands it over through reward cards or the
     * skip-intro grant, which only add too. A kit item with an equipment slot is worn now, but only into an EMPTY
     * slot, so a New Game+ character's own gear is never displaced. Existing characters are left alone: a pair of
     * unworn boots may have been taken off on purpose.
     */
    private void wearStartItem(ItemData item) {
        if (item == null || item.equipmentSlot == null || item.equipmentSlot.isEmpty()
                || itemInSlot(item.equipmentSlot) != null)
            return;
        if (!equip(item)) { // round 493: Ascendance 0 wears one main item - the rest of the kit waits in the bag
            System.out.println("[TFR-StartKit] " + item.name + " stays in the bag - the main-item limit");
            return;
        }
        System.out.println("[TFR-StartKit] " + item.name + " worn in the " + item.equipmentSlot + " slot");
    }

    /** Round 362: the Ring gift's kit items waiting on their reward cards - wearStartItem() once collected. */
    private transient java.util.Set<String> startKitToWear;

    private java.util.Set<String> startKitToWear() {
        if (startKitToWear == null) // transient: null after any Java deserialization
            startKitToWear = new java.util.HashSet<>();
        return startKitToWear;
    }

    public boolean addItem(String name) {
        return addItem(name, true);
    }
    public boolean addItem(String name, boolean updateEvent) {
        ItemData item = ItemListData.getItem(name);
        if (item == null)
            return false;
        if (item.unique && hasItem(name))
            return false;
        inventoryItems.add(item);
        if (HOMEWARD_RUNE_ITEM.equalsIgnoreCase(item.name))
            wearNewGamePlusRune(item); // round 842
        if (updateEvent)
            AdventureQuestController.instance().updateItemReceived(item);
        return true;
    }

    /**
     * Round 842 (the user: New Game+ puts the new Homeward rune on): the first Homeward rune of a New Game+ run - the
     * skip-intro kit's or the spawn cave's reward card - goes on, once a run (character flag ngPlusRuneWorn, cleared
     * by resetForNewGamePlus), in a free Ability2/Ability3 slot only; nothing worn is taken off for it.
     */
    private void wearNewGamePlusRune(ItemData rune) {
        if (rune == null || getCharacterFlag("newGamePlus") <= 0 || getCharacterFlag("ngPlusRuneWorn") > 0)
            return;
        setCharacterFlag("ngPlusRuneWorn", 1);
        boolean free = false;
        for (String slot : slotCandidates(rune))
            free |= !equippedItems.containsKey(slot);
        if (!free) {
            System.out.println("[TFR-Equip] New Game+: " + rune.name + " stays in the bag - its slots are taken");
            return;
        }
        if (equip(rune))
            System.out.println("[TFR-Equip] New Game+: " + rune.name + " worn");
        else
            System.out.println("[TFR-Equip] New Game+: " + rune.name + " stays in the bag - " + lastEquipRefusal);
    }

    public boolean canObtainItem(ItemData item) {
        return item != null && !(item.unique && hasItem(item.name));
    }

    /**
     * New Game+ takes every quest item. Round 842 (Fable review, "Item ... not found" after New Game+): through
     * removeItem, so a worn one (the Homeward and color runes sit in Ability2) comes off first - the bare removeIf left
     * its id worn with no item behind it for the session - then any id still worn with no item is dropped.
     */
    public void removeAllQuestItems(){
        int removed = 0;
        for (ItemData data : new java.util.ArrayList<>(inventoryItems)) {
            if (data != null && data.questItem) {
                removeItem(data);
                removed++;
            }
        }
        int pruned = pruneDeadEquipped();
        System.out.println("[TFR-Equip] New Game+: " + removed + " quest item(s) taken, " + pruned
                + " dead worn id(s) pruned, worn now " + new java.util.TreeMap<>(equippedItems).keySet());
        onEquipmentChange.emit();
    }

    /** Round 842: drops every worn slot whose id has no item in the bag; returns how many. */
    private int pruneDeadEquipped() {
        int pruned = 0;
        for (String slot : new java.util.ArrayList<>(equippedItems.keySet())) {
            if (getItemFromInventory(equippedItems.get(slot)) == null) {
                System.out.println("[TFR-Equip] " + slot + " held id " + equippedItems.remove(slot)
                        + " with no item in the bag - pruned");
                pruned++;
            }
        }
        if (pruned > 0)
            dropUngrantedSlots();
        return pruned;
    }

    public boolean addBooster(Deck booster) {
        if (booster == null || booster.isEmpty())
            return false;
        boostersOwned.add(booster);
        return true;
    }

    public void removeBooster(Deck booster) {
        boostersOwned.removeValue(booster, true);
    }

    //Permanent character flags
    public void setCharacterFlag(String key, int value) {
        if (value != 0)
            characterFlags.put(key, (byte) value);
        else
            characterFlags.remove(key);
        AdventureQuestController.instance().updateQuestsCharacterFlag(key, value);
    }

    public void advanceCharacterFlag(String key) {
        if (characterFlags.get(key) != null) {
            characterFlags.put(key, (byte) (characterFlags.get(key) + 1));
        } else {
            characterFlags.put(key, (byte) 1);
        }
        AdventureQuestController.instance().updateQuestsCharacterFlag(key, characterFlags.get(key));
    }

    public boolean checkCharacterFlag(String key) {
        return characterFlags.get(key) != null;
    }

    public int getCharacterFlag(String key) {
        return (int) characterFlags.getOrDefault(key, (byte) 0);
    }

    // Quest functions.
    /** Round 259: "Participate in an Inn Tournament" is a one-per-PLAYER nudge, like the Jumpstart tournament -
     *  this is what remembers it through a New Game+. See addQuest() and resetForNewGamePlus(). */
    public static final String INN_TOURNAMENT_QUEST_FLAG = "innTournamentQuestGiven";
    /** Round 884: this New Game+ kept its resources, so the Ring's starting kit pays none of its own. */
    private static final String NG_PLUS_KEPT_PURSE_FLAG = "ngPlusKeptPurse";

    public void setQuestFlag(String key, int value) {
        if (value != 0)
            questFlags.put(key, (byte) value);
        else
            questFlags.remove(key);
        AdventureQuestController.instance().updateQuestsQuestFlag(key, value);
        // Color Defeat (MOD_SCOPE.md #61) real trigger hook - THIS is the actual call site every
        // castle's boss-defeat dialog action fires (JSON action key "setQuestFlag" routes here via
        // MapDialog.java's Current.player().setQuestFlag(...), confirmed by reading the .tmx and
        // MapDialog's dispatcher directly - MapStage.setQuestFlag(), a differently-named method
        // backing the DIFFERENT "setMapFlag" action key, was the wrong hook point originally, caught
        // by adversarial review 2026-08-14). No-ops for every other quest flag in the game -
        // TerritoryControl.onCastleQuestFlagSet() checks the name against exactly the 5 known ones.
        TerritoryControl.onCastleQuestFlagSet(key, value);
    }

    public void advanceQuestFlag(String key) {
        if (questFlags.get(key) != null) {
            questFlags.put(key, (byte) (questFlags.get(key) + 1));
        } else {
            questFlags.put(key, (byte) 1);
        }
        AdventureQuestController.instance().updateQuestsQuestFlag(key, questFlags.get(key));
    }

    public boolean checkQuestFlag(String key) {
        return questFlags.get(key) != null;
    }

    public int getQuestFlag(String key) {
        return (int) questFlags.getOrDefault(key, (byte) 0);
    }

    /**
     * Character flags that exist only to stop a quest from being offered twice. Data checks them
     * with checkCharacterFlag, so they survive a quest wipe unless cleared here: "noQuest" is the
     * New Game+ "skip the main quest" choice and hides the intro mage's main quest option, and
     * "dungeonMasterQuestGiven" gates the lair-clearing quest offered in dungeons.
     */
    private static final String[] QUEST_GATE_CHARACTER_FLAGS = {"noQuest", "dungeonMasterQuestGiven"};

    /** Forget all global quest progress so every quest can be offered again (New Game+, resetQuests) */
    public void resetQuestFlags() {
        questFlags.clear();
        questsThatResetDungeons.clear();
        for (String flag : QUEST_GATE_CHARACTER_FLAGS) {
            setCharacterFlag(flag, 0);
        }
    }

    public void addQuest(String questID, boolean isNewGame) {
        int id = Integer.parseInt(questID);
        addQuest(id, isNewGame);
    }

    public void addQuest(int questID, boolean isNewGame) {
        // Round 245 (user, seeing round 213's retro-completion in play: "this should not fire if I do it before
        // the quest starts. Since it basically already resolved"). "Participate in an Inn Tournament" is a nudge
        // toward the Inn, with no reward and nothing chained behind it - a player who has already finished a
        // tournament has nothing to learn from it, so it is not issued at all (it used to be issued, tick itself
        // on the spot and pop its "the Inn is worth your time" dialog wherever the player happened to stand).
        if (questID == forge.adventure.scene.EventScene.INN_TOURNAMENT_TUTORIAL_QUEST_ID) {
            // Round 259 (user: "if the Play in an Inn Tournament quest already fired, it should not fire again in
            // a NG+. Like Kickstart Tournaments, you only get it once"). Round 245's event-count gate is right
            // within a run, but resetForNewGamePlus() clears the statistics, so a New Game+ read zero finished
            // tournaments and handed the nudge out again. The flag below outlives that wipe.
            if (getCharacterFlag(INN_TOURNAMENT_QUEST_FLAG) > 0) {
                System.out.println("[TFR-MainQuest] \"Participate in an Inn Tournament\" NOT issued - this player "
                        + "has already had it (once per player, across every New Game+)");
                return;
            }
            if (statistic.completedEventCount() > 0) {
                System.out.println("[TFR-MainQuest] \"Participate in an Inn Tournament\" NOT issued - "
                        + statistic.completedEventCount() + " tournament(s) already finished, so it is already resolved");
                setCharacterFlag(INN_TOURNAMENT_QUEST_FLAG, 1); // resolved counts as had it
                return;
            }
        }
        AdventureQuestData toAdd = AdventureQuestController.instance().generateQuest(questID);

        if (toAdd != null) {
            addQuest(toAdd, isNewGame);
            if (questID == forge.adventure.scene.EventScene.INN_TOURNAMENT_TUTORIAL_QUEST_ID) {
                setCharacterFlag(INN_TOURNAMENT_QUEST_FLAG, 1); // round 259: it has now fired, once and for all
                System.out.println("[TFR-MainQuest] \"Participate in an Inn Tournament\" issued - flagged as had, "
                        + "it will not return in a New Game+");
            }
        }
    }

    public void addQuest(AdventureQuestData q, boolean isNewGame) {
        //TODO: add a config flag for this
        boolean noTrackedQuests = true;
        for (AdventureQuestData existing : quests) {
            if (noTrackedQuests && existing.isTracked) {
                noTrackedQuests = false;
                break;
            }
        }
        quests.add(q);
        forge.adventure.util.QuestExpiry.onAccepted(q); // round 594: its days show from the day it is taken
        if (noTrackedQuests || q.autoTrack)
            AdventureQuestController.trackQuest(q);
        q.activateNextStages();
        if (!isNewGame)
            AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
    }

    public List<AdventureQuestData> getQuests() {
        return quests;
    }

    public void addEvent(AdventureEventData e) {
        events.add(e);
    }

    public List<AdventureEventData> getEvents() {
        return events;
    }

    public int getEnemyDeckNumber(String enemyName, int maxDecks) {
        int deckNumber = 0;
        if (statistic.getWinLossRecord().get(enemyName) != null) {
            int playerWins = statistic.getWinLossRecord().get(enemyName).getKey();
            int enemyWins = statistic.getWinLossRecord().get(enemyName).getValue();
            if (playerWins > enemyWins) {
                int deckNumberAfterAlgorithmOutput = (int) ((playerWins - enemyWins) * (difficultyData.enemyLifeFactor / 3));
                if (deckNumberAfterAlgorithmOutput < maxDecks) {
                    deckNumber = deckNumberAfterAlgorithmOutput;
                } else {
                    deckNumber = maxDecks - 1;
                }
            }
        }
        return deckNumber;
    }

    /** Records a dialog quest resetting its dungeons. False if it already did, and the player has not completed it since. */
    public boolean claimDungeonReset(int questID) {
        return questsThatResetDungeons.add(questID);
    }

    public void releaseDungeonReset(int questID) {
        questsThatResetDungeons.remove(questID);
    }

    public void removeQuest(AdventureQuestData quest) {
        quests.remove(quest);
        if (Arrays.stream(quest.stages).anyMatch(stage -> stage.hasValidPOI(getNavigationTarget())))
            setNavigationTarget(null);
    }

    /** The world's POI the arrow points to, or null. Use WorldStage.getNavigationPOI, which also picks a tracked quest's next objective. Looked up by ID, because the player loads before the world and quests hold copies of POIs. */
    public PointOfInterest getNavigationTarget() {
        if (navigationTarget == null && navigationTargetId != null) {
            for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
                if (poi.getID().equals(navigationTargetId)) {
                    navigationTarget = poi;
                    break;
                }
            }
            if (navigationTarget == null)
                navigationTargetId = null;
        }
        return navigationTarget;
    }

    public void setNavigationTarget(PointOfInterest poi) {
        navigationTarget = null;
        navigationTargetId = poi == null ? null : poi.getID();
    }

    public List<AdventureQuestData> getUnseenFinishedQuests() {
        return unseenFinishedQuests;
    }

    /** TFR round 1049 (the user, through the merge round: "cap it at 10, newest kept"): upstream's quest journal saves
     *  every quest finished since the log was last opened, only to strike them out once; a player who never opens the
     *  log would carry a full copy of each in every save. The newest UNSEEN_FINISHED_CAP stay. */
    public static final int UNSEEN_FINISHED_CAP = 10;

    public void addUnseenFinishedQuest(AdventureQuestData quest) {
        unseenFinishedQuests.add(quest);
        trimUnseenFinishedQuests();
    }

    private void trimUnseenFinishedQuests() {
        int drop = unseenFinishedQuests.size() - UNSEEN_FINISHED_CAP;
        if (drop > 0)
            unseenFinishedQuests.subList(0, drop).clear();
    }

    /**
     * Clears a deck by replacing the current selected deck with a new deck
     */
    public void clearDeck() {
        deck = decks.set(selectedDeckIndex, new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
        ensureDeckLoadoutsSize();
        deckLoadouts.set(selectedDeckIndex, null);
    }

    /**
     * Actually removes the deck from the list of decks.
     */
    public void deleteDeck(){
        int oldIndex = selectedDeckIndex;
        this.setSelectedDeckSlot(0);
        decks.remove(oldIndex);
        if (oldIndex < deckLoadouts.size()) {
            deckLoadouts.remove(oldIndex);
        }
    }

    public void addDeck(){
        decks.add(new Deck(Forge.getLocalizer().getMessage("lblEmptyDeck")));
        deckLoadouts.add(null);
    }

    /**
     * Attempts to copy a deck to an empty slot.
     *
     * @return int - index of new copy slot, or -1 if no slot was available
     */
    public int copyDeck() {
        int i = findEmptyDeckSlot();
        if (i < 0)
            return -1;
        decks.set(i, (Deck) deck.copyTo(deck.getName() + " (" + Forge.getLocalizer().getMessage("lblCopy") + ")"));
        // Copy loadout from source deck to new slot
        ensureDeckLoadoutsSize();
        HashMap<String, Long> sourceLoadout = selectedDeckIndex < deckLoadouts.size() ? deckLoadouts.get(selectedDeckIndex) : null;
        deckLoadouts.set(i, sourceLoadout != null ? new HashMap<>(sourceLoadout) : null);
        return i;
    }

    /**
     * Puts a deck into the first empty deck slot.
     *
     * @return int - index of the slot used, or -1 if no slot was available
     */
    public int addDeckToEmptySlot(Deck newDeck) {
        int i = findEmptyDeckSlot();
        if (i < 0)
            return -1;
        decks.set(i, newDeck);
        // The player may have the empty slot selected, so refresh the selected deck from it
        if (i == selectedDeckIndex)
            setSelectedDeckSlot(i, false);
        return i;
    }

    /** Adds deck slots up to the maximum while searching, so a returned index is always valid. */
    private int findEmptyDeckSlot() {
        if (hasModifierRule(modifier -> modifier.singleDeck))
            return isEmptyDeck(selectedDeckIndex) ? selectedDeckIndex : -1;
        for (int i = 0; i < maxDeckCount; i++) {
            if (i >= getDeckCount()) addDeck();
            if (isEmptyDeck(i))
                return i;
        }
        return -1;
    }

    private void ensureDeckLoadoutsSize() {
        while (deckLoadouts.size() < getDeckCount()) {
            deckLoadouts.add(null);
        }
    }

    public boolean isEmptyDeck(int deckIndex) {
        return decks.get(deckIndex).isEmpty() && decks.get(deckIndex).getName().equals(Forge.getLocalizer().getMessage("lblEmptyDeck"));
    }

    public void removeEvent(AdventureEventData completedEvent) {
        events.remove(completedEvent);
    }

    public ItemPool<PaperCard> getAutoSellCards() {
        return autoSellCards;
    }

    /**
     * Gets a list of cards that can be safely sold without taking copies out of the player's decks.
     */
    public ItemPool<PaperCard> getSellableCards() {
        ItemPool<PaperCard> sellableCards = new ItemPool<>(PaperCard.class);
        sellableCards.addAllFlat(cards.toFlatList());

        // Nosell cards used to be filtered out here. Instead we're going to replace their value with 0

        // 1a. Potentially return here if we want to give config option to sell cards from decks
        // but would need to update the decks on sell, not just the catalog

        // 2. Count max cards across all decks in excess of unsellable
        Map<PaperCard, Integer> maxCardCounts = new HashMap<>();

        for (Deck deck : decks) {
            for (final Map.Entry<PaperCard, Integer> cp : deck.getAllCardsInASinglePool(true, true)) {
                int count = cp.getValue();
                if (count > maxCardCounts.getOrDefault(cp.getKey(), 0)) {
                    maxCardCounts.put(cp.getKey(), count);
                }
            }
        }

        // 3. Remove the highest use count of each card, remainder can be sold safely
        for (PaperCard card : maxCardCounts.keySet()) {
            sellableCards.remove(card, maxCardCounts.get(card));
        }

        return sellableCards;
    }

    /**
     * Gets the number of copies of this card that the player needs to keep for their decks to remain valid.
     * Copies are shared between decks, so if one deck uses 1 copy and another deck uses 2, the player needs 2 copies.
     */
    public int getCopiesUsedInDecks(PaperCard card) {
        int copiesUsed = 0;
        for(Deck deck : decks) {
            copiesUsed = Math.max(copiesUsed, deck.count(card));
        }
        return copiesUsed;
    }

    /**
     * Round 580: what {@link #removeLostCardFromPools} took for ONE lost ante copy - the collection copy and the copies
     * it pulled out of each deck section - so a Buy Back or a Bronze Coin can put back exactly that.
     * <p>
     * The user's save 1 (2026-10-12): an unselected deck went from 40 to 37 cards. A loss strips the card from every
     * deck that would hold more copies than the collection has left, but recovery only added a copy to the SELECTED deck:
     * the other decks never got theirs back, and the selected deck gained a copy it had never lost when the player
     * owned spares (their Dimir deck reached 41).
     */
    public static final class LostCardRemoval {
        public final PaperCard card;
        /** False for a plain basic land: the loss leaves the collection and the decks alone. */
        final boolean fromCollection;
        /** Round 983: the collection held no copy (a placeholder Wastes from a padded deck) - nothing was lost. */
        public final boolean notOwned;
        final List<Deck> decks = new ArrayList<>();
        final List<DeckSection> sections = new ArrayList<>();
        final List<Integer> counts = new ArrayList<>();

        LostCardRemoval(PaperCard card, boolean fromCollection) {
            this(card, fromCollection, false);
        }

        LostCardRemoval(PaperCard card, boolean fromCollection, boolean notOwned) {
            this.card = card;
            this.fromCollection = fromCollection;
            this.notOwned = notOwned;
        }

        void took(Deck deck, DeckSection section, int count) {
            decks.add(deck);
            sections.add(section);
            counts.add(count);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < decks.size(); i++) {
                sb.append(i == 0 ? "" : ", ").append(decks.get(i).getName()).append(' ')
                        .append(sections.get(i)).append(" x").append(counts.get(i));
            }
            return sb.length() == 0 ? "no deck" : sb.toString();
        }
    }

    public LostCardRemoval removeLostCardFromPools(PaperCard card) {
        if (card.isVeryBasicLand() && !card.isFoil()) {
            return new LostCardRemoval(card, false);
        }
        int owned = Current.player().getCards().count(card);
        // Round 983 (logs-1106b P2-1): an empty deck was padded with placeholder Wastes, and the ante took one. With
        // no copy owned, leftInPool was -1 and the loss was recorded against every deck - a Buy Back or a Bronze
        // Coin would then have added a Wastes to each of them and to the collection.
        if (owned <= 0) {
            System.out.println("[TFR-AnteLoss] " + card.getName() + " is not in the collection (a placeholder from a"
                    + " padded deck?) - no deck or collection change, nothing to buy back");
            return new LostCardRemoval(card, false, true);
        }
        LostCardRemoval removal = new LostCardRemoval(card, true);

        int leftInPool = owned - 1;
        int[] inDeck = new int[decks.size()];
        for (int d = 0; d < inDeck.length; d++)
            inDeck[d] = decks.get(d).count(card);
        int[] plan = anteDeckRemovals(owned, inDeck);

        for (int d = 0; d < inDeck.length; d++) {
            final Deck deck = decks.get(d);
            int nToRemoveFromThisDeck = plan[d];
            if (nToRemoveFromThisDeck <= 0) {
                continue;
            }

            for(DeckSection section : DeckSection.values()) {
                if (section == DeckSection.Main || deck.get(section) == null) {
                    continue;
                }
                int cntInSection = deck.get(section).count(card);
                int nToRemoveFromSection = Math.min(cntInSection, nToRemoveFromThisDeck);
                if (nToRemoveFromSection > 0) {
                    deck.get(section).remove(card, nToRemoveFromSection);
                    removal.took(deck, section, nToRemoveFromSection);
                    nToRemoveFromThisDeck -= nToRemoveFromSection;
                    if (nToRemoveFromThisDeck <= 0) {
                        break;
                    }
                }
            }

            if (nToRemoveFromThisDeck <= 0) {
                continue;
            }

            deck.getMain().remove(card, nToRemoveFromThisDeck);
            removal.took(deck, DeckSection.Main, nToRemoveFromThisDeck);
        }
        Current.player().getCards().remove(card, 1);
        System.out.println("[TFR-AnteLoss] " + card.getName() + " left the collection (" + leftInPool
                + " left) and " + removal);
        return removal;
    }

    /**
     * Round 983: how many copies of one lost ante copy leave each deck - every deck that would hold more copies than
     * the collection keeps ({@code owned - 1}). Nothing when the collection held none: the card never was the player's.
     */
    static int[] anteDeckRemovals(int owned, int[] inDeck) {
        int[] out = new int[inDeck.length];
        if (owned <= 0)
            return out;
        int leftInPool = owned - 1;
        for (int i = 0; i < inDeck.length; i++)
            out[i] = Math.max(0, inDeck[i] - leftInPool);
        return out;
    }

    /**
     * Round 983 (logs-1106b P2-1): the smallest main deck a duel accepts in this save's format - the number
     * DuelScene.applyAdventureDeckRules pads up to (Commander's range in Commander mode). 0 when deck rules are off
     * (dev mode without "enforce deck legality"), where any deck goes.
     */
    public int duelMinDeckSize() {
        if (forge.model.FModel.getPreferences().getPrefBoolean(forge.localinstance.properties.ForgePreferences.FPref.DEV_MODE_ENABLED)
                && !forge.model.FModel.getPreferences().getPrefBoolean(forge.localinstance.properties.ForgePreferences.FPref.ENFORCE_DECK_LEGALITY))
            return 0;
        return isCommanderMode() ? forge.deck.DeckFormat.Commander.getMainRange().getMinimum()
                : Config.instance().getConfigData().minDeckSize;
    }

    /** Round 983: the main deck size applyAdventureDeckRules counts - a partner commander counts toward the 99. */
    public int duelDeckSize(Deck deck) {
        if (deck == null)
            return 0;
        int size = deck.getMain().countAll();
        if (isCommanderMode() && deck.has(DeckSection.Commander))
            size += Math.max(0, deck.get(DeckSection.Commander).countAll() - 1);
        return size;
    }

    public boolean isDuelLegal(Deck deck) {
        return deck != null && duelDeckSize(deck) >= duelMinDeckSize();
    }

    /** Round 983: the last of the player's decks that started a duel at full size. Not saved - a reload falls back to
     *  slot order. Held by reference, so it follows the deck when slots are copied or deleted. */
    private transient Deck lastLegalDuelDeck;

    public void noteLegalDuelDeck(Deck deck) {
        lastLegalDuelDeck = deck;
    }

    /**
     * Round 983: the deck a duel uses when the selected one is under {@link #duelMinDeckSize}: the last deck that
     * started a duel, if it is still one of this save's decks and still legal, else the first legal deck in slot order.
     * Null when no deck is legal - then the stock padding with placeholder Wastes stays the last resort.
     */
    public Deck duelFallbackDeck() {
        if (lastLegalDuelDeck != null && lastLegalDuelDeck != deck && isDuelLegal(lastLegalDuelDeck)) {
            for (Deck d : decks)
                if (d == lastLegalDuelDeck)
                    return d;
        }
        for (Deck d : decks)
            if (d != deck && isDuelLegal(d))
                return d;
        return null;
    }

    /** Round 580: a recovered ante copy (Buy Back or Bronze Coin) goes back to the collection and to every deck section
     *  {@link #removeLostCardFromPools} took it from - and to no deck it never left. */
    public void restoreLostCard(LostCardRemoval removal) {
        if (!removal.fromCollection) {
            System.out.println("[TFR-AnteRestore] " + removal.card.getName() + " never left the collection");
            return;
        }
        addCard(removal.card);
        for (int i = 0; i < removal.decks.size(); i++) {
            removal.decks.get(i).getOrCreate(removal.sections.get(i)).add(removal.card, removal.counts.get(i));
        }
        System.out.println("[TFR-AnteRestore] " + removal.card.getName() + " back in the collection and " + removal);
    }

    public CardPool getCollectionCards(boolean allCards) {
        CardPool collectionCards = new CardPool();
        collectionCards.addAll(cards);
        if (!allCards) {
            collectionCards.removeAll(autoSellCards);
        }

        return collectionCards;
    }

    public void loadChanges(PointOfInterestChanges changes) {
        this.currentLocationChanges = changes;
    }

    /**
     * Points {@link #cardSellPrice(PaperCard)} at the town the player is actually standing in.
     * <p>
     * Fixes a stale-state defect found 2026-08-31: {@code currentLocationChanges} had exactly one
     * writer in the whole codebase - the Inn's Sell Cards button, via ShopScene.loadChanges() -
     * and was never cleared, not even by {@link #clear()} on a save load. So every sell price the
     * game quoted was computed from whichever town's shop screen was opened LAST, which after
     * walking to another town is simply the wrong town, and on a fresh save load is the previous
     * playthrough's.
     * <p>
     * That is not only a mislabelled price: two callers move real gold on it - the ante Buy Back
     * charge in DuelScene and the auto-sell payout on a Loot reward screen, which is the screen
     * Inn-tournament prizes arrive on.
     * <p>
     * Called on entering a map so the value means "here". A POI with no reputation yields exactly
     * 1.0f from getTownPriceModifier(), so a dungeon or the world map is neutral rather than
     * inheriting a town's haggling.
     */
    public void setCurrentLocationChanges(PointOfInterestChanges changes) {
        this.currentLocationChanges = changes;
    }
}
