import java.io.File;
import java.io.PrintWriter;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.file.Files;
import java.util.*;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import com.google.common.eventbus.Subscribe;

import forge.ai.ComputerUtilCard;
import forge.ai.ComputerUtilCombat;
import forge.ai.ComputerUtilMana;
import forge.deck.Deck;
import forge.deck.io.DeckSerializer;
import forge.game.*;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.combat.Combat;
import forge.game.combat.CombatUtil;
import forge.game.event.*;
import forge.game.keyword.Keyword;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.trigger.TriggerType;
import forge.game.zone.ZoneType;
import forge.gui.GuiBase;
import forge.gui.interfaces.IGuiBase;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import forge.util.MyRandom;

/**
 * TFR round 1062: the AI regression gate's game runner (dev-tools/ai-gate). Round 1058's HuntHarness cut to what the
 * gate compares, and made version-proof so the same source compiles against the jar of the previous package and of
 * the merged build:
 * <ul>
 * <li>no forge-gui-desktop classes: a do-nothing {@link IGuiBase} proxy (the packaged jar is the mobile-dev jar);</li>
 * <li>both seats are TFR seats with the rules forced on, as the enemy is in a player's duel (-Dbench.rules=none for
 * stock seats);</li>
 * <li>stdout markers "=== BEGIN gNNN" so each game's console lines (rule fires, loops, vetoes, errors) can be split;</li>
 * <li>detectors (findings.tsv): HELD (castable sorcery-speed cards kept when the seat passed in its own main phase 2),
 * SUICIDE_ATTACK and
 * NO_BLOCK_DIES checked against the combat's real result, MISSED_LETHAL with round 1022's false-positive fields, and
 * WEAK_TARGET;</li>
 * <li>a pair whose deck file is missing in this build is skipped ("GATE skip"), its game ids kept, so both builds'
 * games still line up.</li>
 * </ul>
 * Usage: GateHarness <deckDir> <pairsFile> <gamesPerPair> <mc:off|lite|max> <outDir> <seed>
 * with -Dbench.from / -Dbench.to (pair lines, 1-based exclusive/inclusive) to split the list into jobs.
 */
public class GateHarness {
    static final String RULES = System.getProperty("bench.rules", "both");
    static PrintWriter findings;
    static String gameId;

    public static void main(String[] args) throws Exception {
        GuiBase.setInterface(headlessGui());
        FModel.initialize(null, null);
        File deckDir = new File(args[0]);
        List<String> pairs = Files.readAllLines(new File(args[1]).toPath());
        int n = Integer.parseInt(args[2]);
        String mc = args[3];
        File out = new File(args[4]); out.mkdirs();
        MyRandom.setRandom(new Random(Long.parseLong(args[5])));
        int from = Integer.getInteger("bench.from", 0), to = Integer.getInteger("bench.to", Integer.MAX_VALUE);
        forge.ai.tfr.TfrAiRules.force(!RULES.equals("none"));
        System.out.println("GATE rules=" + RULES + " mc=" + mc + " pairs " + from + "-" + to);
        findings = new PrintWriter(new File(out, "findings.tsv"), "UTF-8");
        findings.println("game\tturn\tplayer\tdeck\tkind\tdetail");
        PrintWriter results = new PrintWriter(new File(out, "results.tsv"), "UTF-8");
        results.println("game\tdeckA\tdeckB\twinner\tturns\tms\tfirst\treason");
        int gi = 0, pi = 0;
        for (String line : pairs) {
            String[] p = line.trim().split(line.contains("|") ? "\\s*\\|\\s*" : "\\s+");
            if (p.length < 2) continue;
            pi++;
            if (pi <= from || pi > to) { gi += n; continue; }
            File fa = new File(deckDir, p[0]), fb = new File(deckDir, p[1]);
            if (!fa.isFile() || !fb.isFile()) {
                System.out.println("GATE skip pair " + pi + ": missing " + (fa.isFile() ? p[1] : p[0]));
                gi += n;
                continue;
            }
            Deck a = DeckSerializer.fromFile(fa);
            Deck b = DeckSerializer.fromFile(fb);
            ROLE.put(a, "A"); ROLE.put(b, "B");
            for (int g = 0; g < n; g++) {
                gi++;
                boolean swap = (g % 2 == 1); // alternate who plays first
                gameId = String.format("g%03d", gi);
                System.out.println("=== BEGIN " + gameId + " " + p[0] + " vs " + p[1]);
                long t0 = System.currentTimeMillis();
                Game game = runGame(swap ? b : a, swap ? a : b, mc, out);
                long ms = System.currentTimeMillis() - t0;
                String winner = "draw", reason = "";
                if (game.getOutcome() != null && !game.getOutcome().isDraw()) {
                    winner = game.getOutcome().getWinningLobbyPlayer().getName();
                }
                if (game.getOutcome() != null) reason = String.valueOf(game.getOutcome().getWinCondition());
                results.println(gameId + "\t" + p[0] + "\t" + p[1] + "\t" + winner + "\t" + game.getPhaseHandler().getTurn()
                        + "\t" + ms + "\t" + (swap ? "B" : "A") + "\t" + reason);
                results.flush(); findings.flush();
                System.out.println("=== END " + gameId + " -> " + winner + " turn " + game.getPhaseHandler().getTurn() + " " + ms + "ms");
            }
        }
        results.close(); findings.close();
        System.out.println("=== BEGIN _post");
        try { System.out.println("GATE FIRES " + forge.ai.tfr.TfrAiRules.fireCounts()); } catch (Throwable t) { }
        System.out.println("GATE done");
        System.exit(0);
    }

