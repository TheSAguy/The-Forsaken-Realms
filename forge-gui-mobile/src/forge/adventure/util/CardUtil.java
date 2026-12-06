package forge.adventure.util;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Json;
import com.google.common.collect.Iterables;
import forge.StaticData;
import forge.adventure.data.ConfigData;
import forge.adventure.data.GeneratedDeckData;
import forge.adventure.data.GeneratedDeckTemplateData;
import forge.adventure.data.RewardData;
import forge.card.*;
import forge.card.DeckHints.Type;
import forge.card.mana.ManaCost;
import forge.card.mana.ManaCostShard;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.deck.DeckgenUtil;
import forge.deck.io.DeckSerializer;
import forge.game.GameFormat;
import forge.game.GameType;
import forge.item.BoosterPack;
import forge.item.PaperCard;
import forge.item.SealedTemplate;
import forge.item.generation.BoosterGenerator;
import forge.item.generation.IUnOpenedProduct;
import forge.item.generation.UnOpenedProduct;
import forge.model.CardBlock;
import forge.model.FModel;
import forge.util.Aggregates;
import forge.util.IterableUtil;
import forge.card.MagicColor;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.text.SimpleDateFormat;
import java.util.*;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static forge.adventure.data.RewardData.generateAllCards;

/**
 * Utility class to deck generation and card filtering
 */
public class CardUtil {
    private static final HashMap<String, Pattern> patternMap = new HashMap<>(256);
    private static final ArrayList<PaperCard> filteredCardList = new ArrayList<>(512);

    public static final class CardPredicate implements Predicate<PaperCard> {
        enum ColorType {
            Any,
            Colorless,
            MultiColor,
            MonoColor
        }

        private final List<CardRarity> rarities = new ArrayList<>();
        private final List<String> editions = new ArrayList<>();
        private final List<String> subType = new ArrayList<>();
        private final List<String> keyWords = new ArrayList<>();
        private final List<CardType.CoreType> type = new ArrayList<>();
        private final List<CardType.Supertype> superType = new ArrayList<>();
        private final List<Integer> manaCosts = new ArrayList<>();
        private final Pattern text;
        private final boolean matchAllSubTypes;
        private final boolean matchAllColors;
        private int colors;
        private final ColorType colorType;
        private final boolean shouldBeEqual;
        private final List<String> deckNeeds = new ArrayList<>();
        private final String minDate;
        private final static SimpleDateFormat formatter = new SimpleDateFormat("yyyy-MM-dd");

        private static Date parseDate(String date) {
            if (date.length() <= 7)
                date = date + "-01";
            try {
                return formatter.parse(date);
            } catch (Exception e) {
                return new Date();
            }
        }

        // TFR round 773: the printing walk below runs for every card a set-restricted pool scan does not take on its
        // own printing - about 30k cards per shop, 20-120 ms a shop, 5.5 s for the build menu's card counts. Its answer
        // depends only on the card's rules (the printings CardDb lists for them) and this predicate's edition and
        // rarity lists, so it is remembered per list pair: same answers, same pools, same order, same RNG draws.
        // Dropped whenever the card database grows (a lazily loaded card can add printings), and at most
        // PRINTING_MEMO_LISTS list pairs are kept (a town's sets, a few rarity mixes) so a long session stays small.
        private static final int PRINTING_MEMO_LISTS = 12;
        private static final Map<String, Map<CardRules, Boolean>> printingMemo = new LinkedHashMap<>(16, 0.75f, true);
        private static int printingMemoDbSize = -1;
        private Map<CardRules, Boolean> memo;

        private Map<CardRules, Boolean> printingMemoFor(int dbSize) {
            synchronized (printingMemo) {
                if (dbSize != printingMemoDbSize) {
                    printingMemo.clear();
                    printingMemoDbSize = dbSize;
                }
                Map<CardRules, Boolean> lists = printingMemo.computeIfAbsent(this.editions + "|" + this.rarities,
                        k -> new java.util.concurrent.ConcurrentHashMap<>());
                if (printingMemo.size() > PRINTING_MEMO_LISTS) {
                    Iterator<String> eldest = printingMemo.keySet().iterator();
                    eldest.next();
                    eldest.remove();
                }
                return lists;
            }
        }

        /** Does any printing of this card sit in the edition list with a rarity the list allows? (round 151's rule) */
        private boolean anyPrintingAllowed(final PaperCard card) {
            // Round 1120 (gnomedoom's freeze after a win): the database size is read once per predicate - one pool scan -
            // not once per card. Since the 1.31 engine (upstream's Excluded Sets), CardDb.getAllCards() copies every print
            // (about 75k) whenever the player excludes the Funny tag, so reading its size per card made a 32k-card scan
            // copy the database 32k times: 227 s on the render thread for one reward entry. A predicate lives for one
            // scan, so the memo still drops when the database grows between scans.
            if (memo == null)
                memo = printingMemoFor(FModel.getMagicDb().getCommonCards().getAllCards().size());
            CardRules rules = card.getRules();
            Boolean known = rules == null ? null : memo.get(rules);
            if (known != null)
                return known;
            boolean found = false;
            for (PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards(card)) {
                if (!this.editions.contains(c.getEdition()))
                    continue;
                if (!this.rarities.isEmpty() && !this.rarities.contains(c.getRarity()))
                    continue;
                found = true;
                break;
            }
            if (rules != null)
                memo.put(rules, found);
            return found;
        }

        @Override
        public boolean test(final PaperCard card) {
            // ROUND 151 BUG FIX (user playtest: a no-rares Constructed starter deck contained four
            // Narcomoeba). Rarity travels with the PRINTING, and a card whose pool entry is a
            // Common can be remapped afterwards to an in-list printing that is Rare - Narcomoeba is
            // Common in SLZ, Uncommon in FUT/MMA/RVR and RARE in GRN, and GRN is a Viashino set.
            // Testing the two filters independently therefore let a rare in through the side door.
            // When editions are constrained the two must be satisfied by ONE printing, because that
            // is the printing the player will actually receive.
            if (this.editions.isEmpty()) {
                // Unchanged: with no edition restriction nothing remaps, so the card's own printing
                // is the one that matters.
                if (!this.rarities.isEmpty() && !this.rarities.contains(card.getRarity()))
                    return !this.shouldBeEqual;
            } else {
                boolean found = this.editions.contains(card.getEdition())
                        && (this.rarities.isEmpty() || this.rarities.contains(card.getRarity()));
                if (!found)
                    found = anyPrintingAllowed(card);
                if (!found)
                    return !this.shouldBeEqual;
            }
            if (!this.minDate.isEmpty()) {
                boolean found = false;
                List<PaperCard> allPrintings = FModel.getMagicDb().getCommonCards().getAllCards(card);
                List<CardEdition> cardEditionList = new ArrayList<>();

                Date d = parseDate(this.minDate);

                for (CardEdition e : FModel.getMagicDb().getEditions()) {
                    if (e.getDate().before(d))
                        continue;
                    cardEditionList.add(e);
                }

                for (PaperCard c : allPrintings) {
                    for (CardEdition e : cardEditionList) {
                        if (e.getCode().equals(c.getEdition())) {
                            found = true;
                            break;
                        }
                    }
                }
                if (!found)
                    return !this.shouldBeEqual;
            }
            if (!this.manaCosts.isEmpty() && !this.manaCosts.contains(card.getRules().getManaCost().getCMC()))
                return !this.shouldBeEqual;
            if (this.text != null && !this.text.matcher(card.getRules().getOracleText()).find())
                return !this.shouldBeEqual;

            if (this.matchAllColors) {
                if (!card.getRules().getColor().hasAllColors(this.colors)) {
                    return !this.shouldBeEqual;
                }
            }

            if (this.colors != MagicColor.ALL_COLORS) {
                if (!card.getRules().getColor().hasNoColorsExcept(this.colors)
                        || (this.colors != MagicColor.COLORLESS && card.getRules().getColor().isColorless()))
                    return !this.shouldBeEqual;
            }
            if (colorType != ColorType.Any) {
                switch (colorType) {
                    case Colorless:
                        if (!card.getRules().getColor().isColorless())
                            return !this.shouldBeEqual;
                        break;
                    case MonoColor:
                        if (!card.getRules().getColor().isMonoColor())
                            return !this.shouldBeEqual;
                        break;
                    case MultiColor:
                        if (!card.getRules().getColor().isMulticolor())
                            return !this.shouldBeEqual;
                        break;
                }
            }
            if (!this.type.isEmpty()) {
                boolean found = false;
                for (CardType.CoreType type : card.getRules().getType().getCoreTypes()) {
                    if (this.type.contains(type)) {
                        found = true;
                        break;
                    }
                }
                if (!found)
                    return !this.shouldBeEqual;
            }
            if (!this.superType.isEmpty()) {
                boolean found = false;
                for (CardType.Supertype type : card.getRules().getType().getSupertypes()) {
                    if (this.superType.contains(type)) {
                        found = true;
                        break;
                    }
                }
                if (!found)
                    return !this.shouldBeEqual;
            }
            if (this.matchAllSubTypes) {
                if (!this.subType.isEmpty()) {
                    if (this.subType.size() != Iterables.size(card.getRules().getType().getSubtypes()))
                        return !this.shouldBeEqual;
                    for (String subtype : card.getRules().getType().getSubtypes()) {
                        if (!this.subType.contains(subtype)) {
                            return !this.shouldBeEqual;
                        }
                    }
                }
            } else {
                if (!this.subType.isEmpty()) {
                    boolean found = false;
                    for (String subtype : card.getRules().getType().getSubtypes()) {
                        if (this.subType.contains(subtype)) {
                            found = true;
                            break;
                        }
                    }
                    if (!found)
                        return !this.shouldBeEqual;
                }
            }

            if (!this.keyWords.isEmpty()) {
                boolean found = false;
                for (String keyWord : this.keyWords) {
                    if (card.getRules().hasKeyword(keyWord)) {
                        found = true;
                        break;
                    }
                }
                if (!found)
                    return !this.shouldBeEqual;
            }

            if (!this.deckNeeds.isEmpty()) {
                boolean found = false;
                int needsSize = this.deckNeeds.size();
                for (int i = 0; i < needsSize; i++) {
                    String need = this.deckNeeds.get(i);
                    if (need == null) continue;

                    int dollarIdx = need.indexOf('$');
                    if (dollarIdx == -1 || dollarIdx == 0 || dollarIdx == need.length() - 1) {
                        continue;
                    }

                    String part0 = need.substring(0, dollarIdx);
                    String part1 = need.substring(dollarIdx + 1);

                    DeckHints.Type t = DeckHints.Type.valueOf(part0.toUpperCase());

                    DeckHints hints = card.getRules().getAiHints().getDeckHints();
                    if (hints != null && hints.contains(t, part1)) {
                        found = true;
                        break;
                    }
                }
                if (!found)
                    return !this.shouldBeEqual;
            }

            return this.shouldBeEqual;
        }

