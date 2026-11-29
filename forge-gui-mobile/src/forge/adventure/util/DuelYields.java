package forge.adventure.util;

import forge.player.AutoYieldStore;
import forge.player.SaveScopedYields;

/**
 * Round 1105: duel auto-yields and "Always Yes/No" trigger choices kept per save (a player on Discord asked for
 * Forge's "persist auto-yields" setting; the user: "remember them for the same Game, but re-set for New runs"). The
 * plane's {@code duelYieldsPerSave} (TFR's config.json only) turns it on. The engine side is
 * {@link SaveScopedYields}; this is the adventure side:
 * <ul>
 * <li>DuelScene: {@link #beforeMatch()} / {@link #afterMatch()} switch the engine to the per-save list for the duel
 * only, so other planes and classic matches keep Settings' "Auto-Yields and Triggers" mode.</li>
 * <li>AdventurePlayer: {@link #onNewRun} (a new game, New Game+), {@link #load} (which replaces the list) and
 * {@link #save} carry the list in the save's "duelYields" key, written only when the list is not empty.</li>
 * <li>The duel's Auto-Yields dialog: {@link #removeAll()} ("Remove All").</li>
 * </ul>
 * [TFR-Yield] logs each load, each save whose list changed, a new run and Remove All, with counts.
 */
public final class DuelYields {
    public static final String SAVE_KEY = "duelYields";
    private static String lastLoggedSave;

    private DuelYields() {
    }

    /** The plane's switch: TFR's config.json only. */
    public static boolean on() {
        try {
            return Config.instance().getConfigData().duelYieldsPerSave;
        } catch (RuntimeException e) {
            return false;
        }
    }

    public static void beforeMatch() {
        boolean on = on();
        SaveScopedYields.setActive(on);
        if (on)
            SaveScopedYields.log("duel starts with " + SaveScopedYields.counts(SaveScopedYields.store()));
    }

    public static void afterMatch() {
        SaveScopedYields.setActive(false);
    }

    /** A new game or New Game+: the run starts with no auto-yields. */
    public static void onNewRun(String why) {
        if (!on()) return;
        AutoYieldStore store = SaveScopedYields.store();
        SaveScopedYields.Counts before = SaveScopedYields.counts(store);
        SaveScopedYields.clearSession(store, true);
        lastLoggedSave = null;
        SaveScopedYields.log(why + ": the run starts with none (cleared " + before + ")");
    }

    public static void load(SaveFileData data) {
        if (!on()) return;
        String text = data.containsKey(SAVE_KEY) ? data.readString(SAVE_KEY) : "";
        AutoYieldStore store = SaveScopedYields.store();
        SaveScopedYields.decode(store, text);
        lastLoggedSave = text;
        SaveScopedYields.log("load: " + SaveScopedYields.counts(store) + (text.isEmpty() ? " (none in the save)" : ""));
    }

    public static void save(SaveFileData data) {
        if (!on()) return;
        AutoYieldStore store = SaveScopedYields.store();
        String text = SaveScopedYields.encode(store);
        if (!text.isEmpty())
            data.store(SAVE_KEY, text);
        if (!text.equals(lastLoggedSave)) {
            lastLoggedSave = text;
            SaveScopedYields.log("save: " + SaveScopedYields.counts(store));
        }
    }

    /** The Auto-Yields dialog's Remove All: empties the list; the next save writes it empty. */
    public static void removeAll() {
        AutoYieldStore store = SaveScopedYields.store();
        SaveScopedYields.Counts before = SaveScopedYields.counts(store);
        SaveScopedYields.clearSession(store, false);
        SaveScopedYields.log("reset (Remove All): cleared " + before);
    }
}
