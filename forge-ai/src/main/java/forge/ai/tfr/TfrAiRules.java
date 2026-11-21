package forge.ai.tfr;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import forge.ai.AIOption;
import forge.ai.LobbyPlayerAi;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;

/**
 * TFR round 1018: the TFR AI rules, an amended set of rules that take priority over Forge's AI decisions.
 *
 * <p>Forge decides first (heuristics plus Flat Monte Carlo); then the enabled rules review the decision in the order of
 * {@code res/ai/tfr-rules.json} and may keep, amend or replace it. Every change logs
 * {@code [TFR-AiRule] <rule id> <before> -> <after>}. Rules run only for a seat whose controller is a
 * {@link TfrPlayerControllerAi} (every seat made by {@code GamePlayerUtil.createAiPlayer}), and never inside the game
 * copies the AI plays out (Flat Monte Carlo rollouts, simulations): there a rule would cost time on every rollout,
 * flood the log, and could overwrite the attack a rollout is testing.</p>
 *
 * <p>Which rules run comes from the rules file (switchable without a build) and the duel's difficulty, which the
 * adventure hands over with {@link #setDifficultySource}; a game outside the adventure (deck tester, desktop modes,
 * benches) counts as the difficulty {@value #OTHER}. {@code -Dtfr.airules=on|off} (or {@link #force(Boolean)}) runs
 * every rule in the file, or none, whatever the difficulty: the switch the puzzle test and the benches use.</p>
 *
 * <p>Stock hooks: {@code GamePlayerUtil.createAiPlayer} (the seat), one line in {@code AiController.saSideEffects}
 * (rule etb-drawback-allow), one in {@code AiController.refineAttackWithFlatMonteCarlo} (rule mc-attack-cut-guard) and,
 * round 1034, one in {@code ChangeZoneAi.willPayCosts} (rule fetch-life-guard) and, round 1070, one in
 * {@code TargetOnlyAi.generic} (rule target-only-reference) and one in {@code DestroyAllAi.chkDrawback} (rule
 * targeted-destroy-all). All six are in {@code CORE_ENGINE_CHANGES.md}.</p>
 */
public final class TfrAiRules {
    public static final String TAG = "[TFR-AiRule]";
    /** The difficulty of a game that is not an adventure duel. */
    public static final String OTHER = "Other";
    public static final String FILE_NAME = "tfr-rules.json";

    /** One rule's entry in the rules file. */
    public static final class Entry {
        public final String id;
        public final String kind;
        public final Set<String> enabled;
        public final Map<String, Object> params;

        Entry(final String id, final String kind, final Set<String> enabled, final Map<String, Object> params) {
            this.id = id;
            this.kind = kind;
            this.enabled = enabled;
            this.params = params;
        }

        public int intParam(final String name, final int dflt) {
            final Object v = params.get(name);
            return v instanceof Number n ? n.intValue() : dflt;
        }

        public boolean boolParam(final String name, final boolean dflt) {
            final Object v = params.get(name);
            return v instanceof Boolean b ? b : dflt;
        }
    }

    /** The rules this build knows, by id. A rule in the file that is not here is ignored (with a log line). */
    static final Set<String> KNOWN = Collections.unmodifiableSet(new LinkedHashSet<>(List.of(
            EtbDrawbackAllow.ID, AlphaStrikeCount.ID, McAttackCutGuard.ID, PressureAttack.ID, FinisherPumpHold.ID,
            FetchLifeGuard.ID, TargetOnlyReference.ID, TargetedDestroyAll.ID)));

    private static volatile Map<String, Entry> rules = Collections.emptyMap();
    private static volatile String version = "none";
    private static volatile String difficulty;
    private static volatile java.util.function.Supplier<String> difficultySource;
    private static volatile Boolean forced = parseSwitch(System.getProperty("tfr.airules"));
    private static File loadedFile;
    private static long loadedStamp = Long.MIN_VALUE;
    private static final Map<String, AtomicInteger> FIRES = new ConcurrentHashMap<>();

    private TfrAiRules() {
    }

    // ---- the seat ----

