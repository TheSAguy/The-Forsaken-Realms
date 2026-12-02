package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * TFR round 1118: the [TFR-Stall] watchdog's decisions on a fake clock - one report past the threshold, repeats at 30 s
 * and 60 s, the "stall over" line when a frame begins, and no report while paused, while the render thread idles in
 * GLFW's event pump (a window drag), or after the whole process was stopped (the PC slept).
 */
public class StallWatchTest {
    private static final long[] REPEATS = {30_000, 60_000};

    private static StallWatch.Detector detector() {
        return new StallWatch.Detector(10_000, REPEATS, 1_000);
    }

    /** Ticks once a second from {@code from} to {@code to} (inclusive) with the frame stamp held at {@code frame}. */
    private static int reportsBetween(StallWatch.Detector d, long from, long to, long frame, boolean paused, boolean idle) {
        int reports = 0;
        for (long t = from; t <= to; t += 1_000) {
            StallWatch.Detector.Event e = d.tick(t, frame, paused, () -> idle ? StallWatch.IDLE : 10_000);
            if (e.kind == StallWatch.Detector.Kind.REPORT)
                reports++;
        }
        return reports;
    }

    @Test
    public void normalFramesNeverReport() {
        StallWatch.Detector d = detector();
        for (long t = 1_000; t <= 120_000; t += 1_000)
            AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, d.tick(t, t - 400, false, () -> 10_000L).kind);
    }

    @Test
    public void aFrameUnderTheThresholdNeverReports() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals(0, reportsBetween(d, 1_000, 9_000, 0, false, false));
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, d.tick(10_000, 9_800, false, () -> 10_000L).kind);
    }

    @Test
    public void oneReportAtTheThresholdThenRepeatsAt30And60ThenOver() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals(0, reportsBetween(d, 1_000, 9_000, 0, false, false));
        StallWatch.Detector.Event first = d.tick(10_000, 0, false, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.REPORT, first.kind);
        AssertJUnit.assertEquals(0, first.level);
        AssertJUnit.assertEquals(10_000, first.stalledMs);
        AssertJUnit.assertEquals("nothing new before 30 s", 0, reportsBetween(d, 11_000, 29_000, 0, false, false));
        StallWatch.Detector.Event at30 = d.tick(30_000, 0, false, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.REPORT, at30.kind);
        AssertJUnit.assertEquals(1, at30.level);
        AssertJUnit.assertEquals(0, reportsBetween(d, 31_000, 59_000, 0, false, false));
        StallWatch.Detector.Event at60 = d.tick(60_000, 0, false, () -> 10_000L);
        AssertJUnit.assertEquals(2, at60.level);
        AssertJUnit.assertEquals("never more than three blocks", 0, reportsBetween(d, 61_000, 300_000, 0, false, false));
        StallWatch.Detector.Event over = d.tick(301_000, 300_500, false, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.OVER, over.kind);
        AssertJUnit.assertEquals("from the stalled frame's start to the next frame's", 300_500, over.stalledMs);
        AssertJUnit.assertEquals(0, d.lastOverFrameMs);
    }

    @Test
    public void aFifteenSecondFreezeIsOneReportAndOneOver() {
        StallWatch.Detector d = detector();
        int reports = reportsBetween(d, 1_000, 15_000, 0, false, false);
        AssertJUnit.assertEquals(1, reports);
        StallWatch.Detector.Event over = d.tick(16_000, 15_020, false, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.OVER, over.kind);
        AssertJUnit.assertEquals("15.0", StallWatch.secs(over.stalledMs));
        AssertJUnit.assertEquals("re-armed: frames go on quietly", StallWatch.Detector.Kind.NONE,
                d.tick(17_000, 16_900, false, () -> 10_000L).kind);
    }

    @Test
    public void pausedNeverReportsAndTheNextFrameReArms() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals("minimized a minute", 0, reportsBetween(d, 1_000, 60_000, 0, true, false));
        // restored: the next frame clears the pause flag and stamps a fresh frame
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, d.tick(61_000, 60_500, false, () -> 10_000L).kind);
        AssertJUnit.assertEquals(1, reportsBetween(d, 62_000, 71_000, 60_500, false, false));
    }

    @Test
    public void aPauseEndsAReportedStall() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals(1, reportsBetween(d, 1_000, 12_000, 0, false, false));
        StallWatch.Detector.Event e = d.tick(13_000, 0, true, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.OVER, e.kind);
        AssertJUnit.assertEquals("ended at a pause", e.how);
    }

    @Test
    public void idleInTheEventPumpNeverReportsButAStallAfterItDoes() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals("a 20 s title-bar drag", 0, reportsBetween(d, 1_000, 20_000, 0, false, true));
        // the drag ends inside the same gap and the thread is now stuck in real work
        StallWatch.Detector.Event e = d.tick(21_000, 0, false, () -> 10_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.REPORT, e.kind);
    }

    @Test
    public void worldGenerationGetsItsAllowanceThenOneReport() {
        StallWatch.Detector d = detector();
        // 25.7 s measured in the agent game: no report
        for (long t = 1_000; t <= 25_000; t += 1_000)
            AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, d.tick(t, 0, false, () -> 120_000L).kind);
        AssertJUnit.assertEquals("a quiet end: nothing was reported", StallWatch.Detector.Kind.NONE,
                d.tick(26_000, 25_700, false, () -> 10_000L).kind);
        // one that hangs: reported at 120 s, the 30 s and 60 s repeats it passed are skipped
        StallWatch.Detector h = detector();
        int reports = 0;
        for (long t = 1_000; t <= 119_000; t += 1_000)
            reports += h.tick(t, 0, false, () -> 120_000L).kind == StallWatch.Detector.Kind.REPORT ? 1 : 0;
        AssertJUnit.assertEquals(0, reports);
        StallWatch.Detector.Event e = h.tick(120_000, 0, false, () -> 120_000L);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.REPORT, e.kind);
        AssertJUnit.assertEquals(0, e.level);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, h.tick(121_000, 0, false, () -> 120_000L).kind);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.OVER, h.tick(122_000, 121_500, false, () -> 120_000L).kind);
    }

    @Test
    public void allowanceReadsTheStack() {
        StackTraceElement gen = new StackTraceElement("forge.adventure.world.WorldSave", "generateNewWorld", "W.java", 1);
        StackTraceElement join = new StackTraceElement("java.util.concurrent.CompletableFuture", "join", "C.java", 1);
        StackTraceElement render = new StackTraceElement("forge.Forge", "render", "Forge.java", 1);
        StackTraceElement poll = new StackTraceElement("org.lwjgl.glfw.GLFW", "glfwPollEvents", "GLFW.java", 1);
        AssertJUnit.assertEquals(StallWatch.KNOWN_LONG_MS,
                StallWatch.allowance(new StackTraceElement[] {join, gen, render}, 10_000));
        AssertJUnit.assertEquals("world generation", StallWatch.knownLong(new StackTraceElement[] {join, gen, render}));
        AssertJUnit.assertEquals(10_000, StallWatch.allowance(new StackTraceElement[] {join, render}, 10_000));
        AssertJUnit.assertEquals(StallWatch.IDLE, StallWatch.allowance(new StackTraceElement[] {poll}, 10_000));
    }

    /**
     * Round 1122: the spawn-place load after world generation (WorldStage.enter -> loadPOI, no generateNewWorld frame on
     * the stack) held round 1121's New Game frame 34 s and reported. In the New Game phase it gets the allowance; the same
     * stack outside the phase still reports at 10 s.
     */
    @Test
    public void theNewGamePhaseCoversTheSpawnPlaceLoadButANormalFreezeStillReportsAt10s() {
        StackTraceElement loadPoi = new StackTraceElement("forge.adventure.stage.WorldStage", "loadPOI", "WS.java", 1);
        StackTraceElement enter = new StackTraceElement("forge.adventure.stage.WorldStage", "enter", "WS.java", 1);
        StackTraceElement render = new StackTraceElement("forge.Forge", "render", "Forge.java", 1);
        StackTraceElement poll = new StackTraceElement("org.lwjgl.glfw.GLFW", "glfwPollEvents", "GLFW.java", 1);
        StackTraceElement[] place = {loadPoi, enter, render};
        AssertJUnit.assertEquals(StallWatch.KNOWN_LONG_MS, StallWatch.allowance(place, 10_000, true));
        AssertJUnit.assertEquals("no phase: the threshold", 10_000, StallWatch.allowance(place, 10_000, false));
        AssertJUnit.assertEquals("the event pump is idle even in the phase", StallWatch.IDLE,
                StallWatch.allowance(new StackTraceElement[] {poll}, 10_000, true));

        // round 1121's frame: 34 s in the phase - no report, a quiet end
        StallWatch.Detector d = detector();
        for (long t = 1_000; t <= 34_000; t += 1_000)
            AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE,
                    d.tick(t, 0, false, () -> StallWatch.allowance(place, 10_000, true)).kind);
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE,
                d.tick(35_000, 34_500, false, () -> StallWatch.allowance(place, 10_000, false)).kind);
        // the same frame in a normal game: one report at 10 s
        StallWatch.Detector n = detector();
        AssertJUnit.assertEquals(0, reportsBetween(n, 1_000, 9_000, 0, false, false));
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.REPORT,
                n.tick(10_000, 0, false, () -> StallWatch.allowance(place, 10_000, false)).kind);
    }

    /** Round 1122: the phase ends at the frame after the first adventure frame drawn, and logs the sequence's frames. */
    @Test
    public void theNewGamePhaseEndsAfterTheFirstWorldFrame() {
        StallWatch.Phase p = new StallWatch.Phase();
        AssertJUnit.assertFalse(p.active());
        AssertJUnit.assertNull("no phase, no line", p.frame(1_000, 900));
        // the New Game's frame began at 10.000 s; generation begins inside it at 10.100 s
        p.begin("new game", 10_100, 10_000);
        AssertJUnit.assertTrue(p.active());
        p.worldFrame(); // the shortest shape: the long frame itself draws the world
        // the phase ends at the NEXT frame start - the 34 s frame (generation and the spawn place) ends at 44 s
        String line = p.frame(44_000, 10_000);
        AssertJUnit.assertNotNull(line);
        AssertJUnit.assertFalse(p.active());
        AssertJUnit.assertTrue(line, line.startsWith("new game: 34.0 s from its first frame to the end of the first frame drawn after it"));
        AssertJUnit.assertTrue(line, line.contains("the longest 34.0 s (frames over 1 s: 34.0 s;"));

        // the usual shape: the long frame, a transition frame, the first adventure frame, then the frame after it
        p.begin("new game", 1_100, 1_000);
        AssertJUnit.assertNull(p.frame(32_000, 1_000)); // generation and the spawn place: 31 s
        AssertJUnit.assertNull(p.frame(32_020, 32_000)); // a transition frame
        p.worldFrame(); // the frame that began at 32.020 draws the world
        AssertJUnit.assertTrue(p.active());
        String end = p.frame(33_500, 32_020); // the first adventure frame took 1.48 s
        AssertJUnit.assertFalse(p.active());
        AssertJUnit.assertTrue(end, end.contains("32.5 s from its first frame to the end of the first frame drawn after it, 3 frame(s)"));
        AssertJUnit.assertTrue(end, end.contains("frames over 1 s: 31.0 s, 1.5 s;"));
    }

    /** Round 1122: a New Game that never reaches the world (generation failed) drops the phase after the allowance. */
    @Test
    public void theNewGamePhaseIsDroppedWithNoWorldFrame() {
        StallWatch.Phase p = new StallWatch.Phase();
        p.begin("new game", 1_000, 900);
        long t = 1_000;
        for (; t <= 1_000 + StallWatch.KNOWN_LONG_MS; t += 1_000)
            AssertJUnit.assertNull(p.frame(t, t - 16));
        AssertJUnit.assertTrue(p.active());
        String line = p.frame(t, t - 16);
        AssertJUnit.assertNotNull(line);
        AssertJUnit.assertTrue(line, line.contains("no frame drawn"));
        AssertJUnit.assertFalse("a later freeze reports at the threshold", p.active());
    }

    @Test
    public void aStoppedProcessStartsTheClockOver() {
        StallWatch.Detector d = detector();
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.NONE, d.tick(1_000, 900, false, () -> 10_000L).kind);
        // the PC slept an hour: the next tick is late, and the last frame is an hour old
        AssertJUnit.assertEquals(StallWatch.Detector.Kind.SUSPENDED, d.tick(3_601_000, 900, false, () -> 10_000L).kind);
        AssertJUnit.assertEquals("woke up: no report for the sleep", 0,
                reportsBetween(d, 3_602_000, 3_610_000, 900, false, false));
        StallWatch.Detector.Event e = d.tick(3_611_000, 900, false, () -> 10_000L);
        AssertJUnit.assertEquals("but a stall after waking still counts", StallWatch.Detector.Kind.REPORT, e.kind);
        AssertJUnit.assertEquals("counted from the wake-up, not the hour asleep", 10_000, e.stalledMs);
    }

    @Test
    public void idleTopReadsTheLoopAndThePumpOnly() {
        StackTraceElement poll = new StackTraceElement("org.lwjgl.glfw.GLFW", "glfwPollEvents", "GLFW.java", 1);
        StackTraceElement jni = new StackTraceElement("org.lwjgl.system.JNI", "invokeV", "JNI.java", 1);
        StackTraceElement sleep = new StackTraceElement("java.lang.Thread", "sleep", "Thread.java", 1);
        StackTraceElement loop = new StackTraceElement("com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application", "loop", "L.java", 1);
        StackTraceElement swap = new StackTraceElement("org.lwjgl.glfw.GLFW", "glfwSwapBuffers", "GLFW.java", 1);
        StackTraceElement render = new StackTraceElement("forge.Forge", "render", "Forge.java", 1);
        StackTraceElement write = new StackTraceElement("java.io.FileOutputStream", "writeBytes", "F.java", 1);
        StackTraceElement multiplex = new StackTraceElement("forge.util.MultiplexOutputStream", "write", "M.java", 1);
        AssertJUnit.assertTrue("event pump", StallWatch.idleTop(new StackTraceElement[] {jni, poll, loop}));
        AssertJUnit.assertTrue("idle sleep", StallWatch.idleTop(new StackTraceElement[] {sleep, loop}));
        AssertJUnit.assertFalse("a swap that hangs is a stall", StallWatch.idleTop(new StackTraceElement[] {jni, swap, loop}));
        AssertJUnit.assertFalse("a frame", StallWatch.idleTop(new StackTraceElement[] {sleep, render, loop}));
        AssertJUnit.assertFalse("a blocked console write",
                StallWatch.idleTop(new StackTraceElement[] {write, multiplex, render, loop}));
    }

    @Test
    public void launcherKind() {
        AssertJUnit.assertEquals("exe", SessionLog.launcherKind("javaw.exe", "-", false, null));
        AssertJUnit.assertEquals("cmd", SessionLog.launcherKind("java.exe", "cmd.exe", false, null));
        AssertJUnit.assertEquals("java", SessionLog.launcherKind("java.exe", "powershell.exe", false, null));
        AssertJUnit.assertEquals("agent", SessionLog.launcherKind("javaw.exe", "-", true, null));
        AssertJUnit.assertEquals("java", SessionLog.launcherKind("java", "bash", false, null));
        // round 1119: TFR's .cmd starts javaw and declares itself; its cmd.exe is gone by the start line
        AssertJUnit.assertEquals("cmd", SessionLog.launcherKind("javaw.exe", "-", false, "cmd"));
        AssertJUnit.assertEquals("cmdjava", SessionLog.launcherKind("java.exe", "cmd.exe", false, "cmdjava"));
        AssertJUnit.assertEquals("agent", SessionLog.launcherKind("javaw.exe", "-", true, "cmd"));
        AssertJUnit.assertEquals("exe", SessionLog.launcherKind("javaw.exe", "-", false, "x y"));
    }
}
