package forge.adventure.util;

import forge.gui.GuiBase;

import java.io.OutputStream;
import java.lang.management.LockInfo;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.function.LongSupplier;

/**
 * Round 1118 (notes/logs-1201b.md P2-8 and P3-54: a desktop 1.31 game froze while building loot after a world-map win,
 * lived 24 s more and was closed, and nothing in the log said where the render thread was stuck): {@code [TFR-Stall]},
 * a watchdog that LOGS a frozen render thread. It never acts on the game.
 *
 * <p>{@link #frame} stamps the start of every frame (one line at the top of {@code Forge.render}). A daemon thread looks
 * once a second. When no new frame has begun for {@link #THRESHOLD_MS} it prints one block: how long, the render
 * thread's state and stack (trimmed at the libGDX loop), the lock it waits on and that lock's owner, any deadlock
 * ({@code ThreadMXBean.findDeadlockedThreads}), the other busy threads' top frames, and the heap. A stall still going at
 * 30 s and 60 s gets a short block each (the render stack's top, so a moving stall shows it moved). When a frame begins
 * again: {@code [TFR-Stall] stall over after N s}.
 *
 * <p>No false alarms:
 * <ul>
 * <li>Not armed while the app is paused (Forge.pause, through {@link SessionLog#end}: minimized, or an exit under way);
 * the next frame re-arms it.</li>
 * <li>No report while the render thread sits in GLFW's event pump or the backend loop's idle sleep: that is Windows
 * holding the loop (a title-bar drag or a resize runs a modal loop inside glfwPollEvents), not a frame.</li>
 * <li>Known long loads on the render thread get {@link #KNOWN_LONG_MS} before a report: world generation
 * ({@code WorldSave.generateNewWorld} joins its biome workers on the render thread; 25.7 s in the agent game), and since
 * round 1122 the whole New Game sequence, a phase ({@link #beginNewGame}) from world generation to the end of the first
 * adventure frame drawn after it - the start place's map loads in the same frame as generation, outside the stack rule. Only a frame that
 * runs while the phase is on gets the allowance; a freeze in a normal game reports at {@link #THRESHOLD_MS}.</li>
 * <li>A watcher tick that comes 5 s late means the whole process was stopped (the PC slept, a debugger): the clock
 * starts over, nothing is printed.</li>
 * <li>The threshold: measured in the agent game at a 1 s threshold (MOD_CHANGELOG round 1118), a save load, a 50x
 * duel, its payout and a save never held one frame 1 s; world generation held one frame 25.7 s.</li>
 * </ul>
 *
 * <p>The block goes straight into forge.log's file stream, not through System.out: when the console is what blocks
 * (the .cmd launcher runs java.exe, and a console in QuickEdit selection blocks every write to it, holding System.out's
 * lock), a println here would block too, and the log would show nothing again. Desktop only (Android has its own ANR
 * and {@code [TFR-ExitReason]}). Never throws.
 *
 * <p>Test-only system properties, absent in a release: {@code tfr.stall.ms} sets the threshold (to measure long frames),
 * {@code tfr.stall.selftest=S[:F]} sleeps the render thread F seconds (default 15) once, S seconds after the watch starts.
 */
public final class StallWatch {
    static final long THRESHOLD_MS = 10_000;
    /** A known long load's allowance (world generation: 25.7 s measured on the agent PC; a slow PC 4x that). */
    static final long KNOWN_LONG_MS = 120_000;
    /** {@link #allowance}: the render thread is idle in the loop, not in a frame. */
    static final long IDLE = -1;
    private static final String[] KNOWN_LONG = {
            "forge.adventure.world.WorldSave.generateNewWorld", "world generation"};
    static final long[] REPEAT_MS = {30_000, 60_000};
    private static final long TICK_MS = 1_000;
    static final long LATE_TICK_MS = 5_000;
    private static final int RENDER_FRAMES = 40;
    private static final int REPEAT_FRAMES = 12;
    private static final int BUSY_THREADS = 8;
    private static final String TAG = "[TFR-Stall] ";

    /** Set by the render thread every frame. */
    private static volatile long lastFrameMs;
    private static volatile Thread renderThread;
    private static volatile boolean paused;
    private static volatile long selfTestAtMs;
    private static long selfTestFreezeMs;
    private static Thread watcher;
    /** Round 1122: the New Game sequence (render thread writes, the watcher reads {@link Phase#active}). */
    private static final Phase NEW_GAME = new Phase();

