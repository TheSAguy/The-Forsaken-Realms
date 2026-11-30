package forge.adventure.util;

import com.badlogic.gdx.assets.AssetManager;
import forge.Forge;
import forge.assets.ImageCache;
import forge.game.Game;
import forge.game.GameView;
import forge.game.player.Player;
import forge.game.undo.UndoManager;
import forge.game.zone.Zone;
import forge.game.zone.ZoneType;
import forge.screens.match.MatchController;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.IntConsumer;

/**
 * Round 898 (notes/logs-1031.md P1-1: two OutOfMemoryErrors on a phone, and no line saying what held the heap):
 * {@code [TFR-Memory]}, one line when the heap runs high, so the next one names its cause before undo, the heap size or
 * the image cache are touched. A share of the maximum, so a phone's 512 MB and a PC's 4 GB each get their own mark.
 *
 * <p>Fires once per crossing: it re-arms only when the heap falls back under {@link #REARM}, and never less than
 * {@link #MIN_GAP_MS} apart, so a heap sawing around the mark is one line. Used memory counts garbage not yet collected,
 * so a line alone doesn't prove the memory was held; a {@code save} line (WorldSave, right after an OutOfMemoryError,
 * when the collector has just run) does.
 *
 * <p>A daemon thread reads the numbers because the GL thread may be the one in trouble, and the game runs on threads of
 * its own, so everything here is a size read, nothing walks a list another thread may be changing, and the line never
 * throws: a full heap can fail anywhere in it. {@code game=over} is a finished game still held after its duel (the match
 * screen keeps its view until the next one).
 *
 * <p>Round 916 (notes/logs-1102.md P1-1: replayed on a duel OOM, the 78% line last fired 21 minutes before the crash,
 * because a heap that stays over 60% never re-arms it): {@code full} at 95%, once per crossing; {@code oom} from the crash
 * report; {@code duel} at each later duel's start, only over 60%, to show what stays between duels; and {@code turn},
 * {@code threads} and {@code aiEval} on every line. Thinking takes one eval thread, so {@code aiEval} above 1 is a timed-out
 * one still running (Android has no {@code Thread.stop}).
 *
 * <p>Round 942 (notes/logs-1103b.md P3-1: a 15-permanent board and every save load crossed 95% too): {@code floor=} after
 * {@code used=}, the lowest used of the last minute's samples and now. A floor near the max is memory really held; a low
 * floor says the high {@code used} was garbage the collector hadn't taken yet.
 *
 * <p>Round 949 (notes/logs-1103c.md P3-2: a phone's {@code assets=} climbed from 398 to 1,008 in 3.7 h and never fell):
 * {@code assetTypes=} and {@code assetDirs=} at the end of the line, the loaded assets counted by class and by folder
 * (top {@link #TOP}, then {@code +N} for the rest), to tell which kind keeps growing. AssetManager's methods are
 * synchronized, so the read waits for a load in progress rather than racing it.
 *
 * <p>Round 1099 (notes/logs-1124.md P2-7: a phone ran out during the AI's turn while undo held ~49 MB, mostly its
 * baseline): {@code full} during a live duel also asks the game's UndoManager to drop its whole history, baseline
 * included ({@link UndoManager#requestLowMemoryDrop()}); the game thread does it at its next safe point and keeps undo
 * off until the heap has headroom. Only a flag is set here, nothing of the game's is touched. {@code undoBaseKB=} after
 * {@code undoKB=} is the baseline alone, so a crash log separates it from the deltas. Test only:
 * {@code -Dtfr.memoryWatch.fullAt=0.05} (or that property set at run time) lowers the full mark; never set by default.
 *
 * <p>Round 1111 (notes/logs-1130.md P3-51: a phone whose heap saws from ~250-340 MB to 488-511 MB between collections
 * dropped undo 47 times in one session, the first at turn 0 with nothing held): a full heap drops undo only when the
 * memory is really held ({@link #heldBy}): the last minute's low ({@code floor=}) at 78% or more (P2-7's OOM had 430 MB
 * of 512 there), or the last {@link #PINNED_SAMPLES} samples (8 s) all at 90% or more, so a live set that climbs fast
 * is not left waiting a minute for old low samples to age out. The test runs on every sample while the heap is at the
 * full mark, not only at the crossing, so a crossing held back as garbage still drops once the low catches up. The
 * {@code full} line itself is unchanged. When the test property lowers the full mark, both bars come down with it.
 */