    /** A do-nothing GUI: the game runs with no user seat, so the AI never asks it anything. */
    static IGuiBase headlessGui() {
        InvocationHandler h = (proxy, m, a) -> {
            switch (m.getName()) {
                case "isRunningOnDesktop": return true;
                case "isLibgdxPort": return false;
                case "getAssetsDir": return "";
                case "getCurrentVersion": return "ai-gate";
                case "getUserAgent": return "Forge/ai-gate";
                case "isGuiThread": return false;
                case "invokeInEdtNow": case "invokeInEdtLater": case "invokeInEdtAndWait": case "runBackgroundTask":
                    for (Object o : a) if (o instanceof Runnable r) r.run();
                    return null;
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == a[0];
                case "toString": return "GateGui";
                default: break;
            }
            if (m.isDefault()) return InvocationHandler.invokeDefault(proxy, m, a);
            return zero(m);
        };
        return (IGuiBase) Proxy.newProxyInstance(IGuiBase.class.getClassLoader(), new Class<?>[] {IGuiBase.class}, h);
    }

    static Object zero(Method m) {
        Class<?> r = m.getReturnType();
        if (!r.isPrimitive() || r == void.class) {
            if (r == String.class) return "";
            if (List.class.isAssignableFrom(r)) return new ArrayList<>();
            return null;
        }
        if (r == boolean.class) return false;
        if (r == float.class) return 1f;
        if (r == double.class) return 1d;
        if (r == long.class) return 0L;
        if (r == char.class) return (char) 0;
        if (r == byte.class) return (byte) 0;
        if (r == short.class) return (short) 0;
        return 0;
    }

