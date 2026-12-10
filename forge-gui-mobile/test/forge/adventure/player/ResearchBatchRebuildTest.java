package forge.adventure.player;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.testng.AssertJUnit;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

/**
 * TFR round 1134 (logs-1210 P3-66): gnomedoom's day tick finished 98 research sets in one call, and the reward pool and
 * printing index were rebuilt once per set (98 rebuilds, 10,575 ms, an 11.5 s freeze). Now each set keeps its own
 * effects and the rebuild runs once after the loop, and only when a set finished.
 */
public class ResearchBatchRebuildTest {

    private int rebuilds;

    @BeforeMethod
    public void reset() {
        rebuilds = 0;
    }

    @Test
    public void ninetyEightFinishedSetsRebuildOnce() {
        Map<String, Integer> running = new LinkedHashMap<>();
        for (int i = 0; i < 106; i++)
            running.put("S" + i, 1);
        List<String> done = new ArrayList<>();
        // the first 98 are finished, the last 8 still have days left (106 running, as in the player's save)
        int completed = AdventurePlayer.completeFinishedResearch(running,
                code -> Integer.parseInt(code.substring(1)) < 98 ? 0 : 3, done::add, 7, () -> rebuilds++);
        AssertJUnit.assertEquals(98, completed);
        AssertJUnit.assertEquals("every finished set gets its own effects", 98, done.size());
        AssertJUnit.assertEquals("in order", "S0", done.get(0));
        AssertJUnit.assertEquals("S97", done.get(97));
        AssertJUnit.assertEquals("one rebuild for the batch", 1, rebuilds);
        AssertJUnit.assertEquals("the unfinished sets keep running", 8, running.size());
        AssertJUnit.assertFalse(running.containsKey("S0"));
        AssertJUnit.assertTrue(running.containsKey("S98"));
    }

    @Test
    public void noFinishedSetNoRebuild() {
        Map<String, Integer> running = new LinkedHashMap<>();
        running.put("M15", 1);
        running.put("SHM", 2);
        List<String> done = new ArrayList<>();
        int completed = AdventurePlayer.completeFinishedResearch(running, code -> 2, done::add, 3, () -> rebuilds++);
        AssertJUnit.assertEquals(0, completed);
        AssertJUnit.assertTrue(done.isEmpty());
        AssertJUnit.assertEquals(0, rebuilds);
        AssertJUnit.assertEquals(2, running.size());
    }

    @Test
    public void theSetIsOutOfTheRunningMapBeforeItsEffectsRun() {
        Map<String, Integer> running = new LinkedHashMap<>();
        running.put("M15", 1);
        int completed = AdventurePlayer.completeFinishedResearch(running, code -> 0,
                code -> AssertJUnit.assertFalse("removed first, as before", running.containsKey(code)), 7, () -> rebuilds++);
        AssertJUnit.assertEquals(1, completed);
        AssertJUnit.assertEquals(1, rebuilds);
    }

    @Test
    public void theRebuildRunsAfterTheLastSetsEffects() {
        Map<String, Integer> running = new LinkedHashMap<>();
        running.put("M15", 1);
        running.put("SHM", 1);
        List<String> order = new ArrayList<>();
        AdventurePlayer.completeFinishedResearch(running, code -> 0, order::add, 7, () -> order.add("rebuild"));
        AssertJUnit.assertEquals(java.util.Arrays.asList("M15", "SHM", "rebuild"), order);
    }
}
