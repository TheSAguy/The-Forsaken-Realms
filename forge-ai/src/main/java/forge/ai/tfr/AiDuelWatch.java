package forge.ai.tfr;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.google.common.eventbus.Subscribe;

import forge.ai.ComputerUtilMana;
import forge.ai.simulation.FlatMonteCarloStats;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.event.GameEventGameOutcome;
import forge.game.event.GameEventTurnPhase;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;

/**
 * TFR round 1063: what the AI seat did in a player's duel, as one {@code [TFR-AiDuel]} line at the duel's end (the main
 * thread: "let real player duels show where the AI goes wrong"). Player logs carry the duel's result and the rules that
 * fired, never what the AI held back; round 1058's headless hunt found its dead cards only in AI-vs-AI games.
 * <p>
 * <b>When it looks:</b> when the AI passes priority with nothing to play in its own second main phase on an empty stack
 * ({@link #passed}, from {@link TfrPlayerControllerAi}; usually once a turn), never per action. It asks of each
 * sorcery-speed card in the AI's hand (not a land, instant or flash card: an instant kept is often a right hold) whether
 * the AI could cast it right then: a legal target if it targets, {@code canPlay}, and the mana from what it left untapped
 * ({@link ComputerUtilMana}'s test payment, X at 1). The start of its end step (the game's own
 * {@link GameEventTurnPhase}, on the game thread) commits the turn's last note with its untapped lands and spells cast.
 * Round 1058's {@code HuntHarness} HELD detector asked the same question at the end step, where {@code canPlay}'s timing
 * test turns every sorcery-speed card down, so it could never fire.
 * <ul>
 * <li>{@code checked}: the AI turns whose main-phase-2 pass was looked at, out of {@code aiTurns} (a turn with no
 * such pass, as when the game ends mid-turn, is not seen by the counts below).</li>
 * <li>{@code held}: the cards held castable at the end of {@value #HELD_TURNS} or more of the AI's own turns (not
 * necessarily in a row: a card refused on turns 6, 7 and 9 is just as dead), counted in copies; {@code heldCards}, the
 * top {@value #TOP} names by the longest-held copy, {@code "name:turns;name:turnsxcopies"} ({@code Pyroclasm:33x4}:
 * four copies held, the longest for 33 turns), names cut at {@value #NAME_CAP} characters.</li>
 * <li>{@code idle}: AI turns that ended with {@value #IDLE_LANDS} or more untapped lands, a castable card in hand and no
 * spell cast.</li>
 * <li>{@code ruleErrors}: TFR rule errors caught this duel ({@link TfrAiRules}' catches), {@code firstError} the first
 * one's top frame; {@code mcErrors}: Flat Monte Carlo failures this duel (its own count,
 * {@link FlatMonteCarloStats#getFailureCount()}, read at the start and the end, no stock line). AI timeouts are already
 * {@code aiTimeouts=} on the {@code [TFR-Duel]} line, and print their stack.</li>
 * <li>{@code aiHand} and {@code aiLands} (untapped/all): the AI seat at the end of the last game. Its life is already
 * {@code enemyLife=}.</li>
 * <li>{@code costMs}: the time these end-step looks took, in total, so player logs time it on real phones.</li>
 * </ul>
 * <b>Who it watches:</b> nothing until the adventure {@link #arm()}s it for a duel; then each TFR AI seat
 * ({@link TfrPlayerControllerAi}) attaches its game on its first decision in the real game, never in a simulation copy.
 * So headless benches, the deck tester and puzzles stay silent. The player's own seat (an AI in a watched duel) is left
 * out of the line by {@link #duelLine(RegisteredPlayer)}. A best-of-three is one line: each game attaches in turn.
 */
public final class AiDuelWatch {
    static final int HELD_TURNS = 3;
    static final int IDLE_LANDS = 3;
    static final int TOP = 3;
    static final int NAME_CAP = 24;

    private static final Object LOCK = new Object();
    private static final Listener LISTENER = new Listener();
    private static volatile boolean armed;
    private static Game current;
    private static final Map<RegisteredPlayer, Tally> SEATS = new IdentityHashMap<>();
    private static int mcFailuresAtArm;
    private static int ruleErrors;
    private static String firstError;

    private AiDuelWatch() {
    }

    // ---- the adventure's calls ----

