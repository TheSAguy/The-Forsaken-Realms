package forge.game.undo;

import forge.game.Game;
import forge.game.event.GameEventCardStatsChanged;
import forge.game.event.GameEventPlayerStatsChanged;
import forge.game.event.GameEventSnapshotRestored;
import forge.game.player.Player;
import forge.util.MyRandom;

import java.util.ArrayDeque;
import java.util.Deque;

public final class UndoManager {
    private final GameMemento.Recorder recorder = new GameMemento.Recorder();
    /** Safety cap on how many steps are kept (memory); effectively unlimited for normal play. */
    private static final int MAX = 100;
    /** Tunable: false = unlimited undos; true = limited to UNDOS_PER_PHASE each phase. */
    public static final boolean LIMITED = false;
    public static final int UNDOS_PER_PHASE = 2;
    /** OFF: nothing is recorded (no cost). SINGLE_STEP: one undo, then act again. FREE: chain back until a barrier. */
    public enum Mode { OFF, SINGLE_STEP, FREE }
    public static final boolean OWN_TURN_ONLY = false;
    private record Entry(GameMemento memento, int logSize) {}

    /**
     * TFR 2 (duel-undo, 2026-11-23; the user: "two, Undo steps during combat"): the host's rules on TFR 2's plane, null
     * elsewhere (Forge's and TFR 1's rules as they were). In SINGLE_STEP mode they keep {@code steps} steps back and
     * allow {@code perTurn} undos a turn; FREE is Forge's. {@code ownStream}: HostedMatch gives the game thread its own
     * random stream, so a draw on another thread (the render thread, a headless game it started) is no barrier.
     * {@code log} hears a line whenever what the prompt offers changes.
     */
    public record Tfr2(int steps, int perTurn, boolean ownStream, java.util.function.Consumer<String> log) {}
    public static volatile Tfr2 tfr2;
    /** TFR 2: Undo held off for this game (a Trial's puzzle), whatever the mode; null when not. */
    private String lockedOff;
    private String lastLog;
    private int logLines;

    private final Deque<Entry> stack = new ArrayDeque<>();   // newest first
    private long randomMark = MyRandom.callCount();
    private boolean justRestored;
    private volatile boolean requested;
    private String barrierReason;
    private Mode mode = Mode.FREE;
    /** The player whose priority prompts the stack was recorded for. Only they may undo. */
    private Player owner;
    private int undosLeft = UNDOS_PER_PHASE;
    private long budgetPhase = -1;
    /** Set when undo is switched off: the recorder is emptied by the game thread at the next checkpoint. */
    private boolean resetRecorder;
    /** Objects captured by the last snapshot, used only to budget standalone full rollback snapshots. */
    private long lastObjects;
    /** Decaying high-water estimate for standalone AI rollback snapshots. */
    private long lastStandaloneCaptureBytes;
    /** Consecutive denied checkpoints before releasing a stale baseline as well. */
    private int lowMemorySkips;
    /**
     * Heap the undo history may pin in total: the recorder's copy of the current state plus every reverse delta, as
     * counted by the memento classes. About a seventh of the maximum heap (at most 1 GB), so a phone never fills up
     * with undo history; the oldest steps are dropped first.
     */
    private static final long MAX_RETAINED_BYTES = Math.min(1L << 30, Runtime.getRuntime().maxMemory() / 7);

    /*
     * TFR round 1099 (notes/logs-1124.md P2-7: a phone ran out of memory during the AI's turn on a 116-permanent board
     * while undo held ~49 MB, almost all of it the recorder's baseline, which the budget and heap checks above never
     * free): a low-memory valve. The host's memory watcher calls requestLowMemoryDrop() from its own thread when the
     * heap is full; the game thread acts on it at its next safe point (a checkpoint, a barrier, an AI rollback mark):
     * the whole history and the baseline are freed (dropHistory, recorder.reset()). Undo then stays off until the heap
     * could take a rebuilt baseline and still sit under lowMemoryResume (70%) of the maximum.
     */
    /** Any thread: the heap is full, drop the undo history at the game thread's next safe point. */
    private volatile boolean lowMemoryRequested;
    /** Set by the drop: undo stays off (nothing recorded) until {@link #lowMemoryRecovered()}. */
    private volatile boolean lowMemoryHold;
    /** The thread of the last checkpoint, the game thread: only it may touch the recorder. */
    private volatile Thread gameThread;
    /** Share of the maximum heap that used memory plus a rebuilt baseline must stay under before undo comes back. */
    static double lowMemoryResume = 0.70;

