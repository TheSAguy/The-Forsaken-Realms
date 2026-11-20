package forge.ai.tfr;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.AiBlockController;
import forge.ai.LobbyPlayerAi;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * TFR round 1065 (logs-1119c: 669 trick lines, 17% of one log): the stock trick fixes log one {@code [TFR-AiFix]} line
 * per game, turn and kind, count every new attacker-blocker pair as a hit for the per-duel
 * {@code [TFR-AiFix] this duel:} line, and a combat prediction (an unflagged AiBlockController) neither logs nor counts.
 *
 * <p>Run: {@code mvn -pl forge-gui-desktop -am test -Dtest=TfrAiFixLogTest -Dsurefire.failIfNoSpecifiedTests=false}</p>
 */
public class TfrAiFixLogTest extends AITest {

    /** Runs the body with System.out captured; returns the [TFR-AiFix] lines it printed. */
    private static String[] fixLines(final Runnable body) {
        final PrintStream old = System.out;
        final ByteArrayOutputStream buf = new ByteArrayOutputStream();
        System.setOut(new PrintStream(buf, true, StandardCharsets.UTF_8));
        try {
            body.run();
        } finally {
            System.setOut(old);
        }
        return buf.toString(StandardCharsets.UTF_8).lines().filter(l -> l.startsWith("[TFR-AiFix]")).toArray(String[]::new);
    }

    private static int fires(final String kind) {
        return TfrAiRules.fireCounts().getOrDefault("fix:" + kind, 0);
    }

    @Test
    public void oneLinePerGameTurnAndKindAndTheSummaryCountsEveryHit() {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        TfrAiRules.resetDuelFixes();
        final int[] built = {0};
        final String[] turn1 = fixLines(() -> {
            for (int pair = 0; pair < 40; pair++) {
                TfrAiRules.stockFixPerTurn(ai, "trick-block", "b" + pair, () -> "line " + (++built[0]));
                TfrAiRules.stockFixPerTurn(ai, "trick-block", "b" + pair, () -> "line " + (++built[0])); // same pair: no hit
            }
            for (int pair = 0; pair < 5; pair++) {
                TfrAiRules.stockFixPerTurn(ai, "trick-attack", "a" + pair, () -> "line " + (++built[0]));
            }
        });
        assertEquals(turn1.length, 2, "one line per kind this turn: " + String.join(" | ", turn1));
        assertTrue(turn1[0].startsWith("[TFR-AiFix] trick-block turn "), turn1[0]);
        assertTrue(turn1[1].startsWith("[TFR-AiFix] trick-attack turn "), turn1[1]);
        assertEquals(built[0], 2, "the line is built only when it prints");

        game.getPhaseHandler().devModeSet(game.getPhaseHandler().getPhase(), ai, game.getPhaseHandler().getTurn() + 1);
        final String[] turn2 = fixLines(() -> {
            TfrAiRules.stockFixPerTurn(ai, "trick-block", "b0", () -> "next turn"); // a new turn: logs and counts again
            TfrAiRules.stockFixPerTurn(ai, "trick-block", "b1", () -> "next turn");
        });
        assertEquals(turn2.length, 1);

        assertEquals(TfrAiRules.duelFixSummary(), "[TFR-AiFix] this duel: trick-block 42, trick-attack 5");
        assertNull(TfrAiRules.duelFixSummary(), "read once per duel");

        TfrAiRules.stockFixPerTurn(ai, "trick-team", "3", () -> "x");
        TfrAiRules.resetDuelFixes(); // a duel starts: an AI-only game's hits don't count for it
        assertNull(TfrAiRules.duelFixSummary());
    }

    @Test
    public void aCombatPredictionNeitherLogsNorCounts() {
        final Game game = initAndCreateGame();
        final Player opp = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        ((LobbyPlayerAi) ai.getLobbyPlayer()).setAiProfile("Default"); // TRICK_ALLOWANCE_ON_BLOCK=true
        // the AI blocks the opponent's Bears with a Hill Giant: safe on the board, dead to a +3/+3 (green open, a card in hand)
        final Card bears = addCard("Grizzly Bears", opp);
        addCard("Forest", opp);
        addCard("Forest", opp);
        addCardToZone("Island", opp, ZoneType.Hand);
        addCard("Hill Giant", ai);
        bears.setSickness(false);
        TfrAiRules.resetDuelFixes();

        final int before = fires("trick-block");
        final String[] predicted = fixLines(() -> {
            final Combat combat = new Combat(opp);
            combat.addAttacker(bears, ai);
            new AiBlockController(ai, false).assignBlockersForCombat(combat);
        });
        assertEquals(predicted.length, 0, String.join(" | ", predicted));
        assertEquals(fires("trick-block"), before);
        assertNull(TfrAiRules.duelFixSummary());

        final String[] real = fixLines(() -> {
            final Combat combat = new Combat(opp);
            combat.addAttacker(bears, ai);
            new AiBlockController(ai, false).forRealDecision().assignBlockersForCombat(combat);
        });
        assertEquals(real.length, 1, "the real block logs the fix");
        assertTrue(real[0].contains("trick-block") && real[0].contains("Hill Giant"), real[0]);
        assertEquals(TfrAiRules.duelFixSummary(), "[TFR-AiFix] this duel: trick-block 1");
    }

    /** Not a check: the per-call cost of the logging path, before (round 1036) and after (round 1065). */
    @Test
    public void perCallCost() {
        final Game game = initAndCreateGame();
        final Player opp = game.getPlayers().get(0);
        final Player ai = game.getPlayers().get(1);
        final Card blocker = addCard("Hill Giant", ai);
        final Card attacker = addCard("Grizzly Bears", opp);
        final int n = 200_000;
        final boolean[] real = {false};
        final long[] t = new long[3];
        fixLines(() -> {
            for (int warm = 0; warm < 2; warm++) {
                long s = System.nanoTime();
                for (int i = 0; i < n; i++) { // before: the line and key built on every call, then the dedupe map
                    TfrAiRules.stockFix(ai, "trick-block:" + blocker.getId() + ":" + attacker.getId(),
                            "won't call " + blocker + " (value " + 201 + ") a safe block on " + attacker + " (value "
                                    + 181 + "): it dies to a +3/+3 trick (" + attacker.getController().getName() + ": "
                                    + attacker.getController().getCardsIn(ZoneType.Hand).size() + " cards in hand, mana open)");
                }
                t[0] = System.nanoTime() - s;
                s = System.nanoTime();
                for (int i = 0; i < n; i++) { // after, in a prediction: the flag check only
                    if (real[0]) {
                        TfrAiRules.stockFixPerTurn(ai, "trick-block", blocker.getId() + ":" + attacker.getId(), () -> "x");
                    }
                }
                t[1] = System.nanoTime() - s;
                s = System.nanoTime();
                for (int i = 0; i < n; i++) { // after, in the real block, a pair already counted this turn
                    TfrAiRules.stockFixPerTurn(ai, "trick-block", blocker.getId() + ":" + attacker.getId(),
                            () -> "won't call " + blocker + " a safe block on " + attacker);
                }
                t[2] = System.nanoTime() - s;
            }
        });
        TfrAiRules.resetDuelFixes();
        System.out.printf("[TFR-AiFixCost] per call: before %.0f ns, after in a prediction %.1f ns, after in the real block "
                + "(repeat pair) %.0f ns%n", t[0] / (double) n, t[1] / (double) n, t[2] / (double) n);
    }
}