    private StallWatch() {
    }

    /** Forge.render, first thing in every frame: two field writes. */
    public static void frame() {
        long now = nowMs();
        if (renderThread == null)
            renderThread = Thread.currentThread();
        if (NEW_GAME.active()) {
            String over = NEW_GAME.frame(now, lastFrameMs);
            if (over != null)
                emit(TAG + over);
        }
        lastFrameMs = now;
        if (paused)
            paused = false;
        if (selfTestAtMs != 0 && now >= selfTestAtMs) {
            selfTestAtMs = 0;
            selfTestSleep();
        }
    }

    /**
     * Round 1122, World.generateNew (New Game and New Game+): the New Game sequence begins - world generation, the start
     * place's map and the first adventure frame get {@link #KNOWN_LONG_MS}. Ends on its own at the frame after the first
     * adventure frame ({@link #adventureFrame}), or {@link #KNOWN_LONG_MS} after it began if no frame is drawn (a failed
     * generation). Render thread only; a no-op cost when the watch is not running.
     */
    public static void beginNewGame() {
        NEW_GAME.begin("new game", nowMs(), lastFrameMs);
    }

    /**
     * Round 1122, Forge.render, an adventure frame about to draw (no transition or splash in front): the first one after
     * a New Game - the world map, the start place, or a scene the start opens over them (the welcome text) - ends the New
     * Game phase at the next frame's start (so this frame, the first one drawn, is still in). Any scene counts: a phase
     * left open behind a scene that waits for the player would give a real freeze there the long allowance.
     */
    public static void adventureFrame() {
        if (NEW_GAME.active())
            NEW_GAME.worldFrame();
    }

    /** SessionLog.end: "pause" (minimized, alt-tab out of fullscreen) and "exit" disarm until the next frame. */
    public static void onPause() {
        paused = true;
    }

    /** SessionLog.onStart, once per launch; desktop only. */
    public static synchronized void start() {
        if (watcher != null || GuiBase.isAndroid() || GuiBase.isIOS())
            return;
        try {
            long threshold = Math.max(500, Long.getLong("tfr.stall.ms", THRESHOLD_MS));
            String selfTest = System.getProperty("tfr.stall.selftest");
            if (selfTest != null && !selfTest.isEmpty()) {
                String[] parts = selfTest.split(":");
                selfTestFreezeMs = (parts.length > 1 ? Long.parseLong(parts[1].trim()) : 15) * 1000;
                selfTestAtMs = nowMs() + Long.parseLong(parts[0].trim()) * 1000;
                emit(TAG + "self-test armed (tfr.stall.selftest=" + selfTest + "): the render thread sleeps "
                        + selfTestFreezeMs / 1000 + " s once, " + parts[0].trim() + " s from now");
            }
            if (threshold != THRESHOLD_MS)
                emit(TAG + "threshold " + threshold + " ms (tfr.stall.ms; the release uses " + THRESHOLD_MS + ")");
            Detector detector = new Detector(threshold, REPEAT_MS, TICK_MS);
            watcher = new Thread(() -> watch(detector), "TFR-StallWatch");
            watcher.setDaemon(true);
            watcher.setPriority(Thread.MAX_PRIORITY);
            watcher.start();
        } catch (Throwable t) {
            emit(TAG + "watch not started: " + t);
        }
    }

    private static void watch(Detector detector) {
        while (true) {
            try {
                Thread.sleep(TICK_MS);
                Thread render = renderThread;
                if (render == null)
                    continue;
                long threshold = detector.threshold;
                Detector.Event event = detector.tick(nowMs(), lastFrameMs, paused,
                        () -> allowance(render.getStackTrace(), threshold, NEW_GAME.active()));
                switch (event.kind) {
                    case REPORT -> emit(event.level == 0 ? fullReport(render, event.stalledMs, detector.stallStartMs)
                            : repeatReport(render, event.stalledMs));
                    case OVER -> emit(TAG + "stall over after " + secs(event.stalledMs) + " s (the frame that began at "
                            + clock(detector.lastOverFrameMs) + " " + event.how + ")");
                    default -> {
                    }
                }
            } catch (InterruptedException e) {
                return;
            } catch (Throwable t) {
                emit(TAG + "watch error (the watch goes on): " + t);
            }
        }
    }