    private static final long MIN_INCREMENTAL_ESTIMATE = 256L << 10;
    private static final long MIN_HEAP_RESERVE = 512L << 10;
    private static final long MAX_HEAP_RESERVE = 2L << 20;
    private static final long HEAP_RESERVE_SCALE_DIVISOR = 4096L;
    private static final int MAX_BASELINE_REUSE_SKIPS = 3;

    static long heapReserve(long maxMemory) {
        return Math.max(MIN_HEAP_RESERVE,
                Math.min(MAX_HEAP_RESERVE,
                        maxMemory / HEAP_RESERVE_SCALE_DIVISOR));
    }

    /**
     * Keep a small heap-scaled reserve and budget the next allocation from recent capture estimates.
     * Standalone AI rollback snapshots are full-graph copies, unlike the incremental human-history checkpoints.
     */
    private boolean heapAllows(boolean standalone) {
        final Runtime rt = Runtime.getRuntime();
        final long headroom = rt.maxMemory() - (rt.totalMemory() - rt.freeMemory());
        final long full = Math.max(recorder.lastFullCaptureBytes(), lastStandaloneCaptureBytes);
        final long estimate;
        if (standalone) {
            estimate = full > 0 ? full : Math.max(1L << 20, lastObjects * 220L);
        } else if (recorder.liveBytes() > 0) {
            if (recorder.needsBaseline()) {
                // A soft low-memory trim detached the chain. This capture refreshes the baseline
                // without recording a reverse delta, so use its separately tracked estimate.
                final long rebase = recorder.lastRebaseCaptureBytes();
                final long fallback = full > 0 ? Math.min(1L << 20, full / 64L) : MIN_INCREMENTAL_ESTIMATE;
                estimate = Math.max(MIN_INCREMENTAL_ESTIMATE, rebase > 0 ? rebase : fallback);
            } else {
                // Seed the first delta from a fraction of a known full capture, but never treat an
                // unknown incremental cost as zero. The floor still permits small edits on phones.
                final long firstDelta = full > 0 ? Math.min(1L << 20, full / 64L) : MIN_INCREMENTAL_ESTIMATE;
                estimate = Math.max(MIN_INCREMENTAL_ESTIMATE, Math.max(firstDelta, recorder.lastCaptureBytes()));
            }
        } else {
            // After a hard reset, retain the last known full-capture cost. On a first-ever capture
            // use a conservative floor; no estimate can guarantee safety for an unknown graph.
            estimate = full > 0 ? full : Math.max(1L << 20, lastObjects * 220L);
        }
        // These counters estimate retained structures and common temporary arrays, not exact JVM
        // peak allocation. Add a margin for overlapping old/new arrays and hash-table growth.
        final long peakEstimate = estimate + Math.max(128L << 10, estimate / 2L);
        // At 512 MiB this is 1 MiB, rather than the previous 8 MiB. This leaves room for modest
        // incremental checkpoints when a phone has only a few MiB of heap headroom.
        //final long reserve = Math.max(MIN_HEAP_RESERVE,
                //Math.min(MAX_HEAP_RESERVE, rt.maxMemory() / 512L));
        final long reserve = heapReserve(rt.maxMemory());
        return headroom > peakEstimate + reserve;
    }

    /** Run with -Dforge.undo.debug=true to see on stderr why the undo history was cleared. */
    private static final boolean DEBUG = Boolean.getBoolean("forge.undo.debug");

    private void debug(String msg) {
        if (DEBUG) { System.err.println("[undo] " + msg); }
    }

    /** Game thread. Frees the undo history and the recorder's registry. */
    private synchronized void dropHistory(String why) {
        debug("history dropped (" + stack.size() + " steps): " + why);
        stack.clear();
        barrierReason = why;
        justRestored = false;
        recorder.reset();
        lowMemorySkips = 0;
    }

