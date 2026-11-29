package forge.adventure.util;

import forge.adventure.player.AdventurePlayer;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;

import java.util.ArrayList;
import java.util.List;

/**
 * TFR round 1103: the week-1 Concede confirm. Log reviews (logs-1122 3035425d, logs-1123 ebb52f38, logs-1128 f6f1cadb)
 * found brand-new players who conceded every duel on turn 0-2 at full life and quit; the guess is that Concede reads as
 * a way out of the duel screen. Stock Forge already asks "Concede Game? This will concede the current game and you
 * will lose." on the Game menu's Concede (AbstractGuiGame.concede) and on Ctrl+Q, so this adds no second dialog: in week
 * 1 of a TFR world it swaps that confirm's words for plain ones (what a concession is, the ante card if one is at stake)
 * and a "Keep playing" button. After week 1, on New Game+ and on other planes the stock words stay.
 *
 * <p>The week is the [TFR-EarlyLife] week (SpawnTierWeighting.currentWeek: days 1-7 are week 1), as the ante grace
 * (round 1046), the Duel Primer (1047) and the invasion leader cap (1080) read it. The plane's switch is config.json's
 * {@code weekOneConcedeConfirm}. Every adventure concede confirm, reworded or stock, logs
 * {@code [TFR-Concede] confirm shown / confirmed / backed out} with the week, the turn and the player's life.
 */
public final class ConcedeConfirm {
    private ConcedeConfirm() {
    }

    /** The prompt's four texts, for AbstractGuiGame's showConfirmDialog. */
    public static final class Prompt {
        public final String message, title, yes, no;
        final String log;

        Prompt(String message, String title, String yes, String no, String log) {
            this.message = message;
            this.title = title;
            this.yes = yes;
            this.no = no;
            this.log = log;
        }
    }

    public static final String TITLE = "Concede this duel?";
    public static final String YES = "Concede", NO = "Keep playing";

    /** The whole gate, pure for the unit test: the plane's switch, week 1, never New Game+. */
    public static boolean due(boolean planeSwitch, int week, boolean newGamePlus) {
        return planeSwitch && week == 1 && !newGamePlus;
    }

    /** The week-1 words. {@code anteCards} empty when no ante is at stake (the week-1 ante grace, Play for Ante off). */
    public static String message(List<String> anteCards) {
        StringBuilder sb = new StringBuilder("It counts as a loss, the same as losing all your life.");
        if (anteCards != null && !anteCards.isEmpty())
            sb.append("\n\nYour ante card goes to the enemy: ").append(String.join(", ", anteCards)).append('.');
        return sb.toString();
    }

    /**
     * Called on the game thread right before a concede confirm. Returns the week-1 prompt, or null for stock's words;
     * logs {@code confirm shown} either way. Never throws: a failure keeps stock's prompt.
     */
    public static Prompt prompt(Game game) {
        String where = "";
        try {
            int week = Current.world() == null ? 0 : SpawnTierWeighting.currentWeek(Current.world());
            AdventurePlayer player = AdventurePlayer.current();
            boolean ngPlus = player != null && player.getCharacterFlag("newGamePlus") > 0;
            boolean on = Config.instance().getConfigData().weekOneConcedeConfirm;
            Player me = localPlayer(game);
            List<String> ante = new ArrayList<>();
            if (me != null)
                for (Card c : me.getCardsIn(ZoneType.Ante))
                    ante.add(c.getName());
            where = "week " + week + ", turn " + (game == null ? "?" : game.getPhaseHandler().getTurn())
                    + ", life " + (me == null ? "?" : me.getLife() + "/" + me.getStartingLife())
                    + (ante.isEmpty() ? "" : ", ante " + String.join(" + ", ante));
            boolean due = due(on, week, ngPlus);
            System.out.println("[TFR-Concede] confirm shown (" + (due ? "week-1 words" : "stock words") + ") - " + where);
            return due ? new Prompt(message(ante), TITLE, YES, NO, where) : new Prompt(null, null, null, null, where);
        } catch (RuntimeException e) {
            System.out.println("[TFR-Concede] check failed, stock words: " + e);
            return new Prompt(null, null, null, null, where);
        }
    }

    /** True when {@code p} carries the week-1 words (false: show stock's). */
    public static boolean reworded(Prompt p) {
        return p != null && p.message != null;
    }

    /** After the player answered. */
    public static void answered(Prompt p, boolean conceded) {
        System.out.println("[TFR-Concede] " + (conceded ? "confirmed - the duel is conceded" : "backed out - the duel goes on")
                + " (" + (reworded(p) ? "week-1 words" : "stock words") + ") - " + (p == null ? "" : p.log));
    }

    private static Player localPlayer(Game game) {
        if (game == null)
            return null;
        for (Player p : game.getPlayers())
            if (!p.isAI())
                return p;
        return null;
    }
}
