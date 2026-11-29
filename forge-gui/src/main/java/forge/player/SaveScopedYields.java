package forge.player;

import java.io.UnsupportedEncodingException;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.ConcurrentModificationException;
import java.util.List;
import java.util.Map;

/**
 * TFR round 1105 (a player on Discord: "auto-yields decisions to persist over multiple sessions"; the user: "remember
 * them for the same Game, but re-set for New runs"). While {@link #isActive()} (an adventure duel on a plane whose
 * config sets {@code duelYieldsPerSave}), {@link forge.gamemodes.match.YieldController} keeps the human's auto-yields
 * and "Always Yes/No" trigger decisions per ability in the gui player's SESSION tier, whatever Settings' "Auto-Yields
 * and Triggers" mode says (TFR never shows that page). The adventure save carries that tier as one String
 * ({@link #encode}/{@link #decode}): a load fills it, a new game or New Game+ empties it, so each save file keeps its
 * own. Off (every other plane, classic matches) the engine reads the pref as stock does.
 * <p>
 * Text format, one entry a line, keys URL-encoded: {@code Y:<key>} an auto-yield, {@code A:<key>} always yes,
 * {@code D:<key>} always no, {@code !yields-off} / {@code !triggers-off} the dialog's two "disable all" boxes.
 */
public final class SaveScopedYields {
    private static volatile boolean active;

    private SaveScopedYields() {
    }

    public static boolean isActive() {
        return active;
    }

    public static void setActive(boolean on) {
        active = on;
    }

    /** The store the duels use: the gui player's (GamePlayerUtil's static human). */
    public static AutoYieldStore store() {
        return ((LobbyPlayerHuman) GamePlayerUtil.getGuiPlayer()).getYieldStore();
    }

    /** Counts of what a store holds in the SESSION tier, for the [TFR-Yield] lines. */
    public record Counts(int yields, int accept, int decline, boolean yieldsOff, boolean triggersOff) {
        @Override
        public String toString() {
            return "yields=" + yields + " alwaysYes=" + accept + " alwaysNo=" + decline
                    + (yieldsOff ? " yieldsDisabled" : "") + (triggersOff ? " triggersDisabled" : "");
        }
    }

    public static Counts counts(AutoYieldStore store) {
        int y = 0, a = 0, d = 0;
        for (String ignored : store.getYields(AutoYieldStore.Tier.SESSION)) y++;
        for (Map.Entry<String, AutoYieldStore.TriggerDecision> e : store.getAutoTriggers(AutoYieldStore.Tier.SESSION)) {
            if (e.getValue() == AutoYieldStore.TriggerDecision.ACCEPT) a++;
            else d++;
        }
        return new Counts(y, a, d, store.isDisabled(), store.isTriggerDecisionsDisabled());
    }

    /** The store's SESSION tier and disable flags as save text; "" when there is nothing to keep. A save runs on the
     *  render thread while the game thread may still be adding an entry (the store is not synchronized), so a copy
     *  that trips over one is retried. */
    public static String encode(AutoYieldStore store) {
        for (int attempt = 0; ; attempt++) {
            try {
                return encodeOnce(store);
            } catch (ConcurrentModificationException e) {
                if (attempt >= 4) {
                    log("save: the duel changed the list while it was saved; kept nothing this time");
                    return "";
                }
            }
        }
    }

    private static String encodeOnce(AutoYieldStore store) {
        List<String> lines = new ArrayList<>();
        for (String key : store.getYields(AutoYieldStore.Tier.SESSION))
            lines.add("Y:" + enc(key));
        for (Map.Entry<String, AutoYieldStore.TriggerDecision> e : store.getAutoTriggers(AutoYieldStore.Tier.SESSION))
            lines.add((e.getValue() == AutoYieldStore.TriggerDecision.ACCEPT ? "A:" : "D:") + enc(e.getKey()));
        if (store.isDisabled()) lines.add("!yields-off");
        if (store.isTriggerDecisionsDisabled()) lines.add("!triggers-off");
        java.util.Collections.sort(lines); // a stable text: the same list saves the same bytes
        return String.join("\n", lines);
    }

    /** Replaces the store's SESSION tier and disable flags with the save text (null or "" = empty). Unreadable lines
     *  are skipped. The GAME and MATCH tiers are left alone. */
    public static void decode(AutoYieldStore store, String text) {
        clearSession(store, true);
        if (text == null || text.isEmpty()) return;
        for (String line : text.split("\n")) {
            if (line.equals("!yields-off")) store.setDisabled(true);
            else if (line.equals("!triggers-off")) store.setTriggerDecisionsDisabled(true);
            else if (line.length() > 2 && line.charAt(1) == ':') {
                String key = dec(line.substring(2));
                if (key == null || key.isEmpty()) continue;
                switch (line.charAt(0)) {
                    case 'Y' -> store.setYield(AutoYieldStore.Tier.SESSION, key, true);
                    case 'A' -> store.setTriggerDecision(AutoYieldStore.Tier.SESSION, key, AutoYieldStore.TriggerDecision.ACCEPT);
                    case 'D' -> store.setTriggerDecision(AutoYieldStore.Tier.SESSION, key, AutoYieldStore.TriggerDecision.DECLINE);
                    default -> { }
                }
            }
        }
    }

    /** Empties the SESSION tier (a new game, New Game+, the dialog's Remove All); {@code flagsToo} also unticks the
     *  two "disable all" boxes (a new run does, Remove All leaves them to their own checkboxes). */
    public static void clearSession(AutoYieldStore store, boolean flagsToo) {
        for (String key : new ArrayList<String>(asList(store.getYields(AutoYieldStore.Tier.SESSION))))
            store.setYield(AutoYieldStore.Tier.SESSION, key, false);
        List<String> triggers = new ArrayList<>();
        for (Map.Entry<String, AutoYieldStore.TriggerDecision> e : store.getAutoTriggers(AutoYieldStore.Tier.SESSION))
            triggers.add(e.getKey());
        for (String key : triggers)
            store.setTriggerDecision(AutoYieldStore.Tier.SESSION, key, AutoYieldStore.TriggerDecision.ASK);
        if (flagsToo) {
            store.setDisabled(false);
            store.setTriggerDecisionsDisabled(false);
        }
    }

    private static List<String> asList(Iterable<String> it) {
        List<String> out = new ArrayList<>();
        for (String s : it) out.add(s);
        return out;
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    private static String dec(String s) {
        try {
            return URLDecoder.decode(s, "UTF-8");
        } catch (UnsupportedEncodingException | IllegalArgumentException e) {
            return null;
        }
    }

    public static void log(String line) {
        System.out.println("[TFR-Yield] " + line);
    }
}