        /** The allowed printing that meets the rarity and edition filters, preferring the given one, or null if none does. */
        private PaperCard getPrinting(final PaperCard card) {
            PaperCard allowed = allowedPrint(card);
            if (allowed != null && matchesPrinting(allowed))
                return allowed;
            if (this.editions.isEmpty())
                return null;
            for (PaperCard c : FModel.getMagicDb().getCommonCards().getAllCards(card)) {
                if (matchesPrinting(c) && isAllowedPrint(c))
                    return c;
            }
            return null;
        }

        private boolean matchesPrinting(final PaperCard card) {
            return (this.rarities.isEmpty() || this.rarities.contains(card.getRarity()))
                    && (this.editions.isEmpty() || this.editions.contains(card.getEdition()));
        }

        private Pattern getPattern(RewardData type) {
            if (type.cardText == null || type.cardText.isEmpty())
                return null;

            Pattern cachedPattern = patternMap.get(type.cardText);
            if (cachedPattern != null) {
                return cachedPattern;
            }

            try {
                Pattern compiled = Pattern.compile(type.cardText, Pattern.CASE_INSENSITIVE);
                patternMap.put(type.cardText, compiled);
                return compiled;
            } catch (Exception e) {
                System.err.println("[" + type.cardName + "|" + type.itemName + "]\n" + e);
                return null;
            }
        }

        public CardPredicate(final RewardData type, final boolean wantEqual) {
            this.matchAllSubTypes = type.matchAllSubTypes;
            this.matchAllColors = type.matchAllColors;
            this.shouldBeEqual = wantEqual;
            for (int i = 0; type.manaCosts != null && i < type.manaCosts.length; i++)
                manaCosts.add(type.manaCosts[i]);
            text = getPattern(type);
            if (type.colors == null || type.colors.length == 0) {
                this.colors = MagicColor.ALL_COLORS;
            } else {
                this.colors = 0;
                for (String color : type.colors) {
                    if ("colorID".equals(color))
                        colors |= Current.player().getColorIdentity().getColor();
                    else if ("startingColor".equals(color))
                        colors |= startingColorMask();
                    else
                        colors |= MagicColor.fromName(color.toLowerCase());
                }
            }
            if (type.keyWords != null && type.keyWords.length != 0) {
                keyWords.addAll(Arrays.asList(type.keyWords));
            }
            if (type.rarity != null) {
                for (String rarity : type.rarity) {
                    rarities.add(CardRarity.smartValueOf(rarity));
                }
            }

            if (type.subTypes != null && type.subTypes.length != 0) {
                subType.addAll(Arrays.asList(type.subTypes));
            }
            if (type.editions != null && type.editions.length != 0) {
                editions.addAll(Arrays.asList(type.editions));
            }
            if (type.superTypes != null) {
                for (String string : type.superTypes)
                    superType.add(CardType.Supertype.getEnum(string));
            }
            if (type.cardTypes != null) {
                for (String string : type.cardTypes)
                    this.type.add(CardType.CoreType.getEnum(string));
            }
            if (type.colorType != null && !type.colorType.isEmpty()) {
                this.colorType = ColorType.valueOf(type.colorType);
            } else {
                this.colorType = ColorType.Any;
            }
            if (type.deckNeeds != null && type.deckNeeds.length != 0) {
                deckNeeds.addAll(Arrays.asList(type.deckNeeds));
            }
            if (type.minDate != null && !type.minDate.isEmpty()) {
                this.minDate = type.minDate;
            } else {
                this.minDate = "";
            }
        }

        /**
         * Round 183 (user, on the camp's hidden rare: "the card you get in the spawn dungeon should match the
         * player's color he started with"). The color PICKED at New Game, not {@code getColorIdentity()}: that one
         * is derived from the starter DECK, and this plane's constructed starters are guild pairs, so a White pick
         * reports Azorius and the reward could hand out a blue card. Falls back to the deck identity when there is
         * no pick to read - a save from before the field existed, or Chaos/Precon/Custom, which have none - so a
         * "startingColor" reward degrades to the old behavior rather than to colorless nothing.
         */
        private static int startingColorMask() {
            String id = Current.player().getStartingColorId();
            String name = id == null || id.isEmpty() ? null : switch (Character.toUpperCase(id.charAt(0))) {
                case 'W' -> "white";
                case 'U' -> "blue";
                case 'B' -> "black";
                case 'R' -> "red";
                case 'G' -> "green";
                default -> null;
            };
            if (name == null)
                return Current.player().getColorIdentity().getColor();
            return MagicColor.fromName(name);
        }
    }

    public static List<PaperCard> getPredicateResult(Iterable<PaperCard> cards, final RewardData data) {
        List<PaperCard> result = new ArrayList<>();
        CardPredicate pre = new CardPredicate(data, true);

        for (final PaperCard item : cards) {
            if (!pre.test(item))
                continue;
            // TFR round 1104: with the player's Excluded Sets, getPrinting is null for a card whose only prints in the
            // reward's editions are excluded (upstream #13079). Left out here, not added as null: TFR's callers count
            // names from this list (round 693's shop stock, round 203's deckCard coverage, the card budget) and
            // round 1104's agent check threw an NPE entering a town with Universes Beyond excluded.
            PaperCard printing = pre.getPrinting(item);
            if (printing != null)
                result.add(printing);
        }
        return result;
    }

    // ---- Round 203: a deck that cannot satisfy its own reward's rarity ------------------------
    // A "deckCard" reward draws from the ENEMY'S OWN DECK, then keeps only cards with a printing that
    // satisfies the edition restriction AND the reward's rarity TOGETHER (see CardPredicate.test). Two
    // independent things then collide: a deck built out of rares carrying an entry that asks for commons,
    // and a deck whose editions the player's colour shard has not unlocked. Measured across all 1513
    // enemies that have both a deck and a deckCard entry, as the EXPECTED number of distinct payable
    // names (dev-tools/deckcard_loot_coverage.py):
    //
    //     filter                    expect 0 payable      under 2
    //     Common/Uncommon                 4.5%             7.1%
    //     Rare/Mythic Rare               12.7%            21.2%   <- the commonest entry type, 1357 of them
    //     all rarities (control)          0.0%            ~0.5%
    //
    // The rarity filter is the whole problem: remove it and essentially every deck can pay something. So
    // when the strict pool cannot even produce `count` DISTINCT names, the entry is regenerated without the
    // rarity constraint. The relaxed pool is a strict superset (the predicate is the same minus one test),
    // so nothing legal is lost, and the relaxation swings both ways by itself - a deck of rares asked for a
    // common now pays a rare, a deck of commons asked for a rare now pays a common.
    //
    // Deliberately scoped to the deckCard path (RewardData's "deckCard" branch is the only caller). The
    // "card"/"randomCard" types draw from the whole global pool where the rarity is a real design lever and
    // a thin pool is not a thing that happens.
    //
    // Returns the ORIGINAL data whenever relaxing would change nothing, so finishCandidate() keeps using the
    // rarity when it picks which printing to hand over.
    public static RewardData relaxRarityForThinDeck(Iterable<PaperCard> cards, RewardData data, int count) {
        if (cards == null || data == null || count <= 0 || data.rarity == null || data.rarity.length == 0)
            return data;
        int strict = distinctNameCount(getPredicateResult(cards, data));
        if (strict >= count)
            return data;                            // the deck can already cover the request
        RewardData relaxed = new RewardData(data);
        relaxed.rarity = null;
        int widened = distinctNameCount(getPredicateResult(cards, relaxed));
        if (widened <= strict)
            return data;                            // nothing to gain - the edition gate is what bites
        System.out.println("[TFR-DeckLoot] rarity " + Arrays.toString(data.rarity) + " leaves only " + strict
                + " distinct name(s) in this deck for a reward asking for " + count
                + "; relaxing the rarity filter widens it to " + widened);
        return relaxed;
    }

    /** Distinct CARD NAMES in a pool - a deck-derived pool legitimately holds 4-ofs, and what matters
     *  everywhere here is how many different cards it could possibly pay. */
    private static int distinctNameCount(List<PaperCard> pool) {
        Set<String> names = new HashSet<>();
        for (PaperCard card : pool) {
            if (card != null)
                names.add(card.getCardName());
        }
        return names.size();
    }

    // ---- Payout-scoped duplicate suppression (round 192) --------------------------------------
    // One reward payout is assembled from SEVERAL RewardData entries, each generating its cards in
    // its own generateCards() call - so a dedup set local to that call cannot see what the previous
    // entry already handed over. Rather than thread a set through four generate() overloads and
    // three call sites, a payout is SCOPED: whoever builds a whole payout opens one, and every
    // generateCards() inside it shares the set.
    //
    // Null when no payout is open, which is the normal state for shops, boosters and anything else
    // that generates cards outside a payout - those keep per-call behaviour exactly as before.
    private static java.util.Map<String, Integer> payoutTakenNames = null;   // name -> copies paid this payout

    // Round 206 (user: "Let's make bonusDeckCards per payout, not per entry"). The player's
    // +1-reward-card items were added to EVERY deckCard entry's count, and a typical enemy carries
    // three of them - so one +1 item was really +3 cards and a +2 item +6. That multiplication is
    // what made round 204's five-land Bear payout visible. Scoped exactly like the dedup set above,
    // because it is the same question: what does ONE payout get?
    private static boolean payoutCardBonusClaimed = false;

    /** Open a payout: every generateCards() until {@link #endRewardPayout()} shares one dedup set.
     *  ALWAYS pair with endRewardPayout() in a finally - a leaked scope would silently dedup
     *  unrelated later draws against a stale set. */
    public static void beginRewardPayout() {
        beginRewardPayout(null);
    }

