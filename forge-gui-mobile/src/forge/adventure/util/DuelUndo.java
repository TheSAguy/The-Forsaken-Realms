package forge.adventure.util;

import forge.game.undo.UndoManager;
import forge.gamemodes.match.input.InputPassPriority;
import forge.interfaces.IGameController;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.player.PlayerControllerHuman;
import forge.screens.match.MatchController;
import forge.util.MyRandom;

/**
 * Round 1097: Undo in duels, two steps (the user picked "Fix plus two-step undo"; ported from TFR 2's duel-undo,
 * 068bf9c6551, whose study is TFR2-night-notes/duel-undo-2026-11-23.md). Forge's snapshot Undo (UndoManager, TFR's
 * Single step default since round 615) stays the engine; with the plane's {@code duelUndoTwoSteps} this sets its rules
 * for each DuelScene match ({@link UndoManager.Tfr2}, the engine's name, shared with TFR 2 so its merges of TFR 1 stay
 * clean):
 * <ul>
 * <li>Settings' Single step keeps {@link #STEPS} steps back and allows {@link #PER_TURN} undos a turn; Free and Off are
 * Forge's.</li>
 * <li>The game thread draws on a random stream of its own. A pooled game thread inherited the render thread's stream,
 * so a draw there (the music's next track, a headless game) counted as the duel's randomness and cleared Undo.</li>
 * <li>The prompt bar's gold button reads {@link #state()} each frame (VPrompt); round 1098 shows it only when a press
 * would undo.</li>
 * </ul>
 * Every barrier stays Forge's (the opponent's priority, a draw or other random result, a reveal, a new step), so nothing
 * random is re-rolled and no win can be farmed. [TFR-Undo] logs the rules, what the prompt offers when that changes (and
 * why not, naming the threads that drew for a random barrier), each undo and the button's state.
 */
public final class DuelUndo {
    public static final int STEPS = 2, PER_TURN = 2;
    private static boolean told;

    private DuelUndo() {
    }

    /** The plane's switch: TFR's config.json only. */
    public static boolean on() {
        try {
            return Config.instance().getConfigData().duelUndoTwoSteps;
        } catch (RuntimeException e) {
            return false;
        }
    }

    /** DuelScene, before each match starts: the engine's rules for this match (null off TFR's plane: Forge's undo). */
    public static void beforeMatch() {
        boolean on = on();
        resetPromptLine();   // round 1108: each duel prints its first prompt-bar state once
        UndoManager.tfr2 = on ? new UndoManager.Tfr2(STEPS, PER_TURN, true, DuelUndo::log) : null;
        MyRandom.setWatch(on);
        if (!told) {
            told = true;
            String pref;
            try {
                pref = FModel.getPreferences().getPref(ForgePreferences.FPref.UI_UNDO_MODE);
            } catch (RuntimeException e) {
                pref = "?";
            }
            log("rules: " + (on ? "Single step keeps " + STEPS + " steps back, " + PER_TURN
                    + " undos a turn; the game thread has its own random stream" : "Forge's undo (duelUndoTwoSteps off)")
                    + "; Settings' Undo in Duels: " + pref);
        }
    }

    /** DuelScene, when the duel is left: Forge's undo again for any match that is not an adventure duel. */
    public static void afterMatch() {
        UndoManager.tfr2 = null;
        MyRandom.setWatch(false);
    }

    static void log(String line) {
        System.out.println("[TFR-Undo] " + line);
    }

    /** The prompt bar's gold button: shown as "Undo (left)" when enabled; otherwise hidden (round 1098), its slot kept
     *  empty, and the reason goes only to the [TFR-Undo] log. */
    public record State(boolean enabled, int left, String reason) {
    }

    /** Round 1108: the last prompt-bar state the log printed ("Undo (N)" or "hidden, reason"); null at a duel's start. */
    private static String shownLogged;

    /** VPrompt, when the state changes: the prompt bar's log text if what is shown differs from the last line printed
     *  this duel, else null. No slot (null, every pass of priority away) prints nothing and keeps the last line, so
     *  the log no longer toggles at each priority pass (P3-48: 46% of a 1.31 log). */
    static void resetPromptLine() {
        shownLogged = null;
    }

    public static String promptLineIfChanged(State s) {
        if (s == null)
            return null;
        String line = s.enabled() ? "Undo (" + s.left() + ")" : "hidden, " + s.reason();
        if (line.equals(shownLogged))
            return null;
        shownLogged = line;
        return line;
    }

    /** The button now, or null when there is no slot (rules off, Undo off in Settings, not your priority prompt). */
    public static State state() {
        if (UndoManager.tfr2 == null || MatchController.instance == null)
            return null;
        IGameController gc;
        try {
            gc = MatchController.instance.getGameController();
        } catch (RuntimeException e) {
            return null;
        }
        if (!(gc instanceof PlayerControllerHuman pch) || !(pch.getInputQueue().getInput() instanceof InputPassPriority))
            return null;
        forge.game.Game game = pch.getGame();
        if (game == null || game.isGameOver())
            return null;
        UndoManager um = game.getUndoManager();
        if (um.mode() == UndoManager.Mode.OFF)
            return null;   // Undo off in Settings: nothing shown, as Forge
        if (pch.canUndoLastAction())
            return new State(true, um.undosLeft(), null);
        return new State(false, um.undosLeft(), shortReason(um.whyNot()));
    }

    /** Why it can't undo, short, for the [TFR-Undo] line when the button hides. */
    static String shortReason(String why) {
        if (why == null)
            return "nothing to undo";
        if (why.startsWith("Low memory"))
            return "low memory";   // round 1099: dropped while the heap was full, back once it has headroom
        if (why.startsWith("No undos left"))
            return PER_TURN + " used this turn";
        if (why.startsWith("Another player") || why.startsWith("Opponent"))
            return "they acted";
        if (why.startsWith("randomness"))
            return "a random result";
        if (why.startsWith("Card drawn"))
            return "a card was drawn";
        if (why.startsWith("Cards milled"))
            return "cards were milled";
        if (why.startsWith("Information") || why.startsWith("Scry") || why.startsWith("Surveil"))
            return "a card was seen";
        if (why.startsWith("Phase") || why.startsWith("Turn"))
            return "a new step";
        return "nothing to undo";
    }

    /** The button pressed: Forge's own undo request (as Ctrl+Z). Hidden when it can't undo, so never pressed then. */
    public static void press(State s) {
        if (s == null || !s.enabled())
            return;
        log("the prompt bar's Undo pressed (" + s.left() + " left this turn)");
        MatchController.instance.getGameController().undoLastAction();
    }
}
