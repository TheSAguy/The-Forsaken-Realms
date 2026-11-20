package forge.adventure.util;

import java.util.List;

/**
 * TFR round 1066 (notes/logs-1119c.md P3-41): stock Forge settles ante per game, so a best-of-3 the player won 2-1 still
 * took the card they anted in the game they lost (the "Card Lost" popup with Buy Back, after a win). TFR's rule: a won
 * match costs no cards. The player keeps the cards they won in the games they won (as before); whatever the enemy anted
 * in the game it won simply goes back to the enemy, which keeps no collection. A lost match, and a drawn one (which
 * moves no ante at all, round 708), are not changed here.
 */
public final class AnteMatchRule {
    private AnteMatchRule() {
    }

    /**
     * Clears {@code lostCards} when the player won the match. Returns how many lost-game cards that kept, 0 when nothing
     * changed (a lost or drawn match, or a won match with no lost game).
     */
    public static <T> int keepLostCardsOnMatchWin(boolean winner, boolean drawn, List<T> lostCards) {
        if (!winner || drawn || lostCards == null || lostCards.isEmpty())
            return 0;
        int kept = lostCards.size();
        lostCards.clear();
        return kept;
    }
}