    /** Round 1129: the same, naming who pays (the beaten enemy), for log lines such as a banned card's swap. */
    public static void beginRewardPayout(String payer) {
        payoutTakenNames = new java.util.HashMap<>();
        payoutCardBonusClaimed = false;
        payoutName = payer;
    }

    /** Close the payout opened by {@link #beginRewardPayout()}. */
    public static void endRewardPayout() {
        payoutTakenNames = null;
        payoutCardBonusClaimed = false;
        payoutName = null;
    }

    private static String payoutName = null;

    /** Who pays the open payout, or null outside one (round 1129). */
    public static String rewardPayoutName() {
        return payoutName;
    }

    /** The player's +N reward-card bonus, granted ONCE per payout: this returns {@code bonus} to
     *  the first reward entry that asks and 0 to every entry after it.
     *
     *  Outside a payout scope it always returns the full bonus - a shop or booster draw is a single
     *  generate() call, so per-call and per-payout are the same thing there and behaviour is
     *  unchanged. Note the caller asks only AFTER deciding the entry is eligible (round 204's
     *  lands-only entries never ask), so the bonus falls through to the first entry that can
     *  actually use it rather than being swallowed by one that would have ignored it. */
    public static int claimRewardCardBonus(int bonus) {
        if (bonus <= 0)
            return 0;
        if (payoutTakenNames == null)
            return bonus;               // no payout open - a single draw, unchanged
        if (payoutCardBonusClaimed)
            return 0;
        payoutCardBonusClaimed = true;
        return bonus;
    }

    public static List<PaperCard> generateCards(Iterable<PaperCard> cards, final RewardData data, final int count,
            Random r) {
        final List<PaperCard> result = new ArrayList<>();
        List<PaperCard> pool = getPredicateResult(cards, data);
        if (pool.isEmpty())
            return result;
        if (data.uniqueCards) {
            // Shop dedup (2026-08-15, screenshot audit: one shop showed 8/8 slots all the same
            // card once the edition restriction shrank its legal pool to a single name; others
            // showed birthday-paradox 2-of-8 repeats). Shuffle-a-copy-then-take-the-front, the
            // exact pattern the ITEM reward path already established (RewardData's shuffledNames
            // dedup) - gracefully caps at the pool's own unique-name count, so a sparse legal
            // pool now shows FEWER cards instead of duplicates (sparse/empty shops under a tight
            // edition restriction are explicitly intended per user). Name-keyed, not
            // object-keyed - a sourceDeck-fed pool legitimately contains 4-ofs. OPT-IN via
            // RewardData.uniqueCards (stamped only by EditionProgression.restrictToEditions()'s
            // shop clones) - this method is shared with deck generation, which needs repeats and
            // full counts.
            List<PaperCard> shuffled = new ArrayList<>(pool);
            java.util.Collections.shuffle(shuffled, r);
            java.util.Set<String> takenNames = new java.util.HashSet<>();
            for (PaperCard candidate : shuffled) {
                if (result.size() >= count)
                    break;
                if (candidate == null || !takenNames.add(candidate.getCardName()))
                    continue;
                PaperCard finished = finishCandidate(candidate, data, r);
                if (finished != null) // round 1104: Excluded Sets
                    result.add(finished);
            }
        } else if (data.maxCopies > 0) {
            // ROUND 151 BUG FIX (user playtest: "Deck must not contain more than 4 copies of the
            // card Air Marshal" - an ILLEGAL generated deck). Picking with replacement from a small
            // pool happily returns the same name five times. Opt-in per reward, because shops and
            // monster loot legitimately want unbounded repeats; only deck generation sets it.
            java.util.Map<String, Integer> taken = new java.util.HashMap<>();
            int attempts = 0;
            int attemptCap = Math.max(64, count * 20);
            while (result.size() < count && attempts++ < attemptCap) {
                PaperCard candidate = pool.get(r.nextInt(pool.size()));
                if (candidate == null)
                    continue;
                PaperCard finished = finishCandidate(candidate, data, r);
                if (finished == null)
                    continue;
                if (taken.getOrDefault(finished.getCardName(), 0) >= data.maxCopies)
                    continue;
                taken.merge(finished.getCardName(), 1, Integer::sum);
                result.add(finished);
            }
            // ROUND 184 BUG FIX (user playtest: SEVEN Kolaghan Stormsingers in a Red Pool starter). This used to
            // fill any shortfall with UNBOUNDED repeats - "a short deck is the worse of the two failures" - which
            // re-created the exact illegality maxCopies exists to prevent: Forge itself refuses a deck holding more
            // than four of a card, and round 151 added the cap for that complaint. The judgement was backwards. A
            // short bucket is recoverable (Config.racedStarterDeck() rebuilds on a widened edition list when the
            // deck lands under minDeckSize, and a legal 57-card deck beats an illegal 59-card one either way); an
            // illegal deck is not.
            //
            // First, take everything the pool can still legally give: the random loop above stops on its attempt
            // cap, which with a two-name pool leaves room unused. Sweep the pool in shuffled passes, one copy per
            // name per pass, up to the cap.
            for (int pass = 0; pass < data.maxCopies && result.size() < count; pass++) {
                List<PaperCard> sweep = new ArrayList<>(pool);
                java.util.Collections.shuffle(sweep, r);
                for (PaperCard candidate : sweep) {
                    if (result.size() >= count)
                        break;
                    if (candidate == null)
                        continue;
                    PaperCard finished = finishCandidate(candidate, data, r);
                    if (finished == null || taken.getOrDefault(finished.getCardName(), 0) >= data.maxCopies)
                        continue;
                    taken.merge(finished.getCardName(), 1, Integer::sum);
                    result.add(finished);
                }
            }
            if (result.size() < count)
                System.out.println("[TFR-DeckGen] bucket wanted " + count + " card(s) but its legal pool holds only "
                        + taken.size() + " distinct name(s) - filled " + result.size() + " at most "
                        + data.maxCopies + " copies each (the deck comes up short rather than illegal)");
        } else {
            // ROUND 185 (user, after a duel paid out FOUR Oblivion Rings and another three Angels of
            // Light: "It's okay to sometimes get duplicate reward cards, but 4 seems extreme. Is there
            // a way we can at least lower duplicate probability?"). This drew with replacement, so a
            // pool narrowed by the winner's colour sets could return the same name every time.
            //
            // Deliberately NOT the uniqueCards dedup: the user wants duplicates rarer, not banned -
            // a duplicate is still a legitimate, occasionally welcome drop. So each pick that repeats
            // a name already in this reward gets another draw, up to rewardDuplicateRerolls attempts,
            // and whatever the last draw gives is kept. One reroll squares the duplicate chance
            // (a 1-in-3 pool repeat becomes 1-in-9), two cubes it, and a pool holding only one legal
            // name still pays out rather than coming up empty.
            // ROUND 192: the set below used to be LOCAL to this call, and that was the hole. A duel's
            // payout is built one RewardData entry at a time (EnemySprite.getRewards() loops
            // `rdata.generate(...)`), and enemies carry up to FOUR separate "deckCard" entries - so
            // each entry started a fresh dedup set and could re-draw a name the previous entry had
            // just paid out. The +1 card-reward items multiply it, since bonusDeckCards() is added
            // to EVERY entry's count. User, with a screenshot of six copies of one card out of one
            // duel: "I won a duel and got 6 duplicate cards......" - round 185 only ever promised
            // fewer repeats WITHIN a single entry, which is not what a player sees.
            //
            // payoutTakenNames, while a payout is open, is shared across every entry of that payout.
            // ROUND 202: rerolling cannot help a pool that holds ONE legal name, and the log proved
            // that is what happens. User, with a screenshot of five Befouls from one duel; the
            // round-192 diagnostic said exactly why:
            //   "kept a duplicate of Befoul ... legal pool holds 1 distinct name(s)"
            // Ratfolk Scavenger's deck is entirely CHK/BOK, the player's unlocked black editions
            // include neither, and Befoul is the only card in it with a reprint in one of them
            // (CHK -> 7ED). The dedup worked perfectly against a pool of one - the payout was simply
            // asking for five cards that did not exist.
            //
            // So there is now a HARD CAP on copies of one name in a payout. When the cap bites the
            // reward pays FEWER cards rather than the same card again: a thin pool should not be
            // able to hand over five of anything. 0 or negative disables the cap entirely.
            // ROUND 220 (post-v1.10 review): neither the rerolls nor the cap apply to a reward that
            // PINS its cards. Both exist to tame a random draw from a thin pool; an entry that names
            // its card and asks for several has already chosen the repeats, and the cap was silently
            // rewriting four authored payouts to 2 each: Gitrog Bog's five chests of 12 basic lands,
            // Three Tree City's 20 Hare Apparent (a card that reads "any number"), Chicken's 3 Zodiac
            // Rooster and Kiora's 4 Kiora's Follower - every one logged as "pool exhausted". Basic
            // lands are exempt from the cap on the same logic even in a random draw: a lands-only
            // pool exists to pay lands in quantity.
            boolean pinnedNames = (data.cardName != null && !data.cardName.isEmpty())
                    || (data.cardNames != null && data.cardNames.length > 0);
            int rerolls = pinnedNames ? 0 : Math.max(0, Config.instance().getTuningData().rewardDuplicateRerolls);
            int maxCopies = pinnedNames ? 0 : Config.instance().getTuningData().rewardMaxCopiesPerName;
            java.util.Map<String, Integer> takenNames = payoutTakenNames != null ? payoutTakenNames : new java.util.HashMap<>();
            for (int i = 0; i < count; i++) {
                PaperCard candidate = null;
                boolean fresh = false;
                for (int attempt = 0; attempt <= rerolls; attempt++) {
                    candidate = pool.get(r.nextInt(pool.size()));
                    if (candidate == null || !takenNames.containsKey(candidate.getCardName())) {
                        fresh = true;
                        break; // a fresh name (or nothing to compare) - take it
                    }
                }
                if (candidate != null) {
                    String name = candidate.getCardName();
                    int already = takenNames.getOrDefault(name, 0);
                    // Round 224 (log review): isVeryBasicLand() is only the five plain basics, so a
                    // lands pool paid Swamps uncapped but stopped Snow-Covered Swamp at two and logged
                    // "pool exhausted" for it - the Basic supertype is the right test, snow included.
                    if (maxCopies > 0 && already >= maxCopies && !candidate.getRules().getType().isBasicLand()) {
                        long distinct = pool.stream().filter(java.util.Objects::nonNull)
                                .map(PaperCard::getCardName).distinct().count();
                        System.out.println("[TFR-RewardDup] pool exhausted - " + name + " already paid "
                                + already + " time(s) (cap " + maxCopies + ") and the legal pool holds only "
                                + distinct + " distinct name(s); paying one card fewer instead of another copy");
                        continue;
                    }
                    if (!fresh && !pinnedNames) {
                        // Every draw repeated. Usually the legal pool is genuinely tiny, so log its
                        // distinct-name count: it is the difference between "working as intended
                        // against a 2-name pool" and "the dedup is not reaching this path".
                        long distinct = pool.stream().filter(java.util.Objects::nonNull)
                                .map(PaperCard::getCardName).distinct().count();
                        System.out.println("[TFR-RewardDup] kept a duplicate of " + name
                                + " after " + (rerolls + 1) + " draw(s) - legal pool holds " + distinct
                                + " distinct name(s), " + takenNames.size() + " name(s) already paid out here");
                    }
                    takenNames.put(name, already + 1);
                    PaperCard finished = finishCandidate(candidate, data, r);
                    if (finished != null) // round 1104: null only when the player's Excluded Sets leave no print of it
                        result.add(finished);
                }
            }
        }
        return result;
    }