    /** Drops obsolete undo deltas but keeps the latest baseline for a cheaper refresh. */
    private synchronized void discardHistoryKeepingBaseline(String why) {
        stack.clear();
        barrierReason = why;
        justRestored = false;
        recorder.detach();
        if (recorder.liveBytes() > 0) {
            if (++lowMemorySkips >= MAX_BASELINE_REUSE_SKIPS) {
                // A repeatedly stale baseline can pin objects that have since left the game.
                // Release it eventually rather than retaining an obsolete graph indefinitely.
                recorder.reset();
                lowMemorySkips = 0;
            }
        } else {
            lowMemorySkips = 0;
        }
    }

    /**
     * TFR round 1099: any thread (the memory watcher). The heap is full: the game thread frees the whole undo history,
     * its baseline included, at its next safe point, and undo stays off until the heap has headroom again. Undo is
     * refused from this call on, so a press cannot race the drop.
     */
    public void requestLowMemoryDrop() { lowMemoryRequested = true; }

    /** TFR round 1099: true while a low-memory drop is pending or undo is held off after one. */
    public boolean lowMemory() { return lowMemoryRequested || lowMemoryHold; }

    /** Game thread only. Acts on a pending low-memory request; {@code at} names the safe point, for the log. */
    private void lowMemoryDrop(final String at) {
        final long before;
        synchronized (this) {
            if (!lowMemoryRequested) { return; }
            lowMemoryRequested = false;
            before = retainedBytes();
            dropHistory("Low memory");
            lowMemoryHold = true;
        }
        lowMemoryLog("low memory: undo history and its baseline dropped at " + at + " (undoKB " + (before >> 10)
                + " -> " + (retainedBytes() >> 10) + "); undo stays off until the heap has headroom");
    }

    /** True when the heap could take a rebuilt baseline and still stay under {@link #lowMemoryResume} of the max. */
    private boolean lowMemoryRecovered() {
        final Runtime rt = Runtime.getRuntime();
        final long used = rt.totalMemory() - rt.freeMemory();
        final long full = Math.max(recorder.lastFullCaptureBytes(), lastStandaloneCaptureBytes);
        final long estimate = full > 0 ? full : Math.max(1L << 20, lastObjects * 220L);
        final long peak = estimate + Math.max(128L << 10, estimate / 2L);
        return used + peak < rt.maxMemory() * lowMemoryResume;
    }

    /** The host's log line (TFR's [TFR-Undo]) when its rules are set, else the debug line. */
    private void lowMemoryLog(final String line) {
        final Tfr2 t = tfr2;
        if (t != null && t.log() != null) { t.log().accept(line); } else { debug(line); }
    }

    /** TFR round 1099: the recorder's copy of the current state alone (the baseline), for the [TFR-Memory] line. */
    public synchronized long retainedBaselineBytes() { return recorder.liveBytes(); }

    /** Estimated heap pinned by the history: the recorder's current state plus the delta of every step. */
    private synchronized long retainedBytes() {
        long n = recorder.liveBytes();
        for (Entry e : stack) { n += e.memento().retainedBytes(); }
        return n;
    }

    public synchronized Mode mode() { return mode; }

    /** Game thread; safe to call every prompt. Turning undo off drops the history. */
    public synchronized void setMode(Mode m) {
        if (lockedOff != null) { m = Mode.OFF; }
        if (m == mode) { return; }
        mode = m;
        stack.clear();
        justRestored = false;
        barrierReason = m == Mode.OFF ? (lockedOff != null ? lockedOff : "Undo is off") : null;
        if (m == Mode.OFF) { resetRecorder = true; }   // the game thread frees the registry at its next checkpoint
    }
    public synchronized int depth() { return Math.max(0, stack.size() - 1); }

    /** TFR 2: Undo off for this whole game (a Trial), {@code why} its reason. */
    public synchronized void lockOff(String why) {
        lockedOff = why;
        setMode(Mode.OFF);
        barrierReason = why;
    }

    /** TFR 2's rules for this manager now, or null: SINGLE_STEP under {@link #tfr2}. */
    private Tfr2 rules() {
        final Tfr2 t = tfr2;
        return t != null && mode == Mode.SINGLE_STEP ? t : null;
    }
    private boolean limited() { return LIMITED || rules() != null && rules().perTurn() > 0; }

