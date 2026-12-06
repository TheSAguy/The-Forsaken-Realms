package forge.adventure.data;

import com.badlogic.gdx.utils.Array;
import forge.ImageKeys;
import forge.StaticData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.util.*;
import forge.adventure.world.WorldSave;
import forge.card.CardDb;
import forge.card.CardEdition;
import forge.deck.Deck;
import forge.gamemodes.quest.QuestController;
import forge.item.PaperCard;
import forge.item.PaperCardPredicates;
import forge.item.PreconDeck;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.util.IterableUtil;
import forge.util.StreamUtil;

import java.io.Serial;
import java.io.Serializable;
import java.util.*;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Data class that will be used to read Json configuration files
 * BiomeData
 * contains the information for a "reward"
 * that can be a random card, gold or items.
 * Also used for deck generation and shops
 */
public class RewardData implements Serializable {
    @Serial
    private static final long serialVersionUID = 3158932532013393718L;
    public String type; // TODO convert to enum
    public float probability;
    public int count;
    public int addMaxCount;
    public String cardName;
    // Mod addition (round 141, user spec 2026-09-07: Meloku pays "2 random power cards"): a pool of
    // card names to draw `count` DISTINCT picks from, the card-side twin of itemNames below. Set it
    // instead of cardName when the reward should vary between runs; cardName still wins if both are
    // present, so nothing that already uses it changes.
    public String[] cardNames;
    public String itemName;
    public String[] itemNames;
    // Dynamic item pool by rarity (2026-08-12): when set on an "item"-type reward with no
    // itemNames, the pool becomes EVERY shop-worthy catalog item of this rarity
    // (ItemListData.getItemNamesByRarity) - the armory tiers use this instead of hand lists.
    public String itemRarity;
    public String[] editions;
    /** Round 178: draw from the player's RACE editions (config.json raceEditions - the four sets a race starts
     *  with) instead of {@link #editions}; resolved in generate() because the race is only known at claim time.
     *  The hidden cache in the starting camp (spawn.tmx) uses it. */
    public boolean raceEditions;
    /** Round 151: at most this many copies of one card NAME from a single roll; 0 = unlimited,
     *  which is every caller except generated decks (a deck with five of a card is illegal - see
     *  CardUtil.generateCards). */
    public int maxCopies;
    public String[] colors;
    public int startDate;
    public int endDate;
    public String[] rarity;
    public String[] subTypes;
    public String[] cardTypes;
    public String[] superTypes;
    public int[] manaCosts;
    public String[] keyWords;
    public String colorType;
    public String cardText;
    public boolean matchAllSubTypes;
    public boolean matchAllColors;
    public RewardData[] cardUnion;
    public String[] deckNeeds;
    public RewardData[] rotation;
    public Deck cardPack;
    public String sourceDeck;
    public String precon;
    public String commanderPrecon;
    public int cost;
    public String minDate;
    // Shop-only card dedup (2026-08-15): when true, CardUtil.generateCards()/the Union branch
    // pick unique card NAMES (shuffle-then-take-front, gracefully capped at the pool's own
    // unique-name count) instead of independent picks with replacement. NEVER set in JSON data -
    // stamped only via EditionProgression.restrictShopRewardsForCurrentTown()'s private
    // restrictToEditions(..., uniqueCards=true) call. Every OTHER restrictToEditions() caller
    // (EnemySprite's monster loot, EditionProgression.restrictDungeonRewardsForCurrentPoi()) goes
    // through the public 2-arg overload, which always passes false - both legitimately need
    // repeats, same as deck generation (which never goes through restrictToEditions() at all).
    // (2026-08-15 review finding: this used to be stamped unconditionally inside the shared
    // helper, silently deduping ordinary enemy loot and unauthored dungeon chests too.)
    public transient boolean uniqueCards;
    // Armory item-rarity venue (2026-08-31). NEVER set in JSON data - stamped only by
    // EditionProgression.restrictShopRewardsForCurrentTown() onto its clones, so the per-slot
    // rarity roll below can consult the plane's week/venue table. Null = use the flat odds.
    public transient String armoryRarityVenue;

    public RewardData() { }

    public RewardData(RewardData rewardData) {
        if (rewardData == null)
            return;

        type             = rewardData.type;
        probability      = rewardData.probability;
        count            = rewardData.count;
        maxCopies        = rewardData.maxCopies;
        addMaxCount      = rewardData.addMaxCount;
        cardName         = rewardData.cardName;
        cardNames        = rewardData.cardNames == null ? null : rewardData.cardNames.clone();
        itemName         = rewardData.itemName;
        startDate        = rewardData.startDate;
        endDate          = rewardData.endDate;
        itemNames        = rewardData.itemNames == null ? null : rewardData.itemNames.clone();
        itemRarity       = rewardData.itemRarity;
        editions         = rewardData.editions == null ? null : rewardData.editions.clone();
        raceEditions     = rewardData.raceEditions;
        colors           = rewardData.colors == null ? null : rewardData.colors.clone();
        rarity           = rewardData.rarity == null ? null : rewardData.rarity.clone();
        subTypes         = rewardData.subTypes == null ? null : rewardData.subTypes.clone();
        cardTypes        = rewardData.cardTypes == null ? null : rewardData.cardTypes.clone();
        superTypes       = rewardData.superTypes == null ? null : rewardData.superTypes.clone();
        manaCosts        = rewardData.manaCosts == null ? null : rewardData.manaCosts.clone();
        keyWords         = rewardData.keyWords == null ? null : rewardData.keyWords.clone();
        colorType        = rewardData.colorType;
        cardText         = rewardData.cardText;
        matchAllSubTypes = rewardData.matchAllSubTypes;
        matchAllColors   = rewardData.matchAllColors;
        cardUnion        = rewardData.cardUnion == null ? null : rewardData.cardUnion.clone();
        rotation         = rewardData.rotation == null ? null : rewardData.rotation.clone();
        deckNeeds        = rewardData.deckNeeds == null ? null : rewardData.deckNeeds.clone();
        cardPack         = rewardData.cardPack;
        sourceDeck       = rewardData.sourceDeck;
        precon           = rewardData.precon;
        commanderPrecon  = rewardData.commanderPrecon;
        cost             = rewardData.cost;
        minDate          = rewardData.minDate;
        uniqueCards      = rewardData.uniqueCards;
        armoryRarityVenue = rewardData.armoryRarityVenue; // restrictToEditions() clones - without
        // this line the stamp is dropped and the whole feature is a silent no-op.
    }