    /**
     * The decisions, apart from threads and clocks so a test drives them with plain numbers: {@link #tick} gets the
     * watcher's time, the render thread's last frame stamp, the pause flag, and the render stack's allowance (asked only
     * once the threshold has passed): {@link #IDLE} for "idle in the loop, not in a frame", else the ms this stack may
     * hold a frame (the threshold, or {@link #KNOWN_LONG_MS} for a known long load).
     */
    static final class Detector {
        enum Kind { NONE, REPORT, OVER, SUSPENDED }

        static final class Event {
            static final Event NONE = new Event(Kind.NONE, -1, 0, null);
            final Kind kind;
            /** REPORT: 0 the first block, 1.. the repeats. */
            final int level;
            final long stalledMs;
            final String how;

            Event(Kind kind, int level, long stalledMs, String how) {
                this.kind = kind;
                this.level = level;
                this.stalledMs = stalledMs;
                this.how = how;
            }
        }

        final long threshold;
        private final long[] repeats;
        private final long tick;
        private long lastTick = -1;
        /** A frame stamp older than this does not count (set when the process was found stopped). */
        private long floor = Long.MIN_VALUE;
        /** 0: no stall reported; 1: the first block; 1 + i: repeat i. */
        private int reported;
        /** The stalled frame's stamp (a new stamp ends the stall). */
        long stalledFrameMs;
        /** When the stall is counted from: the frame's start, or the wake-up after a stopped process. */
        long stallStartMs;
        long lastOverFrameMs;

        Detector(long threshold, long[] repeats, long tick) {
            this.threshold = threshold;
            this.repeats = repeats;
            this.tick = tick;
        }

        Event tick(long now, long frameMs, boolean paused, LongSupplier allowance) {
            boolean late = lastTick >= 0 && now - lastTick > tick + LATE_TICK_MS;
            lastTick = now;
            if (late) {
                // the watcher itself did not run: the whole process was stopped (sleep, hibernate, a debugger)
                floor = now;
                if (reported > 0)
                    return over(now - stallStartMs, "ended while the process was stopped");
                return new Event(Kind.SUSPENDED, -1, 0, null);
            }
            if (reported > 0) {
                if (frameMs != stalledFrameMs)
                    return over(frameMs - stallStartMs, "finished");
                if (paused)
                    return over(now - stallStartMs, "ended at a pause");
                int next = reported - 1;
                if (next < repeats.length && now - stallStartMs >= repeats[next]) {
                    reported++;
                    return new Event(Kind.REPORT, reported - 1, now - stallStartMs, null);
                }
                return Event.NONE;
            }
            if (paused)
                return Event.NONE;
            long start = Math.max(frameMs, floor);
            long age = now - start;
            if (age < threshold)
                return Event.NONE;
            long allowed = allowance.getAsLong();
            if (allowed == IDLE || age < allowed)
                return Event.NONE; // a window drag, the idle loop, or a known long load; asked again next tick
            reported = 1;
            while (reported - 1 < repeats.length && repeats[reported - 1] <= age)
                reported++; // a known long load reported late: the repeats it passed are not printed
            stalledFrameMs = frameMs;
            stallStartMs = start;
            return new Event(Kind.REPORT, 0, age, null);
        }

        private Event over(long stalledMs, String how) {
            reported = 0;
            lastOverFrameMs = stallStartMs;
            return new Event(Kind.OVER, -1, Math.max(0, stalledMs), how);
        }
    }

    // ---- the report ------------------------------------------------------------------------------------------------

    /** How long this render stack may hold a frame: {@link #IDLE}, {@link #KNOWN_LONG_MS} or the threshold. */
    static long allowance(StackTraceElement[] stack, long threshold) {
        return allowance(stack, threshold, false);
    }

    /** Round 1122: {@code newGame} - the New Game phase is on, so any frame gets {@link #KNOWN_LONG_MS}. */
    static long allowance(StackTraceElement[] stack, long threshold, boolean newGame) {
        if (idleTop(stack))
            return IDLE;
        return newGame || knownLong(stack) != null ? Math.max(threshold, KNOWN_LONG_MS) : threshold;
    }