    /** TFR 2: a line to the host's log when what the prompt offers changed (at most 400 a game). */
    private void tfr2Log(Game game, Player who, String draws) {
        final Tfr2 t = tfr2;
        if (t == null || t.log() == null) { return; }
        final String state;
        synchronized (this) {
            final boolean can = canUndo(who);
            state = can ? "offered: " + depth() + " step(s) back" + (limited() ? ", " + undosLeft + " undo(s) left this turn" : "")
                    : "not offered: " + (whyNot() == null ? "nothing to undo yet" : whyNot());
        }
        final String key = state.replaceAll("[0-9]+", "#");   // the same offer with other counts is no news
        if (key.equals(lastLog) && draws.isEmpty()) { return; }
        lastLog = key;
        if (++logLines > 400) { return; }
        final var ph = game.getPhaseHandler();
        t.log().accept("turn " + ph.getTurn() + " " + ph.getPhase() + ", " + (who == null ? "?" : who.getName()) + ": "
                + state + " (mode " + mode + ")" + draws);
    }

    /**
     * TFR (round 898, round 998): what the undo history pins, for the [TFR-Memory] log line - the same estimate the
     * history is budgeted by (the recorder's copy of the current state plus every reverse delta). Round 898 summed
     * each step's objectCount(), which after the compact deltas (#12753) counts the whole game once per step.
     */
    public long retainedUndoBytes() { return retainedBytes(); }

    /** TFR (round 998): entries in the kept reverse deltas, for the [TFR-Memory] log line. */
    public synchronized int undoDeltaEntries() { int n = 0; for (Entry e : stack) n += e.memento().deltaSize(); return n; }

    /** True if {@code p} is the player whose actions are currently recorded (or nobody is recorded yet). */
    public synchronized boolean isOwner(Player p) { return owner == null || owner == p; }

    /** Game thread, right before {@code who} (a human, local or remote) is shown a priority prompt. */
    public void checkpoint(Game game, Player who) {
        checkpoint0(game, who);
        tfr2Log(game, who, "");
    }

    private void checkpoint0(Game game, Player who) {
        gameThread = Thread.currentThread();   // TFR round 1099: the thread that may act on a low-memory request
        final boolean droppedNow = lowMemoryRequested;
        if (droppedNow) { lowMemoryDrop("a prompt"); }
        synchronized (this) {
            requested = false;
            if (resetRecorder) { resetRecorder = false; recorder.reset(); }
            if (mode == Mode.OFF) { return; }
            if (owner != null && owner != who) {      // another human is now acting: their history is not ours to rewind
                stack.clear();
                barrierReason = "Another player had priority";
                justRestored = false;
            }
            owner = who;
            if (justRestored) { justRestored = false; return; }
            long r = MyRandom.callCount();
            if (DEBUG) {
                final String sites = MyRandom.drainTrace(6);   // also clears the tally for the next interval
                if (r != randomMark) { debug("random draws since last prompt, by site:" + sites); }
            }
            final String drawn = tfr2 != null ? MyRandom.drainWatch() : "";
            if (r != randomMark) {
                barrier("randomness used (" + (r > randomMark ? (r - randomMark) + " draws" : "a new stream")
                        + (drawn.isEmpty() ? "" : ": " + drawn) + ")");
                randomMark = r;
            }
            var ph = game.getPhaseHandler();
            final Tfr2 t = rules();
            long phaseKey = t != null && t.perTurn() > 0 ? ph.getTurn() * 100L
                    : ph.getTurn() * 100L + (ph.getPhase() == null ? 0 : ph.getPhase().ordinal());
            if (phaseKey > budgetPhase) { budgetPhase = phaseKey; undosLeft = t != null && t.perTurn() > 0 ? t.perTurn() : UNDOS_PER_PHASE; }
            final int cap = t != null ? Math.max(2, t.steps() + 1) : mode == Mode.SINGLE_STEP ? 2 : MAX;
            while (stack.size() >= cap
                    || (stack.size() > 1 && retainedBytes() + recorder.lastDeltaBytes() > MAX_RETAINED_BYTES)) {
                stack.removeLast();
            }
            // The new memento must follow the newest one on the stack. If it does not (the history was cleared, or
            // something is out of step), start a fresh chain instead of attaching a delta to a memento nobody can use.
            if (!stack.isEmpty() && !recorder.isLatest(stack.peek().memento())) {
                stack.clear();
                barrierReason = "Undo history was reset";
            }
            if (stack.isEmpty()) { recorder.detach(); }
        }

        if (lowMemoryHold) {
            // TFR round 1099: off after a low-memory drop; never rebuilt at the prompt that dropped it, and only
            // once the heap can take a new baseline and stay well under the full mark (no drop/rebuild flapping)
            if (droppedNow || !lowMemoryRecovered()) { return; }
            synchronized (this) {
                lowMemoryHold = false;
                if ("Low memory".equals(barrierReason)) { barrierReason = null; }
            }
            final Runtime rt = Runtime.getRuntime();
            lowMemoryLog("memory recovered (heap " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + " MB of "
                    + (rt.maxMemory() >> 20) + " MB): undo records again from this prompt");
        }
        if (!heapAllows(false)) {
            // Discard reverse history first but preserve the current baseline. Recheck with the
            // cheaper baseline-only estimate; if it fits, refresh the baseline now so the next
            // action can already be undoable.
            discardHistoryKeepingBaseline("Low memory");
            if (!heapAllows(false)) { return; }
        }
        final Entry entry;
        try {
            final GameMemento m = recorder.capture(game);   // slow part, no lock held
            lastObjects = m.objectCount();
            entry = new Entry(m, game.getGameLog().size());
            lowMemorySkips = 0;
        } catch (final OutOfMemoryError ex) {
            dropHistory("Low memory");
            return;
        } catch (final RuntimeException ex) {
            // not a memory problem: report it as what it is instead of hiding it behind "Low memory"
            System.err.println("Undo snapshot failed, history dropped: " + ex);
            if (DEBUG) { ex.printStackTrace(); }
            dropHistory("Undo snapshot failed: " + ex);
            return;
        }

        synchronized (this) {
            stack.push(entry);
            if (DEBUG) {
                debug("depth=" + stack.size() + " retained=" + (retainedBytes() >> 20) + "MB of "
                        + (MAX_RETAINED_BYTES >> 20) + "MB, objects=" + lastObjects);
            }
            //System.out.println("[undo] objects=" + entry.memento().objectCount() + " delta=" + recorder.lastDeltaEntries() + " retained=" + retainedBytes());
            if (stack.size() >= 2) barrierReason = null;
        }
    }