    /** Shared per-pick finishing: printing remap, then the all-card-variants art re-roll, then a
     *  SECOND remap (2026-08-15, printing-leak root cause): with useAllCardVariants on,
     *  getCardByNameAndEdition() re-resolves the already-remapped card and its two fail-open
     *  fallbacks return a printing from ANY edition (getCardByName() ignores RewardData.editions
     *  entirely) - which silently undid the first remap and put SOI/DMR/VMA/ZNC printings of
     *  legal cards on shop shelves (user screenshots, 2026-08-15). Re-remapping the variant
     *  result guarantees the FINAL card is an in-list printing whenever one exists, regardless of
     *  which fallback fired. */
    private static PaperCard finishCandidate(PaperCard candidate, RewardData data, Random r) {
        candidate = remapToEditionList(candidate, data.editions, data.rarity, r);
        if (Config.instance().getSettingData().useAllCardVariants) {
            // Get a random variant, preserving edition when specified
            PaperCard variant = CardUtil.getCardByNameAndEdition(candidate.getCardName(), candidate.getEdition());
            // 10.28 merge (round 856): upstream keeps the candidate when the variant lookup returns another card
            if (variant != null && variant.getRules().equals(candidate.getRules()))
                candidate = remapToEditionList(variant, data.editions, data.rarity, r);
        }
        // LAST word on the printing, deliberately after the variant roll - for the same reason the
        // edition remap is re-applied to the variant result above: useAllCardVariants can pick a
        // fresh printing and silently undo an earlier decision.
        candidate = remapAwayFromRestrictedEditions(candidate, r);
        // Round 1104 (upstream #12388/#13079, the player's Excluded Sets): after every TFR remap, an excluded print is
        // swapped for an allowed one (the same set first), or the pick is dropped when the card has none.
        return allowedPrint(candidate);
    }

    /**
     * Swaps a printing from a RESTRICTED edition for an unrestricted printing of the same card
     * (user request 2026-08-30, prompted by Innistrad: Double Feature - "DBL" - whose cards are
     * genuinely printed in black-and-white and look wrong beside everything else).
     * <p>
     * Needed because restrictedEditions does NOT do this by itself. The main pool filter
     * (PaperCardPredicates.isObtainableNotRestricted) is CARD-level: it keeps a card if it has ANY
     * printing in an unrestricted edition, then lets it through as whatever printing the candidate
     * already was - the restricted one included. Since every DBL card is a reprint, that predicate
     * passes all of them and the black-and-white printing is served regardless. Only the BOOSTER
     * path treats restrictedEditions as edition-level (RewardData's allEditions removeIf), which
     * is why restricting DBL stops DBL packs but not DBL cards.
     * <p>
     * COSMETIC ONLY - no card is lost and no gameplay changes:
     * <ul>
     *   <li>Gameplay comes from CardRules, resolved from the card NAME, so every printing of a
     *       card plays identically; only edition/art/rarity-stamp differ.</li>
     *   <li>Fails OPEN, like remapToEditionList: a card existing ONLY in restricted editions keeps
     *       its original printing rather than being dropped.</li>
     *   <li>Rarity is per-printing and four things read it (ante buy-back floor, reward sort,
     *       SpellSmith input, reward-pool rarity filters), so a same-rarity printing is PREFERRED
     *       and any-rarity is only a fallback - this cannot silently reclassify a card's rarity
     *       while a matching printing exists.</li>
     * </ul>
     * Player-toggleable via SettingData.avoidRestrictedEditionArt, since it is purely taste.
     */
    public static PaperCard remapAwayFromRestrictedEditions(PaperCard candidate, Random r) {
        if (candidate == null || !Config.instance().getSettingData().avoidRestrictedEditionArt)
            return candidate;
        ConfigData configData = Config.instance().getConfigData();
        String[] restricted = configData == null ? null : configData.restrictedEditions;
        if (restricted == null || restricted.length == 0)
            return candidate;
        Set<String> restrictedSet = new HashSet<>(Arrays.asList(restricted));
        if (!restrictedSet.contains(candidate.getEdition()))
            return candidate; // already an acceptable printing - nothing to do

        List<PaperCard> sameRarity = new ArrayList<>();
        List<PaperCard> anyRarity = new ArrayList<>();
        for (PaperCard printing : FModel.getMagicDb().getCommonCards().getAllCards(candidate)) {
            if (restrictedSet.contains(printing.getEdition()))
                continue;
            anyRarity.add(printing);
            if (printing.getRarity() == candidate.getRarity())
                sameRarity.add(printing);
        }
        List<PaperCard> pool = !sameRarity.isEmpty() ? sameRarity : anyRarity;
        if (pool.isEmpty())
            return candidate; // only exists in restricted editions - keep it, never drop it
        PaperCard remapped = pool.get(r.nextInt(pool.size()));
        // Same per-(card, from, to) dedup as remapToEditionList - shop rewards regenerate from a
        // stable seed on every town re-entry, so an un-deduped line repeats endlessly and buries
        // every other [TFR-*] tag.
        String key = "restricted|" + candidate.getCardName() + "|" + candidate.getEdition() + "|" + remapped.getEdition();
        if (loggedRemaps.add(key)) {
            System.out.println("[TFR-PrintRemap] restricted art: " + candidate.getCardName() + ": "
                    + candidate.getEdition() + " -> " + remapped.getEdition()
                    + (sameRarity.isEmpty()
                        ? " (NO same-rarity printing; rarity " + candidate.getRarity() + " -> " + remapped.getRarity() + ")"
                        : " (same rarity)"));
        }
        return remapped;
    }

    /**
     * Progressive Set Unlocks printing fix (2026-08-13, screenshot audit finding): the candidate
     * pool is built from getUniqueCards() - one "preferred" (latest) printing per name - and
     * CardPredicate deliberately passes a card when ANY printing of its name is in the
     * RewardData.editions restriction. That's correct for the NAME pool, but the sold/granted
     * card then kept the pool candidate's own out-of-list printing (a VOW-restricted shop selling
     * the DBL reprint, an STX chest granting the PIP printing, etc.) - which also leaks foreign
     * edition codes into the player's collection/research bookkeeping (ResearchScene tallies by
     * exact edition code, so an out-of-list printing never credits the shard edition it stands
     * in for). This remaps the candidate to a printing actually inside the restriction list
     * before the variant roll. Gated on editionProgressionEnabled so stock planes (whose shop
     * data can also carry editions arrays) keep their long-standing latest-printing behavior
     * untouched. Fail-open: if no in-list printing exists (shouldn't happen - the predicate
     * guaranteed one), the candidate passes through unchanged.
     * <p>
     * [TFR-PrintRemap] logging is deduped per distinct (card, from-edition, to-edition) triple for
     * the life of the process (adversarial review 2026-08-13): shop rewards fully regenerate from
     * a stable per-shop seed on every ordinary town re-entry/restock/reroll (MapStage.loadMap()),
     * so an un-deduped log re-fired the SAME remap decision on every single visit - a session with
     * many town visits could emit thousands of lines, burying every other [TFR-*] tag this
     * project's diagnostic-logging standard depends on staying greppable. Deduping still logs
     * every distinct remap at least once.
     */
    private static final java.util.Set<String> loggedRemaps = java.util.concurrent.ConcurrentHashMap.newKeySet();

    public static PaperCard remapToEditionList(PaperCard candidate, String[] allowedEditions, Random r) {
        return remapToEditionList(candidate, allowedEditions, null, r);
    }

    /** Round 151: {@code allowedRarities} keeps the remap from swapping a legal printing for an
     *  in-list one at a rarity the caller excluded - see the predicate's own note about Narcomoeba.
     *  Null or empty means no rarity preference, which is every pre-151 caller. */
    public static PaperCard remapToEditionList(PaperCard candidate, String[] allowedEditions,
            String[] allowedRarities, Random r) {
        return remapToEditionList(candidate, allowedEditions, allowedRarities, r, false);
    }

    /**
     * Round 373 (the user: "shops ... should only sell the printed versions of the sets you've unlocked. So the little
     * symbol on the card needs to match"): the strict form - null when the card has NO printing in the list, where the
     * lenient form hands the card over in whatever printing it had. Named-card rewards (a shop or chest slot naming one
     * card) use it; the pool-driven paths never reach that case (their predicate only admits names printed in the list).
     * A list-less caller (quests, dialogs) is untouched either way.
     * <p>
     * Round 710: a basic land (the Basic supertype, snow included) is never gated - round 372 left basics out of the set
     * system, and round 699's substitute turned the land shops' Snow-Covered basics into whatever colorless common the
     * place printed (the user's Capitol, one set: Eventide Skulkins). It keeps the printing it had.
     */
    public static PaperCard remapToEditionListStrict(PaperCard candidate, String[] allowedEditions, Random r) {
        return remapToEditionList(candidate, allowedEditions, null, r, true);
    }