    /**
     * Round 1122: a phase of frames that may each run long (today the New Game sequence), driven with plain numbers so a
     * test can walk it. {@link #frame} is each new frame's start; it closes the phase at the frame after the first world
     * frame, or drops it {@link #KNOWN_LONG_MS} after it began, and returns the one line to log then (the measurement:
     * the sequence's time, its longest frame, every frame over 1 s).
     */
    static final class Phase {
        private volatile String what;
        private long beganMs;
        /** The start of the frame the phase began in. */
        private long firstFrameMs;
        private long longestMs;
        private int frames;
        private final StringBuilder longFrames = new StringBuilder();
        private boolean worldSeen;

        void begin(String what, long now, long frameMs) {
            this.beganMs = now;
            this.firstFrameMs = frameMs != 0 && frameMs <= now ? frameMs : now; // 0: no frame yet
            this.longestMs = 0;
            this.frames = 0;
            this.longFrames.setLength(0);
            this.worldSeen = false;
            this.what = what;
        }

        boolean active() {
            return what != null;
        }

        void worldFrame() {
            if (what != null)
                worldSeen = true;
        }

        /** A frame begins at {@code now}; the one before it began at {@code previousFrameMs}. The closing line, or null. */
        String frame(long now, long previousFrameMs) {
            String name = what;
            if (name == null)
                return null;
            long length = now - Math.max(previousFrameMs, firstFrameMs);
            frames++;
            longestMs = Math.max(longestMs, length);
            if (length >= 1_000)
                longFrames.append(longFrames.length() == 0 ? "" : ", ").append(secs(length)).append(" s");
            if (worldSeen) {
                what = null;
                return name + ": " + secs(now - firstFrameMs) + " s from its first frame to the end of the first frame"
                        + " drawn after it, " + frames + " frame(s), the longest " + secs(longestMs) + " s (frames over 1 s: "
                        + (longFrames.length() == 0 ? "none" : longFrames) + "; allowance " + KNOWN_LONG_MS / 1000 + " s)";
            }
            if (now - beganMs > KNOWN_LONG_MS) {
                what = null;
                return name + ": no frame drawn " + secs(now - beganMs) + " s after it began - the phase is dropped, a"
                        + " long frame reports at the threshold again";
            }
            return null;
        }
    }

    /** The known long load this stack is in ("world generation"), or null. */
    static String knownLong(StackTraceElement[] stack) {
        for (StackTraceElement e : stack) {
            String at = e.getClassName() + "." + e.getMethodName();
            for (int i = 0; i < KNOWN_LONG.length; i += 2)
                if (at.equals(KNOWN_LONG[i]))
                    return KNOWN_LONG[i + 1];
        }
        return null;
    }

    /** The render thread is between frames, in GLFW's event pump or the backend loop's sleep (not a stalled frame). */
    static boolean idleTop(StackTraceElement[] stack) {
        for (StackTraceElement e : stack) {
            String cls = e.getClassName();
            if (cls.startsWith("java.") || cls.startsWith("jdk.") || cls.startsWith("sun."))
                continue; // Thread.sleep and friends: look at their caller
            if (cls.equals("org.lwjgl.glfw.GLFW"))
                return e.getMethodName().equals("glfwPollEvents") || e.getMethodName().equals("glfwWaitEvents")
                        || e.getMethodName().equals("glfwWaitEventsTimeout");
            if (cls.startsWith("org.lwjgl.system."))
                continue; // JNI glue under a GLFW call
            return cls.equals("com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application") && e.getMethodName().equals("loop");
        }
        return false;
    }