    /**
     * A snapshot taken just before an action of a player whose actions are not on the undo stack (the AI), so that the
     * action can be taken back if it turns out to be illegal. It is not part of the human undo history.
     */
    public record Mark(GameMemento memento, int logSize) {}

    /**
     * Game thread. Takes a snapshot to roll one action back to with {@link #rollbackTo}, or null when undo is off or
     * the snapshot could not be taken (the caller then has no safety net and must not count on one). The snapshot is
     * self-contained: it shares nothing with the human history and keeps nothing alive once the mark is dropped,
     * which matters on phones. Take it only for actions that can fail, it reads the whole game.
     */
    public Mark markForRollback(final Game game) {
        if (mode() == Mode.OFF) {
            return null;
        }
        if (lowMemory()) {
            // TFR round 1099: a full heap takes no full-graph copy; a pending drop is acted on here (the game thread)
            if (Thread.currentThread() == gameThread) { lowMemoryDrop("an AI rollback mark"); }
            return null;
        }
        if (!heapAllows(true)) {
            dropHistory("Low memory");   // the human history is the big freeable chunk
            return null;
        }
        try {
            final GameMemento m = GameMemento.capture(game);
            lastObjects = m.objectCount();
            final long decayed = lastStandaloneCaptureBytes - lastStandaloneCaptureBytes / 8L;
            lastStandaloneCaptureBytes = Math.max(m.captureBytes(), decayed);
            return new Mark(m, game.getGameLog().size());
        } catch (final RuntimeException | OutOfMemoryError ex) {
            dropHistory("Low memory");
            System.err.println("Could not take a rollback snapshot: " + ex);
            return null;
        }
    }