    private static PaperCard remapToEditionList(PaperCard candidate, String[] allowedEditions,
            String[] allowedRarities, Random r, boolean strict) {
        if (candidate == null || allowedEditions == null || allowedEditions.length == 0)
            return candidate;
        forge.adventure.world.World world = Current.world();
        if (world == null || !world.isEditionProgressionEnabled())
            return candidate;
        boolean rarityOk = allowedRarities == null || allowedRarities.length == 0;
        if (!rarityOk) {
            for (String rarity : allowedRarities) {
                if (candidate.getRarity() == CardRarity.smartValueOf(rarity)) {
                    rarityOk = true;
                    break;
                }
            }
        }
        // Round 160 (code review): an in-list printing is only "already right" if its rarity is
        // allowed too. Shifting Sky is Uncommon in PLS and Rare in 8ED - both Metathran sets - and
        // the pool hands over the LATEST printing, so this early return kept the 8ED Rare in a
        // "no rares" starter deck. A candidate at a barred rarity falls through to the remap,
        // which prefers an in-list printing at an allowed rarity and otherwise keeps what it had.
        for (String code : allowedEditions)
            if (candidate.getEdition().equals(code) && rarityOk)
                return candidate; // already an in-list printing at an allowed rarity
        List<PaperCard> printings = FModel.getMagicDb().getCommonCards().getAllCards(candidate);
        List<PaperCard> inList = new ArrayList<>();
        for (PaperCard p : printings) {
            for (String code : allowedEditions) {
                if (p.getEdition().equals(code)) {
                    inList.add(p);
                    break;
                }
            }
        }
        if (inList.isEmpty()) {
            if (!strict)
                return candidate;
            if (candidate.getRules().getType().isBasicLand()) { // round 710: basics stay outside the set gate
                if (loggedRemaps.add(candidate.getCardName() + "|basic"))
                    System.out.println("[TFR-PrintGate] " + candidate.getCardName() + " has no printing in this place's sets ("
                            + allowedEditions.length + ") - a basic land, offered as " + candidate.getEdition() + " (round 710)");
                return candidate;
            }
            if (loggedRemaps.add(candidate.getCardName() + "|gate"))
                System.out.println("[TFR-PrintGate] " + candidate.getCardName() + " has no printing in this place's sets ("
                        + allowedEditions.length + ") - the reward looks for a substitute (round 699)");
            return null;
        }
        if (allowedRarities != null && allowedRarities.length > 0) {
            List<PaperCard> rightRarity = new ArrayList<>();
            for (PaperCard p : inList) {
                for (String rarity : allowedRarities) {
                    if (p.getRarity() == CardRarity.smartValueOf(rarity)) {
                        rightRarity.add(p);
                        break;
                    }
                }
            }
            if (!rightRarity.isEmpty())
                inList = rightRarity;
        }
        PaperCard remapped = inList.get(r.nextInt(inList.size()));
        String key = candidate.getCardName() + "|" + candidate.getEdition() + "|" + remapped.getEdition();
        if (loggedRemaps.add(key)) {
            System.out.println("[TFR-PrintRemap] " + candidate.getCardName() + ": " + candidate.getEdition()
                    + " -> " + remapped.getEdition());
        }
        return remapped;
    }

    /** With all card variants in use, a random print of the card's edition, or the card itself if that print is not allowed. */
    public static PaperCard randomVariant(PaperCard card) {
        if (!Config.instance().getSettingData().useAllCardVariants)
            return card;
        PaperCard variant = getCardByNameAndEdition(card.getCardName(), card.getEdition());
        return variant.getRules().equals(card.getRules()) && isAllowedPrint(variant) ? variant : card;
    }

    private static AdventureReadPriceList.PriceData priceData;

    /**
     * Clear the cached price data. Call this when switching adventures/planes
     * so prices are reloaded from the new adventure's cardprices.txt.
     */
    public static void clearPriceCache() {
        priceData = null;
        AdventureReadPriceList.clearPriceDataInstance();
    }

    private static AdventureReadPriceList.PriceData getPriceData() {
        if (priceData == null) {
            priceData = AdventureReadPriceList.loadPrices();
        }
        return priceData;
    }

    /**
     * Returns the price mode for the current adventure's price list.
     * FORCED means custom prices are always active (toggle disabled).
     * OPTIONAL means the player controls it via the settings toggle.
     */
    public static AdventureReadPriceList.PriceMode getPriceMode() {
        return getPriceData().mode;
    }

    public static int getCardPrice(PaperCard card) {
        if (card == null)
            return 0;
        CardRarity effectiveRarity = card.getRarity();

        if (card.getRarity() == CardRarity.BasicLand
                && !card.isVeryBasicLand()
                && !MagicColor.Constant.SNOW_LANDS.contains(card.getName())
                && !card.getName().equals("Wastes")) {
            effectiveRarity = CardRarity.Common; // adjust for lands which are L rarity but are not basic lands
        }
        AdventureReadPriceList.PriceData data = getPriceData();
        boolean useCustomPrices = data.mode == AdventureReadPriceList.PriceMode.FORCED
                || Config.instance().getConfigData().usePriceListPrices;

        if (useCustomPrices) {
            Integer price = data.prices.get(card.getName());
            if (price != null) {
                return price;
            }
        }    
        return switch (effectiveRarity) {
            case BasicLand -> 5;
            case Common -> 50;
            case Uncommon -> 150;
            case Rare -> 300;
            case MythicRare -> 500;
            default -> 600;
        };
    }
    public static int getBoosterPrice(Deck booster) {
    	if (booster == null)
            return 0;
        if (booster.getTags().contains(Reward.DECK_TAG)) {
            int price = 0;
            for (PaperCard card : booster.getAllCardsInASinglePool(true, true).toFlatList())
                price += getCardPrice(card);
            return price;
        }
    	String editionCode = booster.getComment();
        AdventureReadPriceList.PriceData data = getPriceData();
        boolean useCustomPrices = data.mode == AdventureReadPriceList.PriceMode.FORCED
                || Config.instance().getConfigData().usePriceListPrices;

        if (useCustomPrices) {
            Integer price = data.prices.get(editionCode);
            if (price != null) {
                return price;
            }
        }
        return 1000;
     }
    
    public static int getRewardPrice(Reward reward) {
        PaperCard card = reward.getCard();
        Deck booster = reward.getDeck();

        if (card != null)
            return getCardPrice(card);
        if (reward.getItem() != null)
            return reward.getItem().cost;
        if (reward.getType() == Reward.Type.Life)
            return reward.getCount() * 500;
        if (reward.getType() == Reward.Type.Shards)
            return reward.getCount() * 500;
        if (reward.getType() == Reward.Type.Gold)
            return reward.getCount();
		if(reward.getType() == Reward.Type.CardPack)                // TODO: Heitor - Price by card count and type of boosterPack.
         return reward.getCost() > 0 ? reward.getCost() : getBoosterPrice(booster);
		
        return 1000;
    }

    public static Deck generateDeck(GeneratedDeckData data, CardEdition starterEdition, boolean discourageDuplicates) {
        // The single-edition flavour only ever narrowed which JUMPSTART PACKS were eligible; it has
        // never constrained a mainDeck/template reward filter, and round 149 deliberately did not
        // change that - passing restrictRewards=false keeps every existing caller byte-identical.
        return generateDeck(data,
                starterEdition != null ? Arrays.asList(starterEdition.getCode(), starterEdition.getCode2()) : null,
                discourageDuplicates, false);
    }

    /**
     * Round 149. {@code editionCodes} replaces the hard-coded jumpstart pool when supplied, and
     * with {@code restrictRewards} it ALSO stamps the mainDeck/template reward filters, so a
     * generated deck can be confined to a specific set of expansions - which is how the Constructed
     * starter decks are now built from the player's race editions.
     */
    public static Deck generateDeck(GeneratedDeckData data, List<String> requestedEditions,
            boolean discourageDuplicates, boolean restrictRewards) {
        boolean haveEditions = requestedEditions != null && !requestedEditions.isEmpty();
        List<String> editionCodes = haveEditions
                ? requestedEditions
                : Arrays.asList("JMP", "J22", "DMU", "BRO", "ONE", "MOM");
        List<String> rewardEditions = (restrictRewards && haveEditions) ? requestedEditions : null;
        Deck deck = new Deck(data.name);
        if (data.mainDeck != null) {
            deck.getOrCreate(DeckSection.Main)
                    .addAllFlat(generateAllCards(restrict(data.mainDeck, rewardEditions), true));
            if (data.sideBoard != null)
                deck.getOrCreate(DeckSection.Sideboard)
                        .addAllFlat(generateAllCards(restrict(data.sideBoard, rewardEditions), true));
            return deck;
        }
        if (data.jumpstartPacks != null) {
            deck.getOrCreate(DeckSection.Main);

            Map<String, List<PaperCard>> packCandidates = null;
            List<String> usedPackNames = new ArrayList<String>();

            for (int i = 0; i < data.jumpstartPacks.length; i++) {
                final byte targetColor = MagicColor.fromName(data.jumpstartPacks[i]);
                String targetName = switch (targetColor) {
                    case MagicColor.BLUE -> "Island";
                    case MagicColor.BLACK -> "Swamp";
                    case MagicColor.RED -> "Mountain";
                    case MagicColor.GREEN -> "Forest";
                    default -> "Plains";
                };

                packCandidates = new HashMap<>();
                for (SealedTemplate template : StaticData.instance().getSpecialBoosters()) {
                    if (!editionCodes.contains(template.getEdition().split("\\s", 2)[0]))
                        continue;
                    List<PaperCard> packContents = createRestrictedAwareBooster(template).get();
                    if (packContents.size() < 18 | packContents.size() > 25)
                        continue;
                    if (packContents.stream().filter(x -> x.getName().equals(targetName)).count() >= 3)
                        packCandidates.putIfAbsent(template.getEdition(), packContents);
                }
                List<PaperCard> selectedPack;
                if (discourageDuplicates) {
                    Map<String, List<PaperCard>> filteredPackCandidates = new HashMap<>();
                    for (java.util.Map.Entry<String, List<PaperCard>> entry : packCandidates.entrySet()) {
                        if (!usedPackNames.contains(entry.getKey())) {
                            // Deep copy so that packCandidates can be used if filtered ends up being empty
                            filteredPackCandidates.put(entry.getKey(), entry.getValue());
                        }
                    }
                    // Only re-use a pack if all possibilities have already been chosen
                    if (filteredPackCandidates.isEmpty())
                        filteredPackCandidates = packCandidates;
                    Object[] keys = filteredPackCandidates.keySet().toArray();

                    String keyName = (String) keys[Current.world().getRandom().nextInt(keys.length)];
                    usedPackNames.add(keyName);
                    selectedPack = filteredPackCandidates.remove(keyName);
                } else {
                    Object[] keys = packCandidates.keySet().toArray();
                    selectedPack = packCandidates.get((String) keys[Current.world().getRandom().nextInt(keys.length)]);
                }
                // If the packContents size above is below 20, add random cards
                int size = 20 - selectedPack.size();
                for (int c = 0; c < size; c++) {
                    selectedPack.add(Aggregates.random(selectedPack));
                }
                deck.getOrCreate(DeckSection.Main).addAllFlat(selectedPack);
            }
            return deck;
        }
        if (data.template != null) {
            float count = data.template.count;
            float lands = count * 0.4f;
            float spells = count - lands;
            List<RewardData> dataArray = generateRewards(data.template, spells * 0.5f, new int[] { 1, 2 });
            dataArray.addAll(generateRewards(data.template, spells * 0.3f, new int[] { 3, 4, 5 }));
            dataArray.addAll(generateRewards(data.template, spells * 0.2f, new int[] { 6, 7, 8 }));
            List<PaperCard> nonLand = generateAllCards(restrict(dataArray, rewardEditions), true);

            nonLand.addAll(fillWithLands(nonLand, data.template));
            deck.getOrCreate(DeckSection.Main).addAllFlat(nonLand);
        }
        return deck;
    }