    /** Union-branch per-pick finishing (2026-08-15, extracted when the shop dedup split the pick
     *  loop in two): printing remap first (the pool pick itself can BE an out-of-list printing -
     *  a VOW-restricted shop selling the DBL reprint, per the 2026-08-13 screenshot audit; safe
     *  to key off the OUTER editions since EditionProgression.restrictToEditions() stamps the
     *  outer and every nested cardUnion entry with the same list), then the all-card-variants art
     *  re-roll, then a SECOND remap - getCardByNameAndEdition()'s fail-open fallbacks ignore
     *  editions entirely and were silently undoing the first remap (the 2026-08-15 printing-leak
     *  root cause, same fix as CardUtil's own finishCandidate()). */
    private PaperCard finishUnionCard(PaperCard cardTemplate, boolean allCardVariants, java.util.Random rewardRandom) {
        cardTemplate = CardUtil.remapToEditionList(cardTemplate, this.editions, rewardRandom);
        if (allCardVariants) {
            PaperCard variant = CardUtil.getCardByNameAndEdition(cardTemplate.getCardName(), cardTemplate.getEdition());
            if (variant != null)
                cardTemplate = CardUtil.remapToEditionList(variant, this.editions, rewardRandom);
        }
        // Round 1104 (upstream #13079): the player's Excluded Sets have the last word; null when no print is allowed.
        return CardUtil.allowedPrint(cardTemplate);
    }

    private static volatile Iterable<PaperCard> allCards;
    private static volatile Iterable<PaperCard> allEnemyCards;
    // content whose author ignores excluded sets draws from its own pool
    private static volatile Iterable<PaperCard> allCardsWithExcluded;
    private static volatile Iterable<PaperCard> allEnemyCardsWithExcluded;

    static private synchronized void initializeAllCards() {
        boolean lifted = CardDb.areExclusionsLifted();
        if ((lifted ? allCardsWithExcluded : allCards) != null)
            return; // another thread finished first
        ConfigData configData = Config.instance().getConfigData();
        RewardData legals = configData.legalCards;

        List<Predicate<PaperCard>> filters = new ArrayList<>();

        if (legals != null)
            filters.add(new CardUtil.CardPredicate(legals, true));
        
        // Filter out by editions and obtainability
        if (configData.allowedEditions != null && configData.allowedEditions.length > 0)
            filters.add(PaperCardPredicates.printedInAnyEditions(configData.allowedEditions));
        else if (configData.restrictedEditions != null && configData.restrictedEditions.length > 0)
            filters.add(PaperCardPredicates.isObtainableNotRestricted(configData.restrictedEditions));
        else
            filters.add(PaperCardPredicates.isObtainableAnyEdition());

        if (!FModel.getPreferences().getPrefBoolean(FPref.UI_ANTE))
            filters.add(pc -> !pc.getRules().hasKeyword("Remove CARDNAME from your deck before playing if you're not playing for ante."));

        if (!AdventurePlayer.current().isCommanderMode())
            filters.add(pc -> !pc.getRules().getAiHints().getRemNonCommanderDecks());

        filters.add(pc -> !(pc.getRules().isCustom() && pc.getImageKey(false).startsWith(ImageKeys.ADVENTURECARD_PREFIX)));

        Set<String> restrictedCards = new HashSet<>(Arrays.asList(configData.restrictedCards));
        filters.add(pc -> !restrictedCards.contains(pc.getName()));
        if (!restrictedCards.isEmpty())
            System.out.println("[TFR-RestrictedCards] main reward/shop/booster pool built with "
                    + restrictedCards.size() + " card(s) excluded");

        Collection<PaperCard> source = CardUtil.getFullCardPool(false);
        if (Config.instance().appliesUserExclusions())
            source = CardUtil.withAllowedPrints(new ArrayList<>(source));

        // Filter out specific cards.
        List<PaperCard> pool = source.stream()
                .filter(IterableUtil.and(filters))
                .collect(Collectors.toList());

        //Filter AI cards for enemies. Evaluated once; a lazy filter re-runs the FlatMC check on every template scan.
        List<PaperCard> enemyPool = new ArrayList<>(pool.size());
        for (PaperCard input : pool) {
            if (input != null && !forge.card.CardAiHints.isRemovedFromAiDecks(input.getRules()))
                enemyPool.add(input);
        }
        // the full pool is assigned last: it being set implies the enemy pool is ready
        if (lifted) {
            allEnemyCardsWithExcluded = enemyPool;
            allCardsWithExcluded = pool;
        } else {
            allEnemyCards = enemyPool;
            allCards = pool;
        }
    }

    static public Iterable<PaperCard> getAllCards() {
        return cardPool(false);
    }

    private static Iterable<PaperCard> cardPool(boolean forEnemy) {
        boolean lifted = CardDb.areExclusionsLifted();
        if ((lifted ? allCardsWithExcluded : allCards) == null)
            initializeAllCards();
        if (lifted)
            return forEnemy ? allEnemyCardsWithExcluded : allCardsWithExcluded;
        return forEnemy ? allEnemyCards : allCards;
    }

    private static boolean rewardChangedByExclusions;
    public static final String IGNORES_EXCLUDED_SETS_TAG = "ignoresExcludedSets";

    public static void invalidateCardPool() {
        allCards = null;
        allEnemyCards = null;
        allCardsWithExcluded = null;
        allEnemyCardsWithExcluded = null;
        // The research-threshold popup's totals cache is derived from this same pool - drop it
        // together so popup thresholds can never drift from the Research Lab screen's own live
        // numbers after a pool rebuild (settings toggles, save load, research completion).
        forge.adventure.scene.ResearchScene.invalidateThresholdCache();
        forge.adventure.util.PrintingIndex.invalidate(); // round 372
    }

    // Restricted Cards enforcement for sourceDeck-based rewards (2026-08-22 fix, MOD_CHANGELOG.md).
    // initializeAllCards()'s filter above only ever applied to the generic rarity-weighted pool -
    // a sourceDeck reward (the "Union" branch's per-entry sourceDeck below, and the "card"/
    // "randomCard" branch's own sourceDeck case) reads a .dck file's card list directly via
    // CardUtil.getDeck() and never consulted configData.restrictedCards at all. Root cause of the
    // user's "2 Sol Rings in a 40-card deck" / "Commander-only signet rewards" report:
    // common/decks/rewards/Alt-Art_Staples.dck (a boss-kill reward deck referenced by dozens of
    // enemies) lists 30 separate Sol Ring printings + 21 separate Arcane Signet printings + all 10
    // guild Signets as literal entries, and that reward path bypassed this list entirely - worse,
    // Sol Ring's 30 printings made it wildly over-weighted vs. every single-copy card in the same
    // pool. Logs only when something is actually removed (same convention as ContentFilterTables'
    // [ContentFilter] lines) so ordinary sourceDeck rewards (the funny-card shops, the goblin king
    // deck, etc.) that contain nothing restricted stay silent.
    private static List<PaperCard> filterRestrictedCards(List<PaperCard> cards, String sourceDeckName) {
        String[] restrictedArr = Config.instance().getConfigData().restrictedCards;
        if (restrictedArr == null || restrictedArr.length == 0 || cards == null || cards.isEmpty())
            return cards;
        Set<String> restricted = new HashSet<>(Arrays.asList(restrictedArr));
        List<PaperCard> filtered = new ArrayList<>(cards.size());
        Set<String> removedNames = null;
        int removedCount = 0;
        for (PaperCard card : cards) {
            if (card != null && restricted.contains(card.getName())) {
                if (removedNames == null) removedNames = new LinkedHashSet<>();
                removedNames.add(card.getName());
                removedCount++;
            } else {
                filtered.add(card);
            }
        }
        if (removedCount > 0)
            System.out.println("[TFR-RestrictedCards] " + sourceDeckName + ": filtered " + removedCount
                    + " restricted-card printing(s) (" + removedNames + ")");
        return filtered;
    }