    /**
     * Game thread. Puts the game back as it was at {@code mark}. Returns false when nothing was restored or the
     * restore reported problems (the game may then be only partly restored).
     */
    public boolean rollbackTo(final Game game, final Mark mark) {
        if (mark == null) {
            return false;
        }
        boolean clean;
        try {
            game.fireEvent(new GameEventSnapshotRestored(true));
            final boolean restored = mark.memento().restore();
            game.getGameLog().truncateTo(mark.logSize());
            clean = restored && mark.memento().problems.isEmpty();
            if (!clean) {
                System.err.println("Rollback problems: " + mark.memento().problems);
            }
            refreshViews(game);
            game.fireEvent(new GameEventSnapshotRestored(false));
        } catch (final RuntimeException ex) {
            System.err.println("Rollback failed: " + ex);
            return false;
        }
        synchronized (this) {
            randomMark = MyRandom.callCount();
            stack.clear();                       // whatever a human could undo to is older than this now
            barrierReason = "An action was taken back";
        }
        return clean;
    }

    /** Anything that reveals hidden info or makes the opponent act. */
    public void barrier(String why) {
        synchronized (this) {
            if (!stack.isEmpty()) { debug("barrier '" + why + "' cleared " + stack.size() + " steps"); }
            stack.clear();
            barrierReason = why;
        }
        // TFR round 1099: barriers run on the game thread through the AI's turn too (each AI action, each new step,
        // each draw), so a low-memory drop need not wait for the human's next prompt
        if (lowMemoryRequested && Thread.currentThread() == gameThread) { lowMemoryDrop("a barrier (" + why + ")"); }
    }

    public synchronized boolean canUndo(Player who) { return isOwner(who) && canUndo(); }
    public synchronized boolean canUndo() {
        return mode != Mode.OFF && !lowMemory() && stack.size() >= 2 && (!limited() || undosLeft > 0);   // TFR round 1099: lowMemory
    }
    public synchronized int undosLeft() { return limited() ? undosLeft : 0; }   // 0 = no count shown on the button
    public synchronized String whyNot() {
        if (canUndo()) return null;
        if (mode == Mode.OFF) return lockedOff != null ? lockedOff : "Undo is off";
        if (lowMemory()) return "Low memory";   // TFR round 1099
        if (rules() != null && limited() && undosLeft <= 0) return "No undos left this turn";   // TFR 2: the turn's budget first
        return stack.size() >= 2 ? "No undos left this phase" : barrierReason;
    }
    public void    requestUndo()  { requested = true; }
    public boolean consumeRequest(){ boolean r = requested; requested = false; return r; }

    /** Game thread. Drops the current prompt's checkpoint, restores the previous one. */
    public boolean undo(Game game) {
        Entry target;
        synchronized (this) {
            if (!canUndo()) return false;
            stack.pop();
            if (limited()) undosLeft--;
            target = stack.peek();
            if (mode == Mode.SINGLE_STEP && rules() == null) {   // forget everything older than the state we are restoring
                stack.clear();
                stack.push(target);
            }
        }
        game.fireEvent(new GameEventSnapshotRestored(true));
        if (!target.memento().restore()) {            // refused, nothing was written: the history is unusable
            synchronized (this) {
                stack.clear();
                barrierReason = "Undo history was lost";
                justRestored = false;
            }
            recorder.reset();
            game.fireEvent(new GameEventSnapshotRestored(false));
            return false;
        }
        game.getGameLog().truncateTo(target.logSize());   // drop log lines written after the checkpoint
        if (!target.memento().problems.isEmpty()) System.err.println("Undo problems: " + target.memento().problems);
        refreshViews(game);
        game.fireEvent(new GameEventSnapshotRestored(false));
        randomMark = MyRandom.callCount();
        justRestored = true;
        final Tfr2 t = tfr2;
        if (t != null && t.log() != null) {
            final var ph = game.getPhaseHandler();
            t.log().accept("turn " + ph.getTurn() + " " + ph.getPhase() + ": undone, back to the prompt before"
                    + " (" + depth() + " step(s) still back, " + (limited() ? undosLeft + " undo(s) left this turn" : "no limit") + ")");
        }
        return true;
    }

    private static void refreshViews(Game g) {
        g.getTriggerHandler().resetActiveTriggers();
        for (Player p : g.getPlayers()) { p.updateAllZonesForView(); p.updateManaForView(); }
        g.updateStackForView(); g.updatePhaseForView(); g.updatePlayerTurnForView();
        g.updateTurnForView(); g.updateCombatForView();
        g.fireEvent(new GameEventCardStatsChanged(g.getCardsInGame()));
        g.fireEvent(new GameEventPlayerStatsChanged(g.getPlayers()));
    }
}