public final class MemoryWatch {
    private static final double HIGH = 0.78; // 400 MB of a phone's 512
    private static final double REARM = 0.60;
    private static final double FULL = 0.95; // 486 MB of a phone's 512
    /** Round 1111: the bar for the last few samples, 461 MB of a phone's 512. */
    private static final double PINNED = 0.90;
    /** Round 1111: now and the 4 samples before it, 8 s. */
    static final int PINNED_SAMPLES = 5;
    private static final long SAMPLE_MS = 2_000;
    private static final long MIN_GAP_MS = 60_000;
    private static final int TOP = 4;
    /** Round 1111: what {@link #heldBy} returns. */
    static final int GARBAGE = 0, HELD_MINUTE = 1, HELD_PINNED = 2;

    private static ScheduledExecutorService timer;
    private static boolean armed = true;
    private static long lastLineAt;
    private static boolean fullArmed = true;
    private static long lastFullAt;
    /** Round 942: one minute of samples, a ring; read from other threads without a lock (a stale slot only moves floor=). */
    private static final long[] recent = new long[(int) (MIN_GAP_MS / SAMPLE_MS)];
    private static int recentNext;
    /** MatchController and ImageCache are only touched after a duel loaded them on the GL thread, never first from here. */
    private static volatile boolean duelSeen;
    /** Round 1111 test seam: what a held full heap calls, with {@link #heldBy}'s answer. */
    static IntConsumer undoDropper = MemoryWatch::dropUndo;

    private MemoryWatch() {
    }

