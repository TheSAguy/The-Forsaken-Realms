package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * TFR round 1108 (log review P3-48): the prompt bar's [TFR-Undo] line printed at every priority pass, because the
 * state went to null (not your priority prompt) and back; it made up 46% of the first 1.31 log. The line now prints
 * only when what is shown changes (the Undo count, hidden versus shown, or the hidden reason), compared with the last
 * line printed, never for the null toggle; each duel prints its first state once.
 */
public class DuelUndoPromptLineTest {
    private static DuelUndo.State undo(int left) {
        return new DuelUndo.State(true, left, null);
    }

    private static DuelUndo.State hidden(String reason) {
        return new DuelUndo.State(false, 2, reason);
    }

    private static void freshDuel() {
        DuelUndo.resetPromptLine();   // beforeMatch's reset, without its config read: the duel's first state prints
    }

    @Test
    public void priorityPassesAwayAndBackPrintNothing() {
        freshDuel();
        AssertJUnit.assertEquals("hidden, a random result", DuelUndo.promptLineIfChanged(hidden("a random result")));
        for (int i = 0; i < 50; i++) {
            AssertJUnit.assertNull("the off toggle never prints", DuelUndo.promptLineIfChanged(null));
            AssertJUnit.assertNull("the same state back prints nothing",
                    DuelUndo.promptLineIfChanged(hidden("a random result")));
        }
    }

    @Test
    public void aChangeOfCountReasonOrShownPrintsOnce() {
        freshDuel();
        AssertJUnit.assertEquals("hidden, a new step", DuelUndo.promptLineIfChanged(hidden("a new step")));
        AssertJUnit.assertNull(DuelUndo.promptLineIfChanged(null));
        AssertJUnit.assertEquals("Undo (2)", DuelUndo.promptLineIfChanged(undo(2)));
        AssertJUnit.assertNull(DuelUndo.promptLineIfChanged(undo(2)));
        AssertJUnit.assertEquals("Undo (1)", DuelUndo.promptLineIfChanged(undo(1)));
        AssertJUnit.assertNull(DuelUndo.promptLineIfChanged(null));
        AssertJUnit.assertEquals("hidden, 2 used this turn", DuelUndo.promptLineIfChanged(hidden("2 used this turn")));
        AssertJUnit.assertEquals("hidden, they acted", DuelUndo.promptLineIfChanged(hidden("they acted")));
        AssertJUnit.assertNull(DuelUndo.promptLineIfChanged(hidden("they acted")));
    }
}
