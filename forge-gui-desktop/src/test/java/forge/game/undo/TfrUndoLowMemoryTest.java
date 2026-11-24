package forge.game.undo;

import java.util.ArrayList;
import java.util.List;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.ai.AITest;
import forge.ai.ComputerUtil;
import forge.game.Game;
import forge.game.GameObject;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * Round 1099 (notes/logs-1124.md P2-7: a phone ran out of memory during the AI's turn while undo held ~49 MB, almost
 * all of it the recorder's baseline): the low-memory valve. The memory watcher's {@code full} calls
 * {@link UndoManager#requestLowMemoryDrop()}; the game thread drops the whole history, baseline included, at its next
 * safe point (a checkpoint, a barrier, an AI rollback mark) and keeps undo off until the heap has headroom. In the
 * engine's package for {@link UndoManager#lowMemoryResume}, the recovery mark, which these tests move to hold undo off.
 */
public class TfrUndoLowMemoryTest extends AITest {

    private static void cast(final Game game, final Player p, final Card spell, final GameObject target) {
        final SpellAbility sa = spell.getSpellAbilities().get(0);
        sa.setActivatingPlayer(p);
        sa.getTargets().add(target);
        ComputerUtil.playStack(sa, p, game);
    }

    private static String kb(final UndoManager um) {
        return "undoKB=" + (um.retainedUndoBytes() >> 10) + " undoBaseKB=" + (um.retainedBaselineBytes() >> 10)
                + " depth=" + um.depth();
    }

    /** The drop frees the baseline, undo stays off while the heap has no headroom, and comes back once it has. */
    @Test
    public void fullDropsTheBaselineAndUndoComesBackWithHeadroom() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Player them = game.getPlayers().get(0);
        for (int i = 0; i < 4; i++) {
            addCard("Mountain", you);
        }
        final Card bears = addCard("Grizzly Bears", them);
        final Card shock1 = addCardToZone("Shock", you, ZoneType.Hand);
        final Card shock2 = addCardToZone("Shock", you, ZoneType.Hand);
        final Card bolt = addCardToZone("Lightning Bolt", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final List<String> log = new ArrayList<>();
        final double resume = UndoManager.lowMemoryResume;
        UndoManager.tfr2 = new UndoManager.Tfr2(2, 2, false, log::add);
        try {
            final UndoManager um = game.getUndoManager();
            um.setMode(UndoManager.Mode.SINGLE_STEP);
            um.checkpoint(game, you);
            cast(game, you, shock1, bears);
            um.checkpoint(game, you);
            final long before = um.retainedUndoBytes(), base = um.retainedBaselineBytes();
            System.out.println("[undo-lowmem] before the drop: " + kb(um));
            AssertJUnit.assertTrue("undo offered before the drop", um.canUndo(you));
            AssertJUnit.assertTrue("a baseline is held", base > 0 && before >= base);

            um.requestLowMemoryDrop();   // the memory watcher's thread in the game; only a flag
            AssertJUnit.assertFalse("no undo once the drop is asked for", um.canUndo(you));
            AssertJUnit.assertEquals("Low memory", um.whyNot());
            AssertJUnit.assertEquals("nothing freed off the game thread", before, um.retainedUndoBytes());

            UndoManager.lowMemoryResume = 0.0;   // the heap never has headroom
            um.checkpoint(game, you);            // the game thread's next safe point
            System.out.println("[undo-lowmem] after the drop: " + kb(um));
            AssertJUnit.assertEquals("the whole history freed", 0, um.retainedUndoBytes());
            AssertJUnit.assertEquals("the baseline freed", 0, um.retainedBaselineBytes());
            AssertJUnit.assertFalse(um.canUndo(you));
            AssertJUnit.assertTrue(um.lowMemory());

            playUntilStackClear(game);
            cast(game, you, shock2, them);
            um.checkpoint(game, you);
            um.checkpoint(game, you);
            System.out.println("[undo-lowmem] held off, two prompts later: " + kb(um));
            AssertJUnit.assertEquals("nothing recorded while held off", 0, um.retainedUndoBytes());
            AssertJUnit.assertFalse(um.canUndo(you));
            AssertJUnit.assertEquals("Low memory", um.whyNot());

            UndoManager.lowMemoryResume = resume;   // headroom again
            um.checkpoint(game, you);               // a new baseline
            System.out.println("[undo-lowmem] recovered: " + kb(um));
            AssertJUnit.assertFalse(um.lowMemory());
            AssertJUnit.assertTrue("a baseline again", um.retainedBaselineBytes() > 0);
            AssertJUnit.assertFalse("one prompt recorded, nothing to undo yet", um.canUndo(you));
            playUntilStackClear(game);
            um.checkpoint(game, you);
            final int stack = game.getStack().size();
            cast(game, you, bolt, them);
            um.checkpoint(game, you);
            AssertJUnit.assertTrue("undo back after headroom: " + um.whyNot(), um.canUndo(you));
            AssertJUnit.assertTrue(um.undo(game));
            AssertJUnit.assertEquals("the Bolt taken back", stack, game.getStack().size());
            AssertJUnit.assertEquals("the Bolt back in hand", 1, game.getCardsIn(ZoneType.Hand).stream()
                    .filter(c -> c.getName().equals("Lightning Bolt")).count());

            System.out.println("[undo-lowmem] log: " + log);
            AssertJUnit.assertTrue(log.stream().anyMatch(l -> l.startsWith("low memory: undo history and its baseline dropped at a prompt")));
            AssertJUnit.assertTrue(log.stream().anyMatch(l -> l.contains("not offered: Low memory")));
            AssertJUnit.assertTrue(log.stream().anyMatch(l -> l.startsWith("memory recovered")));
        } finally {
            UndoManager.tfr2 = null;
            UndoManager.lowMemoryResume = resume;
        }
    }

    /** The prompt that drops the history never rebuilds it, even with headroom: the next one does (no flapping). */
    @Test
    public void theDroppingPromptDoesNotRebuild() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        addCard("Mountain", you);
        game.getAction().checkStateEffects(true);
        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.SINGLE_STEP);
        um.checkpoint(game, you);
        AssertJUnit.assertTrue(um.retainedBaselineBytes() > 0);
        um.requestLowMemoryDrop();
        um.checkpoint(game, you);
        AssertJUnit.assertEquals("dropped, not rebuilt at the same prompt", 0, um.retainedBaselineBytes());
        um.checkpoint(game, you);
        AssertJUnit.assertTrue("rebuilt at the next prompt with headroom", um.retainedBaselineBytes() > 0);
        AssertJUnit.assertFalse(um.lowMemory());
    }

    /**
     * During the AI's turn there is no human prompt: a barrier on the game thread (an AI action, a new step, a draw)
     * acts on the request. One from another thread never touches the recorder; neither does an AI rollback mark.
     */
    @Test
    public void aBarrierOnTheGameThreadDropsItOtherThreadsNever() throws Exception {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Player them = game.getPlayers().get(0);
        addCard("Mountain", you);
        final Card shock = addCardToZone("Shock", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);
        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.SINGLE_STEP);
        um.checkpoint(game, you);    // this thread is the game thread from here
        cast(game, you, shock, them);
        um.checkpoint(game, you);
        final long held = um.retainedUndoBytes();
        AssertJUnit.assertTrue(held > 0);

        um.requestLowMemoryDrop();
        final Thread other = new Thread(() -> um.barrier("Opponent acted"));
        other.start();
        other.join();
        AssertJUnit.assertTrue("a barrier off the game thread frees nothing", um.retainedBaselineBytes() > 0);

        um.barrier("Opponent acted");   // the AI acted, on the game thread
        System.out.println("[undo-lowmem] after a barrier on the game thread: " + kb(um));
        AssertJUnit.assertEquals(0, um.retainedUndoBytes());
        AssertJUnit.assertTrue(um.lowMemory());
        AssertJUnit.assertEquals("Low memory", um.whyNot());
        AssertJUnit.assertNull("still none while held off", um.markForRollback(game));
    }
}