    /** SessionLog.onStart. A retained Android process runs that again: one timer a process. */
    public static synchronized void start() {
        if (timer != null)
            return;
        timer = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "TFR-MemoryWatch");
            t.setDaemon(true);
            return t;
        });
        timer.scheduleWithFixedDelay(MemoryWatch::sample, SAMPLE_MS, SAMPLE_MS, TimeUnit.MILLISECONDS);
    }

    /** SessionLog.onScene, a duel started. The first has no game to read, and MatchController stays unloaded until it runs. */
    public static void onDuel() {
        Runtime runtime = Runtime.getRuntime();
        if (duelSeen && runtime.totalMemory() - runtime.freeMemory() >= runtime.maxMemory() * REARM)
            report("duel");
        duelSeen = true;
    }

    private static void sample() {
        try {
            Runtime runtime = Runtime.getRuntime();
            sample(runtime.totalMemory() - runtime.freeMemory(), runtime.maxMemory(), System.currentTimeMillis());
        } catch (Throwable t) { // a scheduled task that throws never runs again
            armed = true;
        }
    }

    /** One sample: the timer's, or a test's synthetic heap (round 1111). Never throws. */
    static void sample(long used, long max, long now) {
        try {
            recent[recentNext++ % recent.length] = used;
            double full = fullAt();
            boolean atFull = used >= max * full, crossed = false;
            if (used < max * Math.min(HIGH, full)) {
                fullArmed = true;
            } else if (fullArmed && atFull && now - lastFullAt >= MIN_GAP_MS) {
                fullArmed = false;
                lastFullAt = now;
                crossed = true;
                report("full");
            }
            if (atFull) { // round 1111: every sample at the mark, so a held-back crossing still drops once the low catches up
                int held = heldBy(used, max, full);
                if (held != GARBAGE)
                    undoDropper.accept(held);
                else if (crossed)
                    undoKept();
            }
            if (used < max * REARM) {
                armed = true;
            } else if (armed && used >= max * HIGH && now - lastLineAt >= MIN_GAP_MS) {
                armed = false;
                lastLineAt = now;
                report("high");
            }
        } catch (Throwable t) { // a scheduled task that throws never runs again
            armed = true;
        }
    }

    /**
     * Round 1111: whether a full heap is memory really held, and by which test: the last minute's low at
     * {@link #HIGH} or more, or the last {@link #PINNED_SAMPLES} samples all at {@link #PINNED} or more. Otherwise
     * {@link #GARBAGE}: the collector would give it back. Both bars come down with a test-lowered full mark.
     */
    static int heldBy(long used, long max, double full) {
        if (floorOf(used) >= max * Math.min(HIGH, full))
            return HELD_MINUTE;
        if (recentLow() >= max * Math.min(PINNED, full))
            return HELD_PINNED;
        return GARBAGE;
    }

    /** Round 1111: the lowest of the last {@link #PINNED_SAMPLES} samples, now included; 0 until there are that many. */
    private static long recentLow() {
        if (recentNext < PINNED_SAMPLES)
            return 0;
        long low = Long.MAX_VALUE;
        for (int k = 1; k <= PINNED_SAMPLES; k++)
            low = Math.min(low, recent[(recentNext - k) % recent.length]);
        return low;
    }

    /** Round 1111 tests: a fresh watch (the ring, the marks and the drop). */
    static synchronized void resetForTest() {
        Arrays.fill(recent, 0);
        recentNext = 0;
        armed = fullArmed = true;
        lastLineAt = lastFullAt = 0;
        undoDropper = MemoryWatch::dropUndo;
    }

    /** The full mark: {@link #FULL}, or the test-only {@code tfr.memoryWatch.fullAt} property (a share, 0-1). */
    private static double fullAt() {
        String p = System.getProperty("tfr.memoryWatch.fullAt");
        if (p == null)
            return FULL;
        try {
            double v = Double.parseDouble(p);
            return v > 0 && v <= 1 ? v : FULL;
        } catch (NumberFormatException e) {
            return FULL;
        }
    }

    /** The live duel's undo, or null: no duel yet, none live, or it is over. Any thread; may throw. */
    private static UndoManager liveUndo() {
        GameView view = duelSeen ? MatchController.instance.getGameView() : null;
        Game game = view == null ? null : view.getGame();
        return game == null || game.isGameOver() ? null : game.getUndoManager();
    }

    /**
     * Round 1099: the live duel's undo dropped at the game thread's next safe point (a flag; any thread). Round 1111:
     * called on every sample while a full heap is held, so it does nothing while undo is already off, and says which
     * test found the memory held.
     */
    private static void dropUndo(int held) {
        try {
            UndoManager undo = liveUndo();
            if (undo == null || undo.lowMemory())
                return; // no live duel, or already dropped or pending
            undo.requestLowMemoryDrop();
            System.out.println("[TFR-Undo] low memory (heap full, held: " + (held == HELD_MINUTE
                    ? "the last minute's low " + (floorOf(Long.MAX_VALUE) >> 20) + " MB"
                    : "the last 8 s all at " + (recentLow() >> 20) + " MB or more")
                    + "): undo dropped at the game's next safe point, baseline included; back once the heap has headroom");
        } catch (Throwable ignored) { // the heap is full; the next sample tries again
        }
    }

    /** Round 1111: a full crossing during a live duel that drops nothing, because the collector would give it back. */
    private static void undoKept() {
        try {
            UndoManager undo = liveUndo();
            if (undo == null || undo.lowMemory())
                return;
            System.out.println("[TFR-Undo] heap full, but the last minute's low was " + (floorOf(Long.MAX_VALUE) >> 20)
                    + " MB and the last 8 s' " + (recentLow() >> 20) + " MB (garbage, not held memory): undo kept");
        } catch (Throwable ignored) { // the heap is full
        }
    }

    /** One line. Any thread, any heap: it never throws. */
    public static void report(String why) {
        try {
            Runtime runtime = Runtime.getRuntime();
            long used = runtime.totalMemory() - runtime.freeMemory();
            System.out.println("[TFR-Memory] " + why + " used=" + (used >> 20) + "MB of " + (runtime.maxMemory() >> 20)
                    + "MB floor=" + (floorOf(used) >> 20) + "MB " + gameText() + " " + imagesText() + " " + threadsText()
                    + assetsText());
        } catch (Throwable ignored) { // the heap is full; the next crossing tries again
        }
    }

    /** Round 942: the lowest of the last minute's samples and {@code used}; an empty slot (0) is no sample yet. */
    private static long floorOf(long used) {
        long floor = used;
        for (long sample : recent)
            if (sample > 0 && sample < floor)
                floor = sample;
        return floor;
    }

    private static String gameText() {
        try {
            GameView view = duelSeen ? MatchController.instance.getGameView() : null;
            Game game = view == null ? null : view.getGame();
            if (game == null)
                return "game=none";
            int cards = 0, battlefield = 0;
            for (Player player : game.getRegisteredPlayers()) {
                for (ZoneType type : ZoneType.values()) {
                    Zone zone = player.getZone(type);
                    if (zone == null)
                        continue;
                    cards += zone.size();
                    if (type == ZoneType.Battlefield)
                        battlefield += zone.size();
                }
            }
            UndoManager undo = game.getUndoManager();
            return "game=" + (game.isGameOver() ? "over" : "live") + " turn=" + game.getPhaseHandler().getTurn() + " cards=" + cards + " battlefield=" + battlefield
                    + " logEntries=" + game.getGameLog().size() + " undo=" + undo.depth()
                    + " undoKB=" + (undo.retainedUndoBytes() >> 10) + " undoBaseKB=" + (undo.retainedBaselineBytes() >> 10) // round 1099
                    + " undoDeltas=" + undo.undoDeltaEntries() + (undo.lowMemory() ? " undoOff=lowMemory" : ""); // round 998
        } catch (Throwable t) { // another thread changed the game under us, or the heap is full
            return "game=? (" + t.getClass().getSimpleName() + ")";
        }
    }

    private static String imagesText() {
        try {
            if (!duelSeen)
                return "images=-";
            return "images=" + ImageCache.getInstance().counter + " assets=" + Forge.getAssets().manager().getLoadedAssets();
        } catch (Throwable t) {
            return "images=? (" + t.getClass().getSimpleName() + ")";
        }
    }

    /** Round 949: " assetTypes=Texture:950,TextureAtlas:40,+3 assetDirs=cards:120,sprites:410,+5"; empty before a duel. */
    private static String assetsText() {
        try {
            if (!duelSeen)
                return "";
            AssetManager manager = Forge.getAssets().manager();
            Map<String, Integer> types = new HashMap<>(), dirs = new HashMap<>();
            for (String name : manager.getAssetNames()) {
                Class<?> type = manager.getAssetType(name);
                types.merge(type == null ? "?" : type.getSimpleName(), 1, Integer::sum);
                dirs.merge(assetDir(name), 1, Integer::sum);
            }
            return " assetTypes=" + top(types) + " assetDirs=" + top(dirs);
        } catch (Throwable t) {
            return " assetTypes=? (" + t.getClass().getSimpleName() + ")";
        }
    }

    /** The folder that says what an asset is: after pics/ (cards, tokens), after adventure/<plane>/ (sprites, maps), after res/. */
    private static String assetDir(String path) {
        String p = path.replace('\\', '/');
        int at;
        if ((at = p.indexOf("/pics/")) >= 0)
            p = p.substring(at + 6);
        else if ((at = p.indexOf("/adventure/")) >= 0) {
            p = p.substring(at + 11);
            p = p.substring(p.indexOf('/') + 1); // the plane folder, or "common"
        } else if ((at = p.indexOf("/res/")) >= 0)
            p = p.substring(at + 5);
        else {
            int slash = p.lastIndexOf('/');
            p = slash > 0 ? p.substring(p.lastIndexOf('/', slash - 1) + 1) : p;
        }
        int slash = p.indexOf('/');
        return slash > 0 ? p.substring(0, slash) : "-";
    }

    private static String top(Map<String, Integer> counts) {
        List<Map.Entry<String, Integer>> entries = new ArrayList<>(counts.entrySet());
        entries.sort((a, b) -> b.getValue() - a.getValue());
        StringBuilder sb = new StringBuilder();
        int rest = 0;
        for (int i = 0; i < entries.size(); i++) {
            if (i < TOP)
                sb.append(i == 0 ? "" : ",").append(entries.get(i).getKey().replace(' ', '_')).append(':').append(entries.get(i).getValue());
            else
                rest += entries.get(i).getValue();
        }
        if (rest > 0)
            sb.append(",+").append(rest);
        return sb.length() == 0 ? "-" : sb.toString();
    }

    private static String threadsText() {
        try {
            Thread[] threads = new Thread[Thread.activeCount() + 8];
            int count = Thread.enumerate(threads), aiEval = 0;
            for (int i = 0; i < count; i++)
                if ("Game AI Eval".equals(threads[i].getName()))
                    aiEval++;
            return "threads=" + count + " aiEval=" + aiEval;
        } catch (Throwable t) {
            return "threads=? (" + t.getClass().getSimpleName() + ")";
        }
    }
}