    /**
     * A player's duel is about to start (SessionLog, DuelScene's scene switch): forget the last duel and watch the next
     * game's AI seats. Always a fresh start: a duel quit before its end leaves the watch armed, and a Deck Tester batch
     * run after it (TFR seats, real games) must not hold the next duel's counts.
     */
    public static void arm() {
        synchronized (LOCK) {
            armed = true;
            current = null;
            SEATS.clear();
            ruleErrors = 0;
            firstError = null;
            mcFailuresAtArm = mcFailures();
        }
    }

    /**
     * The duel's line, or null when no AI seat was watched; the watch then waits for the next {@link #arm()}.
     * {@code human}'s seat is left out (it is an AI seat only in a watched duel).
     */
    public static String duelLine(final RegisteredPlayer human) {
        synchronized (LOCK) {
            if (!armed) {
                return null;
            }
            armed = false;
            current = null;
            final Tally all = new Tally();
            int seats = 0;
            for (final Map.Entry<RegisteredPlayer, Tally> e : SEATS.entrySet()) {
                if (e.getKey() != human) {
                    all.add(e.getValue());
                    seats++;
                }
            }
            SEATS.clear();
            if (seats == 0) {
                return null;
            }
            return all.line(seats, ruleErrors, Math.max(0, mcFailures() - mcFailuresAtArm), firstError);
        }
    }

    // ---- the AI's calls ----

    /** {@link TfrPlayerControllerAi}'s first decision in a real game: its game joins the watch (once per game). */
    static void attach(final Player ai) {
        if (!armed || ai == null) {
            return;
        }
        final Game game = ai.getGame();
        if (game == null || game.isSimulationCopy()) {
            return;
        }
        synchronized (LOCK) {
            if (!armed) {
                return;
            }
            if (game != current) {
                current = game;
                game.subscribeToEvents(LISTENER);
                for (final Tally t : SEATS.values()) {
                    t.newGame(); // a card id belongs to one game
                }
            }
            final RegisteredPlayer rp = ai.getRegisteredPlayer();
            if (rp != null && !SEATS.containsKey(rp)) {
                SEATS.put(rp, new Tally());
            }
        }
    }

    /** A TFR rule's caught error ({@link TfrAiRules}): counted, and the first one's top frame kept. */
    static void noteRuleError(final String rule, final RuntimeException e) {
        if (!armed) {
            return;
        }
        synchronized (LOCK) {
            ruleErrors++;
            if (firstError == null) {
                firstError = rule + ":" + topFrame(e);
            }
        }
    }

    static String topFrame(final Throwable e) {
        if (e == null) {
            return "?";
        }
        final StackTraceElement[] st = e.getStackTrace();
        final String what = e.getClass().getSimpleName();
        if (st == null || st.length == 0) {
            return what;
        }
        final String cls = st[0].getClassName();
        return what + "@" + cls.substring(cls.lastIndexOf('.') + 1) + "." + st[0].getMethodName() + ":" + st[0].getLineNumber();
    }

    private static int mcFailures() {
        try {
            return FlatMonteCarloStats.getFailureCount();
        } catch (final RuntimeException e) {
            return 0;
        }
    }

    /**
     * {@link TfrPlayerControllerAi}: the seat passed priority with nothing to play. In its own second main phase on an
     * empty stack, that is the AI's last word on its sorcery-speed cards this turn, so the castable ones are noted here;
     * the end step commits the last note of the turn. (The end step itself cannot ask: {@code canPlay} checks timing, so
     * no sorcery-speed card is castable there. Round 1058's HuntHarness HELD detector asked there and found nothing.)
     */
    static void passed(final Player ai) {
        if (!armed || ai == null) {
            return;
        }
        final Game game = ai.getGame();
        if (game == null || game != current || game.isSimulationCopy()) {
            return;
        }
        final forge.game.phase.PhaseHandler ph = game.getPhaseHandler();
        if (ph.getPhase() != PhaseType.MAIN2 || ph.getPlayerTurn() != ai || !game.getStack().isEmpty()) {
            return;
        }
        final Tally t = tallyOf(ai);
        if (t == null) {
            return;
        }
        final long start = System.nanoTime();
        try {
            t.pending(castableHeld(ai));
        } catch (final RuntimeException e) {
            // a log must never break a turn
        } finally {
            t.costNanos += System.nanoTime() - start;
        }
    }

    // ---- the game's events (the game thread) ----

