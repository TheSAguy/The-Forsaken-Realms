package forge.adventure.util;

import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.TreeMap;

/**
 * TFR round 1067: the player's duel deck in the log, so a later round can bench the duel AI against the decks players
 * really bring (every AI misplay hunt so far, rounds 1018, 1022 and 1058, played enemy deck against enemy deck, because
 * the logs never recorded the player's deck).
 * <p>
 * <b>The line</b>, printed by {@link SessionLog#onDuelEnd} just before the duel's {@code [TFR-Duel]} line, only when the
 * deck differs from the last one logged this launch:
 * <pre>
 * [TFR-PlayerDeck] deck=1a2b3c4d main=60 sideboard=2 | Main: 4 Lightning Bolt; 20 Mountain; ... | Sideboard: 2 Negate
 * </pre>
 * Sections are the non-empty {@link DeckSection}s in enum order, each {@code <Section>: <count> <name>; ...}, so the
 * section names are the {@code .dck} headers ({@code [Main]}, {@code [Sideboard]}, {@code [Commander]}). Within a
 * section the cards are merged by name (two printings of a card are one entry) and sorted by name. Card names only: no
 * set, no art, no player name, account or device. Card names hold ": " and ", " but never " | " or "; ".
 * <p>
 * <b>The hash</b> ({@code deck=}): the first 8 hex digits of the SHA-1 of the part after the counts, so the same cards
 * give the same hash on every device and in every printing, and one card changed gives a new one. Every
 * {@code [TFR-Duel]} line carries the same {@code deck=} field, so a review joins each duel to its deck even when the
 * deck line was printed many duels earlier in the launch.
 */
public final class PlayerDeckLog {
    private PlayerDeckLog() {
    }

    /** The hash last printed this launch; a deck line repeats only when the deck changes (or after a relaunch). */
    private static String lastLogged;

    /** The card list after the counts: "Main: 4 A; 20 B | Sideboard: 2 C"; "" for an empty or null deck. */
    public static String cardList(Deck deck) {
        if (deck == null)
            return "";
        StringBuilder sb = new StringBuilder();
        for (DeckSection sec : DeckSection.values()) {
            Map<String, Integer> byName = byName(deck.get(sec));
            if (byName.isEmpty())
                continue;
            if (sb.length() > 0)
                sb.append(" | ");
            sb.append(sec.name()).append(": ");
            boolean first = true;
            for (Map.Entry<String, Integer> e : byName.entrySet()) {
                if (!first)
                    sb.append("; ");
                first = false;
                sb.append(e.getValue()).append(' ').append(e.getKey());
            }
        }
        return sb.toString();
    }

    /** The section's cards merged by name, sorted case-insensitively (ties by exact name, so the order is fixed). */
    private static Map<String, Integer> byName(CardPool pool) {
        Map<String, Integer> out = new TreeMap<>((a, b) -> {
            int c = a.compareToIgnoreCase(b);
            return c != 0 ? c : a.compareTo(b);
        });
        if (pool == null)
            return out;
        for (Map.Entry<PaperCard, Integer> e : pool) {
            if (e.getKey() == null || e.getValue() == null || e.getValue() <= 0)
                continue;
            out.merge(e.getKey().getName(), e.getValue(), Integer::sum);
        }
        return out;
    }

    /** The deck's 8-hex-digit hash (SHA-1 of {@link #cardList}); "?" for a null or empty deck. */
    public static String hash(Deck deck) {
        return hashOf(cardList(deck));
    }

    static String hashOf(String cardList) {
        if (cardList == null || cardList.isEmpty())
            return "?";
        try {
            byte[] d = MessageDigest.getInstance("SHA-1").digest(cardList.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder(8);
            for (int i = 0; i < 4; i++)
                sb.append(String.format("%02x", d[i] & 0xff));
            return sb.toString();
        } catch (Exception e) {
            return "?";
        }
    }

    /** The whole {@code [TFR-PlayerDeck]} line, printed or not; null for a null or empty deck. */
    public static String line(Deck deck) {
        String list = cardList(deck);
        if (list.isEmpty())
            return null;
        StringBuilder sb = new StringBuilder("[TFR-PlayerDeck] deck=").append(hashOf(list));
        for (DeckSection sec : DeckSection.values()) {
            CardPool pool = deck.get(sec);
            int n = pool == null ? 0 : pool.countAll();
            if (n > 0)
                sb.append(' ').append(sec.name().toLowerCase(java.util.Locale.ROOT)).append('=').append(n);
        }
        return sb.append(" | ").append(list).toString();
    }

    /**
     * At a duel's end: the line when this deck's hash differs from the last one printed this launch, else null; and
     * {@code hashOut[0]} gets the hash ("?" when the deck is not known) for the duel line's {@code deck=}.
     */
    public static String lineIfNew(Deck deck, String[] hashOut) {
        String list = cardList(deck);
        String h = hashOf(list);
        if (hashOut != null && hashOut.length > 0)
            hashOut[0] = h;
        if (list.isEmpty() || h.equals(lastLogged))
            return null;
        lastLogged = h;
        return line(deck);
    }

    /** Tests: forget the last printed deck. */
    static void resetForTest() {
        lastLogged = null;
    }
}
