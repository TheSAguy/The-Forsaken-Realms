package forge.adventure.util;

import forge.adventure.util.InMapAutoSave.Action;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * TFR round 1095 (logs-1123 P3-43): the in-map auto save after a won duel or a reward-screen pickup is written only once
 * the map is back on screen with nothing in flight, and never while a duel, a result, a dialog or a walk-out is pending.
 */
public class InMapAutoSaveTest {
    /** decide() with everything idle except the flags named. */
    private static Action decide(boolean pending, String... set) {
        java.util.List<String> on = java.util.Arrays.asList(set);
        return InMapAutoSave.decide(pending, !on.contains("notInMap"), !on.contains("offScreen"), on.contains("paused"),
                on.contains("dialog"), on.contains("frozen"), on.contains("result"), on.contains("loading"),
                on.contains("leaving"), on.contains("blocked"));
    }

    @Test
    public void nothingPendingDoesNothing() {
        AssertJUnit.assertEquals(Action.NONE, decide(false));
        AssertJUnit.assertEquals(Action.NONE, decide(false, "blocked", "notInMap"));
    }

    @Test
    public void idleMapSaves() {
        AssertJUnit.assertEquals(Action.SAVE, decide(true));
    }

    @Test
    public void waitsWhileAnythingIsInFlight() {
        for (String busy : new String[]{"offScreen", "paused", "dialog", "frozen", "result", "loading", "leaving"})
            AssertJUnit.assertEquals(busy, Action.WAIT, decide(true, busy));
    }

    @Test
    public void dropsOutsideAMapOrWhenSavesAreBlocked() {
        AssertJUnit.assertEquals(Action.DROP, decide(true, "notInMap"));
        AssertJUnit.assertEquals(Action.DROP, decide(true, "blocked"));
        // a blocked save is dropped even while something is in flight: nothing but a load or a new game unblocks it
        AssertJUnit.assertEquals(Action.DROP, decide(true, "blocked", "paused", "offScreen"));
    }

    @Test
    public void requestsBeforeTheSaveAreOneSave() {
        InMapAutoSave.cancel("test start");
        AssertJUnit.assertFalse(InMapAutoSave.isPending());
        InMapAutoSave.request("the win over A");
        InMapAutoSave.request("a pickup");
        AssertJUnit.assertTrue(InMapAutoSave.isPending());
        AssertJUnit.assertEquals("the win over A and a pickup", InMapAutoSave.take());
        AssertJUnit.assertFalse(InMapAutoSave.isPending());
        InMapAutoSave.request("the win over B");
        InMapAutoSave.cancel("a load");
        AssertJUnit.assertFalse(InMapAutoSave.isPending());
        AssertJUnit.assertNull(InMapAutoSave.take());
    }
}