    /** Subscribed to each watched game's event bus; Guava hands it only the two event types below. */
    public static final class Listener {
        @Subscribe
        public void onPhase(final GameEventTurnPhase ev) {
            if (ev.phase() != PhaseType.END_OF_TURN || !armed) {
                return;
            }
            final Game game = current;
            if (game == null) {
                return;
            }
            final Player p = game.getPhaseHandler().getPlayerTurn();
            final Tally t = tallyOf(p);
            if (t == null) {
                return;
            }
            final long start = System.nanoTime();
            try {
                t.ownTurnEndedIds(t.takePending(), untappedLands(p), p.getSpellsCastThisTurn());
            } catch (final RuntimeException e) {
                // a log must never break a turn
            } finally {
                t.costNanos += System.nanoTime() - start;
            }
        }

        @Subscribe
        public void onOutcome(final GameEventGameOutcome ev) {
            final Game game = current;
            if (game == null || !armed) {
                return;
            }
            try {
                for (final Player p : game.getRegisteredPlayers()) {
                    final Tally t = tallyOf(p);
                    if (t != null) {
                        t.endState(p.getCardsIn(ZoneType.Hand).size(), untappedLands(p), p.getLandsInPlay().size());
                    }
                }
            } catch (final RuntimeException e) {
                // a log must never break a game end
            }
        }
    }

    private static Tally tallyOf(final Player p) {
        if (p == null) {
            return null;
        }
        synchronized (LOCK) {
            return SEATS.get(p.getRegisteredPlayer());
        }
    }

    static int untappedLands(final Player p) {
        int n = 0;
        for (final Card c : p.getLandsInPlay()) {
            if (!c.isTapped()) {
                n++;
            }
        }
        return n;
    }

    /** A card the AI casts at sorcery speed only: not a land, an instant or a flash card. */
    static boolean sorcerySpeed(final Card c) {
        return !c.isLand() && !c.isInstant() && !c.hasKeyword(Keyword.FLASH);
    }

    /**
     * The sorcery-speed cards in {@code p}'s hand it could cast now: a legal target for a targeted spell, the spell's
     * own restrictions, and the mana from its untapped sources (X at 1). Copies of one name are asked once: the first
     * copy's answer stands for the rest (a hand of seven Pyroclasms is one test payment, not seven).
     */
    static List<Card> castableHeld(final Player p) {
        final List<Card> out = new ArrayList<>();
        final Map<String, Boolean> byName = new java.util.HashMap<>();
        for (final Card c : p.getCardsIn(ZoneType.Hand)) {
            if (!sorcerySpeed(c)) {
                continue;
            }
            final Boolean known = byName.get(c.getName());
            if (known != null) {
                if (known) {
                    out.add(c);
                }
                continue;
            }
            byName.put(c.getName(), false);
            for (final SpellAbility sa : c.getSpells()) {
                if (sa.getActivatingPlayer() == null) {
                    sa.setActivatingPlayer(p); // as the AI's own main loop does before it weighs a hand spell
                }
                if (sa.usesTargeting() && !sa.getTargetRestrictions().hasCandidates(sa)) {
                    continue;
                }
                if (!sa.canPlay()) {
                    continue;
                }
                // X at 1: the test payment adds extraMana once per X in the cost (XX costs 2)
                final boolean hasX = sa.getPayCosts() != null && sa.getPayCosts().getTotalMana() != null
                        && sa.getPayCosts().getTotalMana().countX() > 0;
                if (ComputerUtilMana.canPayManaCost(sa, p, hasX ? 1 : 0, false)) {
                    out.add(c);
                    byName.put(c.getName(), true);
                    break;
                }
            }
        }
        return out;
    }

    // ---- the counts (no game needed: unit-tested) ----

    /** One AI seat's counts over a duel (every game of a match). */
    static final class Tally {
        int turns;
        /** Own turns whose main-phase-2 pass was looked at (the held and idle counts see only these). */
        int checked;
        int idle;
        long costNanos;
        int hand = -1;
        int untapped = -1;
        int lands = -1;
        /** This game's cards by id: name and the own turns they ended castable in hand. */
        private final Map<Integer, Object[]> thisGame = new LinkedHashMap<>();
        /** Earlier games' held cards (at {@link #HELD_TURNS} or more), name and turns. */
        private final List<Object[]> done = new ArrayList<>();

        /** The castable cards at the seat's last main-phase pass this turn, {id, name}; null when none was noted. */
        private List<Object[]> pending;

        /** {@link #passed}: the castable cards at this main-phase pass (a later pass the same turn replaces it). */
        void pending(final List<Card> castable) {
            final List<Object[]> ids = new ArrayList<>();
            for (final Card c : castable) {
                ids.add(new Object[]{c.getId(), c.getName()});
            }
            pending = ids;
        }