    // Weighted item-rarity roll (user spec 2026-08-12): Common 60% / Uncommon 30% / Rare 8% /
    // Mythic 2%, cumulative boundaries. Shared by every "item" reward using itemRarity="Weighted"
    // (currently the Armory family) so the odds live in exactly one place.
    private static final String[] WEIGHTED_ITEM_RARITY_TIERS = {"Common", "Uncommon", "Rare", "Mythic"};
    private static final float[] WEIGHTED_ITEM_RARITY_CUMULATIVE = {60f, 90f, 98f, 100f};

    private static String rollWeightedItemRarity(Random random) {
        float roll = random.nextFloat() * 100f;
        for (int i = 0; i < WEIGHTED_ITEM_RARITY_CUMULATIVE.length; i++)
            if (roll < WEIGHTED_ITEM_RARITY_CUMULATIVE[i])
                return WEIGHTED_ITEM_RARITY_TIERS[i];
        return "Mythic"; // unreachable (last boundary is 100), kept as a safe fallback
    }

    /** True when this reward asks for nothing but lands - a deliberate land drop rather than a card
     *  drop, so the player's +1-reward-card items (bonusDeckCards) do not inflate it. An entry that
     *  lists Land ALONGSIDE spell types is an ordinary card reward and keeps the bonus. */
    private boolean isLandOnlyReward() {
        if (cardTypes == null || cardTypes.length == 0)
            return false;
        for (String cardType : cardTypes) {
            if (cardType == null || !cardType.trim().equalsIgnoreCase("Land"))
                return false;
        }
        return true;
    }

