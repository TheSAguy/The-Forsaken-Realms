package forge.adventure.agent;

import forge.adventure.util.DuelUndo;
import forge.game.Game;
import forge.game.GameState;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.input.Input;
import forge.gamemodes.match.input.InputPassPriority;
import forge.player.PlayerControllerHuman;
import forge.screens.match.MatchController;

import java.util.ArrayList;
import java.util.List;

/**
 * Round 1097: the agent's duel Undo probe (TFR 2's "undo probe" script step, ported to the bridge). The bridge's manual
 * seat is an AI controller, which never gets Undo (UndoManager's checkpoints run in PlayerControllerHuman only), so this
 * drives the player's real seat through the game's own inputs. Armed by {@code cmd undoprobe [shots=DIR]} with
 * auto-battle off; at the player's first main-phase priority prompt of the next duel it sets the board with Forge's own
 * game-state setup (the dev mode's): Shock, Shock and Burst Lightning in hand, three Mountains and a Spectral Sailor;
 * their Grizzly Bears and an Island. Then: two Shocks at your own Spectral Sailor (the user's misplay), the gold Undo
 * pressed twice, then hidden (round 1098; also hidden at your first prompt), a Shock at their Bears passed through. Each check logs "[TFR-Undo] probe: CHECK ...
 * PASS|FAIL"; shots go to DIR. Exists only while the bridge runs.
 */
final class UndoProbe {
    private static int phase = -1;
    private static long next, since, since4, firstSeen;
    private static String shots, start;

    private UndoProbe() {
    }

    static String arm(String shotDir) {
        shots = shotDir == null || shotDir.isBlank() ? null : shotDir;
        phase = 0;
        firstSeen = 0;
        log("probe: armed; the next duel's first main-phase prompt of yours gets the probe board");
        return "undo probe armed (auto-battle must be off: the player's real seat plays)";
    }

    private static void log(String s) {
        System.out.println("[TFR-Undo] " + s);
    }

