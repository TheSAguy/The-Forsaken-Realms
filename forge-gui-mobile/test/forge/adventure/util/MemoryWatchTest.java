package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.AfterMethod;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.List;

/**
 * TFR round 1111 (notes/logs-1130.md P3-51): a full heap drops the duel's undo only when the memory is really held.
 * Synthetic heaps on a phone's 512 MB, one sample every 2 s as the timer takes them: a churning heap (the 76f7ea0e
 * phone: lows of 252-342 MB, highs of 488-511 MB) drops nothing; P2-7's shape (logs-1124: a low of 430 MB at its
 * {@code full} line) drops at once; a live set that climbs fast within the minute drops within 8 s of reaching 90%; a
 * crossing held back as garbage still drops once the low catches up, though the heap never re-armed {@code full}; and
 * the test-only full mark still drops at once (round 1099's agent probe).
 */
public class MemoryWatchTest {
    private static final long MB = 1L << 20;
    private static final long MAX = 512 * MB;
    private static final long T0 = 10_000_000L;

    /** The sample index and test of each drop request. */
    private final List<int[]> drops = new ArrayList<>();
    private int at;

    @BeforeMethod
    public void fresh() {
        System.clearProperty("tfr.memoryWatch.fullAt");
        MemoryWatch.resetForTest();
        MemoryWatch.undoDropper = held -> drops.add(new int[]{at, held});
        drops.clear();
        at = 0;
    }

    @AfterMethod
    public void restore() {
        System.clearProperty("tfr.memoryWatch.fullAt");
        MemoryWatch.resetForTest();
    }

    private void feed(long usedMb) {
        MemoryWatch.sample(usedMb * MB, MAX, T0 + at * 2_000L);
        at++;
    }

    /** A sawtooth: from each low, up by {@code step} MB a sample until 488 MB or more (capped at 511), then collected. */
    private int churn(long[] lows, long step, int samples) {
        int fullSamples = 0, i = 0;
        long used = lows[0];
        while (samples-- > 0) {
            feed(used);
            if (used >= 486)
                fullSamples++;
            used = used >= 488 ? lows[++i % lows.length] : Math.min(511, used + step);
        }
        return fullSamples;
    }

    @Test
    public void churnDropsNothing() {
        long[] lows = {252, 300, 342, 280, 318, 265};
        for (long step : new long[]{20, 40, 80}) { // 10, 20 and 40 MB a second
            fresh();
            int full = churn(lows, step, 300); // ten minutes
            AssertJUnit.assertTrue("the heap reached the full mark (" + full + " samples at " + step + " MB a sample)", full >= 10);
            AssertJUnit.assertEquals("drops on churn at " + step + " MB a sample", 0, drops.size());
        }
    }

    @Test
    public void p27ShapeDropsAtOnce() {
        // logs-1124 P2-7: the heap lines before the OOM sat at 443-455 MB and the full line read used=511 floor=430
        long[] saw = {455, 443, 470, 430, 448, 462, 437, 451};
        for (int i = 0; i < 30; i++)
            feed(saw[i % saw.length]);
        AssertJUnit.assertEquals("no drop under the full mark", 0, drops.size());
        feed(511);
        AssertJUnit.assertEquals("dropped on the first full sample", 1, drops.size());
        AssertJUnit.assertEquals(30, drops.get(0)[0]);
        AssertJUnit.assertEquals(MemoryWatch.HELD_MINUTE, drops.get(0)[1]);
    }

    @Test
    public void fastClimbDropsWithin8Seconds() {
        churn(new long[]{252, 300, 342}, 40, 60); // two minutes of churn: the minute's low stays near 252 MB
        AssertJUnit.assertEquals(0, drops.size());
        int first90 = -1;
        long[] climb = {300, 380, 470, 490, 500, 505, 511, 480, 511, 495, 511, 511};
        for (long used : climb) {
            if (first90 < 0 && used >= 461)
                first90 = at;
            feed(used);
        }
        AssertJUnit.assertFalse("dropped", drops.isEmpty());
        int[] drop = drops.get(0);
        AssertJUnit.assertEquals("by the last 8 s, not the minute", MemoryWatch.HELD_PINNED, drop[1]);
        AssertJUnit.assertEquals("on the 5th sample at 90% or more", first90 + MemoryWatch.PINNED_SAMPLES - 1, drop[0]);
    }

    @Test
    public void heldBackCrossingDropsOnceTheLowCatchesUp() {
        churn(new long[]{300}, 40, 30); // a minute of churn
        // the live set climbs to 430 MB and the heap saws 430-511 MB, never back under 78%, so `full` never re-arms;
        // it never stays at 90% for 8 s either, so only the minute's low can find it held
        long[] saw = {430, 511, 440, 505, 435, 498, 445, 511};
        int lastLow = at - 1;
        for (int i = 0; i < 60 && drops.isEmpty(); i++)
            feed(saw[i % saw.length]);
        AssertJUnit.assertFalse("dropped without a new crossing", drops.isEmpty());
        AssertJUnit.assertEquals(MemoryWatch.HELD_MINUTE, drops.get(0)[1]);
        AssertJUnit.assertTrue("within a minute and a sample of the last low (" + (drops.get(0)[0] - lastLow) + ")",
                drops.get(0)[0] - lastLow <= 31);
    }

    @Test
    public void testFullMarkStillDropsAtOnce() {
        System.setProperty("tfr.memoryWatch.fullAt", "0.05");
        feed(60); // 12% of the heap, the agent probe's desktop shape
        AssertJUnit.assertEquals(1, drops.size());
    }

    @Test
    public void bothBarsOnTheirEdges() {
        double full = 0.95;
        for (int i = 0; i < 30; i++)
            MemoryWatch.sample(400 * MB, MAX, T0 + i * 2_000L); // 400 MB is 78.1%
        AssertJUnit.assertEquals(MemoryWatch.HELD_MINUTE, MemoryWatch.heldBy(500 * MB, MAX, full));
        MemoryWatch.resetForTest();
        for (int i = 0; i < 30; i++)
            MemoryWatch.sample((i % 2 == 0 ? 398 : 470) * MB, MAX, T0 + i * 2_000L);
        AssertJUnit.assertEquals("a low just under 78%, the last 8 s not all at 90%", MemoryWatch.GARBAGE,
                MemoryWatch.heldBy(470 * MB, MAX, full));
    }
}