    private static List<PaperCard> fillWithLands(List<PaperCard> nonLands, GeneratedDeckTemplateData template) {
        int red = 0, blue = 0, green = 0, white = 0, black = 0, colorless = 0;
        int cardCount = nonLands.size();
        List<PaperCard> cards = new ArrayList<>();
        boolean allCardVariants = Config.instance().getSettingData().useAllCardVariants;
        boolean useSnowLands = false;

        for (PaperCard nonLand : nonLands) {
            CardRules rules = nonLand.getRules();
            ManaCost manaCost = rules.getManaCost();

            red += manaCost.getShardCount(ManaCostShard.RED);
            green += manaCost.getShardCount(ManaCostShard.GREEN);
            white += manaCost.getShardCount(ManaCostShard.WHITE);
            blue += manaCost.getShardCount(ManaCostShard.BLUE);
            black += manaCost.getShardCount(ManaCostShard.BLACK);
            colorless += manaCost.getShardCount(ManaCostShard.COLORLESS);

            // Check for Snow lands requirement
            if (!useSnowLands) {
                if (manaCost.getShardCount(ManaCostShard.S) > 0) {
                    useSnowLands = true;
                    continue;
                }

                if (rules.getAiHints() != null && rules.getAiHints().getDeckHints() != null) {
                    useSnowLands = rules.getAiHints().getDeckHints().contains(Type.TYPE, "Snow");
                }
            }
        }

        float sumColoredCost = red + blue + green + white + black;
        int neededLands = template.count - cardCount;
        int neededDualLands = Math.round(neededLands * template.rares);
        int neededBase = neededLands - neededDualLands;
        String edition = "";

        if (allCardVariants) {
            PaperCard templateLand = CardUtil.getCardByName("Plains");
            edition = templateLand.getEdition();
        }

        if (sumColoredCost == 0) {
            cards.addAll(generateLands("Wastes", neededLands));
        } else {
            float sumTotalCost = sumColoredCost + colorless;

            int mountain = Math.round(neededBase * (red / sumTotalCost));
            int island = Math.round(neededBase * (blue / sumTotalCost));
            int forest = Math.round(neededBase * (green / sumTotalCost));
            int plains = Math.round(neededBase * (white / sumTotalCost));
            int swamp = Math.round(neededBase * (black / sumTotalCost));
            int wastes = Math.round(neededBase * (colorless / sumTotalCost));

            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Plains" : "Plains", plains, edition));
            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Island" : "Island", island, edition));
            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Forest" : "Forest", forest, edition));
            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Mountain" : "Mountain", mountain, edition));
            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Swamp" : "Swamp", swamp, edition));
            cards.addAll(generateLands(useSnowLands ? "Snow-Covered Wastes" : "Wastes", wastes, edition));

            List<String> landTypes = new ArrayList<>();
            if (mountain > 0)
                landTypes.add("Mountain");
            if (island > 0)
                landTypes.add("Island");
            if (plains > 0)
                landTypes.add("Plains");
            if (swamp > 0)
                landTypes.add("Swamp");
            if (forest > 0)
                landTypes.add("Forest");

            cards.addAll(generateDualLands(landTypes, neededDualLands));
        }

        return cards;
    }

    private static Collection<PaperCard> generateDualLands(List<String> landName, int count) {
        ArrayList<RewardData> rewards = new ArrayList<>();
        RewardData base = new RewardData();
        rewards.add(base);
        base.cardTypes = new String[] { "Land" };
        base.count = count;
        base.matchAllSubTypes = true;
        if (landName.size() == 1) {
            base.subTypes = new String[] { landName.get(0) };
        } else if (landName.size() == 2) {
            base.subTypes = new String[] { landName.get(0), landName.get(1) };
        } else if (landName.size() == 3) {
            RewardData sub1 = new RewardData(base);
            RewardData sub2 = new RewardData(base);
            sub1.count /= 3;
            sub2.count /= 3;
            base.count -= sub1.count;
            base.count -= sub2.count;

            base.subTypes = new String[] { landName.get(0), landName.get(1) };
            sub1.subTypes = new String[] { landName.get(1), landName.get(2) };
            sub2.subTypes = new String[] { landName.get(0), landName.get(2) };
            rewards.addAll(Arrays.asList(sub1, sub2));
        } else if (landName.size() == 4) {
            RewardData sub1 = new RewardData(base);
            RewardData sub2 = new RewardData(base);
            RewardData sub3 = new RewardData(base);
            RewardData sub4 = new RewardData(base);
            sub1.count /= 5;
            sub2.count /= 5;
            sub3.count /= 5;
            sub4.count /= 5;
            base.count -= sub1.count;
            base.count -= sub2.count;
            base.count -= sub3.count;
            base.count -= sub4.count;

            base.subTypes = new String[] { landName.get(0), landName.get(1) };
            sub1.subTypes = new String[] { landName.get(0), landName.get(2) };
            sub2.subTypes = new String[] { landName.get(0), landName.get(3) };
            sub3.subTypes = new String[] { landName.get(1), landName.get(2) };
            sub4.subTypes = new String[] { landName.get(1), landName.get(3) };
            rewards.addAll(Arrays.asList(sub1, sub2, sub3, sub4));
        } else if (landName.size() == 5) {
            RewardData sub1 = new RewardData(base);
            RewardData sub2 = new RewardData(base);
            RewardData sub3 = new RewardData(base);
            RewardData sub4 = new RewardData(base);
            RewardData sub5 = new RewardData(base);
            RewardData sub6 = new RewardData(base);
            RewardData sub7 = new RewardData(base);
            RewardData sub8 = new RewardData(base);
            RewardData sub9 = new RewardData(base);
            sub1.count /= 10;
            sub2.count /= 10;
            sub3.count /= 10;
            sub4.count /= 10;
            sub5.count /= 10;
            sub6.count /= 10;
            sub7.count /= 10;
            sub8.count /= 10;
            sub9.count /= 10;
            base.count -= sub1.count;
            base.count -= sub2.count;
            base.count -= sub3.count;
            base.count -= sub4.count;
            base.count -= sub5.count;
            base.count -= sub6.count;
            base.count -= sub7.count;
            base.count -= sub8.count;
            base.count -= sub9.count;

            base.subTypes = new String[] { landName.get(0), landName.get(1) };
            sub1.subTypes = new String[] { landName.get(0), landName.get(2) };
            sub2.subTypes = new String[] { landName.get(0), landName.get(3) };
            sub3.subTypes = new String[] { landName.get(0), landName.get(4) };
            sub4.subTypes = new String[] { landName.get(1), landName.get(2) };
            sub5.subTypes = new String[] { landName.get(1), landName.get(3) };
            sub6.subTypes = new String[] { landName.get(1), landName.get(4) };
            sub7.subTypes = new String[] { landName.get(2), landName.get(3) };
            sub8.subTypes = new String[] { landName.get(2), landName.get(4) };
            sub9.subTypes = new String[] { landName.get(3), landName.get(4) };
            rewards.addAll(Arrays.asList(sub1, sub2, sub3, sub4, sub5, sub6, sub7, sub8, sub9));
        }

        return new ArrayList<>(generateAllCards(rewards, true));
    }

    private static Collection<PaperCard> generateLands(String landName, int count) {
        return generateLands(landName, count, "");
    }

    private static Collection<PaperCard> generateLands(String landName, int count, String edition) {
        boolean allCardVariants = Config.instance().getSettingData().useAllCardVariants;
        Collection<PaperCard> ret = new ArrayList<>();

        if (allCardVariants) {
            if (edition.isEmpty()) {
                PaperCard templateLand = getCardByName(landName);
                edition = templateLand.getEdition();
            }
            for (int i = 0; i < count; i++) {
                ret.add(getCardByNameAndEdition(landName, edition));
            }
        } else {
            for (int i = 0; i < count; i++)
                ret.add(FModel.getMagicDb().getCommonCards().getCard(landName));
        }

        return ret;
    }

    /** Stamps an edition filter onto a reward list, or hands it back untouched when there is
     *  nothing to restrict by - the same fail-open contract EditionProgression itself uses. */
    private static Iterable<RewardData> restrict(RewardData[] rewards, List<String> editionCodes) {
        return restrict(Arrays.asList(rewards), editionCodes);
    }