    static Game runGame(Deck first, Deck second, String mc, File out) throws Exception {
        GameRules rules = new GameRules(GameType.Constructed);
        rules.setAppliedVariants(EnumSet.of(GameType.Constructed));
        List<RegisteredPlayer> pp = new ArrayList<>();
        boolean r = !RULES.equals("none");
        // seat names keep the deck's A/B role from the pairs line: the harness passes decks in play order
        RegisteredPlayer ra = new RegisteredPlayer(first); ra.setPlayer(seat(seatName(first), 0, r)); pp.add(ra);
        RegisteredPlayer rb = new RegisteredPlayer(second); rb.setPlayer(seat(seatName(second), 1, r)); pp.add(rb);
        Match match = new Match(rules, pp, "Gate");
        Game game = match.createGame();
        game.setNoGUIUser();
        game.AI_FLAT_MONTE_CARLO = !mc.equals("off");
        game.AI_FLAT_MONTE_CARLO_MAX = mc.equals("max");
        game.AI_FLAT_MONTE_CARLO_LITE = mc.equals("lite");
        game.subscribeToEvents(new Watcher(game));
        ExecutorService ex = Executors.newSingleThreadExecutor();
        try {
            Future<?> f = ex.submit(() -> match.startGame(game));
            f.get(Integer.getInteger("bench.gameSecs", 600), TimeUnit.SECONDS);
        } catch (Exception | StackOverflowError e) {
            System.out.println(gameId + " stopped: " + e);
        } finally {
            ex.shutdownNow();
            if (!game.isGameOver()) game.setGameOver(GameEndReason.Draw);
        }
        try (PrintWriter w = new PrintWriter(new File(out, gameId + ".log"), "UTF-8")) {
            List<GameLogEntry> log = new ArrayList<>(game.getGameLog().getLogEntries(null));
            Collections.reverse(log);
            for (GameLogEntry e : log) w.println(e.type() + ": " + e.message());
        }
        return game;
    }

    static forge.LobbyPlayer seat(String name, int avatar, boolean rules) {
        if (rules) return GamePlayerUtil.createAiPlayer(name, avatar, "Default");
        forge.ai.LobbyPlayerAi p = new forge.ai.LobbyPlayerAi(name, null);
        p.setAiProfile("Default"); p.setAvatarIndex(avatar);
        return p;
    }

    static final Map<Deck, String> ROLE = new IdentityHashMap<>();
    static String seatName(Deck d) { return ROLE.get(d) + "-" + d.getName(); }

    static void flag(Player p, String kind, String detail) {
        Game g = p.getGame();
        findings.println(gameId + "\t" + g.getPhaseHandler().getTurn() + "\t" + p.getName() + "\t"
                + p.getRegisteredPlayer().getDeck().getName() + "\t" + kind + "\t" + detail.replace('\t', ' '));
    }

    static int power(Card c) { return Math.max(0, c.getNetCombatDamage()); }

    static int unblockedDamage(List<Card> attackers, List<Card> blockers) {
        List<Card> left = new ArrayList<>(attackers);
        left.sort((x, y) -> power(y) - power(x));
        List<Card> bl = new ArrayList<>(blockers);
        bl.sort(Comparator.comparingInt(b -> (int) left.stream().filter(x -> CombatUtil.canBlock(x, b)).count()));
        for (Card b : bl) for (Card x : left) if (CombatUtil.canBlock(x, b)) { left.remove(x); break; }
        int sum = 0;
        for (Card x : left) sum += power(x);
        return sum;
    }

    static String names(Collection<Card> cs) {
        StringBuilder sb = new StringBuilder();
        for (Card c : cs) { if (sb.length() > 0) sb.append(", "); sb.append(c.getName()).append(" ").append(c.getNetPower()).append("/").append(c.getNetToughness()); }
        return sb.toString();
    }

    /** Round 1022's false-positive kinds, as tags on a creature. */
    static String tags(Card c) {
        List<String> t = new ArrayList<>();
        if (c.isToken()) t.add("token");
        if (c.hasKeyword(Keyword.MENACE)) t.add("menace");
        if (c.hasKeyword(Keyword.LIFELINK)) t.add("lifelink");
        if (c.hasKeyword(Keyword.INFECT) || c.hasKeyword(Keyword.WITHER)) t.add("infect");
        if (c.hasKeyword(Keyword.UNDYING) || c.hasKeyword(Keyword.PERSIST)) t.add("undying");
        if (c.hasKeyword(Keyword.INDESTRUCTIBLE)) t.add("indestructible");
        if (c.getShieldCount() > 0 || c.hasSVar("Regenerate") || hasAb(c, ApiType.Regenerate)) t.add("regen");
        if (c.isLand()) t.add("manland");
        if (c.hasSVar("MustAttack") || c.getKeywords().toString().contains("attacks each")) t.add("mustattack");
        for (forge.game.staticability.StaticAbility st : c.getStaticAbilities()) {
            if ("MustAttack".equals(st.getParam("Mode"))) t.add("mustattack");
        }
        for (Trigger tr : c.getTriggers()) {
            if (tr.getMode() == TriggerType.ChangesZone && "Battlefield".equals(tr.getParam("Origin"))) t.add("deathtrigger");
            if (tr.getMode() == TriggerType.Attacks || tr.getMode() == TriggerType.AttackerBlocked) t.add("combattrigger");
        }
        t.removeIf(String::isEmpty);
        return String.join(",", new LinkedHashSet<>(t));
    }