    /**
     * The stock hook in {@code GamePlayerUtil.createAiPlayer}: (re)reads the rules file when it changed, then makes
     * the seat. {@code aiDir} is the {@code res/ai/} folder ({@code ForgeConstants.AI_PROFILE_DIR}).
     */
    public static LobbyPlayerAi newLobbyPlayer(final String name, final Set<AIOption> options, final String aiDir) {
        try {
            loadIfChanged(new File(aiDir, FILE_NAME));
        } catch (final RuntimeException e) {
            System.out.println(TAG + " rules file not read: " + e); // the seat must be made whatever the file says
        }
        return new TfrLobbyPlayerAi(name, options);
    }

    // ---- configuration ----

    /** Reads the rules file if it is new or changed since the last read. A missing or broken file runs no rule. */
    public static synchronized void loadIfChanged(final File f) {
        final long stamp = f.isFile() ? f.lastModified() : -1;
        if (f.equals(loadedFile) && stamp == loadedStamp) {
            return;
        }
        loadedFile = f;
        loadedStamp = stamp;
        if (stamp < 0) {
            rules = Collections.emptyMap();
            version = "none";
            System.out.println(TAG + " no rules file at " + f.getPath() + ": no rule runs");
            return;
        }
        try {
            load(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8), f.getName());
        } catch (final Exception e) {
            rules = Collections.emptyMap();
            version = "broken";
            System.out.println(TAG + " rules file " + f.getPath() + " could not be read, no rule runs: " + e);
        }
    }

    /** Parses a rules document (also used by tests). */
    @SuppressWarnings("unchecked")
    public static synchronized void load(final String json, final String source) {
        final Map<String, Object> doc = (Map<String, Object>) TfrJson.parse(json);
        final Map<String, Entry> out = new LinkedHashMap<>();
        final Object list = doc.get("rules");
        if (list instanceof List<?> l) {
            for (final Object o : l) {
                if (!(o instanceof Map<?, ?>)) {
                    continue;
                }
                final Map<String, Object> m = (Map<String, Object>) o;
                final String id = String.valueOf(m.get("id"));
                if (!KNOWN.contains(id)) {
                    System.out.println(TAG + " " + source + ": unknown rule '" + id + "' ignored");
                    continue;
                }
                final Set<String> en = new LinkedHashSet<>();
                if (m.get("enabled") instanceof List<?> el) {
                    for (final Object d : el) {
                        en.add(String.valueOf(d));
                    }
                }
                final Map<String, Object> params = m.get("params") instanceof Map<?, ?> pm
                        ? (Map<String, Object>) pm : Collections.emptyMap();
                out.put(id, new Entry(id, String.valueOf(m.get("kind")), en, params));
            }
        }
        final Object v = doc.get("version");
        version = v instanceof Number n ? String.valueOf(n.intValue()) : String.valueOf(v);
        rules = Collections.unmodifiableMap(out);
        System.out.println(TAG + " rules v" + version + " loaded from " + source + ": " + describe());
    }

    /**
     * Where the difficulty comes from: the adventure registers a supplier that reads the loaded save's difficulty when a
     * seat is asked (DuelScene, once). Read live, so a guard duel, the deck tester or a duel after loading another save
     * never sees a stale value; it returns null (= {@value #OTHER}) when no adventure is loaded.
     */
    public static void setDifficultySource(final java.util.function.Supplier<String> source) {
        difficultySource = source;
    }

    /** A fixed difficulty that overrides the source (tests and benches); null to follow the source again. */
    public static void setDifficulty(final String name) {
        difficulty = name == null || name.isEmpty() ? null : name;
    }

    /** true runs every rule in the file at every difficulty, false runs none, null follows the file. */
    public static void force(final Boolean on) {
        forced = on;
    }

    public static Boolean forced() {
        return forced;
    }

    public static String version() {
        return version;
    }

    public static String difficultyName() {
        final String fixed = difficulty;
        if (fixed != null) {
            return fixed;
        }
        final java.util.function.Supplier<String> src = difficultySource;
        if (src != null) {
            try {
                final String d = src.get();
                if (d != null && !d.isEmpty()) {
                    return d;
                }
            } catch (final RuntimeException e) {
                // no adventure loaded (the main menu's deck tester): not an adventure duel
            }
        }
        return OTHER;
    }

    static Entry entry(final String id) {
        return rules.get(id);
    }

    /** Whether a rule is switched on for this difficulty (or by the force switch), whoever the player is. */
    public static boolean enabled(final String id) {
        final Boolean f = forced;
        if (Boolean.FALSE.equals(f)) {
            return false;
        }
        final Entry e = rules.get(id);
        if (e == null) {
            return false;
        }
        return Boolean.TRUE.equals(f) || e.enabled.contains(difficultyName());
    }

    /** Whether a rule reviews this player's decisions now: a TFR seat, the real game (not a copy), rule enabled. */
    static boolean isOn(final String id, final Player p) {
        return p != null && p.getController() instanceof TfrPlayerControllerAi
                && !p.getGame().isSimulationCopy() && enabled(id);
    }

    static String enabledHere() {
        final List<String> on = new ArrayList<>();
        for (final String id : rules.keySet()) {
            if (enabled(id)) {
                on.add(id);
            }
        }
        final Boolean f = forced;
        return (on.isEmpty() ? "no rule" : String.join(", ", on))
                + (f == null ? "" : " (forced " + (f ? "on" : "off") + ")");
    }

    private static String describe() {
        final List<String> parts = new ArrayList<>();
        for (final Entry e : rules.values()) {
            parts.add(e.id + " at " + (e.enabled.isEmpty() ? "no difficulty" : String.join("/", e.enabled)));
        }
        return parts.isEmpty() ? "no rules" : String.join("; ", parts);
    }

    /** The line a seat logs once at the start of a duel. */
    static String duelStartLine(final Player p) {
        return TAG + " rules v" + version + " difficulty=" + difficultyName() + " seat=" + p.getName() + ": " + enabledHere();
    }

    private static Boolean parseSwitch(final String v) {
        if (v == null) {
            return null;
        }
        return switch (v.trim().toLowerCase()) {
            case "on", "true", "1" -> Boolean.TRUE;
            case "off", "false", "0" -> Boolean.FALSE;
            default -> null;
        };
    }

    // ---- the reviews ----

    /** The stock hook in {@code AiController.saSideEffects}: may lift a BadEtbEffects veto (rule etb-drawback-allow). */
    public static boolean allowEtbDrawback(final Player ai, final Card card, final SpellAbility sa) {
        return EtbDrawbackAllow.allow(ai, card, sa);
    }

    /**
     * The stock hook in {@code AiController.refineAttackWithFlatMonteCarlo} (round 1019): Flat Monte Carlo chose
     * {@code result.attackers} over the heuristic's {@code heuristic} attack, which is still in the combat. True keeps
     * the heuristic's attack (rule mc-attack-cut-guard). Never throws: a rule must not break Forge's attack.
     */
    public static boolean keepHeuristicAttack(final Player ai, final java.util.Map<Card, forge.game.GameEntity> heuristic,
                                              final forge.ai.simulation.FlatMonteCarloPicker.Result result) {
        try {
            return McAttackCutGuard.keepHeuristic(ai, heuristic, result);
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(McAttackCutGuard.ID, e); // round 1063
            System.out.println(TAG + " " + McAttackCutGuard.ID + " error, Flat Monte Carlo's attack stands: " + e);
            return false;
        }
    }

    /**
     * Called by {@link TfrPlayerControllerAi} after Forge declared its attackers (Flat Monte Carlo included): rules
     * alpha-strike-count and, round 1021, pressure-attack. No stock line: the seat's own override is the hook.
     */
    static void reviewAttack(final Player attacker, final Combat combat) {
        AlphaStrikeCount.review(attacker, combat);
        try {
            PressureAttack.review(attacker, combat); // round 1021: after the lethal count, so a lethal attack is never cut
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(PressureAttack.ID, e); // round 1063
            System.out.println(TAG + " " + PressureAttack.ID + " error, Forge's attack stands: " + e);
        }
    }

    /**
     * Called by {@link TfrPlayerControllerAi#chooseSpellAbilityToPlay()} with Forge's choice (round 1025): true holds a
     * pump that is next turn's kill (rule finisher-pump-hold), and the seat passes priority. Never throws.
     */
    static boolean holdFinisherPump(final Player ai, final List<SpellAbility> chosen) {
        try {
            return FinisherPumpHold.hold(ai, chosen);
        } catch (final forge.util.AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(FinisherPumpHold.ID, e); // round 1063
            System.out.println(TAG + " " + FinisherPumpHold.ID + " error, Forge's play stands: " + e);
            return false;
        }
    }

    /**
     * The stock hook in {@code ChangeZoneAi.willPayCosts} (round 1034): false keeps a fetchland whose life payment
     * walks into the opponents' on-board damage (rule fetch-life-guard). Never throws.
     */
    public static boolean allowLifeFetch(final Player ai, final forge.game.cost.Cost cost, final Card source, final SpellAbility sa) {
        try {
            return FetchLifeGuard.allow(ai, cost, source, sa);
        } catch (final forge.util.AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(FetchLifeGuard.ID, e); // round 1063
            System.out.println(TAG + " " + FetchLifeGuard.ID + " error, Forge's play stands: " + e);
            return true;
        }
    }

    /**
     * The stock hook in {@code TargetOnlyAi.generic} (round 1070): the stock choice failed; true when rule
     * target-only-reference chose an opponent that what follows only reads (Tithe). The target is set on {@code sa}.
     * Never throws.
     */
    public static boolean targetOnlyReference(final Player ai, final SpellAbility sa) {
        try {
            return TargetOnlyReference.choose(ai, sa);
        } catch (final forge.util.AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(TargetOnlyReference.ID, e);
            System.out.println(TAG + " " + TargetOnlyReference.ID + " error, Forge's choice stands: " + e);
            sa.resetTargets();
            return false;
        }
    }

    /**
     * The stock hook in {@code DestroyAllAi.chkDrawback} (round 1070): stock refused a "destroy all" follow-up whose
     * victims are named by the spell's target; true when rule targeted-destroy-all lifts that refusal (Maelstrom Pulse,
     * Turn to Slag). Never throws.
     */
    public static boolean allowTargetedDestroyAll(final Player ai, final SpellAbility sa) {
        try {
            return TargetedDestroyAll.allow(ai, sa);
        } catch (final forge.util.AITimeoutTracker.Expired e) {
            throw e;
        } catch (final RuntimeException e) {
            AiDuelWatch.noteRuleError(TargetedDestroyAll.ID, e);
            System.out.println(TAG + " " + TargetedDestroyAll.ID + " error, Forge's play stands: " + e);
            return false;
        }
    }

    // ---- logging and counts ----

    /** game:turn:key of the stock-fix lines already logged, so a decision asked many times a turn logs once. */
    private static final Map<String, Boolean> STOCK_LOGGED = new java.util.LinkedHashMap<>(64, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Boolean> e) {
            return size() > 512;
        }
    };

    /**
     * Round 1025: a TFR fix in a stock AI file (not a rule: it runs for every AI seat) logs
     * {@code [TFR-AiFix] <kind> turn N <player> <what>} once per game, turn and key ({@code <kind>:<card id>}), never
     * inside a game copy, so a player's forge.log can count each fix per duel (round 1020's duel_table.py). Counted
     * under {@code fix:<kind>} for the puzzle tests.
     */
    public static void stockFix(final Player p, final String key, final String what) {
        if (p == null || p.getGame().isSimulationCopy()) {
            return;
        }
        final int turn = p.getGame().getPhaseHandler().getTurn();
        synchronized (STOCK_LOGGED) {
            if (STOCK_LOGGED.put(p.getGame().getId() + ":" + turn + ":" + key, Boolean.TRUE) != null) {
                return;
            }
        }
        final int colon = key.indexOf(':');
        final String kind = colon < 0 ? key : key.substring(0, colon);
        FIRES.computeIfAbsent("fix:" + kind, k -> new AtomicInteger()).incrementAndGet();
        System.out.println("[TFR-AiFix] " + kind + " turn " + turn + " " + p.getName() + " " + what);
    }

    /** Round 1065: the fix kinds {@link #stockFixPerTurn} serves, in the order of the per-duel summary line. */
    static final List<String> SUMMARY_KINDS = List.of("trick-block", "trick-attack", "trick-team");

    /** Round 1065: game:turn:kind -> the pairs already counted that turn (a few game-turns kept, for parallel games). */
    private static final Map<String, Set<String>> TURN_HITS = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(final Map.Entry<String, Set<String>> e) {
            return size() > 32;
        }
    };

    /** Round 1065: the hits per kind since the last {@link #duelFixSummary()} (or {@link #resetDuelFixes()}). */
    private static final Map<String, Integer> DUEL_HITS = new LinkedHashMap<>();

    /**
     * Round 1065 (logs-1119c: 669 trick lines, 17% of one log): a stock fix asked for every attacker-blocker pair of a
     * big board. Each new pair in a game and turn is a hit, counted for {@link #duelFixSummary()} and under
     * {@code fix:<kind>}; the {@code [TFR-AiFix] <kind>} line prints once per game, turn and kind, for the first hit.
     * The caller passes the line as a supplier, so it is only built when it prints. Callers ask only from the real
     * declaration (AiController's declareAttackers / declareBlockersFor), not from a combat prediction. Never inside
     * a game copy.
     */
    public static void stockFixPerTurn(final Player p, final String kind, final String pair, final Supplier<String> what) {
        if (p == null || p.getGame().isSimulationCopy()) {
            return;
        }
        final int turn = p.getGame().getPhaseHandler().getTurn();
        final String gameTurnKind = p.getGame().getId() + ":" + turn + ":" + kind;
        final boolean first;
        synchronized (TURN_HITS) {
            final Set<String> pairs = TURN_HITS.computeIfAbsent(gameTurnKind, k -> new java.util.HashSet<>());
            if (!pairs.add(pair)) {
                return;
            }
            first = pairs.size() == 1;
            DUEL_HITS.merge(kind, 1, Integer::sum);
        }
        FIRES.computeIfAbsent("fix:" + kind, k -> new AtomicInteger()).incrementAndGet();
        if (first) {
            System.out.println("[TFR-AiFix] " + kind + " turn " + turn + " " + p.getName() + " " + what.get());
        }
    }

    /**
     * Round 1065: {@code [TFR-AiFix] this duel: trick-block N, trick-attack M, trick-team K} (the kinds with a hit) since
     * the last call, or null when none hit. SessionLog prints it once per duel, before the duel's {@code [TFR-Duel]}.
     */
    public static String duelFixSummary() {
        final StringBuilder sb = new StringBuilder();
        synchronized (TURN_HITS) {
            for (final String kind : SUMMARY_KINDS) {
                final Integer n = DUEL_HITS.get(kind);
                if (n != null && n > 0) {
                    sb.append(sb.length() == 0 ? "" : ", ").append(kind).append(' ').append(n);
                }
            }
            DUEL_HITS.clear();
        }
        return sb.length() == 0 ? null : "[TFR-AiFix] this duel: " + sb;
    }

    /** Round 1065: a duel starts; hits from games before it (an AI-only game) don't count for it. */
    public static void resetDuelFixes() {
        synchronized (TURN_HITS) {
            DUEL_HITS.clear();
        }
    }

    /**
     * Like {@link #fired} for a rule asked many times a turn (a cost check): logs and counts once per game, turn and
     * key. Never inside a game copy (the rules don't run there).
     */
    static void firedOnce(final String id, final Player p, final String key, final String before, final String after) {
        final int turn = p.getGame().getPhaseHandler().getTurn();
        synchronized (STOCK_LOGGED) {
            if (STOCK_LOGGED.put(p.getGame().getId() + ":" + turn + ":rule:" + key, Boolean.TRUE) != null) {
                return;
            }
        }
        fired(id, "turn " + turn + " " + p.getName() + " " + before, after);
    }

    static void fired(final String id, final String before, final String after) {
        FIRES.computeIfAbsent(id, k -> new AtomicInteger()).incrementAndGet();
        System.out.println(TAG + " " + id + " " + before + " -> " + after);
    }

    /**
     * A rule in shadow mode ({@code "shadow": true} in its params) logs the change it would make and makes none:
     * {@code [TFR-AiRule] <id> (shadow) <before> -> <after>}. Counted under {@code <id> (shadow)}.
     */
    static void shadow(final String id, final String before, final String after) {
        FIRES.computeIfAbsent(id + " (shadow)", k -> new AtomicInteger()).incrementAndGet();
        System.out.println(TAG + " " + id + " (shadow) " + before + " -> " + after);
    }

    /** How often each rule changed a decision since the last reset (benches and tests). */
    public static Map<String, Integer> fireCounts() {
        final Map<String, Integer> m = new TreeMap<>();
        FIRES.forEach((k, v) -> m.put(k, v.get()));
        return m;
    }

    public static void resetFireCounts() {
        FIRES.clear();
    }
}