    private static List<RewardData> restrict(List<RewardData> rewards, List<String> editionCodes) {
        List<RewardData> out = (editionCodes == null || editionCodes.isEmpty())
                ? rewards
                : EditionProgression.restrictToEditions(rewards, editionCodes);
        // Round 151: a DECK may not hold more than four of a card. Stamped here rather than in the
        // JSON so it cannot be forgotten on a new template, and only here so shops and loot - which
        // share generateCards() and want repeats - are untouched. Named-card entries (the basic
        // lands) are exempt: four Plains would not make a deck.
        List<RewardData> capped = new ArrayList<>(out.size());
        for (RewardData rd : out) {
            RewardData clone = new RewardData(rd);
            if (clone.cardName == null || clone.cardName.isEmpty())
                clone.maxCopies = 4;
            capped.add(clone);
        }
        return capped;
    }

    private static List<RewardData> generateRewards(GeneratedDeckTemplateData template, float count, int[] manaCosts) {
        ArrayList<RewardData> ret = new ArrayList<>();
        ret.addAll(templateGenerate(template, count - (count * template.rares), manaCosts,
                new String[] { "Uncommon", "Common" }));
        ret.addAll(
                templateGenerate(template, count * template.rares, manaCosts, new String[] { "Rare", "Mythic Rare" }));
        return ret;
    }

    private static ArrayList<RewardData> templateGenerate(GeneratedDeckTemplateData template, float count,
            int[] manaCosts, String[] strings) {
        ArrayList<RewardData> ret = new ArrayList<>();
        RewardData base = new RewardData();
        base.manaCosts = manaCosts;
        base.rarity = strings;
        base.colors = template.colors;
        if (template.tribe != null && !template.tribe.isEmpty()) {
            RewardData caresAbout = new RewardData(base);
            caresAbout.cardText = "\\b" + template.tribe + "\\b";
            caresAbout.count = Math.round(count * template.tribeSynergyCards);
            ret.add(caresAbout);

            base.subTypes = new String[] { template.tribe };
            base.count = Math.round(count * (1 - template.tribeSynergyCards));
        } else {
            base.count = Math.round(count);
        }
        ret.add(base);
        return ret;
    }

    /** Whether the player may be given this print: its card is not hidden and the player's exclusions leave the print in. */
    public static boolean isAllowedPrint(PaperCard print) {
        CardDb cardDb = FModel.getMagicDb().getCommonCards();
        return !cardDb.isHidden(print) && !(Config.instance().appliesUserExclusions() && cardDb.isPrintExcluded(print));
    }

    /**
     * The print itself when allowed. Otherwise an allowed print of the card from the same edition, then the preferred
     * print or another in the plane's editions, or null without one.
     */
    public static PaperCard allowedPrint(PaperCard card) {
        if (isAllowedPrint(card))
            return card;
        CardDb cardDb = FModel.getMagicDb().getCommonCards();
        List<PaperCard> prints = cardDb.getAllCards(card, CardUtil::isAllowedPrint);
        PaperCard print = prints.stream().filter(p -> p.getEdition().equals(card.getEdition())).findFirst().orElse(null);
        if (print == null) {
            prints.removeIf(p -> !Config.instance().isPlaneEdition(p.getEdition()));
            PaperCard preferred = cardDb.getCard(card.getName());
            print = prints.contains(preferred) ? preferred : prints.isEmpty() ? null : prints.get(0);
        }
        if (print == null)
            return null;
        return card.isFoil() ? print.getFoiled() : print;
    }

    /** Swaps each print the player may not be given for an allowed one, and drops the cards without one. */
    public static List<PaperCard> withAllowedPrints(List<PaperCard> cards) {
        return cards.stream().map(CardUtil::allowedPrint).filter(Objects::nonNull).collect(Collectors.toList());
    }

    /**
     * Whether {@link #withAllowedPrints(List)} dropped a card or moved one to another set, which the player is told
     * about. Another print of the same set goes unmentioned.
     */
    public static boolean droppedOrMoved(List<PaperCard> cards, List<PaperCard> allowed) {
        if (allowed.size() < cards.size())
            return true;
        // with nothing dropped, the allowed list lines up with the original
        for (int i = 0; i < cards.size(); i++)
            if (!allowed.get(i).getEdition().equals(cards.get(i).getEdition()))
                return true;
        return false;
    }

    /** Applies {@link #withAllowedPrints(List)} to every section of a deck the player is about to receive. */
    public static boolean keepAllowedPrints(Deck deck) {
        boolean changed = false;
        for (Map.Entry<DeckSection, CardPool> section : deck) {
            List<PaperCard> cards = section.getValue().toFlatList();
            List<PaperCard> allowed = withAllowedPrints(cards);
            changed |= droppedOrMoved(cards, allowed);
            section.getValue().clear();
            section.getValue().addAllFlat(allowed);
        }
        return changed;
    }

    public static Deck getDeck(String path, boolean forAI, boolean isFantasyMode, String colors, boolean isTheme,
            boolean useGeneticAI) {
        return getDeck(path, forAI, isFantasyMode, colors, isTheme, useGeneticAI, null, true);
    }

    /**
     * Round 184: how many cards a generated-deck template ASKS for - the sum of its mainDeck bucket counts.
     * Config.racedStarterDeck() widens its edition list when a set list cannot fill the template, which is a
     * different question from "is the result playable at all" (minDeckSize). 0 for a .dck file, a missing file or
     * a template with no mainDeck (a jumpstart or template deck), which leaves the caller on the minDeckSize rule.
     */
    public static int templateMainSize(String path) {
        if (path == null || path.endsWith(".dck"))
            return 0;
        try {
            FileHandle handle = Config.instance().getFile(path);
            if (handle == null || !handle.exists())
                return 0;
            GeneratedDeckData data = new Json().fromJson(GeneratedDeckData.class, handle);
            if (data == null || data.mainDeck == null)
                return 0;
            int total = 0;
            for (RewardData bucket : data.mainDeck)
                total += Math.max(0, bucket.count);
            return total;
        } catch (Exception e) {
            System.err.println("[TFR-StarterDeck] could not read the card count of " + path + ": " + e);
            return 0;
        }
    }

    public static Deck getDeck(String path, boolean forAI, boolean isFantasyMode, String colors, boolean isTheme,
            boolean useGeneticAI, CardEdition starterEdition, boolean discourageDuplicates) {
        return getDeck(path, forAI, isFantasyMode, colors, isTheme, useGeneticAI,
                starterEdition != null ? Arrays.asList(starterEdition.getCode(), starterEdition.getCode2()) : null,
                discourageDuplicates, false);
    }

    /** Round 149: the edition-list flavour, for a deck that must be built out of a named set of
     *  expansions (the Constructed starter decks and their race editions). */
    public static Deck getDeck(String path, boolean forAI, boolean isFantasyMode, String colors, boolean isTheme,
            boolean useGeneticAI, List<String> editionCodes, boolean discourageDuplicates, boolean restrictRewards) {
        if (path.endsWith(".dck")) {
            FileHandle fileHandle = Config.instance().getFile(path);
            Deck deck = null;
            if (fileHandle != null) {
                deck = DeckSerializer.fromFile(fileHandle.file());
            }
            if (deck == null) {
                deck = DeckgenUtil.getRandomOrPreconOrThemeDeck(colors, true, false, true);
                System.err.println("Error loading Deck: " + path + "\nGenerating random deck: " + deck.getName());
            }
            return deck;
        }

        if (forAI && (isFantasyMode || useGeneticAI)) {
            if (isFantasyMode && "Commander".equalsIgnoreCase(Config.instance().getConfigData().chaosDeckFormat)) {
                return DeckgenUtil.generateCommanderDeck(true, GameType.Commander);
            }
            return DeckgenUtil.getRandomOrPreconOrThemeDeck(colors, forAI, isTheme, useGeneticAI);
        }

        Json json = new Json();
        FileHandle handle = Config.instance().getFile(path);
        if (handle.exists())
            return generateDeck(json.fromJson(GeneratedDeckData.class, handle), editionCodes,
                    discourageDuplicates, restrictRewards);
        Deck deck = DeckgenUtil.getRandomOrPreconOrThemeDeck(colors, true, false, true);
        System.err.println("Error loading JSON: " + handle.path() + "\nGenerating random deck: " + deck.getName());
        return deck;
    }

    private static final GameFormat.Collection formats = FModel.getFormats();

    private static final Predicate<CardEdition> filterPioneer = formats.getPioneer().editionLegalPredicate;
    private static final Predicate<CardEdition> filterModern = formats.getModern().editionLegalPredicate;
    private static final Predicate<CardEdition> filterVintage = formats.getVintage().editionLegalPredicate;
    private static final Predicate<CardEdition> filterStandard = formats.getStandard().editionLegalPredicate;

    /**
     * Names from the plane's {@code restrictedCards} list. Empty when unset.
     * Used so Adventure boosters can omit restricted cards without banning the pack.
     */
    public static Set<String> getRestrictedCardNames() {
        ConfigData configData = Config.instance().getConfigData();
        if (configData.restrictedCards == null || configData.restrictedCards.length == 0) {
            return Collections.emptySet();
        }
        return new HashSet<>(Arrays.asList(configData.restrictedCards));
    }

    /**
     * Open a sealed template while excluding the plane's restricted card names.
     */
    public static UnOpenedProduct createRestrictedAwareBooster(SealedTemplate template) {
        return new UnOpenedProduct(template, getRestrictedCardNames());
    }

    /**
     * Roll a booster pack while excluding the plane's restricted card names.
     */
    public static List<PaperCard> generateRestrictedAwareBoosterPack(SealedTemplate template) {
        return BoosterGenerator.getBoosterPack(template, getRestrictedCardNames());
    }

    /**
     * Temporarily install a booster resolver on {@code block} that excludes
     * restricted card names, run {@code action}, then restore the previous resolver.
     */
    public static void withRestrictedAwareBoosterResolver(CardBlock block, Runnable action) {
        if (block == null) {
            action.run();
            return;
        }
        Function<String, IUnOpenedProduct> previous = block.getBoosterResolver();
        Set<String> excluded = getRestrictedCardNames();
        block.setBoosterResolver(code -> {
            SealedTemplate template = AdventureOverrides.instance().getBoosterTemplate(code);
            if (template == null) {
                return null;
            }
            return new UnOpenedProduct(template, excluded);
        });
        try {
            action.run();
        } finally {
            block.setBoosterResolver(previous);
        }
    }