    static boolean hasAb(Card c, ApiType api) {
        for (SpellAbility sa : c.getSpellAbilities()) if (sa.getApi() == api) return true;
        return false;
    }

    static boolean sorcerySpeed(Card c) {
        if (c.isLand() || c.isInstant() || c.hasKeyword(Keyword.FLASH)) return false;
        return c.isCreature() || c.isArtifact() || c.isEnchantment() || c.isPlaneswalker() || c.isSorcery() || c.isBattle();
    }

    public static class Watcher {
        final Game game;
        static int ERRS = 0;
        Watcher(Game g) { game = g; }
        Player opp(Player p) { return p.getOpponents().getFirst(); }

        final List<Object[]> pendingSuicide = new ArrayList<>();
        List<String> heldNote; Player heldBy; int heldTurn;
        Player pendingNoBlock; String pendingNoBlockText;

        @Subscribe
        public void onEvent(GameEvent ev) {
            try {
                if (ev instanceof GameEventTurnPhase tp) onPhase(tp);
                else if (ev instanceof GameEventPlayerPriority pr) onPriority(pr);
                else if (ev instanceof GameEventAttackersDeclared) onAttack();
                else if (ev instanceof GameEventBlockersDeclared) onBlock();
                else if (ev instanceof GameEventSpellAbilityCast) onCast();
            } catch (Throwable t) {
                // a detector must never break the game; the first few errors are printed (the report counts them apart)
                if (ERRS++ < 5) { System.out.println("GATE detector error: " + t); }
            }
        }

        void onPhase(GameEventTurnPhase tp) {
            Player p = game.getPhaseHandler().getPlayerTurn();
            if (p == null) return;
            if (tp.phase() == PhaseType.COMBAT_END || tp.phase() == PhaseType.MAIN2) settleCombat();
            if (tp.phase() == PhaseType.END_OF_TURN) {
                // commit the turn's last main-2 note (see onPriority); none when the seat never had priority there
                if (heldNote != null && heldTurn == game.getPhaseHandler().getTurn() && heldBy == p && !heldNote.isEmpty()) {
                    int untapped = (int) p.getLandsInPlay().stream().filter(l -> !l.isTapped()).count();
                    flag(p, "HELD", untapped + " untapped lands, castable: " + String.join("; ", heldNote));
                }
                heldNote = null;
            }
        }

        /**
         * HELD's timing (round 1062, after round 1063 found round 1058's detector blind): the active seat's priority in
         * its own main phase 2 on an empty stack. The last such priority of a turn is the AI's pass with nothing more to
         * play (a later one replaces the note), so the castable sorcery-speed cards then are the ones it kept. The end
         * step cannot ask: canPlay checks timing, and no sorcery-speed card is castable there. The same timing as
         * round 1063's AiDuelWatch, taken from a game event so it works on any build.
         */
        void onPriority(GameEventPlayerPriority pr) {
            if (pr.phase() != PhaseType.MAIN2 || !game.getStack().isEmpty()) return;
            Player p = game.getPhaseHandler().getPlayerTurn();
            if (p == null || game.getPhaseHandler().getPriorityPlayer() != p) return;
            List<String> castable = new ArrayList<>();
            for (Card c : p.getCardsIn(ZoneType.Hand)) {
                if (!sorcerySpeed(c)) continue;
                for (SpellAbility sa : c.getSpells()) {
                    sa.setActivatingPlayer(p);
                    if (sa.usesTargeting() && !sa.getTargetRestrictions().hasCandidates(sa)) continue;
                    if (!sa.canPlay()) continue;
                    // Round 1071: an X spell counts as castable only when X can be at least 1 (one more mana per X
                    // in its cost); at X=0 it does nothing, so the AI holding it is no misplay (round 1064's scan).
                    int xs = sa.getPayCosts() != null && sa.getPayCosts().hasManaCost() ? sa.getPayCosts().getTotalMana().countX() : 0;
                    if (ComputerUtilMana.canPayManaCost(sa, p, xs, false)) {
                        String hint = c.getRules() != null && c.getRules().getAiHints().getRemAIDecks() ? " [AI:RemoveDeck]" : "";
                        castable.add(c.getName() + " (" + c.getCMC() + ")" + hint);
                        break;
                    }
                }
            }
            heldNote = castable;
            heldBy = p;
            heldTurn = game.getPhaseHandler().getTurn();
        }

