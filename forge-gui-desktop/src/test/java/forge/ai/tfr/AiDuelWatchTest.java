package forge.ai.tfr;

import java.util.ArrayList;
import java.util.List;

import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * TFR round 1063: the {@code [TFR-AiDuel]} line's counts ({@link AiDuelWatch}): the held-card and idle-turn tally, what
 * counts as castable in hand, and the watch's own life cycle (silent until armed, the player's seat left out).
 *
 * <p>Run: {@code mvn -pl forge-gui-desktop -am test -Dtest=AiDuelWatchTest -Dsurefire.failIfNoSpecifiedTests=false}</p>
 */
public class AiDuelWatchTest extends AITest {

    private static Object[] card(final int id, final String name) {
        return new Object[]{id, name};
    }

    private static List<Object[]> cards(final Object[]... cs) {
        final List<Object[]> out = new ArrayList<>();
        for (final Object[] c : cs) {
            out.add(c);
        }
        return out;
    }

    // ---- the tally, no game ----

    @Test
    public void aCardIsHeldFromItsThirdCastableTurnNotInARow() {
        final AiDuelWatch.Tally t = new AiDuelWatch.Tally();
        t.ownTurnEndedIds(cards(card(7, "Magnetic Snuffler")), 5, 1);
        t.ownTurnEndedIds(cards(card(7, "Magnetic Snuffler")), 5, 1);
        assertTrue(t.held().isEmpty(), "two turns are not held yet");
        t.ownTurnEndedIds(cards(), 5, 1); // cast something else, the Snuffler not castable that turn
        t.ownTurnEndedIds(cards(card(7, "Magnetic Snuffler")), 5, 1);
        assertEquals(t.held().size(), 1);
        assertEquals(t.held().get(0)[0], "Magnetic Snuffler");
        assertEquals(t.held().get(0)[1], 3);
        assertEquals(t.turns, 4);
        assertEquals(t.idle, 0, "a spell was cast every turn");
    }

    @Test
    public void idleNeedsThreeUntappedLandsACastableCardAndNoSpell() {
        final AiDuelWatch.Tally t = new AiDuelWatch.Tally();
        t.ownTurnEndedIds(cards(card(1, "Grizzly Bears")), 3, 0); // idle
        t.ownTurnEndedIds(cards(card(1, "Grizzly Bears")), 2, 0); // two lands: not idle
        t.ownTurnEndedIds(cards(card(1, "Grizzly Bears")), 4, 1); // cast a spell: not idle
        t.ownTurnEndedIds(cards(), 6, 0);                         // nothing castable: not idle
        assertEquals(t.idle, 1);
        assertEquals(t.turns, 4);
    }

    @Test
    public void topThreeByTurnsWithCappedNamesAndTheGamesOfAMatch() {
        final AiDuelWatch.Tally t = new AiDuelWatch.Tally();
        for (int i = 0; i < 5; i++) {
            t.ownTurnEndedIds(cards(card(1, "Viridian Shaman"), card(2, "Jace, the Mind Sculptor")), 1, 0);
        }
        for (int i = 0; i < 3; i++) {
            t.ownTurnEndedIds(cards(card(3, "Circle of Protection: Red")), 1, 0);
        }
        t.newGame(); // game 2: card ids start again, a new id 1 is a new card
        for (int i = 0; i < 4; i++) {
            t.ownTurnEndedIds(cards(card(1, "Kongming, \"Sleeping Dragon\"")), 1, 0);
        }
        t.ownTurnEndedIds(cards(card(2, "Grizzly Bears")), 1, 0); // once: not held
        assertEquals(t.held().size(), 4);
        t.endState(5, 2, 7);
        final String line = t.line(1, 0, 0, null);
        assertEquals(line, "[TFR-AiDuel] aiTurns=13 checked=13 held=4 heldCards=\"Viridian Shaman:5;Jace, the Mind Sculptor:5;"
                + "Kongming, Sleeping Drago:4\" idle=0 ruleErrors=0 mcErrors=0 aiHand=5 aiLands=2/7 costMs=0.0");
    }