    private static PlayerControllerHuman human() {
        if (MatchController.instance == null)
            return null;
        try {
            return MatchController.instance.getGameController() instanceof PlayerControllerHuman pch ? pch : null;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private static Card find(Player p, ZoneType z, String name) {
        for (Card c : p.getCardsIn(z))
            if (c.getName().equals(name))
                return c;
        return null;
    }

    private static Player other(Game g, Player you) {
        return g.getPlayers().get(0) == you ? g.getPlayers().get(1) : g.getPlayers().get(0);
    }

    private static String board(Player p) {
        int shocks = 0, untapped = 0;
        for (Card c : p.getCardsIn(ZoneType.Hand))
            if (c.getName().equals("Shock"))
                shocks++;
        for (Card c : p.getCardsIn(ZoneType.Battlefield))
            if (c.getName().equals("Mountain") && !c.isTapped())
                untapped++;
        return "Shock in hand " + shocks + ", untapped Mountains " + untapped + ", Spectral Sailor on the battlefield "
                + (find(p, ZoneType.Battlefield, "Spectral Sailor") != null) + ", the stack " + p.getGame().getStack().size();
    }

    private static void shot(String tag) {
        if (shots != null)
            AgentBridge.requestShot(shots + java.io.File.separator + "undo_" + tag + ".png");
    }

    private static void setBoard(Game g, Player you) {
        int me = g.getPlayers().indexOf(you), them = 1 - me;
        List<String> l = new ArrayList<>();
        l.add("activeplayer=p" + me);
        l.add("activephase=MAIN1");
        l.add("p" + me + "life=20");
        l.add("p" + me + "hand=Shock;Shock;Burst Lightning");
        l.add("p" + me + "library=Island;Island;Island;Island;Island;Island;Island;Island");
        l.add("p" + me + "battlefield=Mountain;Mountain;Mountain;Spectral Sailor");
        l.add("p" + me + "graveyard=");
        l.add("p" + me + "exile=");
        l.add("p" + them + "life=20");
        l.add("p" + them + "hand=");
        l.add("p" + them + "library=Island;Island;Island;Island;Island;Island;Island;Island");
        l.add("p" + them + "battlefield=Grizzly Bears;Island");
        l.add("p" + them + "graveyard=");
        l.add("p" + them + "exile=");
        GameState st = new GameState();
        st.parse(l);
        st.applyToGame(g);
    }

    private static boolean shown() {
        return forge.Forge.getCurrentScreen() instanceof forge.screens.match.MatchScreen ms && ms.isDuelUndoShown();
    }

    private static boolean pressUndo() {
        if (forge.Forge.getCurrentScreen() instanceof forge.screens.match.MatchScreen ms && ms.pressDuelUndo())
            return true;
        log("probe: no gold Undo shown; asked through the controller");
        MatchController.instance.getGameController().undoLastAction();
        return false;
    }

    private static void cast(PlayerControllerHuman pch, Player you) {
        Card shock = find(you, ZoneType.Hand, "Shock");
        if (shock == null) {
            log("probe: no Shock in hand");
            return;
        }
        log("probe: Shock clicked in hand: " + pch.getInputProxy().selectCard(shock.getView(), null, null));
    }

    /** Each rendered frame (AgentBridge.afterRender): the probe's next input, at most one every 0.4 s. */
    static void frame() {
        if (phase < 0)
            return;
        long now = System.nanoTime();
        if (now < next)
            return;
        next = now + 400_000_000L;
        PlayerControllerHuman pch = human();
        if (pch == null || pch.getGame() == null || pch.getGame().isGameOver())
            return;
        if (phase > 0 && (now - since) / 1_000_000_000L > 120) {   // timed from the board set: phase 0 waits for your turn
            log("probe: CHECK timed out in phase " + phase + ": FAIL");
            phase = -1;
            return;
        }
        Game g = pch.getGame();
        Player you = pch.getPlayer();
        Input in = pch.getInputQueue().getInput();
        String kind = in == null ? "none" : in.getClass().getSimpleName();
        if (kind.startsWith("InputSelectTargets") && phase == 11) {
            // a cast started and cancelled: its prompt comes back, the probe board's own Undo checkpoint (the dev
            // setup itself is no prompt, so without this the second undo went back to the board before it)
            pch.getInputProxy().selectButtonCancel();
            phase = 12;
            return;
        }
        if (kind.startsWith("InputSelectTargets")) {
            Card target = phase >= 5 ? find(other(g, you), ZoneType.Battlefield, "Grizzly Bears")
                    : find(you, ZoneType.Battlefield, "Spectral Sailor");
            if (target != null && !pch.getInputProxy().selectCard(target.getView(), null, null))
                pch.getInputProxy().selectButtonOK();
            return;
        }
        if (kind.startsWith("InputPayMana")) {
            pch.getInputProxy().selectButtonOK();   // Auto
            return;
        }
        if (!(in instanceof InputPassPriority) || g.getPhaseHandler().getPriorityPlayer() != you)
            return;
        int stack = g.getStack().size();
        switch (phase) {
            case 0:
                if (firstSeen == 0) {   // round 1098: the duel's first prompt of yours, the button hidden
                    firstSeen = now;
                    next = now + 1_500_000_000L;
                    return;
                }
                if (firstSeen > 0) {
                    firstSeen = -1;
                    shot("0_first_prompt");
                    log("probe: CHECK no Undo at your first prompt (" + g.getPhaseHandler().getPhase() + "): the button "
                            + DuelUndo.state() + ", on screen " + shown() + ": " + (!shown() ? "PASS" : "FAIL"));
                    return;
                }
                if (g.getPhaseHandler().getPlayerTurn() != you || !g.getPhaseHandler().getPhase().isMain() || stack > 0)
                    return;
                log("probe: the probe board set on turn " + g.getPhaseHandler().getTurn());
                setBoard(g, you);
                since = now;
                phase = 9;
                next = now + 2_000_000_000L;
                return;
            case 9:
                cast(pch, you);   // cancelled at its target prompt (above)
                phase = 11;
                return;
            case 12:
                log("probe: a cast cancelled, the probe board's prompt shown again; " + g.getUndoManager().depth()
                        + " step(s) back");
                phase = 10;
                next = now + 1_000_000_000L;
                return;
            case 10:
                shot("1_start");
                start = board(you);
                log("probe: start: " + start);
                cast(pch, you);
                phase = 1;
                return;
            case 1:
                if (stack == 1) {
                    cast(pch, you);
                    phase = 2;
                }
                return;
            case 2:
                if (stack == 2) {
                    phase = 21;
                    next = now + 1_500_000_000L;   // the button follows the prompt a frame later; a shot sees it
                }
                return;
            case 21:
                shot("2_misplay_offered");
                log("probe: two Shocks on the stack at your own Spectral Sailor: " + board(you) + "; the button "
                        + DuelUndo.state() + "; " + g.getUndoManager().depth() + " step(s) back; can undo "
                        + pch.canUndoLastAction() + (pch.canUndoLastAction() ? "" : ", why: " + g.getUndoManager().whyNot()));
                log("probe: CHECK Undo offered with your own spell on the stack: " + (pch.canUndoLastAction() ? "PASS" : "FAIL"));
                pressUndo();
                phase = 3;
                return;
            case 3:
                if (stack == 1) {
                    phase = 31;
                    next = now + 1_500_000_000L;
                }
                return;
            case 31:
                shot("3_one_undone");
                log("probe: one undone: " + board(you) + "; the button " + DuelUndo.state());
                pressUndo();
                phase = 4;
                since4 = now;
                return;
            case 4:
                if (stack == 0 || (now - since4) > 4_000_000_000L) {
                    phase = 41;
                    next = now + 1_500_000_000L;
                }
                return;
            case 41: {
                shot("4_two_undone");
                boolean two = g.getStack().isEmpty() && find(you, ZoneType.Battlefield, "Spectral Sailor") != null
                        && board(you).equals(start);
                DuelUndo.State st = DuelUndo.state();
                log("probe: CHECK two steps back: " + board(you) + "; the button " + st + ": " + (two ? "PASS" : "FAIL"));
                log("probe: CHECK no third undo this turn, the button hidden: " + (st != null && !st.enabled()
                        && !shown() ? "PASS" : "FAIL (" + st + ", on screen " + shown() + ")"));
                cast(pch, you);    // at the Bears this time, then pass: the AI gets priority
                phase = 5;
                return;
            }
            case 5:
                if (stack == 1) {
                    pch.getInputProxy().selectButtonOK();   // pass priority: the Shock resolves
                    phase = 6;
                }
                return;
            case 6:
                if (stack == 0) {
                    phase = 61;
                    next = now + 1_500_000_000L;
                }
                return;
            case 61:
                shot("5_after_bears");
                log("probe: after the Shock resolved at the Bears: the button " + DuelUndo.state() + "; why: "
                        + g.getUndoManager().whyNot() + "; their Bears on the battlefield "
                        + (find(other(g, you), ZoneType.Battlefield, "Grizzly Bears") != null));
                log("probe: done");
                phase = -1;
                return;
            default:
        }
    }
}
