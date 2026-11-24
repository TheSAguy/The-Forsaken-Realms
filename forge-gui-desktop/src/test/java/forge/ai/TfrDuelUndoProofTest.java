package forge.ai;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.undo.UndoManager;
import forge.game.zone.ZoneType;
import forge.util.MyRandom;

/**
 * Round 1097 (TFR 2's DuelUndoProofTest, 068bf9c6551, ported; its own name so TFR 2's merges of TFR 1 add no
 * conflict): the user cast Burst Lightning at their own Spectral Sailor and could not take it back. Forge's own UndoManager (upstream's GameMemento, 10.14 onward) restores
 * the whole game to the last priority prompt; these tests drive it the way PlayerControllerHuman does (a checkpoint
 * right before each priority prompt of the same player) and check what comes back and what blocks it.
 */
public class TfrDuelUndoProofTest extends AITest {

    private static int count(final Game game, final ZoneType zone, final String name) {
        int n = 0;
        for (final Card c : game.getCardsIn(zone)) {
            if (c.getName().equals(name)) {
                n++;
            }
        }
        return n;
    }

    private static void cast(final Game game, final Player p, final Card spell, final Card target) {
        final SpellAbility sa = spell.getSpellAbilities().get(0);
        sa.setActivatingPlayer(p);
        sa.getTargets().add(target);
        ComputerUtil.playStack(sa, p, game);
    }

    /** The user's case: their own burn spell on the stack at their own creature, they still hold priority. */
    @Test
    public void aSpellOnTheStackAtYourOwnCreatureIsTakenBack() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Card mountain = addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card burst = addCardToZone("Burst Lightning", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.SINGLE_STEP);
        um.checkpoint(game, you);                       // the prompt before the cast
        final long drawsBefore = MyRandom.callCount();
        cast(game, you, burst, sailor);
        final long draws = MyRandom.callCount() - drawsBefore;
        System.out.println("[duel-undo] random draws on the game thread during the cast: " + draws);
        AssertJUnit.assertEquals("Burst Lightning is on the stack", 1, count(game, ZoneType.Stack, "Burst Lightning"));
        AssertJUnit.assertTrue("the Mountain paid for it", mountain.isTapped());

        um.checkpoint(game, you);                       // the prompt after the cast: "Stack: 1 to Resolve"
        System.out.println("[duel-undo] canUndo=" + um.canUndo(you) + " whyNot=" + um.whyNot());
        AssertJUnit.assertTrue("undo is offered: " + um.whyNot(), um.canUndo(you));

        AssertJUnit.assertTrue(um.undo(game));
        AssertJUnit.assertTrue("the stack is empty", game.getStack().isEmpty());
        AssertJUnit.assertEquals("Burst Lightning is back in hand", 1, count(game, ZoneType.Hand, "Burst Lightning"));
        AssertJUnit.assertFalse("the Mountain untapped", mountain.isTapped());
        AssertJUnit.assertEquals("the Sailor still stands", 1, count(game, ZoneType.Battlefield, "Spectral Sailor"));