    @Test
    public void copiesOfOneNameAreOneEntryWithTheLongestHoldAndTheCopies() {
        // the round 1063 agent mirror: four Pyroclasms held, 33, 25, 24 and 3 turns
        final AiDuelWatch.Tally t = new AiDuelWatch.Tally();
        for (int i = 0; i < 5; i++) {
            final List<Object[]> hand = cards(card(1, "Pyroclasm"), card(9, "Grizzly Bears"));
            if (i < 4) {
                hand.add(card(2, "Pyroclasm"));
            }
            if (i < 3) {
                hand.add(card(3, "Pyroclasm"));
            }
            t.ownTurnEndedIds(hand, 0, 0);
        }
        assertEquals(t.line(1, 0, 0, null), "[TFR-AiDuel] aiTurns=5 checked=5 held=4 heldCards=\"Pyroclasm:5x3;Grizzly Bears:5\""
                + " idle=0 ruleErrors=0 mcErrors=0 aiHand=? aiLands=? costMs=0.0");
    }

    @Test
    public void aQuietDuelHasNoHeldCardsFieldAndUnknownEndState() {
        final AiDuelWatch.Tally t = new AiDuelWatch.Tally();
        t.ownTurnEndedIds(cards(), 0, 0);
        assertEquals(t.line(1, 2, 1, "pressure-attack:NullPointerException@PressureAttack.review:40"),
                "[TFR-AiDuel] aiTurns=1 checked=1 held=0 idle=0 ruleErrors=2 mcErrors=1"
                        + " firstError=pressure-attack:NullPointerException@PressureAttack.review:40 aiHand=? aiLands=? costMs=0.0");
    }

    @Test
    public void twoSeatsAddUp() {
        final AiDuelWatch.Tally a = new AiDuelWatch.Tally();
        final AiDuelWatch.Tally b = new AiDuelWatch.Tally();
        for (int i = 0; i < 3; i++) {
            a.ownTurnEndedIds(cards(card(1, "Craw Wurm")), 3, 0);
            b.ownTurnEndedIds(cards(), 1, 0);
        }
        a.endState(4, 3, 6);
        b.endState(1, 0, 2);
        final AiDuelWatch.Tally all = new AiDuelWatch.Tally();
        all.add(a);
        all.add(b);
        assertEquals(all.line(2, 0, 0, null), "[TFR-AiDuel] aiTurns=6 checked=6 held=1 heldCards=\"Craw Wurm:3\" idle=3 ruleErrors=0"
                + " mcErrors=0 aiHand=5 aiLands=3/8 aiSeats=2 costMs=0.0");
    }

    @Test
    public void topFrameNamesTheExceptionAndItsFirstFrame() {
        final RuntimeException e = new IllegalStateException("x");
        e.setStackTrace(new StackTraceElement[]{new StackTraceElement("forge.ai.tfr.PressureAttack", "review", "P.java", 40)});
        assertEquals(AiDuelWatch.topFrame(e), "IllegalStateException@PressureAttack.review:40");
        assertEquals(AiDuelWatch.topFrame(null), "?");
    }

    // ---- castable in hand, on a real board ----

    private Game board(final int forests) {
        final Game game = initAndCreateGame();
        final Player ai = game.getPlayers().get(1);
        addCards("Forest", forests, ai);
        return game;
    }

    private static List<String> names(final List<Card> cs) {
        final List<String> out = new ArrayList<>();
        for (final Card c : cs) {
            out.add(c.getName());
        }
        return out;
    }

    @Test
    public void castableIsSorcerySpeedPayableAndWithATarget() {
        final Game game = board(5);
        final Player ai = game.getPlayers().get(1);
        addCardToZone("Grizzly Bears", ai, ZoneType.Hand);     // castable
        addCardToZone("Magnetic Snuffler", ai, ZoneType.Hand); // castable: its trigger targets, the spell does not
        addCardToZone("Giant Growth", ai, ZoneType.Hand);      // an instant: a hold may be right
        addCardToZone("Flame Slash", ai, ZoneType.Hand);       // a sorcery with no creature to target
        addCardToZone("Craw Wurm", ai, ZoneType.Hand);         // six mana, five Forests
        addCardToZone("Forest", ai, ZoneType.Hand);            // a land
        addCardToZone("Grizzly Bears", ai, ZoneType.Hand);     // a second copy: the first copy's answer
        final List<String> got = names(AiDuelWatch.castableHeld(ai));
        assertEquals(got, List.of("Grizzly Bears", "Magnetic Snuffler", "Grizzly Bears"));
        assertEquals(AiDuelWatch.untappedLands(ai), 5);
    }

    @Test
    public void anXSpellNeedsManaForXAtOne() {
        final Game game = board(1);
        final Player ai = game.getPlayers().get(1);
        addCardToZone("Endless One", ai, ZoneType.Hand); // {X}: X=0 is no play, X=1 needs one land
        assertEquals(names(AiDuelWatch.castableHeld(ai)), List.of("Endless One"));
        ai.getCardsIn(ZoneType.Battlefield).getFirst().tap(true, null, null);
        assertTrue(AiDuelWatch.castableHeld(ai).isEmpty(), "no untapped land: X=1 cannot be paid");
    }