        /** The turn's last note, cleared for the next turn; null when the seat never passed in its main phase 2. */
        List<Object[]> takePending() {
            final List<Object[]> p = pending;
            pending = null;
            return p;
        }

        /**
         * The end of one own turn: {id, name} of the castable cards it kept (null: no main-phase-2 pass was looked at, so
         * the turn counts in {@code aiTurns} but not in {@code checked}), its untapped lands, its spells this turn.
         */
        void ownTurnEndedIds(final List<Object[]> castable, final int untappedLands, final int spellsCast) {
            turns++;
            if (castable == null) {
                return;
            }
            checked++;
            for (final Object[] c : castable) {
                final Object[] row = thisGame.computeIfAbsent((Integer) c[0], k -> new Object[]{c[1], 0});
                row[1] = (Integer) row[1] + 1;
            }
            if (!castable.isEmpty() && untappedLands >= IDLE_LANDS && spellsCast == 0) {
                idle++;
            }
        }

        void endState(final int handSize, final int untappedLands, final int allLands) {
            hand = handSize;
            untapped = untappedLands;
            lands = allLands;
        }

        /** A new game of the match: this game's held cards are kept, its ids forgotten. */
        void newGame() {
            pending = null;
            for (final Object[] row : thisGame.values()) {
                if ((Integer) row[1] >= HELD_TURNS) {
                    done.add(row);
                }
            }
            thisGame.clear();
        }

        /**
         * The held cards grouped by name, {name, the longest-held copy's turns, copies held}, most turns first (a stable
         * sort: the first seen first on a tie).
         */
        List<Object[]> heldByName() {
            final Map<String, Object[]> byName = new LinkedHashMap<>();
            for (final Object[] row : held()) {
                final Object[] g = byName.computeIfAbsent((String) row[0], k -> new Object[]{k, 0, 0});
                g[1] = Math.max((Integer) g[1], (Integer) row[1]);
                g[2] = (Integer) g[2] + 1;
            }
            final List<Object[]> out = new ArrayList<>(byName.values());
            out.sort((a, b) -> (Integer) b[1] - (Integer) a[1]);
            return out;
        }

        /** Every held card (copy) of the duel so far, most turns first (a stable sort: the first seen first on a tie). */
        List<Object[]> held() {
            final List<Object[]> out = new ArrayList<>(done);
            for (final Object[] row : thisGame.values()) {
                if ((Integer) row[1] >= HELD_TURNS) {
                    out.add(row);
                }
            }
            out.sort((a, b) -> (Integer) b[1] - (Integer) a[1]);
            return out;
        }

        /** Adds another seat's counts (a duel with two AI seats); the end state is summed. */
        void add(final Tally o) {
            turns += o.turns;
            checked += o.checked;
            idle += o.idle;
            costNanos += o.costNanos;
            done.addAll(o.held());
            if (o.hand >= 0) {
                hand = Math.max(hand, 0) + o.hand;
                untapped = Math.max(untapped, 0) + o.untapped;
                lands = Math.max(lands, 0) + o.lands;
            }
        }

        String line(final int seats, final int ruleErrs, final int mcErrs, final String firstErr) {
            final List<Object[]> held = heldByName();
            int copies = 0;
            final StringBuilder names = new StringBuilder();
            for (int i = 0; i < held.size(); i++) {
                final Object[] g = held.get(i);
                copies += (Integer) g[2];
                if (i < TOP) {
                    names.append(i == 0 ? "" : ";").append(cap((String) g[0])).append(':').append(g[1])
                            .append((Integer) g[2] > 1 ? "x" + g[2] : "");
                }
            }
            return "[TFR-AiDuel] aiTurns=" + turns + " checked=" + checked + " held=" + copies
                    + (held.isEmpty() ? "" : " heldCards=\"" + names + "\"")
                    + " idle=" + idle + " ruleErrors=" + ruleErrs + " mcErrors=" + mcErrs
                    + (firstErr == null ? "" : " firstError=" + firstErr.replace(' ', '_'))
                    + " aiHand=" + (hand < 0 ? "?" : String.valueOf(hand))
                    + " aiLands=" + (lands < 0 ? "?" : untapped + "/" + lands)
                    + (seats > 1 ? " aiSeats=" + seats : "")
                    + " costMs=" + String.format(Locale.ROOT, "%.1f", costNanos / 1e6);
        }

        static String cap(final String name) {
            final String n = name == null ? "?" : name.replace("\"", "").replace(";", ",");
            return n.length() <= NAME_CAP ? n : n.substring(0, NAME_CAP);
        }
    }
}