        void settleCombat() {
            for (Object[] s : pendingSuicide) {
                Card a = (Card) s[0];
                @SuppressWarnings("unchecked") List<Card> bl = (List<Card>) s[1];
                boolean aDead = !a.isInZone(ZoneType.Battlefield);
                boolean blAlive = bl.stream().allMatch(b -> b.isInZone(ZoneType.Battlefield));
                if (aDead && blAlive) flag(a.getController() != null ? a.getController() : (Player) s[3], "SUICIDE_ATTACK", (String) s[2]);
            }
            pendingSuicide.clear();
            if (pendingNoBlock != null) {
                if (pendingNoBlock.hasLost() || pendingNoBlock.getLife() <= 0) flag(pendingNoBlock, "NO_BLOCK_DIES", pendingNoBlockText);
                pendingNoBlock = null;
            }
        }

        void onAttack() {
            Combat combat = game.getCombat();
            Player p = game.getPhaseHandler().getPlayerTurn();
            Player d = opp(p);
            if (combat == null || d == null || !d.canLoseLife()) return;
            List<Card> actual = new ArrayList<>(combat.getAttackers());
            List<Card> potential = new ArrayList<>(actual);
            for (Card c : p.getCreaturesInPlay()) if (!potential.contains(c) && CombatUtil.canAttack(c, d)) potential.add(c);
            List<Card> blockers = new ArrayList<>();
            for (Card c : d.getCreaturesInPlay()) if (!c.isTapped() && CombatUtil.canBlock(c)) blockers.add(c);
            int life = d.getLife();
            int potentialThrough = unblockedDamage(potential, blockers);
            int actualThrough = unblockedDamage(actual, blockers);
            if (potentialThrough >= life && actualThrough < life) {
                List<String> fp = new ArrayList<>();
                for (Card c : d.getCardsIn(ZoneType.Battlefield)) {
                    if (c.isLand() && hasAb(c, ApiType.Animate)) fp.add("oppManland:" + c.getName());
                    if (c.isCreature() && c.hasKeyword(Keyword.LIFELINK)) fp.add("oppLifelink:" + c.getName());
                    for (Trigger tr : c.getTriggers()) if (tr.getMode() == TriggerType.Attacks || tr.getMode() == TriggerType.AttackerBlocked || tr.getMode() == TriggerType.Blocks) fp.add("oppCombatTrigger:" + c.getName());
                }
                for (Card c : p.getCardsIn(ZoneType.Battlefield)) if (c.getName().equals("The Mindskinner")) fp.add("mindskinner");
                for (Card c : potential) if (!actual.contains(c) && !tags(c).isEmpty()) fp.add("held:" + c.getName() + "[" + tags(c) + "]");
                flag(p, "MISSED_LETHAL", "opp life " + life + ", all-out gets " + potentialThrough + " past " + blockers.size()
                        + " blockers, actual " + actualThrough + "; attackers " + names(actual) + "; held " + names(subtract(potential, actual))
                        + "; blockers " + names(blockers) + "; opp untapped lands " + untapped(d) + ", opp hand " + d.getCardsIn(ZoneType.Hand).size()
                        + "; fp " + fp);
            }
        }