    // ---- the watch's life cycle ----

    /** devModeSet fires the phase's GameEventTurnPhase itself, as a real phase change does. */
    private static void phase(final Game game, final PhaseType phase, final Player p) {
        game.getPhaseHandler().devModeSet(phase, p);
    }

    /** One AI turn: it passes in its main phase 2 with the Bears in hand, then its end step. */
    private static void aiTurn(final Game game, final Player ai) {
        phase(game, PhaseType.MAIN2, ai);
        AiDuelWatch.passed(ai);
        phase(game, PhaseType.END_OF_TURN, ai);
    }

    @Test
    public void theEndStepAloneSeesNoCastableSorcery() {
        // the reason the note is taken in main phase 2: canPlay's timing test refuses a creature in the end step
        final Game game = board(3);
        final Player ai = game.getPlayers().get(1);
        addCardToZone("Grizzly Bears", ai, ZoneType.Hand);
        phase(game, PhaseType.END_OF_TURN, ai);
        assertTrue(AiDuelWatch.castableHeld(ai).isEmpty());
        phase(game, PhaseType.MAIN2, ai);
        assertEquals(names(AiDuelWatch.castableHeld(ai)), List.of("Grizzly Bears"));
    }

    @Test
    public void armedWatchCountsTheAiTurnsAndLeavesThePlayerSeatOut() {
        final Game game = board(3);
        final Player ai = game.getPlayers().get(1);
        final Player human = game.getPlayers().get(0);
        addCardToZone("Grizzly Bears", ai, ZoneType.Hand);
        AiDuelWatch.arm();
        AiDuelWatch.attach(ai);
        for (int i = 0; i < 3; i++) {
            aiTurn(game, ai);
            phase(game, PhaseType.MAIN2, human);
            AiDuelWatch.passed(human); // not an attached seat, and not the AI's turn for the AI
            AiDuelWatch.passed(ai);
            phase(game, PhaseType.END_OF_TURN, human);
        }
        phase(game, PhaseType.MAIN1, ai);
        AiDuelWatch.passed(ai); // main phase 1: not the AI's last word
        phase(game, PhaseType.END_OF_TURN, ai); // a turn with no main-phase-2 pass: in aiTurns, not in checked
        final String line = AiDuelWatch.duelLine(human.getRegisteredPlayer());
        assertTrue(line.startsWith("[TFR-AiDuel] aiTurns=4 checked=3 held=1 heldCards=\"Grizzly Bears:3\" idle=3 ruleErrors=0 mcErrors="),
                line);
        assertNull(AiDuelWatch.duelLine(human.getRegisteredPlayer()), "one line per armed duel");
    }

    @Test
    public void theWatchedSeatIsLeftOutAndAnUnarmedWatchIsSilent() {
        final Game game = board(3);
        final Player ai = game.getPlayers().get(1);
        AiDuelWatch.arm();
        AiDuelWatch.attach(ai);
        aiTurn(game, ai);
        assertNull(AiDuelWatch.duelLine(ai.getRegisteredPlayer()), "the only AI seat is the player's own: no line");

        AiDuelWatch.attach(ai); // not armed: a bench or a puzzle
        aiTurn(game, ai);
        assertNull(AiDuelWatch.duelLine(null));
    }

    @Test
    public void ruleErrorsCountOnlyWhileArmed() {
        final Game game = board(0);
        final Player ai = game.getPlayers().get(1);
        AiDuelWatch.noteRuleError("pressure-attack", new IllegalStateException("before")); // not armed: dropped
        AiDuelWatch.arm();
        AiDuelWatch.attach(ai);
        final RuntimeException e = new NullPointerException();
        e.setStackTrace(new StackTraceElement[]{new StackTraceElement("forge.ai.tfr.FinisherPumpHold", "hold", "F.java", 9)});
        AiDuelWatch.noteRuleError("finisher-pump-hold", e);
        AiDuelWatch.noteRuleError("fetch-life-guard", new IllegalStateException());
        final String line = AiDuelWatch.duelLine(null);
        assertTrue(line.contains(" ruleErrors=2 "), line);
        assertTrue(line.contains(" firstError=finisher-pump-hold:NullPointerException@FinisherPumpHold.hold:9 "), line);
        assertFalse(line.contains("heldCards"), line);
    }
}