    private static String fullReport(Thread render, long stalledMs, long frameMs) {
        String nl = System.lineSeparator();
        StringBuilder sb = new StringBuilder();
        ThreadMXBean mx = ManagementFactory.getThreadMXBean();
        ThreadInfo info = threadInfo(mx, render.getId(), true);
        StackTraceElement[] stack = info != null ? info.getStackTrace() : render.getStackTrace();
        String known = knownLong(stack);
        sb.append(TAG).append("the render thread has not finished a frame for ").append(secs(stalledMs))
                .append(" s (the frame began at ").append(clock(frameMs)).append(") ")
                .append(known == null ? (NEW_GAME.active() ? "in the New Game sequence, past its " + KNOWN_LONG_MS / 1000
                        + " s allowance " : "") : "in " + known + ", past its " + KNOWN_LONG_MS / 1000 + " s allowance ")
                .append(heap()).append(" threads=").append(mx.getThreadCount());
        sb.append(nl).append(TAG).append("  render thread \"").append(render.getName()).append("\" ")
                .append(state(info, render)).append(':');
        appendStack(sb, stack, RENDER_FRAMES);
        long ownerId = info != null ? info.getLockOwnerId() : -1;
        if (ownerId > 0) {
            ThreadInfo owner = threadInfo(mx, ownerId, true);
            if (owner != null) {
                sb.append(nl).append(TAG).append("  lock owner \"").append(owner.getThreadName()).append("\" ")
                        .append(state(owner, null)).append(':');
                appendStack(sb, owner.getStackTrace(), RENDER_FRAMES / 2);
            }
        }
        sb.append(nl).append(TAG).append("  deadlock: ").append(deadlocks(mx));
        List<String> busy = busyThreads(mx, render.getId(), ownerId);
        sb.append(nl).append(TAG).append("  other busy threads: ").append(busy.isEmpty() ? "none" : busy.size());
        for (String b : busy)
            sb.append(nl).append(TAG).append("    ").append(b);
        return sb.toString();
    }

    private static String repeatReport(Thread render, long stalledMs) {
        StringBuilder sb = new StringBuilder();
        ThreadInfo info = threadInfo(ManagementFactory.getThreadMXBean(), render.getId(), false);
        sb.append(TAG).append("still stalled after ").append(secs(stalledMs)).append(" s ").append(heap())
                .append(" render thread ").append(state(info, render)).append(':');
        appendStack(sb, info != null ? info.getStackTrace() : render.getStackTrace(), REPEAT_FRAMES);
        return sb.toString();
    }