        void onBlock() {
            Combat combat = game.getCombat();
            if (combat == null) return;
            Player p = game.getPhaseHandler().getPlayerTurn();
            Player d = opp(p);
            int unblocked = 0;
            for (Card a : combat.getAttackers()) if (!combat.isBlocked(a)) unblocked += ComputerUtilCombat.damageIfUnblocked(a, d, combat, false);
            for (Card a : combat.getAttackers()) {
                List<Card> bl = combat.getBlockers(a);
                if (bl.isEmpty()) continue;
                boolean attackerDies = ComputerUtilCombat.attackerWouldBeDestroyed(d, a, combat);
                boolean anyBlockerDies = false;
                for (Card b : bl) if (ComputerUtilCombat.blockerWouldBeDestroyed(d, b, combat)) anyBlockerDies = true;
                if (attackerDies && !anyBlockerDies && unblocked < d.getLife()) {
                    pendingSuicide.add(new Object[] {a, new ArrayList<>(bl), a.getName() + " " + a.getNetPower() + "/" + a.getNetToughness()
                            + " [" + tags(a) + "] dies to " + names(bl) + " for nothing; " + combat.getAttackers().size() + " attackers, "
                            + unblocked + " unblocked vs life " + d.getLife() + "; my untapped lands " + untapped(p) + ", hand " + p.getCardsIn(ZoneType.Hand).size(), p});
                }
            }
            if (unblocked >= d.getLife()) {
                List<Card> idle = new ArrayList<>();
                for (Card c : d.getCreaturesInPlay()) {
                    if (c.isTapped() || combat.isBlocking(c)) continue;
                    for (Card a : combat.getAttackers()) if (!combat.isBlocked(a) && CombatUtil.canBlock(a, c, combat)) { idle.add(c); break; }
                }
                if (!idle.isEmpty()) {
                    List<String> at = new ArrayList<>();
                    for (Card a : combat.getAttackers()) if (!combat.isBlocked(a)) at.add(a.getName() + "[" + tags(a) + "]");
                    pendingNoBlock = d;
                    pendingNoBlockText = "takes " + unblocked + " at life " + d.getLife() + " with idle blockers " + names(idle) + "; unblocked " + at;
                }
            }
        }

        void onCast() {
            if (game.getStack().isEmpty()) return;
            SpellAbility sa = game.getStack().peekAbility();
            if (sa == null) return;
            Player p = sa.getActivatingPlayer();
            if (p == null) return;
            Player d = opp(p);
            Card host = sa.getHostCard();
            // removal on a weak target (round 1022's WEAK_TARGET): a Destroy on a creature worth under 60% of the best legal kill
            if (sa.usesTargeting() && sa.getApi() == ApiType.Destroy) {
                List<Card> tgts = new ArrayList<>(sa.getTargets().getTargetCards());
                if (!tgts.isEmpty() && tgts.get(0).isCreature() && tgts.get(0).getController() == d) {
                    Card t = tgts.get(0);
                    Card best = null; int bestV = -1;
                    for (Card c : d.getCreaturesInPlay()) {
                        if (!sa.canTarget(c)) continue;
                        int v = ComputerUtilCard.evaluateCreature(c);
                        if (v > bestV) { bestV = v; best = c; }
                    }
                    int tv = ComputerUtilCard.evaluateCreature(t);
                    if (best != null && best != t && tv < bestV * 0.6) {
                        flag(p, "WEAK_TARGET", host.getName() + " hit " + t.getName() + " (" + tv + ") while " + best.getName() + " (" + bestV + ") was a legal kill");
                    }
                }
            }
        }

        static List<Card> subtract(List<Card> a, List<Card> b) { List<Card> r = new ArrayList<>(a); r.removeAll(b); return r; }
        static int untapped(Player p) { return (int) p.getLandsInPlay().stream().filter(l -> !l.isTapped()).count(); }
    }
}