    public static Deck generateStandardBoosterAsDeck() {
        return generateRandomBoosterPackAsDeck(filterStandard);
    }

    public static Deck generatePioneerBoosterAsDeck() {
        return generateRandomBoosterPackAsDeck(filterPioneer);
    }

    public static Deck generateModernBoosterAsDeck() {
        return generateRandomBoosterPackAsDeck(filterModern);
    }

    public static Deck generateVintageBoosterAsDeck() {
        return generateRandomBoosterPackAsDeck(filterVintage);
    }

    public static Deck generateBoosterPackAsDeck(String code) {
        ConfigData configData = Config.instance().getConfigData();
        if (configData.allowedEditions != null) {
            if (!Arrays.asList(configData.allowedEditions).contains(code)) {
                System.err.println("Cannot generate booster pack, '" + code + "' is not an allowed edition");
            }
        } else if (Arrays.asList(configData.restrictedEditions).contains(code)) {
            System.err.println("Cannot generate booster pack, '" + code + "' is a restricted edition");
        }

        CardEdition edition = StaticData.instance().getEditions().get(code);
        if (edition == null) {
            System.err.println("Set code '" + code + "' not found.");
            return new Deck();
        }
        return generateBoosterPackAsDeck(edition);
    }

    public static Deck generateBoosterPackAsDeck(CardEdition edition) {
        Deck d = new Deck("Booster pack");
        d.setComment(edition.getCode());
        SealedTemplate template = AdventureOverrides.instance().getBoosterTemplate(edition.getCode());
        if (template == null) {
            BoosterPack pack = BoosterPack.fromSet(edition);
            if (pack == null) {
                return d;
            }
            template = pack.getSealedTemplate();
        }
        d.getMain().add(generateRestrictedAwareBoosterPack(template));
        return d;
    }

    public static Deck generateRandomBoosterPackAsDeck(final Predicate<CardEdition> editionFilter) {
        Predicate<CardEdition> filter = CardEdition.Predicates.CAN_MAKE_BOOSTER.and(editionFilter);
        Iterable<CardEdition> possibleEditions = IterableUtil.filter(FModel.getMagicDb().getEditions(), filter);

        if (!possibleEditions.iterator().hasNext()) {
            System.err.println("No sets found matching edition filter that can create boosters.");
            return null;
        }

        CardEdition edition = Aggregates.random(possibleEditions);
        return generateBoosterPackAsDeck(edition);
    }

    private static PaperCard getReplacement(String missingCard, String replacementCard) {
        System.err.println(missingCard + " : Not found in the database.\nReplacement card: " + replacementCard);
        return FModel.getMagicDb().getCommonCards().getCard(replacementCard);
    }

    public static PaperCard getCardByName(String cardName) {
        List<PaperCard> validCards;
        ConfigData configData = Config.instance().getConfigData();
        if (Config.instance().getSettingData().useAllCardVariants) {
            Predicate<PaperCard> editionFilter;
            if (configData.allowedEditions != null && configData.allowedEditions.length > 0) {
                Set<String> allowed = new HashSet<>(Arrays.asList(configData.allowedEditions));
                editionFilter = card -> allowed.contains(card.getEdition());
            } else {
                editionFilter = card -> (!Arrays.asList(configData.restrictedEditions).contains(card.getEdition()));
            }
            Predicate<PaperCard> combined_predicate = editionFilter;
            if (Config.instance().appliesUserExclusions()) {
                CardDb cardDb = FModel.getMagicDb().getCommonCards();
                combined_predicate = combined_predicate.and(card -> !cardDb.isPrintExcluded(card));
            }
            validCards = FModel.getMagicDb().getCommonCards().getAllCardsNoAlt(cardName, combined_predicate);
        } else {
            validCards = List.of(FModel.getMagicDb().getCommonCards().getUniqueByNameNoAlt(cardName));
            // Filter to allowed editions to prevent showing printings from wrong sets.
            if (configData.allowedEditions != null && configData.allowedEditions.length > 0) {
                Set<String> allowed = new HashSet<>(Arrays.asList(configData.allowedEditions));

                filteredCardList.clear();
                int cardsSize = validCards.size();
                for (int i = 0; i < cardsSize; i++) {
                    PaperCard card = validCards.get(i);
                    if (card != null && allowed.contains(card.getEdition())) {
                        filteredCardList.add(card);
                    }
                }

                // Unify results
                if (filteredCardList.isEmpty()) {
                    List<PaperCard> fallbackCards = FModel.getMagicDb().getCommonCards().getAllCardsNoAlt(cardName);
                    int fallbackSize = fallbackCards.size();
                    for (int i = 0; i < fallbackSize; i++) {
                        PaperCard card = fallbackCards.get(i);
                        if (card != null && allowed.contains(card.getEdition())) {
                            filteredCardList.add(card);
                        }
                    }
                }

                validCards = new ArrayList<>(filteredCardList);
            }
        }
        if (validCards.isEmpty() && Config.instance().appliesUserExclusions()) {
            // a card named by the plane is still given when only the player's exclusions rule it out
            Predicate<PaperCard> planeFilter = card -> Config.instance().isPlaneEdition(card.getEdition());
            validCards = FModel.getMagicDb().getCommonCards().getAllCardsNoAlt(cardName, planeFilter);
        }
        if (validCards.isEmpty()) {
            return getReplacement(cardName, "Wastes");
        }

        return validCards.get(Current.world().getRandom().nextInt(validCards.size()));
    }

    public static PaperCard getCardByNameAndEdition(String cardName, String edition) {
        ConfigData configData = Config.instance().getConfigData();
        if (configData.allowedEditions != null && configData.allowedEditions.length > 0) {
            if (!Arrays.asList(configData.allowedEditions).contains(edition)) {
                return getCardByName(cardName);
            }
        } else if (configData.restrictedEditions != null && configData.restrictedEditions.length > 0) {
            if (Arrays.asList(configData.restrictedEditions).contains(edition)) {
                return getCardByName(cardName);
            }
        }
        List<PaperCard> validCards = FModel.getMagicDb().getCommonCards().getAllCardsNoAlt(cardName).stream()
                .filter(input -> input.getEdition().equals(edition)).collect(Collectors.toList());

        if (validCards.isEmpty()) {
            System.err.println("Unexpected behavior: tried to call getCardByNameAndEdition for card " + cardName
                    + " from the edition " + edition
                    + ", but didn't find it in the DB. A random existing instance will be returned if found.");
            return getCardByName(cardName);
        }
        // an edition can hold allowed and excluded prints of the same card
        validCards.removeIf(card -> !isAllowedPrint(card));
        if (validCards.isEmpty())
            return getCardByName(cardName);

        return validCards.get(Current.world().getRandom().nextInt(validCards.size()));
    }

    public static Collection<PaperCard> getFullCardPool(boolean allCardVariants) {
        ConfigData configData = Config.instance().getConfigData();
        if (configData.allowedEditions != null && configData.allowedEditions.length > 0) {
            Set<String> allowed = new HashSet<>(Arrays.asList(configData.allowedEditions));
            if (allCardVariants) {
                return FModel.getMagicDb().getCommonCards().getAllCards().stream()
                    .filter(card -> allowed.contains(card.getEdition()))
                    .collect(Collectors.toList());
            }
            // For unique cards, replace non-allowed printings with allowed ones.
            List<PaperCard> filtered = new ArrayList<>();
            for (PaperCard card : FModel.getMagicDb().getCommonCards().getUniqueCards()) {
                if (card == null) continue;
                if (allowed.contains(card.getEdition())) {
                    filtered.add(card);
                } else {
                    // an excluded print is used only when the card has no other print in the plane's editions
                    boolean skipExcluded = Config.instance().appliesUserExclusions();
                    PaperCard replacement = null;
                    for (PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(card)) {
                        if (!allowed.contains(p.getEdition()))
                            continue;
                        if (replacement == null)
                            replacement = p;
                        if (!skipExcluded || !FModel.getMagicDb().getCommonCards().isPrintExcluded(p)) {
                            replacement = p;
                            break;
                        }
                    }
                    if (replacement != null)
                        filtered.add(replacement);
                }
            }
            return filtered;
        }
        return allCardVariants
            ? FModel.getMagicDb().getCommonCards().getAllCards()
            : FModel.getMagicDb().getCommonCards().getUniqueCards();
    }

    /**
     * Replace all cards in a CardPool that are from non-allowed editions
     * with printings from allowed editions (if configured).
     * Returns the number of cards replaced.
     */
    public static int sanitizeCardPool(forge.deck.CardPool pool) {
        ConfigData configData = Config.instance().getConfigData();
        if (configData.allowedEditions == null || configData.allowedEditions.length == 0)
            return 0;
        Set<String> allowed = new HashSet<>(Arrays.asList(configData.allowedEditions));
        List<Map.Entry<PaperCard, Integer>> toReplace = new ArrayList<>();
        for (Map.Entry<PaperCard, Integer> entry : pool) {
            PaperCard card = entry.getKey();
            if (card != null && !allowed.contains(card.getEdition())) {
                toReplace.add(Map.entry(card, entry.getValue()));
            }
        }
        int replaced = 0;
        for (Map.Entry<PaperCard, Integer> entry : toReplace) {
            PaperCard original = entry.getKey();
            PaperCard replacement = ensureAllowedEdition(original);
            // Preserve noSell flag from the original card.
            if (original.hasNoSellValue() && !replacement.hasNoSellValue()) {
                replacement = replacement.getNoSellVersion();
            }
            int count = entry.getValue();
            pool.remove(original, count);
            pool.add(replacement, count);
            replaced += count;
        }
        return replaced;
    }

    public static PaperCard ensureAllowedEdition(PaperCard card) {
        if (card == null) return null;
        ConfigData configData = Config.instance().getConfigData();
        if (configData.allowedEditions == null || configData.allowedEditions.length == 0)
            return card;
        Set<String> allowed = new HashSet<>(Arrays.asList(configData.allowedEditions));
        if (allowed.contains(card.getEdition()))
            return card;
        for (PaperCard p : FModel.getMagicDb().getCommonCards().getAllCards(card)) {
            if (allowed.contains(p.getEdition()) && isAllowedPrint(p))
                return p;
        }
        return card;
    }
}