    private static ThreadInfo threadInfo(ThreadMXBean mx, long id, boolean locks) {
        try {
            ThreadInfo[] infos = mx.getThreadInfo(new long[] {id}, locks && mx.isObjectMonitorUsageSupported(),
                    locks && mx.isSynchronizerUsageSupported());
            return infos.length > 0 ? infos[0] : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String state(ThreadInfo info, Thread thread) {
        if (info == null)
            return thread == null ? "?" : thread.getState().toString();
        StringBuilder sb = new StringBuilder(info.getThreadState().toString());
        if (info.isInNative())
            sb.append(" (in native code)");
        LockInfo lock = info.getLockInfo();
        if (lock != null) {
            sb.append(" on ").append(lock);
            if (info.getLockOwnerName() != null)
                sb.append(" held by \"").append(info.getLockOwnerName()).append('"');
        }
        return sb.toString();
    }

    /** The top frames, stopping after the backend's loop (the frames under it are always the same). */
    private static void appendStack(StringBuilder sb, StackTraceElement[] stack, int max) {
        String nl = System.lineSeparator();
        int shown = 0;
        for (StackTraceElement e : stack) {
            if (shown == max) {
                sb.append(nl).append(TAG).append("      ... ").append(stack.length - shown).append(" more");
                return;
            }
            sb.append(nl).append(TAG).append("      at ").append(e);
            shown++;
            if (e.getClassName().startsWith("com.badlogic.gdx.backends.") && e.getMethodName().equals("loop"))
                return;
        }
    }

    private static String deadlocks(ThreadMXBean mx) {
        try {
            long[] ids = mx.findDeadlockedThreads();
            if (ids == null || ids.length == 0)
                return "none";
            StringBuilder sb = new StringBuilder();
            for (ThreadInfo t : mx.getThreadInfo(ids, true, true)) {
                if (t == null)
                    continue;
                if (sb.length() > 0)
                    sb.append("; ");
                StackTraceElement[] st = t.getStackTrace();
                sb.append('"').append(t.getThreadName()).append("\" waits for ").append(t.getLockName())
                        .append(" held by \"").append(t.getLockOwnerName()).append("\" at ")
                        .append(st.length > 0 ? st[0] : "?");
            }
            return sb.toString();
        } catch (Throwable t) {
            return "? (" + t + ")";
        }
    }

    /** RUNNABLE or BLOCKED threads other than the render thread, its lock's owner and the JVM's own: top 3 frames. */
    private static List<String> busyThreads(ThreadMXBean mx, long renderId, long ownerId) {
        List<String> out = new ArrayList<>();
        long self = Thread.currentThread().getId();
        ThreadInfo[] all;
        try {
            all = mx.dumpAllThreads(false, false, 3);
        } catch (Throwable t) {
            out.add("? (" + t + ")");
            return out;
        }
        int more = 0;
        for (ThreadInfo t : all) {
            if (t == null || t.getThreadId() == renderId || t.getThreadId() == ownerId || t.getThreadId() == self)
                continue;
            Thread.State s = t.getThreadState();
            if (s != Thread.State.RUNNABLE && s != Thread.State.BLOCKED)
                continue;
            StackTraceElement[] st = t.getStackTrace();
            if (st.length == 0 || idleRunnable(st[0]))
                continue;
            if (out.size() == BUSY_THREADS) {
                more++;
                continue;
            }
            StringBuilder sb = new StringBuilder("\"").append(t.getThreadName()).append("\" ").append(s);
            if (s == Thread.State.BLOCKED && t.getLockOwnerName() != null)
                sb.append(" (lock held by \"").append(t.getLockOwnerName()).append("\")");
            for (int i = 0; i < st.length; i++)
                sb.append(i == 0 ? " at " : " < ").append(st[i].getClassName().substring(st[i].getClassName().lastIndexOf('.') + 1))
                        .append('.').append(st[i].getMethodName()).append(':').append(st[i].getLineNumber());
            out.add(sb.toString());
        }
        if (more > 0)
            out.add("... and " + more + " more");
        return out;
    }

    /** A RUNNABLE thread that is really waiting in native code (sockets, the attach listener, signals, file watch). */
    private static boolean idleRunnable(StackTraceElement top) {
        String cls = top.getClassName();
        String m = top.getMethodName();
        return cls.startsWith("sun.nio.ch.") || cls.startsWith("java.net.") || cls.startsWith("sun.net.")
                || m.equals("waitForReferencePendingList") || m.equals("waitForSignal")
                || (cls.equals("java.io.FileInputStream") && m.startsWith("read"))
                || cls.startsWith("sun.nio.fs.");
    }

    private static String heap() {
        Runtime rt = Runtime.getRuntime();
        long used = rt.totalMemory() - rt.freeMemory();
        return "heap=" + used / (1024 * 1024) + "/" + rt.maxMemory() / (1024 * 1024) + " MB";
    }

    // ---- small things ----------------------------------------------------------------------------------------------

    private static void selfTestSleep() {
        emit(TAG + "self-test: the render thread sleeps " + selfTestFreezeMs / 1000 + " s now (tfr.stall.selftest)");
        try {
            Thread.sleep(selfTestFreezeMs);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static long nowMs() {
        return System.nanoTime() / 1_000_000L;
    }

    static String secs(long ms) {
        return String.format(Locale.ROOT, "%.1f", ms / 1000d);
    }

    /** A frame stamp (nanoTime-based) as the wall-clock time it was taken. */
    private static String clock(long frameMs) {
        long wall = System.currentTimeMillis() - (nowMs() - frameMs);
        return new SimpleDateFormat("HH:mm:ss", Locale.ROOT).format(new Date(wall));
    }

    private static volatile OutputStream directLog;
    private static volatile boolean directLooked;

    /**
     * Into forge.log's own file stream (ExceptionHandler.logFileStream, which writes under its own lock and never to the
     * console), so a blocked console or a thread holding System.out cannot hold this back. Falls back to System.out.
     */
    static void emit(String text) {
        try {
            if (!directLooked) {
                directLooked = true;
                Field f = Class.forName("forge.error.ExceptionHandler").getDeclaredField("logFileStream");
                f.setAccessible(true);
                directLog = (OutputStream) f.get(null);
            }
        } catch (Throwable ignored) {
            directLog = null;
        }
        OutputStream out = directLog;
        if (out != null) {
            try {
                byte[] bytes = (text + System.lineSeparator()).getBytes(StandardCharsets.UTF_8);
                out.write(bytes, 0, bytes.length);
                return;
            } catch (Throwable ignored) { // fall back
            }
        }
        System.out.println(text);
    }
}