    /**
     * Round 699 (the user, after a River Cave scroll naming Ethereal Investigator vanished and paid nothing: "when a named
     * card has no printing in the place's sets, give a card of the same rarity and color from those sets; gold if even that
     * is empty"). Round 373's set rule stands: the named card in a printing of this reward's sets, else a SUBSTITUTE from
     * those sets - the same rarity, exactly the same colors (colorless for colorless), the same card types (creature for
     * creature), then the types dropped - else deckCardFallbackGold. One [TFR-PrintGate] line per swap.
     */
    private Reward namedCardOrSubstitute(PaperCard named, boolean isForEnemy, boolean isNoSell, Random random) {
        // Round 1129: a payout that names a banned card pays a substitute (see namedBanVerdict).
        if (namedBanVerdict(named.getName(), isForEnemy, forge.adventure.util.CommanderCards.restricted()) == NamedBan.SUBSTITUTE)
            return bannedCardSubstitute(named, isNoSell, random);
        PaperCard gated = CardUtil.remapToEditionListStrict(named, this.editions, random);
        if (gated != null) {
            // Round 1104 (upstream #13079): the player's Excluded Sets - another allowed print (the same set first), else
            // the substitute below, whose pool already leaves excluded prints out. The reward screen says so.
            PaperCard allowed = CardUtil.allowedPrint(gated);
            if (allowed != gated)
                rewardChangedByExclusions = true;
            if (allowed != null)
                return new Reward(allowed, isNoSell);
        }
        RewardData like = substituteSpec(named.getRarity(), named.getRules().getColor(),
                named.getRules().getType().getCoreTypes(), this.editions);
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                if (like.cardTypes == null)
                    break;
                like.cardTypes = null; // the types dropped: any card of that rarity and those colors
            }
            for (PaperCard sub : CardUtil.generateCards(getAllCards(), like, 1, random)) {
                if (sub == null)
                    continue;
                System.out.println("[TFR-PrintGate] " + named.getName() + " has no printing in this place's sets ("
                        + this.editions.length + ") - " + sub.getName() + " (" + sub.getEdition() + ", "
                        + named.getRarity().getLongName() + ", same colors" + (pass == 0 ? ", same type" : "")
                        + ") instead");
                return new Reward(sub, isNoSell);
            }
        }
        int gold = Math.max(1, Config.instance().getTuningData().deckCardFallbackGold);
        System.out.println("[TFR-PrintGate] " + named.getName() + " has no printing in this place's sets ("
                + this.editions.length + ") and nothing of its rarity and colors is printed there either - " + gold
                + " gold instead");
        return Reward.cardFallbackGold(gold);
    }

    /** Round 699's substitute: a card of this rarity, exactly these colors (colorless for colorless) and these card
     *  types, from {@code editions} (null: the whole reward pool). Shared by the print gate and the ban (round 1129). */
    static RewardData substituteSpec(forge.card.CardRarity rarity, forge.card.ColorSet colors,
            Iterable<forge.card.CardType.CoreType> coreTypes, String[] editions) {
        RewardData like = new RewardData();
        like.type = "card";
        like.count = 1;
        like.probability = 1;
        like.editions = editions;
        like.rarity = new String[]{rarity.getLongName()};
        if (colors.isColorless()) {
            like.colorType = "Colorless";
        } else {
            List<String> names = new ArrayList<>();
            for (byte c : forge.card.MagicColor.WUBRG)
                if (colors.hasAnyColor(c))
                    names.add(forge.card.MagicColor.toLongString(c));
            like.colors = names.toArray(new String[0]);
            like.matchAllColors = true;
        }
        List<String> types = new ArrayList<>();
        if (coreTypes != null)
            for (forge.card.CardType.CoreType t : coreTypes)
                types.add(t.name());
        like.cardTypes = types.isEmpty() ? null : types.toArray(new String[0]);
        return like;
    }

    // ---------------------------------------------------------------------------------------------------------------
    // Round 1129 (gnomedoom's Discord screenshot, 2026-12-05: Gaea's Cradle from Garruk's boss win; the user: "Yes, fix
    // in code"). The ban list (restrictedCards, with the Commander-only cards) kept banned cards out of every random
    // pool since 2026-08-22, out of sourceDeck rewards, boosters, enemy-deck loot and ante (round 775) - but a reward
    // that NAMED a banned card (cardName, a cardNames pool, a cardUnion entry's cardName) paid it as written: Garruk's
    // Cradle, Jodah's Black Lotus, the Power on Emrakul, Meloku, Karona and the Moxen lords. Now a named banned card in a
    // PAYOUT becomes a substitute - the same rarity, colors and card types from the reward's sets, else
    // deckCardFallbackGold - with one [TFR-RestrictedCards] line per swap.
    //   Not a payout: deck building (generateAllCards passes isForEnemy = true; round 387 keeps a boss's Sol Ring in its
    // deck on purpose), and the two places a player takes a named card on purpose, which run inside
    // honoringBannedNamedCards: a shop's stock (the High Roller's Club sells the Power Nine for its price) and a
    // dialog's pick-one choice (the Warden's five keys for "a mox of my choice"). Cards a player already owns are never
    // touched.
    // ---------------------------------------------------------------------------------------------------------------

    /** What a named card in a reward becomes. */
    public enum NamedBan {
        /** not banned, or deck building: the card as named */
        AS_NAMED,
        /** banned, but taken on purpose (a shop, a chosen reward): the card as named */
        HONORED,
        /** banned, in a payout: a substitute */
        SUBSTITUTE
    }

    private static final ThreadLocal<String> honorScope = new ThreadLocal<>();
    private static final ThreadLocal<Set<String>> honoredNames = new ThreadLocal<>();

    /** The verdict for one named card. {@code isForEnemy} is true only for deck building. Inside
     *  {@link #honoringBannedNamedCards} a banned name is HONORED and noted for that scope's one log line. */
    public static NamedBan namedBanVerdict(String cardName, boolean isForEnemy, Set<String> banned) {
        if (isForEnemy || cardName == null || banned == null || !banned.contains(cardName))
            return NamedBan.AS_NAMED;
        if (honorScope.get() != null) {
            Set<String> names = honoredNames.get();
            if (names != null)
                names.add(cardName);
            return NamedBan.HONORED;
        }
        return NamedBan.SUBSTITUTE;
    }

    /** The place a banned named card is honored right now ("shop PowerNine"), or null in an ordinary payout. */
    public static String honorScope() {
        return honorScope.get();
    }

    /** Runs {@code body} with banned named cards paid as written - a shop's stock or a chosen reward - and logs once,
     *  at the end, which banned cards it let through. Nests; the outer scope is back afterwards, a throw included. */
    public static <T> T honoringBannedNamedCards(String where, java.util.function.Supplier<T> body) {
        String outer = honorScope.get();
        Set<String> outerNames = honoredNames.get();
        Set<String> names = new TreeSet<>();
        honorScope.set(where);
        honoredNames.set(names);
        try {
            return body.get();
        } finally {
            if (outer == null) {
                honorScope.remove();
                honoredNames.remove();
            } else {
                honorScope.set(outer);
                honoredNames.set(outerNames);
            }
            if (!names.isEmpty())
                System.out.println("[TFR-RestrictedCards] " + where + ": " + names.size() + " banned named card(s) offered"
                        + " as written, by design (" + String.join(", ", names) + ")");
        }
    }

    /** A shop's stock: every entry generated as a shop always has, with its named banned cards honored (round 1129). */
    public static Array<Reward> generateShopStock(Iterable<RewardData> rewards, String shopName) {
        return honoringBannedNamedCards("shop " + shopName, () -> {
            Array<Reward> ret = new Array<>();
            if (rewards != null)
                for (RewardData rdata : rewards)
                    ret.addAll(rdata.generate(false, false));
            return ret;
        });
    }

    /** The rarity a banned card's substitute takes: the printed one when it is a regular rarity, else the first regular
     *  rarity among its other prints (a promo's "Special"), else Rare. */
    public static forge.card.CardRarity substituteRarity(forge.card.CardRarity printed, Iterable<forge.card.CardRarity> otherPrints) {
        if (isRegularRarity(printed))
            return printed;
        if (otherPrints != null)
            for (forge.card.CardRarity r : otherPrints)
                if (isRegularRarity(r))
                    return r;
        return forge.card.CardRarity.Rare;
    }

    private static boolean isRegularRarity(forge.card.CardRarity r) {
        return r == forge.card.CardRarity.Common || r == forge.card.CardRarity.Uncommon
                || r == forge.card.CardRarity.Rare || r == forge.card.CardRarity.MythicRare;
    }

    /** A banned named card in a payout: a card like it from this reward's sets (the ban list never reaches the pool it
     *  draws from), the card types dropped if none, else deckCardFallbackGold. One [TFR-RestrictedCards] line. */
    private Reward bannedCardSubstitute(PaperCard named, boolean isNoSell, Random random) {
        forge.card.CardRarity printed = named.getRarity();
        forge.card.CardRarity rarity = printed;
        if (!isRegularRarity(printed)) {
            List<forge.card.CardRarity> others = new ArrayList<>();
            for (PaperCard print : StaticData.instance().getCommonCards().getAllCards(named.getName()))
                if (print != null)
                    others.add(print.getRarity());
            rarity = substituteRarity(printed, others);
        }
        String where = CardUtil.rewardPayoutName();
        String what = "[TFR-RestrictedCards] " + (where != null ? where + ": " : "") + "named reward " + named.getName()
                + " (" + named.getEdition() + ") is banned";
        String from = this.editions == null || this.editions.length == 0 ? "the reward pool"
                : "this reward's " + this.editions.length + " set(s)";
        RewardData like = substituteSpec(rarity, named.getRules().getColor(), named.getRules().getType().getCoreTypes(),
                this.editions);
        for (int pass = 0; pass < 2; pass++) {
            if (pass == 1) {
                if (like.cardTypes == null)
                    break;
                like.cardTypes = null;
            }
            for (PaperCard sub : CardUtil.generateCards(getAllCards(), like, 1, random)) {
                if (sub == null)
                    continue;
                System.out.println(what + " - " + sub.getName() + " (" + sub.getEdition() + ", " + rarity.getLongName()
                        + ", same colors" + (pass == 0 ? ", same type" : "") + ", from " + from + ") instead");
                return new Reward(sub, isNoSell);
            }
        }
        int gold = Math.max(1, Config.instance().getTuningData().deckCardFallbackGold);
        System.out.println(what + " - nothing of its rarity and colors in " + from + ", " + gold + " gold instead");
        return Reward.cardFallbackGold(gold);
    }

    public boolean givesOnlyExcludedCards() {
        if (!Config.instance().appliesUserExclusions())
            return false;
        if (editions != null && editions.length > 0) {
            return Arrays.stream(editions).allMatch(Config.instance().getExcludedEditionCodes()::contains);
        }
        if (sourceDeck != null && !sourceDeck.isEmpty())
            return CardUtil.withAllowedPrints(CardUtil.getDeck(sourceDeck, false, false, "", false, false).getAllCardsInASinglePool().toFlatList()).isEmpty();
        return false;
    }

    /** True when the player's exclusions leave out some of the cards this reward would give. */
    public boolean losesExcludedCards() {
        if (!Config.instance().appliesUserExclusions())
            return false;
        // a named card's change is recorded as the stock is generated
        if (cardName != null && !cardName.isEmpty())
            return false;
        if (cardUnion != null && Arrays.stream(cardUnion).anyMatch(RewardData::losesExcludedCards))
            return true;
        if (editions != null && editions.length > 0) {
            return Arrays.stream(editions).anyMatch(code -> Config.instance().getExcludedEditionCodes().contains(code)
                    || Config.instance().getPartlyExcludedEditionCodes().contains(code));
        }
        if (sourceDeck != null && !sourceDeck.isEmpty()) {
            List<PaperCard> cards = CardUtil.getDeck(sourceDeck, false, false, "", false, false).getAllCardsInASinglePool().toFlatList();
            return CardUtil.withAllowedPrints(cards).size() < cards.size();
        }
        return false;
    }

    public Array<Reward> generate(boolean isForEnemy, boolean useSeedlessRandom) {
        return generate(isForEnemy, null, useSeedlessRandom);
    }

    public Array<Reward> generate(boolean isForEnemy, boolean useSeedlessRandom, boolean isNoSell) {
        return generate(isForEnemy, null, useSeedlessRandom, isNoSell);
    }

    public Array<Reward> generate(boolean isForEnemy, Iterable<PaperCard> cards, boolean useSeedlessRandom){
        return generate(isForEnemy, cards, useSeedlessRandom, false);
    }

    public Array<Reward> generate(boolean isForEnemy, Iterable<PaperCard> cards, boolean useSeedlessRandom, boolean isNoSell) {
        if (raceEditions) {
            // Round 178: resolve the player's race editions now, on a copy, and generate from that. No race
            // entry (a stock plane) = the plain pool, the fail-open contract every edition restriction here keeps.
            RewardData resolved = new RewardData(this);
            resolved.raceEditions = false;
            java.util.Set<String> codes = forge.adventure.util.EditionProgression.raceEditionCodes(Current.player());
            if (!codes.isEmpty())
                resolved.editions = codes.toArray(new String[0]);
            System.out.println("[TFR-RaceReward] " + type + " x" + count + " from the race's editions " + codes);
            return resolved.generate(isForEnemy, cards, useSeedlessRandom, isNoSell);
        }
        Array<Reward> rewards = rollRewards(isForEnemy, cards, useSeedlessRandom, isNoSell);
        // a pack is opened later, away from the dungeon or enemy that gave it, so it carries the lift with it
        if (!isForEnemy && Config.instance().liftsExclusionsLocally()) {
            for (Reward reward : rewards)
                reward.tagDeck(IGNORES_EXCLUDED_SETS_TAG); // round 1104: a deferred pack (round 773) stays unbuilt
        }
        return rewards;
    }

    private Array<Reward> rollRewards(boolean isForEnemy, Iterable<PaperCard> cards, boolean useSeedlessRandom, boolean isNoSell) {
        boolean allCardVariants = Config.instance().getSettingData().useAllCardVariants;
        Random rewardRandom = useSeedlessRandom ? new Random() : WorldSave.getCurrentSave().getWorld().getRandom();
        //Keep using same generation method for shop rewards, but fully randomize loot drops by not using the instance pre-seeded by the map

        Array<Reward> ret=new Array<>();

        if (probability == 0 || rewardRandom.nextFloat() <= probability) {
            if(type == null || type.isEmpty())
                type="randomCard";
            int maxCount = Math.round(addMaxCount * Current.player().getDifficulty().rewardMaxFactor);
            int addedCount = (maxCount > 0 ? rewardRandom.nextInt(maxCount) : 0);

            switch(type) {
                case "Union":
                    HashSet<PaperCard> pool = new HashSet<>();
                    for (RewardData r : cardUnion) {
                        if (r.cardName != null && !r.cardName.isEmpty() ) {
                            PaperCard pc;
                            if (allCardVariants) {
                                CardDb.CardRequest req = CardDb.CardRequest.fromString(r.cardName);
                                pc = (req.edition != null)
                                    ? CardUtil.getCardByNameAndEdition(req.cardName, req.edition)
                                    : CardUtil.getCardByName(req.cardName);
                            } else {
                                pc = StaticData.instance().getCommonCards().getCard(r.cardName);
                            }
                            if (pc != null)
                                pool.add(pc);
                        } else if (r.sourceDeck != null && !r.sourceDeck.isEmpty() ) {
                            pool.addAll(filterRestrictedCards(CardUtil.withAllowedPrints( // round 1104: Excluded Sets
                                    CardUtil.getDeck(r.sourceDeck, false, false, "", false, false).getAllCardsInASinglePool().toFlatList()),
                                    r.sourceDeck));
                        } else {
                            pool.addAll(CardUtil.getPredicateResult(cardPool(false), r));
                        }
                    }
                    ArrayList<PaperCard> finalPool = new ArrayList<>(pool);
                    // Round 1129: only a cardUnion entry's cardName can put a banned card in this pool (the sourceDeck
                    // and predicate entries draw from filtered pools); in a payout a pick of one pays a substitute.
                    Set<String> banned = forge.adventure.util.CommanderCards.restricted();

                    if (finalPool.size() > 0){
                        // Shop dedup (2026-08-15, same opt-in flag/pattern as CardUtil.
                        // generateCards() - see uniqueCards' own field comment): unique names,
                        // shuffle-then-take-front, graceful cap at the pool's unique-name count.
                        if (uniqueCards) {
                            Collections.shuffle(finalPool, rewardRandom);
                            Set<String> takenNames = new HashSet<>();
                            int added = 0;
                            for (PaperCard cardTemplate : finalPool) {
                                if (added >= count)
                                    break;
                                if (cardTemplate == null || !takenNames.add(cardTemplate.getCardName()))
                                    continue;
                                if (namedBanVerdict(cardTemplate.getName(), isForEnemy, banned) == NamedBan.SUBSTITUTE) {
                                    ret.add(bannedCardSubstitute(cardTemplate, isNoSell, rewardRandom)); // round 1129
                                    added++;
                                    continue;
                                }
                                PaperCard finished = finishUnionCard(cardTemplate, allCardVariants, rewardRandom);
                                if (finished == null)
                                    continue; // round 1104: the player's Excluded Sets leave no print of it
                                ret.add(new Reward(finished, isNoSell));
                                added++;
                            }
                        } else {
                            for (int i = 0; i < count; i++) {
                                PaperCard cardTemplate = finalPool.get(rewardRandom.nextInt(finalPool.size()));
                                if (cardTemplate != null
                                        && namedBanVerdict(cardTemplate.getName(), isForEnemy, banned) == NamedBan.SUBSTITUTE) {
                                    ret.add(bannedCardSubstitute(cardTemplate, isNoSell, rewardRandom)); // round 1129
                                    continue;
                                }
                                PaperCard finished = cardTemplate == null ? null : finishUnionCard(cardTemplate, allCardVariants, rewardRandom);
                                if (finished != null)
                                    ret.add(new Reward(finished, isNoSell));
                            }
                        }
                    }
                    break;
                case "card":
                case "randomCard":
                    // Round 141: draw `count` distinct names from the pool, shuffled with the same
                    // rewardRandom the itemNames pool uses so a reroll of the same seed is stable,
                    // and capped at the pool size so a short list cannot repeat a card.
                    if (cardNames != null && cardNames.length > 0 && (cardName == null || cardName.isEmpty())) {
                        List<String> shuffledCards = new ArrayList<>(Arrays.asList(cardNames));
                        Collections.shuffle(shuffledCards, rewardRandom);
                        int picks = Math.min(count + addedCount, shuffledCards.size());
                        for (int i = 0; i < picks; i++) {
                            PaperCard card = StaticData.instance().getCommonCards().getCard(shuffledCards.get(i));
                            if (card != null) {
                                ret.add(namedCardOrSubstitute(card, isForEnemy, isNoSell, rewardRandom)); // rounds 373, 699, 1129
                            } else {
                                System.err.println("Missing card: " + shuffledCards.get(i));
                            }
                        }
                        break;
                    }
                    if (cardName != null && !cardName.isEmpty()) {
                        // Named-card rewards get the same printing remap as random picks
                        // (2026-08-15, printing-leak audit: this branch never consulted
                        // this.editions at all, so a named card at an edition-restricted shop
                        // always rendered its latest/random printing).
                        if (allCardVariants) {
                            CardDb.CardRequest request = CardDb.CardRequest.fromString(cardName);
                            PaperCard card = (request.edition != null)
                                ? CardUtil.getCardByNameAndEdition(request.cardName, request.edition)
                                : CardUtil.getCardByName(request.cardName);
                            if (card != null) {
                                for (int i = 0; i < count + addedCount; i++) {
                                    PaperCard finalCard = CardUtil.getCardByNameAndEdition(request.cardName, card.getEdition());
                                    if (finalCard != null)
                                        ret.add(namedCardOrSubstitute(finalCard, isForEnemy, isNoSell, rewardRandom)); // rounds 373, 699, 1129
                                }
                            }
                        } else {
                            for (int i = 0; i < count + addedCount; i++) {
                                PaperCard card = StaticData.instance().getCommonCards().getCard(cardName);
                                if (card != null) {
                                    ret.add(namedCardOrSubstitute(card, isForEnemy, isNoSell, rewardRandom)); // rounds 373, 699, 1129
                                } else
                                    System.err.println("Missing card: " + cardName);
                            }
                        }
                    } else if (sourceDeck != null && !sourceDeck.isEmpty()) {
                        List<PaperCard> sourcePool = filterRestrictedCards(
                                CardUtil.getDeck(sourceDeck, false, false, "", false, false).getAllCardsInASinglePool().toFlatList(),
                                sourceDeck);
                        for( PaperCard card : CardUtil.generateCards(sourcePool, this, count+addedCount, rewardRandom)) {
                            if (card != null)
                                ret.add(new Reward(card, isNoSell));
                        }
                    } else {
                        for (PaperCard card : CardUtil.generateCards(cardPool(isForEnemy),this, count + addedCount, rewardRandom)) {
                            if (card != null)
                                ret.add(new Reward(card, isNoSell));
                        }
                    }
                    break;
                case "item":
                    // Weighted rarity mix (user spec 2026-08-12, Armory): itemRarity="Weighted"
                    // rolls EACH slot's rarity independently (Common 60% / Uncommon 30% /
                    // Rare 8% / Mythic 2%) rather than resolving the whole reward to one fixed
                    // rarity - replaces the old rank-threshold shop-tier gate entirely, so a
                    // Mythic can appear in stock from the player's very first Armory visit.
                    if ("Weighted".equals(itemRarity)) {
                        Set<String> alreadyPicked = new HashSet<>();
                        int slots = count + addedCount;
                        for (int i = 0; i < slots; i++) {
                            // Venue/week table first (2026-08-31); null means no table applies
                            // and the historical flat odds below stand.
                            String rolledRarity = forge.adventure.util.ArmoryRarity.roll(rewardRandom, armoryRarityVenue);
                            if (rolledRarity == null)
                                rolledRarity = rollWeightedItemRarity(rewardRandom);
                            List<String> rarityPool = new ArrayList<>(ItemListData.getItemNamesByRarity(rolledRarity));
                            rarityPool.removeAll(alreadyPicked); // same no-duplicate-within-one-roll guarantee as below
                            if (rarityPool.isEmpty())
                                continue; // this rarity's pool exhausted this roll - skip, don't dupe or crash
                            String itemName = rarityPool.get(rewardRandom.nextInt(rarityPool.size()));
                            alreadyPicked.add(itemName);
                            ItemData itemData = ItemListData.getItem(itemName);
                            if (itemData != null)
                                ret.add(new Reward(itemData));
                            else
                                System.err.println("Missing item: " + itemName);
                        }
                        break;
                    }
                    // itemRarity expands to the full catalog-by-rarity pool when no explicit
                    // list is given (see the field's own comment). Resolved here at generate
                    // time so the pool tracks the live, filter-table-aware catalog.
                    String[] resolvedNames = itemNames;
                    if (resolvedNames == null && itemRarity != null && !itemRarity.isEmpty()) {
                        java.util.List<String> byRarity = ItemListData.getItemNamesByRarity(itemRarity);
                        if (!byRarity.isEmpty())
                            resolvedNames = byRarity.toArray(new String[0]);
                    }
                    if(resolvedNames!=null) {
                        // No-duplicates-within-one-roll (2026-08-11, round 8 - user report:
                        // "There should never be 2 of the same item for sale"). The old loop
                        // picked count+addedCount times independently at random, so the same name
                        // could (and visibly did) come up twice in one shop's inventory. Shuffling
                        // a copy of the pool once and taking the front is still deterministic
                        // under the same rewardRandom seed as before (shop stock stays stable
                        // across re-renders/same-week visits), but never repeats a name within
                        // this roll - and gracefully caps at the pool's own size if a smaller
                        // pool (e.g. a 2-item pool) is asked for more than it can uniquely provide.
                        List<String> shuffledNames = new ArrayList<>(Arrays.asList(resolvedNames));
                        Collections.shuffle(shuffledNames, rewardRandom);
                        int uniqueCount = Math.min(count + addedCount, shuffledNames.size());
                        for (int i = 0; i < uniqueCount; i++) {
                            String itemName = shuffledNames.get(i);
                            ItemData itemData = ItemListData.getItem(itemName);
                            if (itemData == null)
                                System.err.println("Missing item: " + itemName);
                            else if (Current.player().canObtainItem(itemData))
                                ret.add(new Reward(itemData));
                        }
                    } else if (itemName != null && !itemName.isEmpty()) {
                        for (int i = 0; i < count + addedCount; i++) {
                            ItemData itemData = ItemListData.getItem(itemName);
                            if (itemData == null)
                                System.err.println("Missing item: " + itemName);
                            else if (Current.player().canObtainItem(itemData))
                                ret.add(new Reward(itemData));
                        }
                    }
                    break;
                case "cardPackShop": {
                    if (colors == null) {
                        CardEdition.Collection editions = FModel.getMagicDb().getEditions();
                        Predicate<CardEdition> filter = CardEdition.Predicates.CAN_MAKE_BOOSTER;
                        List<CardEdition> allEditions = new ArrayList<>();
                        StreamUtil.stream(editions)
                            .filter(filter)
                            .filter(CardEdition::hasBoosterTemplate)
                            .forEach(allEditions::add);
                        ConfigData configData = Config.instance().getConfigData();

                        if (this.editions != null && this.editions.length > 0) {
                            Set<String> allowed = new HashSet<>(Arrays.asList(this.editions));
                            allEditions.removeIf(q -> !allowed.contains(q.getCode()));
                            // a shop's own list skips the plane's restrictions, but not the player's
                            if (Config.instance().appliesUserExclusions()) {
                                Set<String> excluded = Config.instance().getExcludedEditionCodes();
                                allEditions.removeIf(q -> excluded.contains(q.getCode()));
                            }
                        } else {
                            for (String restricted : configData.restrictedEditions) {
                                allEditions.removeIf(q -> q.getCode().equals(restricted));
                            }
                            endDate = endDate == 0 ? 9999 : endDate;
                            allEditions.removeIf(q -> q.getDate().getYear()+1900 < startDate || q.getDate().getYear()+1900 > endDate);
                        }
                        // this.editions can come from a plane's curated unlockedEditions/starterEditions
                        // list (EditionProgression), which isn't validated against CAN_MAKE_BOOSTER -
                        // e.g. Jumpstart-family editions are valid for regular card rewards but have no
                        // "Draft" booster template, so they never appear in allEditions above. If every
                        // allowed edition falls into that gap, skip rather than nextInt(0)-crash.
                        if (!allEditions.isEmpty()) {
                            // TFR round 773 (follow-up): the set is still drawn here from the world RNG (same draw, same
                            // set); only the pack's contents - unseeded MyRandom - wait for the shop screen. A set's
                            // first pack in a session loads its print sheets: 772 ms in New Avalon's booster shop.
                            for (int i = 0; i < count + addedCount; i++) {
                                final String packSet = allEditions.get(rewardRandom.nextInt(allEditions.size())).getCode();
                                ret.add(Reward.deferredPack(() -> {
                                    long started = System.nanoTime();
                                    forge.deck.Deck pack = AdventureEventController.instance().generateBooster(packSet);
                                    System.out.println("[TFR-Perf] " + packSet + " booster pack built when first shown: "
                                            + (System.nanoTime() - started) / 1000000 + " ms");
                                    return pack;
                                }));
                            }
                            System.out.println("[TFR-Perf] " + (count + addedCount)
                                    + " booster pack(s) of drawn sets left unbuilt until first shown");
                        } else {
                            System.err.println("No booster-capable edition available for cardPackShop reward (editions=" + Arrays.toString(this.editions) + ")");
                        }
                    } else {
                        // Edition-restriction fix (2026-08-13) - this branch previously ignored
                        // this.editions entirely, unconditionally bypassing Progressive Set
                        // Unlocks for every colored-booster shop. See
                        // AdventureEventController.generateBoosterByColor(String, String[]).
                        // TFR round 773 (follow-up): each pack is built when the shop screen first shows it, not at
                        // town load - a colored pack's contents come from the unseeded MyRandom, so no seeded roll
                        // moves. New Avalon's booster shop (4 white packs, 4 any-color) was 1264 ms of its 1886 ms entry.
                        final String packColor = colors[0];
                        final String[] packEditions = this.editions == null ? null : this.editions.clone();
                        for (int i = 0; i < count + addedCount; i++) {
                            ret.add(Reward.deferredPack(() -> {
                                long started = System.nanoTime();
                                forge.deck.Deck pack = AdventureEventController.instance().generateBoosterByColor(packColor, packEditions);
                                System.out.println("[TFR-Perf] " + packColor + " booster pack built when first shown: "
                                        + (System.nanoTime() - started) / 1000000 + " ms");
                                return pack;
                            }));
                        }
                        System.out.println("[TFR-Perf] " + (count + addedCount) + " " + packColor
                                + " booster pack(s) left unbuilt until first shown");
                    }
                    break;
                }
                case "landSketchbookShop":
                    Array<ItemData> sketchbookItems = ItemListData.getSketchBooks();
                    for (int i = sketchbookItems.size - 1; i >= 0; i--) {
                        if (!Current.player().canObtainItem(sketchbookItems.get(i)))
                            sketchbookItems.removeIndex(i);
                    }
                    for (int i = 0; i < count + addedCount && sketchbookItems.size > 0; i++) {
                        int index = rewardRandom.nextInt(sketchbookItems.size);
                        ItemData item = sketchbookItems.get(index);
                        if (item != null) {
                            ret.add(new Reward(item));
                            // Avoid offering the same unique sketchbook twice in one shop stock
                            if (item.unique)
                                sketchbookItems.removeIndex(index);
                        }
                    }
                    break;
                case "cardPack":
                    if (cardPack!=null) {
                        if (isNoSell) {
                            cardPack.getTags().add("noSell");
                        }
                        ret.add(new Reward(cardPack, isNoSell));
                    }
                    break;
                case "deck": {
                    Deck deck = loadRewardDeck();
                    if (deck != null) {
                        if (CardUtil.keepAllowedPrints(deck))
                            rewardChangedByExclusions = true;
                        deck.getTags().add(Reward.DECK_TAG);
                        ret.add(new Reward(deck, isNoSell, cost));
                    }
                    break;
                }
                case "deckCard": {
                    if (cards == null)
                        return ret;
                    // Round 204 (user: "exempt the Land entry from bonusDeckCard"). A dedicated land
                    // reward - the Bear's `deckCard count 1 rarity ["rare"] cardTypes ["Land"]` - asks for
                    // ONE land deliberately. bonusDeckCards() is added to every entry's count, so a player
                    // carrying +1-card items turned that single land into three; with the Bear's other two
                    // entries drawing from the same land-heavy pool the whole payout came out as lands
                    // (Gingerbread Cabin, Murmuring Bosk, Snow-Covered Forest, a plain Forest - round 203's
                    // log review). Those items exist to hand over more SPELLS, so an entry asking for
                    // nothing but lands keeps the count its author wrote.
                    int cardBonus = Current.player().bonusDeckCards();
                    if (cardBonus > 0 && isLandOnlyReward()) {
                        System.out.println("[TFR-DeckLoot] land-only reward keeps its count of "
                                + (count + addedCount) + " - the +" + cardBonus
                                + " reward-card bonus does not apply to a lands-only drop");
                        cardBonus = 0;
                    }
                    // Round 206 (user: "make bonusDeckCards per payout, not per entry"). Claimed
                    // AFTER the lands-only check above, so a land entry does not swallow the bonus
                    // on its way past - it falls through to the first entry that can use it.
                    cardBonus = CardUtil.claimRewardCardBonus(cardBonus);
                    if (cardBonus > 0)
                        System.out.println("[TFR-DeckLoot] +" + cardBonus
                                + " reward-card bonus applied to this payout's " + type + " x" + count
                                + " entry (once per payout, not once per entry)");
                    int wanted = count + addedCount + cardBonus;
                    // Round 203 (user: "relax the rarity filter when the deck can't satisfy it. If it still
                    // fails, Let's give 50g per failed card"). Two stages, because the pool this draws from is
                    // the ENEMY'S OWN DECK and there are two separate ways it comes up empty - the reward's
                    // rarity not matching what the deck is built out of, and the deck's editions not being
                    // unlocked for this colour yet. Relaxing the rarity fixes the first and is measured to
                    // leave almost nothing behind; gold covers whatever the second still swallows.
                    RewardData source = CardUtil.relaxRarityForThinDeck(cards, this, wanted);
                    int paid = 0;
                    for (PaperCard card : CardUtil.generateCards(cards, source, wanted, rewardRandom)) {
                        if (card != null) {
                            ret.add(new Reward(card, isNoSell));
                            paid++;
                        }
                    }
                    // Whatever is still missing becomes gold. This also picks up cards dropped by round 202's
                    // rewardMaxCopiesPerName cap: one rule now covers every card the payout promised and could
                    // not legally hand over, rather than the cap quietly paying one card fewer.
                    int unpayable = wanted - paid;
                    int goldPerCard = Config.instance().getTuningData().deckCardFallbackGold;
                    if (unpayable > 0 && goldPerCard > 0) {
                        System.out.println("[TFR-DeckLoot] deck paid only " + paid + " of " + wanted
                                + " card(s) even after relaxing rarity - its editions are locked for this"
                                + " color; paying " + (unpayable * goldPerCard) + " gold instead ("
                                + unpayable + " x " + goldPerCard + ")");
                        ret.add(Reward.cardFallbackGold(unpayable * goldPerCard));
                    }
                    break;
                }
                case "gold":
                    ret.add(new Reward(count + addedCount));
                    break;
                case "life":
                    ret.add(new Reward(Reward.Type.Life, count + addedCount));
                    break;
                case "mana": //backwards compatibility for reward data
                case "shards":
                    ret.add(new Reward(shardsSubstituteType(rewardRandom), count + addedCount));
                    break;
                // Mod addition (The Forsaken Realms, 2026-08-10): Stone as a walkover-pickup
                // reward type, mirroring "shards" above - see Reward.Type.Stone.
                case "stone":
                    ret.add(new Reward(Reward.Type.Stone, count + addedCount));
                    break;
                // Mod addition (The Forsaken Realms, 2026-08-11): Wood as a walkover-pickup
                // reward type, mirroring "stone" above - see Reward.Type.Wood.
                case "wood":
                    ret.add(new Reward(Reward.Type.Wood, count + addedCount));
                    break;
            }
        }
        return ret;
    }

    // DISABLED for The Forsaken Realms 2026-08-30 (config.json resourceLootVarietyEnabled ->
    // false), user request: "When picking up Shards in Dungeons, I still sometimes get Wood or
    // Stone. This was the jimmy rig we had before we added those as their own resources. So
    // please restore all Shard pickups in dungeons as shards." Wood/Stone now have first-class
    // reward types, their own world spawns and their own loot tiles, so a shard pickup quietly
    // paying out something else is a leftover from before any of that existed. Code left intact
    // and still opt-in per plane - flipping the flag back on restores it with no code change.
    //
    // Resource loot variety (2026-08-11 user request, opt-in resourceLootVarietyEnabled - same
    // "must not affect Shandalar or any other stock plane" rule every mod feature follows):
    // "go through all Caves and replace 25% of Shards with Stone, and 25% of Shards in Forts with
    // Wood." Deliberately a per-pickup 25% ROLL rather than pre-selecting a fixed 25% of map
    // objects - converges to the same ~25% split over many pickups without needing to hand-edit
    // (or copy out of common/, which would break the plane-isolation rule) every cave/fort .tmx
    // file. "Cave" vs "Fort" is read from the CURRENT dungeon's own map path (mostRecentPOI, the
    // same context TerritoryControl.reThemedEnemyFor() already reads for enemy re-theming) since
    // that's the real cave/fort distinction in this game's content - the POI `type` field is not
    // reliable here (most Fort dungeons are type "dungeon", same as plenty of non-Fort dungeons).
    private static Reward.Type shardsSubstituteType(Random rewardRandom) {
        if (!Config.instance().getConfigData().resourceLootVarietyEnabled || rewardRandom.nextFloat() >= 0.25f)
            return Reward.Type.Shards;
        PointOfInterest current = AdventureQuestController.instance().mostRecentPOI;
        String mapPath = current == null || current.getData() == null ? null : current.getData().map;
        if (mapPath == null)
            return Reward.Type.Shards;
        if (mapPath.contains("/cave/"))
            return Reward.Type.Stone;
        if (mapPath.contains("/fort/"))
            return Reward.Type.Wood;
        return Reward.Type.Shards;
    }

    private Deck loadRewardDeck() {
        if (precon != null && !precon.isEmpty()) {
            PreconDeck found = QuestController.getPrecons().get(precon);
            if (found != null)
                return (Deck) found.getDeck().copyTo(found.getDeck().getName());
            System.err.println("Missing precon: " + precon);
        } else if (commanderPrecon != null && !commanderPrecon.isEmpty()) {
            Deck found = FModel.getDecks().getCommanderPrecons().get(commanderPrecon);
            if (found != null)
                return (Deck) found.copyTo(found.getName());
            System.err.println("Missing commander precon: " + commanderPrecon);
        } else if (sourceDeck != null && !sourceDeck.isEmpty()) {
            return CardUtil.getDeck(sourceDeck, false, false, "", false, false);
        }
        return null;
    }

    static public List<PaperCard> generateAllCards(Iterable<RewardData> dataList, boolean isForEnemy) {
        return rewardsToCards(generateAll(dataList, isForEnemy));
    }
    static public Iterable<Reward> generateAll(Iterable<RewardData> dataList, boolean isForEnemy) {
        Array<Reward> ret = new Array<Reward>();
        for (RewardData data : dataList)
            ret.addAll(data.generate(isForEnemy, false));
        return ret;
    }
    static public List<PaperCard> rewardsToCards(Iterable<Reward> dataList) {
        ArrayList<PaperCard> ret = new ArrayList<PaperCard>();

        boolean allCardVariants = Config.instance().getSettingData().useAllCardVariants;

        if (allCardVariants) {
            String basicLandEdition = "";
            for (Reward data : dataList) {
                PaperCard card = data.getCard();
                if (card.isVeryBasicLand()) {
                    // ensure that all basic lands share the same edition so the deck doesn't look odd
                    if (basicLandEdition.isEmpty()) {
                        basicLandEdition = card.getEdition();
                    }
                    ret.add(CardUtil.getCardByNameAndEdition(card.getName(), basicLandEdition));
                } else {
                    ret.add(card);
                }
            }
        } else {
            for (Reward data : dataList) {
                ret.add(data.getCard());
            }
        }
        return ret;
    }

    // Round 1104: upstream #13079's resolveNamedCard is not taken (TFR's named cards go through namedCardOrSubstitute,
    // rounds 373 and 699, which applies the player's Excluded Sets itself); its notice flag is.

    /** Has the next reward screen say that the player's exclusions changed some of its cards. */
    public static void noteRewardChanged() {
        rewardChangedByExclusions = true;
    }

    /** True once after the player's exclusions moved a card reward to another set or left it out. */
    public static boolean takeRewardChangedByExclusions() {
        boolean changed = rewardChangedByExclusions;
        rewardChangedByExclusions = false;
        return changed;
    }
}
