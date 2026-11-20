package forge.adventure.util;

import forge.card.CardRules;
import forge.card.ICardFace;
import forge.deck.CardPool;
import forge.item.PaperCard;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;

/**
 * TFR round 1061 (the user: "Add the log field"): how many counterspells the player's duel deck holds, for the
 * {@code [TFR-Duel]} line's {@code counters=} and {@code counterKinds=} fields. Round 1058's AI misplay hunt (F12, the
 * AI casts into open counter mana) needs to know how many player duels face counters before anyone builds a
 * play-around rule; log reviews count it from these fields.
 * <p>
 * <b>What counts as a counterspell:</b> a card any of whose faces has a spell, activated ability or SVar sub-ability
 * (the scripts of triggers point at SVars, so a creature like Mystic Snake counts) with API {@code Counter}
 * ({@code SP$ Counter}, {@code AB$ Counter} or {@code DB$ Counter}, i.e. {@code ApiType.Counter}) whose
 * {@code TargetType$} includes {@code Spell}. So Counterspell, Mana Leak, Negate, Force Spike, Mystic Snake, a charm's
 * counter mode and a creature's counter ability count; Stifle ({@code TargetType$ Activated,Triggered}, abilities only)
 * does not, and neither does a card that only counters a defined spell with no target (rare; no target means the
 * player cannot point it at the AI's spell at will). Main deck only, every copy counted: four Counterspells are
 * {@code counters=4 counterKinds=1}.
 * <p>
 * Cost: the script strings are already in memory with the card's rules; the verdict is cached per card name, so a duel
 * end walks the main deck's distinct entries once (a few dozen map lookups).
 */
public final class DuelDeckCounters {
    private DuelDeckCounters() {
    }

    /** The API part of an ability line: SP$ / AB$ / DB$ followed by Counter as a whole word. */
    private static final Pattern COUNTER_API = Pattern.compile("(?:^|\\|)\\s*(?:SP|AB|DB)\\$\\s*Counter\\s*(?:\\||$)");
    /** TargetType$ with Spell among its comma-separated values. */
    private static final Pattern TARGETS_SPELL = Pattern.compile("(?:^|\\|)\\s*TargetType\\$\\s*(?:[^|]*,)?\\s*Spell\\s*(?:,|\\||$)");

    private static final Map<String, Boolean> CACHE = new ConcurrentHashMap<>();

    /** True when one script line (an A: ability or an SVar value) is a Counter API that targets a spell. */
    public static boolean countersSpell(String line) {
        return line != null && COUNTER_API.matcher(line).find() && TARGETS_SPELL.matcher(line).find();
    }

    /** True when any face of the card has a spell-targeting Counter ability (see the class comment). */
    public static boolean isCounterspell(CardRules rules) {
        if (rules == null)
            return false;
        Boolean cached = CACHE.get(rules.getName());
        if (cached != null)
            return cached;
        boolean found = false;
        for (ICardFace face : rules.getAllFaces()) {
            if (face == null)
                continue;
            for (String a : face.getAbilities())
                if (countersSpell(a)) {
                    found = true;
                    break;
                }
            if (!found && face.getVariables() != null)
                for (Map.Entry<String, String> v : face.getVariables())
                    if (countersSpell(v.getValue())) {
                        found = true;
                        break;
                    }
            if (found)
                break;
        }
        CACHE.put(rules.getName(), found);
        return found;
    }

    /** {copies, distinct names} of counterspells in the pool; {0, 0} for a null or empty pool. */
    public static int[] count(CardPool main) {
        int copies = 0, kinds = 0;
        if (main == null)
            return new int[]{0, 0};
        java.util.Set<String> names = new java.util.HashSet<>();
        for (Map.Entry<PaperCard, Integer> e : main) {
            PaperCard pc = e.getKey();
            if (pc == null || !isCounterspell(pc.getRules()))
                continue;
            copies += e.getValue();
            if (names.add(pc.getName()))
                kinds++;
        }
        return new int[]{copies, kinds};
    }
}