        // and the game goes on: the same spell, now at the opponent's creature, resolves normally
        final Player them = game.getPlayers().get(0);
        final Card bear = addCard("Grizzly Bears", them);
        game.getAction().checkStateEffects(true);
        final Card burstAgain = game.getCardsIn(ZoneType.Hand).stream()
                .filter(c -> c.getName().equals("Burst Lightning")).findFirst().orElseThrow();
        cast(game, you, burstAgain, bear);
        System.out.println("[duel-undo] after the second cast: stack=" + game.getStack().size() + " hand="
                + count(game, ZoneType.Hand, "Burst Lightning") + " mountainTapped=" + mountain.isTapped()
                + " burstSame=" + (burstAgain == burst));
        playUntilStackClear(game);
        game.getAction().checkStateEffects(true);   // the harness's loop does not run state-based actions here
        System.out.println("[duel-undo] after resolving: bears bf=" + count(game, ZoneType.Battlefield, "Grizzly Bears")
                + " gy=" + count(game, ZoneType.Graveyard, "Grizzly Bears") + " burst gy=" + count(game, ZoneType.Graveyard, "Burst Lightning")
                + " sailor bf=" + count(game, ZoneType.Battlefield, "Spectral Sailor"));
        AssertJUnit.assertEquals("the Bears died", 1, count(game, ZoneType.Graveyard, "Grizzly Bears"));
        AssertJUnit.assertEquals("the Sailor still stands", 1, count(game, ZoneType.Battlefield, "Spectral Sailor"));
    }

    /** Two steps back (FREE mode, as a "2 a turn" budget would use it): two spells cast, both taken back. */
    @Test
    public void twoStepsBack() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Card m1 = addCard("Mountain", you);
        final Card m2 = addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card shock = addCardToZone("Shock", you, ZoneType.Hand);
        final Card bolt = addCardToZone("Lightning Bolt", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.FREE);
        um.checkpoint(game, you);
        cast(game, you, shock, sailor);
        um.checkpoint(game, you);
        cast(game, you, bolt, sailor);
        um.checkpoint(game, you);
        AssertJUnit.assertEquals(2, game.getStack().size());
        AssertJUnit.assertEquals("two steps to go back", 2, um.depth());

        AssertJUnit.assertTrue(um.undo(game));
        um.checkpoint(game, you);   // the prompt shown again (justRestored: no new step)
        AssertJUnit.assertEquals(1, game.getStack().size());
        AssertJUnit.assertTrue(um.undo(game));
        AssertJUnit.assertTrue(game.getStack().isEmpty());
        AssertJUnit.assertEquals(2, count(game, ZoneType.Hand, "Shock") + count(game, ZoneType.Hand, "Lightning Bolt"));
        AssertJUnit.assertFalse(m1.isTapped() || m2.isTapped());
    }

    /** SINGLE_STEP (TFR's default since round 615) keeps one: a second undo in a row is refused. */
    @Test
    public void singleStepKeepsOne() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        addCard("Mountain", you);
        addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card shock = addCardToZone("Shock", you, ZoneType.Hand);
        final Card bolt = addCardToZone("Lightning Bolt", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.SINGLE_STEP);
        um.checkpoint(game, you);
        cast(game, you, shock, sailor);
        um.checkpoint(game, you);
        cast(game, you, bolt, sailor);
        um.checkpoint(game, you);
        AssertJUnit.assertTrue(um.undo(game));
        um.checkpoint(game, you);
        System.out.println("[duel-undo] single step, second undo: canUndo=" + um.canUndo(you) + " whyNot=" + um.whyNot());
        AssertJUnit.assertFalse("single step: no second undo", um.canUndo(you));
        AssertJUnit.assertEquals("Shock is still on the stack", 1, game.getStack().size());
    }

    /** Hidden information: once the opponent has had priority, or a card was drawn, nothing earlier can be undone. */
    @Test
    public void theOpponentsPriorityAndADrawAreBarriers() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Player them = game.getPlayers().get(0);
        addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card burst = addCardToZone("Burst Lightning", you, ZoneType.Hand);
        fillLibrary(you, 5);
        game.getAction().checkStateEffects(true);

        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.FREE);
        um.checkpoint(game, you);
        cast(game, you, burst, sailor);
        um.checkpoint(game, them);                      // the opponent is prompted: your history is gone
        um.checkpoint(game, you);
        System.out.println("[duel-undo] after their priority: whyNot=" + um.whyNot());
        AssertJUnit.assertFalse(um.canUndo(you));

        final Game g2 = initAndCreateGame();
        final Player y2 = g2.getPlayers().get(1);
        fillLibrary(y2, 5);
        final UndoManager u2 = g2.getUndoManager();
        u2.setMode(UndoManager.Mode.FREE);
        u2.checkpoint(g2, y2);
        y2.drawCard();
        u2.checkpoint(g2, y2);
        System.out.println("[duel-undo] after a draw: whyNot=" + u2.whyNot());
        AssertJUnit.assertFalse(u2.canUndo(y2));
    }

    /** Control: the same cast at the Bears with no undo at all. */
    @Test
    public void controlNoUndo() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Player them = game.getPlayers().get(0);
        addCard("Mountain", you);
        final Card burst = addCardToZone("Burst Lightning", you, ZoneType.Hand);
        final Card bear = addCard("Grizzly Bears", them);
        game.getAction().checkStateEffects(true);
        cast(game, you, burst, bear);
        playUntilStackClear(game);
        game.getAction().checkStateEffects(true);
        System.out.println("[duel-undo] control: bears gy=" + count(game, ZoneType.Graveyard, "Grizzly Bears")
                + " damage=" + bear.getDamage() + " targets=" + burst.getSpellAbilities().get(0).getTargets());
    }

    /** TFR's rules (round 1097, DuelUndo; the engine calls them UndoManager.Tfr2): Single step keeps two steps back and allows two undos a turn; a third is refused. */
    @Test
    public void tfr2TwoStepsTwoATurn() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        addCard("Mountain", you);
        addCard("Mountain", you);
        addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card s1 = addCardToZone("Shock", you, ZoneType.Hand);
        final Card s2 = addCardToZone("Shock", you, ZoneType.Hand);
        final Card s3 = addCardToZone("Shock", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final java.util.List<String> log = new java.util.ArrayList<>();
        UndoManager.tfr2 = new UndoManager.Tfr2(2, 2, true, log::add);
        try {
            final UndoManager um = game.getUndoManager();
            um.setMode(UndoManager.Mode.SINGLE_STEP);
            um.checkpoint(game, you);
            cast(game, you, s1, sailor);
            um.checkpoint(game, you);
            cast(game, you, s2, sailor);
            um.checkpoint(game, you);
            cast(game, you, s3, sailor);
            um.checkpoint(game, you);
            AssertJUnit.assertEquals("three on the stack", 3, game.getStack().size());
            AssertJUnit.assertEquals("two steps kept", 2, um.depth());
            AssertJUnit.assertEquals("two undos this turn", 2, um.undosLeft());
            AssertJUnit.assertTrue(um.undo(game));
            um.checkpoint(game, you);
            AssertJUnit.assertEquals(1, um.undosLeft());
            AssertJUnit.assertTrue("a second step back in Single step", um.undo(game));
            um.checkpoint(game, you);
            AssertJUnit.assertEquals("back to one Shock on the stack", 1, game.getStack().size());
            System.out.println("[duel-undo] TFR, after two undos: canUndo=" + um.canUndo(you) + " whyNot=" + um.whyNot());
            AssertJUnit.assertFalse("no third undo this turn", um.canUndo(you));
            AssertJUnit.assertEquals("No undos left this turn", um.whyNot());
            for (String line : log) {
                System.out.println("[duel-undo] log: " + line);
            }
            AssertJUnit.assertFalse("the [TFR-Undo] log heard the prompts", log.isEmpty());
        } finally {
            UndoManager.tfr2 = null;
        }
    }

    /** The stream fix: a thread that inherits a stream shares its counter (undo's "randomness used"); its own does not. */
    @Test
    public void ownStreamKeepsOtherThreadsDrawsOut() throws Exception {
        MyRandom.setRandom(new java.util.Random(1));
        final long before = MyRandom.callCount();
        final Thread inherits = new Thread(() -> MyRandom.getRandom().nextInt(10));
        inherits.start();
        inherits.join();
        final long shared = MyRandom.callCount() - before;
        final long mark = MyRandom.callCount();
        final Thread own = new Thread(() -> {
            MyRandom.setRandom(new java.util.Random(2));
            MyRandom.getRandom().nextInt(10);
        });
        own.start();
        own.join();
        System.out.println("[duel-undo] streams: a draw on an inheriting thread counted " + shared + ", on its own stream "
                + (MyRandom.callCount() - mark));
        AssertJUnit.assertEquals("the inherited stream is shared", 1, shared);
        AssertJUnit.assertEquals("its own stream is not", 0, MyRandom.callCount() - mark);
    }
    /**
     * The bug and its fix, end to end: the game runs on a thread that inherited another thread's random stream (as
     * Forge's pooled game thread inherits the render thread's); that other thread draws once while you hold priority
     * (the music's next track). Old code: Undo is lost, "randomness used". Fixed (HostedMatch's line under the rules'
     * ownStream): the game thread draws on its own stream and Undo is kept.
     */
    @Test
    public void anotherThreadsDrawLosesUndoUnlessTheGameThreadHasItsOwnStream() throws Exception {
        final String[] old = runWithADrawElsewhere(false);
        final String[] fixed = runWithADrawElsewhere(true);
        System.out.println("[duel-undo] another thread's draw, old code: canUndo=" + old[0] + " whyNot=" + old[1]);
        System.out.println("[duel-undo] another thread's draw, own stream: canUndo=" + fixed[0] + " whyNot=" + fixed[1]);
        AssertJUnit.assertEquals("old code: Undo lost", "false", old[0]);
        AssertJUnit.assertTrue("old code: the random barrier: " + old[1], old[1] != null && old[1].startsWith("randomness used"));
        AssertJUnit.assertEquals("fixed: Undo kept (" + fixed[1] + ")", "true", fixed[0]);
    }

    /** {canUndo, whyNot} after: checkpoint, your Shock at your own Sailor, a draw on the parent thread, checkpoint. */
    private String[] runWithADrawElsewhere(final boolean ownStream) throws Exception {
        MyRandom.setRandom(new java.util.Random(7));   // the "render thread's" stream, which the game thread inherits
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        addCard("Mountain", you);
        final Card sailor = addCard("Spectral Sailor", you);
        final Card shock = addCardToZone("Shock", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final java.util.concurrent.CountDownLatch cast = new java.util.concurrent.CountDownLatch(1);
        final java.util.concurrent.CountDownLatch drawn = new java.util.concurrent.CountDownLatch(1);
        final String[] out = new String[2];
        final Throwable[] failed = new Throwable[1];
        UndoManager.tfr2 = new UndoManager.Tfr2(2, 2, ownStream, null);
        try {
            final Thread gameThread = new Thread(() -> {
                try {
                    if (UndoManager.tfr2.ownStream()) {   // HostedMatch.startGame's lambda, as on TFR's plane
                        MyRandom.setRandom(new java.security.SecureRandom());
                    }
                    final UndoManager um = game.getUndoManager();
                    um.setMode(UndoManager.Mode.SINGLE_STEP);
                    um.checkpoint(game, you);
                    cast(game, you, shock, sailor);
                    cast.countDown();
                    drawn.await();
                    um.checkpoint(game, you);
                    out[0] = String.valueOf(um.canUndo(you));
                    out[1] = um.whyNot();
                } catch (Throwable t) {
                    failed[0] = t;
                }
            }, "Game-probe");
            gameThread.start();
            cast.await();
            MyRandom.getRandom().nextInt(10);   // the other thread draws while you hold priority
            drawn.countDown();
            gameThread.join();
        } finally {
            UndoManager.tfr2 = null;
        }
        if (failed[0] != null) {
            throw new AssertionError(failed[0]);
        }
        return out;
    }
}
