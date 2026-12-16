package forge.adventure.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.utils.Array;
import com.google.common.collect.ImmutableList;
import forge.Adventure;
import forge.Forge;
import forge.Graphics;
import forge.LobbyPlayer;
import forge.card.CardRarity;
import forge.card.CardRenderer;
import forge.card.CardRenderer.CardStackPosition;
import forge.card.CardZoom;
import forge.adventure.character.EnemySprite;
import forge.adventure.character.PlayerSprite;
import forge.adventure.data.*;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.IAfterMatch;
import forge.adventure.stage.MapStage;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.util.AdventureEventController;
import forge.adventure.util.CardUtil;
import forge.adventure.util.ColorReputation;
import forge.adventure.util.Config;
import forge.adventure.util.Current;
import forge.adventure.util.ResourceGlyphs;
import forge.adventure.util.SpawnTierWeighting;
import forge.adventure.util.TownRestoration;
import forge.adventure.world.WorldSave;
import forge.adventure.util.Reward;
import forge.assets.FBufferedImage;
import forge.assets.FSkin;
import forge.card.CardDb;
import forge.card.ColorSet;
import forge.deck.*;
import forge.game.card.CardView;
import forge.game.GameRules;
import forge.game.GameType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.GameOutcome;
import forge.gamemodes.match.HostedMatch;
import forge.gamemodes.quest.QuestUtil;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.gui.FThreads;
import forge.gui.interfaces.IGuiGame;
import forge.item.IPaperCard;
import forge.item.PaperCard;
import forge.player.GamePlayerUtil;
import forge.player.PlayerControllerHuman;
import forge.screens.FScreen;
import forge.screens.LoadingOverlay;
import forge.screens.TransitionScreen;
import forge.screens.match.MatchController;
import forge.sound.MusicPlaylist;
import forge.sound.SoundSystem;
import forge.toolbox.FButton;
import forge.toolbox.FCardPanel;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FOptionPane;
import forge.trackable.TrackableCollection;
import forge.util.Aggregates;
import forge.util.Localizer;
import forge.util.ScreenUtil;
import org.apache.commons.lang3.tuple.Pair;

import java.util.*;

/**
 * DuelScene
 * Forge screen scene that contains the duel screen
 */
public class DuelScene extends ForgeScene {
    private static DuelScene object;

    public static DuelScene instance() {
        if (object == null)
            object = new DuelScene();
        return object;
    }

    //GameLobby lobby;
    HostedMatch hostedMatch;
    EnemySprite enemy;
    PlayerSprite player;
    RegisteredPlayer humanPlayer;
    private EffectData biomeEffect;
    private EffectData dungeonEffect;
    private boolean ignoreGlobalEffect;
    Deck playerDeck;
    /** Round 983: the name of the deck playerDeck was copied from (the copy is named "PlayerDeckCopy"). */
    private String playerDeckName = "";
    // Roaming guards (MOD_SCOPE #116, round 145). When set, the "player" seat fights with THIS deck
    // and THIS starting life instead of the player's own - the guard carries a deck that is not in
    // any deck slot (its cards were taken out of the collection when it was hired), so the ordinary
    // getSelectedDeck() path cannot reach it.
    //
    // Deliberately two plain fields rather than a temporary swap of the player's selected deck
    // slot, which is what the Deck Tester does: that trick works there because both decks really
    // are in slots, and mutating the player's deck list to stage a fight is a bad failure mode if
    // anything throws between the swap and the restore. Cleared by initDuels() on every ordinary
    // duel, so a guard fight cannot leak into the next one.
    private Deck guardDeck;
    // Round 404: the notice for an enemy on a win streak (see winStreakReached), shown as the duel opens; null when none.
    private String winStreakNote;
    private int guardStartingLife;
    // Round 163 (MOD_SCOPE #118): the guard's OWN equipment, from the Armory storage. Handed in by
    // useGuardLoadout() rather than read off the player, so the round-156 rule (a spectator's boots
    // stay out of the fight) stands: these are the guard's boots. Cleared by initDuels() like the rest.
    private Array<EffectData> guardEffects;
    boolean chaosBattle = false;
    boolean callbackExit = false;
    boolean isArena = false;
    AdventureEventData eventData;
    // Deck Tester "Simulated" mode (2026-08-13) - true only for a fully-AI-vs-AI test duel, see
    // the initDuels() overload's own comment.
    boolean aiControlsPlayerSide = false;
    final int enemyAvatarKey = 90001;
    final int playerAvatarKey = 90000;
    FOptionPane bossDialogue;
    List<IPaperCard> playerExtras = new ArrayList<>();
    List<IPaperCard> AIExtras = new ArrayList<>();
    // Enemy decks generated off the GL thread; consumed (and cleared) by enter()
    private List<Deck> pregenDecks = null;
    private int pregenToken = 0;
    private volatile boolean pregenInFlight = false;
    private static final HashMap<Integer, String> introKeysMap = new HashMap<>(64);
    private static final HashMap<Integer, String> insultKeysMap = new HashMap<>(64);
    private static final cardFDisplayObject cardDisplay = new cardFDisplayObject();
    private static final enemyAvatarBufferedImage enemyAvatar = new enemyAvatarBufferedImage();

    static {
        for (int i = 1; i <= 44; i++) {
            insultKeysMap.put(i, "AdvBossInsult" + i);
        }
        for (int i = 1; i <= 35; i++) {
            introKeysMap.put(i, "AdvBossIntro" + i);
        }
    }
    static { forge.ai.tfr.TfrAiRules.setDifficultySource(() -> Current.player().getDifficulty().name); } // TFR round 1018: the TFR AI rules read the save's difficulty live (every duel, guard duels too)

    private static class cardFDisplayObject extends FDisplayObject {
        private CardView cardView;
        public void setCard(CardView card) { this.cardView = card; }
        @Override public boolean tap(float x, float y, int count) { if (cardView != null) CardZoom.show(cardView); return true; }
        @Override public boolean longPress(float x, float y) { if (cardView != null) CardZoom.show(cardView); return true; }
        @Override
        public void draw(Graphics g) {
            if (cardView == null) return;
            float h = getHeight();
            float w = h / FCardPanel.ASPECT_RATIO;
            float xPos = (getWidth() - w) / 2;
            CardRenderer.drawCard(g, cardView, xPos, 0, w, h, CardStackPosition.Top);
        }
    }

    private static class enemyAvatarBufferedImage extends FBufferedImage {
        public enemyAvatarBufferedImage() { super(120, 120); }
        @Override
        protected void draw(Graphics g, float w, float h) {
            TextureRegion region = FSkin.getAvatars().get(90001); // Read direct key pointer address
            if (region != null) {
                g.drawImage(region, 0, 0, w, h);
            }
        }
    }

    private DuelScene() {
    }


    @Override
    public void dispose() {
    }

    public boolean hasCallbackExit() {
        return callbackExit;
    }

    public EnemySprite getEnemy() {
        return enemy;
    }

    public void GameEnd() {
        //TODO: Progress towards applicable Adventure quests also needs to be reported here.
        if (eventData != null)
            eventData.nextOpponent = null;
        boolean winner = false;
        // Round 708: a drawn duel (the loop breaker, Forge's own loop rules, the Game menu's accepted Offer Draw, or both
        // players losing at once) costs and pays nothing - no ante, no defeat, no loot, streaks as they were.
        drawn = isLastGameDrawn();
        drawReason = drawn && hostedMatch.getGame() != null ? forge.game.LoopBreaker.drawReason(hostedMatch.getGame()) : null;
        drawNoProgress = drawn && hostedMatch.getGame() != null && forge.game.LoopBreaker.noProgressDraw(hostedMatch.getGame()); // round 1028
        if (drawn)
            System.out.println("[TFR-Draw] the duel ended in a draw" + (drawReason == null ? "" : " (" + drawReason + ")")
                    + " - nothing won or lost");
        List<PaperCard> anteWonCards = Collections.emptyList();
        boolean anteChangedByExclusions = false;
        List<PaperCard> anteLostCards = Collections.emptyList();
        anteRemovals.clear();
        try {
            // Defensive null-check (2026-08-13, found via the user's own forge.log after
            // extended play - a real, reproducible NPE, not the different one already fixed
            // above). hostedMatch.getGame() can already be null by the time actionOnQuit() ->
            // GameEnd() runs, specifically observed for Deck Tester matches: HostedMatch.
            // endCurrentGame() nulls its game field once the match's own auto-decision
            // resolves, which can race ahead of the player's win/lose-screen click for a
            // noAnte/single-game/no-rewards match like Deck Tester. Without this guard, the
            // exception aborted this ENTIRE try block at its very first line - not just the
            // winner computation, but shard persistence and ante handling too - and printed a
            // full stack trace every single time it happened (confirmed twice in one session).
            // winner correctly stays at its already-initialized false default here - Deck
            // Tester's own deckTesterMatch guard in ArenaScene.setWinner() doesn't track win/
            // loss meaningfully anyway (just resets UI state, per its own comment).
            if (hostedMatch.getGame() != null) {
                winner = humanPlayer == hostedMatch.getGame().getMatch().getWinner();
            } else if (hostedMatch.getMatch() != null) {
                // ROUND 152 BUG FIX (user playtest: "I saw one of our roaming guards win" while the
                // log recorded a defeat and benched it for a month). The 2026-08-13 guard above was
                // written for Deck Tester, but a WATCHED ROAMING GUARD DUEL has exactly the same
                // shape - both seats AI-controlled, so HostedMatch.endCurrentGame() nulls its game
                // field before this callback runs - and defaulting to false meant EVERY watched
                // guard fight was scored as a loss no matter what happened on screen.
                // HostedMatch only ever nulls `game`; `match` outlives it and still knows who won.
                winner = humanPlayer == hostedMatch.getMatch().getWinner();
                System.out.println("[TFR-DuelEndRace] hostedMatch.getGame() was already null in GameEnd()"
                        + " - read the result from the Match instead: winner=" + winner);
            } else {
                System.out.println("[TFR-DuelEndRace] neither game nor match available in GameEnd() - winner defaults false");
            }

            //Persists expended (or potentially gained) shards back to Adventure
            if (eventData == null || eventData.eventRules.allowsShards) {
                List<PlayerControllerHuman> humans = hostedMatch.getHumanControllers();
                {
                    // Deck Tester "Simulated" mode (2026-08-13, adversarial review finding):
                    // with BOTH duel seats AI-controlled, HostedMatch's humanCount==0 branch
                    // registers exactly one spectator controller (WatchLocalGame) into this same
                    // humanControllers list - so humans.size()==1 is still true, but its
                    // getPlayer() is null (a spectator, not a seated player), and
                    // getNumManaShards() would NPE. Harmless before this null-check (the
                    // surrounding try/catch already swallowed it), but printed a stack trace on
                    // every single Simulated match - this codebase's own standing practice is
                    // clean, greppable diagnostics, not a guaranteed-every-time caught exception.
                    if (humans.size() == 1 && humans.get(0).getPlayer() != null) {
                        Current.player().setShards(humans.get(0).getPlayer().getNumManaShards());
                    }
                }
            }

            // Mostly for ante handling, but also blacker lotus
            GameOutcome.AnteResult anteResult = hostedMatch.getAnteResult(humanPlayer);
            // Diagnostic (2026-08-21 dungeon buy-back report): two clean session logs showed
            // GameEnd running with NO ante processing after ante fights lost in dungeons.
            // Match.getAnteResult() can never return null (it aggregates into a fresh
            // accumulator), so the skip means EMPTY results - which leaves exactly two
            // suspects this line discriminates: the outcome map not containing our
            // humanPlayer key (identity mismatch -> "humanNotFound"), or the engine not
            // flagging the human as the loser (hasLost=false on a lost duel).
            String matchProbe = "game=null";
            if (hostedMatch.getGame() != null) {
                forge.game.player.Player humanGamePlayer = null;
                for (forge.game.player.Player p : hostedMatch.getGame().getPlayers()) {
                    if (p.getRegisteredPlayer() == humanPlayer) {
                        humanGamePlayer = p;
                        break;
                    }
                }
                matchProbe = humanGamePlayer == null ? "humanNotFound"
                        : "hasLost=" + humanGamePlayer.hasLost()
                        + " anteZone=" + humanGamePlayer.getCardsIn(forge.game.zone.ZoneType.Ante).size();
            }
            System.out.println("[TFR-AnteResult] raw=" + (anteResult == null ? "null"
                    : "won=" + anteResult.wonCards.size() + " lost=" + anteResult.lostCards.size())
                    + " " + matchProbe);
            if (anteResult != null && !drawn) { // round 708: a draw moves no ante
                // Round 1066 (logs-1119c P3-41): stock ante settles per game, so a best-of-3 won 2-1 still took the
                // lost game's card. A won match costs no cards; the cards won in the games won are kept.
                int keptOnWin = forge.adventure.util.AnteMatchRule.keepLostCardsOnMatchWin(winner, drawn, anteResult.lostCards);
                if (keptOnWin > 0)
                    System.out.println("[TFR-AnteResult] match won: " + keptOnWin + " lost-game card(s) kept, "
                            + anteResult.wonCards.size() + " won card(s) taken");
                if (eventData != null) {
                    anteWonCards = new ArrayList<>(anteResult.wonCards);
                    //In an event. Apply the ante result to the current event deck.
                    eventData.registeredDeck.getOrCreate(DeckSection.Sideboard).add(anteResult.wonCards);
                    if(eventData.rewardDeck != null)
                        eventData.rewardDeck.getOrCreate(DeckSection.Sideboard).add(anteResult.wonCards);
                    for(PaperCard card : anteResult.lostCards) {
                        eventData.registeredDeck.removeAnteCard(card);
                        if(eventData.rewardDeck != null)
                            eventData.rewardDeck.removeAnteCard(card);
                    }
                    //Could also add the cards to the opponent's pool, but their games aren't simulated and they never edit their decks.
                }
                else {
                    // Round 775: a banned card won in ante is swapped (event decks are built from cleaned boosters).
                    List<PaperCard> allowedWins = withoutBannedAnteWins(anteResult.wonCards, Current.latestDeck());
                    anteResult.wonCards.clear();
                    anteResult.wonCards.addAll(allowedWins);
                    // Round 1104 (upstream #13079): then the player's Excluded Sets, with a notice when they change a card
                    List<PaperCard> won = anteResult.wonCards;
                    anteWonCards = enemy != null && enemy.ignoreExcludedSets
                            ? CardDb.withExclusionsLifted(() -> CardUtil.withAllowedPrints(won))
                            : CardUtil.withAllowedPrints(won);
                    anteChangedByExclusions = CardUtil.droppedOrMoved(won, anteWonCards);
                    for (PaperCard card : anteWonCards) {
                        Current.player().addCard(card);
                    }
                    for (java.util.Iterator<PaperCard> it = anteResult.lostCards.iterator(); it.hasNext(); ) {
                        // We could clean this up by trying to combine all the lostCards into a mapping, but good enough for now
                        AdventurePlayer.LostCardRemoval removal = Current.player().removeLostCardFromPools(it.next());
                        // Round 983: a card the collection never held (a padded deck's Wastes) was not lost - no
                        // "Card Lost" popup, so no Buy Back or Bronze Coin for it.
                        if (removal.notOwned)
                            it.remove();
                        else
                            anteRemovals.add(removal);
                    }
                }
                anteLostCards = new ArrayList<>(anteResult.lostCards);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        List<PaperCard> modifierLosses = winner || drawn || aiControlsPlayerSide || eventData != null ? Collections.emptyList() : loseModifierCards(); // TFR round 1031: not on a draw or a spectated duel
        if (!winner && !drawn && !aiControlsPlayerSide && eventData == null)
            Current.player().loseModifierMaxLife(); // upstream #12963; round 1096: not on a draw or a spectated duel either
        String enemyName = enemy.getName();
        String insult = enemy.getBossInsult();
        boolean showMessages = enemy.getData().boss || (enemy.getData().copyPlayerDeck && Current.player().isUsingCustomDeck());
        // Round 166: not when the AI played the player's seat - a spectated guard fight (or a Deck
        // Tester match) neither used the blessing (round 156 keeps it out of the fight) nor spends it.
        if (!aiControlsPlayerSide) {
            Current.player().clearBlessing();
            // Color reputation (MOD_SCOPE.md #1) Partner-tier Inn overheal: "used up" by the next duel
            // regardless of outcome, same funnel/timing as clearBlessing() above.
            Current.player().clearPartnerOverhealIfActive();
        }

        boolean finalWinner = winner;
        // Round 777: one [TFR-Duel] summary line - before the ante popups, so a quit in them still leaves it.
        forge.adventure.util.SessionLog.onDuelEnd(enemy, hostedMatch.getGame(), hostedMatch.getMatch(), humanPlayer,
                finalWinner, drawn, isArena, eventData != null, aiControlsPlayerSide);
        // Round 735: the match is decided - a quit in the dialogs below, before afterGameEnd records it, is judged by this.
        forge.adventure.util.ReloadJab.onMatchDecided(finalWinner, drawn);
        boolean isBossLoss = (chaosBattle || showMessages) && !finalWinner && !drawn;
        boolean hasAnteResults = !anteWonCards.isEmpty() || !anteLostCards.isEmpty() || anteChangedByExclusions;
        // Diagnostic (2026-08-21 user report: "lost in a dungeon and got kicked out without the
        // opportunity to buy back my ante" while the same flow worked on the overworld) - one
        // line per duel end with everything the popup decision depends on, so the next
        // occurrence pinpoints which link skipped: no ante result at all (exception above /
        // noAnte fight), empty lostCards, or popups queued but never shown.
        System.out.println("[TFR-AnteResult] winner=" + finalWinner + " won=" + anteWonCards.size()
                + " lost=" + anteLostCards.size() + " inMap=" + MapStage.getInstance().isInMap()
                + " event=" + (eventData != null) + " bossLoss=" + isBossLoss);

        // No popups needed, preserve original behavior
        if (!hasAnteResults && !isBossLoss) {
            afterGameEnd(enemyName, finalWinner, modifierLosses);
            return;
        }

        // Build popup chain: ante results -> boss dialogue -> exit
        callbackExit = true;
        // Round 927 (the final pass's P3-1): the dialog that ends this chain could fire twice, and a second run paid the
        // win and counted the streak again. Local, so each duel's end has its own.
        final java.util.concurrent.atomic.AtomicBoolean exited = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable exitChain = () -> {
            if (!exited.compareAndSet(false, true)) {
                System.out.println("[TFR-DuelEnd] the end-of-duel dialog fired again - ignored");
                return;
            }
            afterGameEnd(enemyName, finalWinner, modifierLosses);
            exitDuelScene();
        };

        Runnable afterAnte;
        if (isBossLoss) {
            afterAnte = () -> {
                final FBufferedImage fb = getFBEnemyAvatar();
                int randomKey = Aggregates.randomInt(1, 44);
                String lookupKey = insultKeysMap.get(randomKey);

                String bossInsultMsg = insult != null ? insult : Forge.getLocalizer().getMessage(lookupKey);
                // Tiered title matches the boss INTRO dialog (2026-08-13 holistic review - the
                // intro was tiered but this loss dialog still showed the raw name). enemyName
                // itself stays raw above: it's the statistics identity key in afterGameEnd().
                //
                // Round 289 dropped the fb.dispose() this callback used to run - see the boss-intro
                // dialog below: the 09.22 avatar is a shared static image, not one per dialog.
                bossDialogue = createFOption(bossInsultMsg,
                        enemy.getTieredDisplayName(), fb, () -> {
                            exitChain.run();
                        });
                FThreads.invokeInEdtNowOrLater(() -> bossDialogue.show());
            };
        } else {
            afterAnte = exitChain;
        }

        if (anteChangedByExclusions) {
            Runnable next = afterAnte;
            afterAnte = () -> FThreads.invokeInEdtNowOrLater(() -> FOptionPane.showMessageDialog(
                    Forge.getLocalizer().getMessage("lblRewardsChangedByExclusions"),
                    Forge.getLocalizer().getMessage("lblExcludedSets"), null, result -> next.run()));
        }
        if (hasAnteResults) {
            showAnteResults(anteWonCards, anteLostCards, afterAnte);
        } else {
            afterAnte.run();
        }
    }

    /** Takes the cards the run's modifiers cost for losing this fight out of the collection. */
    private static List<PaperCard> loseModifierCards() {
        List<PaperCard> lost = new ArrayList<>();
        for (ModifierData modifier : Current.player().getActiveModifiers())
            lost.addAll(modifier.lostCards(Current.player().getSelectedDeck()));
        for (PaperCard card : lost)
            Current.player().removeLostCardFromPools(card);
        return lost;
    }

    Runnable endRunnable = null;

    /**
     * Round 166 (user: "Guard fights stats should count the same as player stats"): the two pieces of a
     * duel's outcome that write into the player's standing, split out of afterGameEnd() so the headless
     * guard fight (WorldStage.simulateGuardDuel) records exactly what a watched one does. Callers keep
     * their own exclusions (no arena, no tournament, no Deck Tester deck); these two never check them.
     */
    public static void recordReputation(EnemySprite enemy) {
        ColorReputation.onPlayerWonDuel(enemy.getData(), enemy.territoryColor != null);
        // Town Reputation (user spec 2026-08-17): defeating an attacking mage grants +1
        // reputation with the town it was attacking - only when that target is a player-
        // owned/restored town, since this mechanic "only affects the player's towns" (an
        // AI-vs-AI or neutral-town mage fight the player happens to intercept shouldn't
        // grant player-town standing).
        if (enemy.territoryColor != null && enemy.territoryTarget != null) {
            PointOfInterestChanges targetChanges = WorldSave.getCurrentSave()
                    .getPointOfInterestChanges(enemy.territoryTarget.getID());
            if (TownRestoration.isTownRestored(targetChanges)) {
                targetChanges.addMapReputation(1);
                // Round 711: said nothing before. Log only - the win's own Power line and loot already speak for the duel,
                // and no other notice names this +1 (TerritoryControl's "You repelled" is the town's own roll, not a duel).
                forge.adventure.stage.GameHUD.getInstance().logReputation(enemy.territoryTarget.getID(), 1,
                        targetChanges.getMapReputation(), "its attacker is beaten");
            }
        }
    }

    /** The win/loss record and the spawn-tier kill register - see recordReputation(). */
    public static void recordStatistics(EnemySprite enemy, String enemyName, boolean winner) {
        Current.player().getStatistic().setResult(enemyName, winner);
        // Weighted spawn tier system, Layer 3 (2026-08-23) - only a confirmed win registers, since
        // registerKill() decays an enemy's future OVERWORLD spawn share. enemy can be null (see the
        // caller's guard); WorldData.getEnemy() resolves the EnemyData by name in that case -
        // registerKill() itself is null-safe either way.
        if (winner)
            SpawnTierWeighting.registerKill(enemy != null ? enemy.getData() : WorldData.getEnemy(enemyName));
    }

    /**
     * Round 795: the player's own duels that feed the win streaks and, outside the Arena, Notoriety (round 404/411) -
     * not an Inn tournament, a fixed-deck enemy or a guard's fight. Read at the start (a quit mid-duel costs Notoriety
     * only where a loss would) and at the end; guardDeck is still the duel's own at both.
     */
    private boolean notorietyGate() {
        return enemy != null && enemy.getData().fixedDeck == null && eventData == null && guardDeck == null;
    }

    void afterGameEnd(String enemyName, boolean winner, List<PaperCard> lost) {
        forge.adventure.util.ReloadJab.onDuelEnded(); // round 735: ended normally - no mid-duel quit to judge
        // Color reputation (MOD_SCOPE.md #1): every ordinary duel WIN shifts the player's
        // standing across the 5-color wheel. This is the single funnel every duel's end passes
        // through, and the only place all three exclusions are cheaply knowable at once: losses
        // (winner false), Arena brackets (isArena), and Inn tournaments (eventData != null).
        // No-op unless the plane's config enables colorReputationEnabled; colorless enemies
        // no-op inside the call. Deliberately outside the endRunnable below - that only runs
        // once the transition screen finishes, and reputation has no rendering dependency.
        if (winner && !isArena && eventData == null && enemy != null)
            recordReputation(enemy); // round 166: body shared with the simulated guard fight
        // Round 404: the player's own duels only - not an Inn tournament (its deck is the event's), not Deck Tester,
        // not a roaming guard's fight (guardDeck - still set here, initDuels clears it for the next duel). The Arena
        // counts: the enemy plays its own deck there.
        // Keyed on the enemy's own name (EnemyData.getName()), as the start-of-duel check reads it - not enemyName, which
        // carries a map-authored sprite override.
        if (notorietyGate() && !drawn) { // r708
            Current.player().recordWinStreak(enemy.getData().getName(), winner);
            // Round 411: the same duels, against anyone. Round 432 (the user: "exclude any Tournament or Arena battles
            // for the Streak. So it should not add or reset"): an Arena duel leaves it as it is - its enemy still
            // starts with the Walls the streak has earned (the seat setup below never checked isArena).
            if (isArena)
                System.out.println("[TFR-Notoriety] Arena duel " + (winner ? "won" : "lost") + " - not counted, notoriety still "
                        + Current.player().notorietyStreak()); // round 753: a score, not wins in a row
            else
                Current.player().recordNotoriety(winner);
        }
        // Round 493: Ascendance - Power for the same duels (the player's own: not a guard's fight, an Inn match - its
        // tournament pays at the end - or Deck Tester). Here, before the deferred recordStatistics(), so "first win
        // against this enemy" reads the record without this win in it.
        if (winner && enemy != null && enemy.getData().fixedDeck == null && eventData == null && guardDeck == null)
            forge.adventure.util.Ascendance.onDuelWon(enemy, enemyName, isArena);
        // Round 718: Honors Even - a draw in the same duels.
        if (drawn && enemy != null && enemy.getData().fixedDeck == null && eventData == null && guardDeck == null)
            forge.adventure.util.TfrAchievements.onDraw(drawReason);
        // Round 717: Legend Hunter and Notorious - the same duels (the Arena counts).
        if (winner && enemy != null && enemy.getData().fixedDeck == null && eventData == null && guardDeck == null)
            forge.adventure.util.TfrAchievements.onDuelWon(enemy.getData(), notoriousRank);
        // Round 559: the Capitol Temple's weekly tally - the same duels, without the Arena (its fighters do not die).
        if (winner && !isArena && enemy != null && enemy.getData().fixedDeck == null && eventData == null && guardDeck == null)
            forge.adventure.util.TempleOfferings.recordKill(enemy.getData());
        // Round 813: the hunted color's bounty - the same duels; the loot site raises the gold and shards (applyBounty).
        forge.adventure.util.WrathHunt.onDuelEnded(winner && !isArena && enemy != null && enemy.getData().fixedDeck == null
                && eventData == null && guardDeck == null ? enemy : null);
        // Round 943: the Bounty - the same duels; the loot site raises the gold and resources (StreakBounty.applyBounty).
        forge.adventure.util.StreakBounty.onDuelEnded(winner && !isArena && enemy != null && enemy.getData().fixedDeck == null
                && eventData == null && guardDeck == null ? enemy : null);
        // Round 726: a loss the next load may undo (ReloadJab) - any duel of the player's, Arena and Inn included; not
        // Deck Tester and not a guard's fight. Round 796: an Arena loss is not counted (the user: "Arena losses do not
        // count") - ReloadJab still passes it to DifficultyHints. Round 801: whether this loss cost Notoriety (the branch
        // above), so a reload that undoes it charges it again.
        if (!winner && !drawn && guardDeck == null && (enemy == null || enemy.getData().fixedDeck == null))
            forge.adventure.util.ReloadJab.onDuelLost(enemyName, !isArena, notorietyGate() && !isArena);
        Forge.advFreezePlayerControls = winner;
        final boolean doppelDuel = forge.adventure.util.Doppelganger.counts(drawn, guardDeck != null, eventData != null, enemy != null && enemy.getData().fixedDeck != null); // TFR round 879
        endRunnable = () -> Gdx.app.postRunnable(() -> {
            GameHUD.getInstance().updateBGM();
            callbackExit = false;
            Forge.clearTransitionScreen();
            Forge.clearScreenStack();
            Forge.advFreezePlayerControls = false;
            Scene last = Forge.switchToLast();
            // Deck Tester matches (all modes) are documented as consequence-free - no rewards, no
            // reputation, no bracket - but previously still wrote a win/loss row into the player's
            // permanent duel statistics under "Deck Tester" (2026-08-13 holistic review; in Watch
            // mode the recorded result was whatever the AI-piloted seat happened to do).
            // EnemyData.fixedDeck is only ever set on Deck Tester's synthetic per-fight clone
            // (see its own field comment), making it the reliable discriminator here.
            // Inn tournament matches are excluded alongside Deck Tester (user decision
            // 2026-08-29): a tournament is played with eventData.registeredDeck - the sealed/draft
            // deck the EVENT built (see initDuels: playerDeck is overwritten with a copy of it) -
            // not the player's own adventure deck, so those results say nothing about how the
            // player's real deck fares against that enemy. They were also being DOUBLE-COUNTED:
            // PlayerStatistic already tracks every event match independently via completedEvents
            // (eventMatchWins()/eventMatchLosses() sum each event's own matchesWon/matchesLost),
            // while this line additionally folded them into winLossRecord - the same map that
            // totalWins()/totalLoss()/winLossRatio() sum. Two knock-on effects that also stop
            // now: PlayerStatistic.rank() (overworld spawn difficulty) reads those summed wins, so
            // grinding tournaments was quietly making the overworld harder, and
            // AdventurePlayer's sell-price formula scales off winLossRatio().
            // Arena is deliberately NOT excluded here - it runs on the player's own deck
            // (eventData == null), so it belongs in the record.
            // Bronze Coin ante ransom reclaim (user spec 2026-08-29, user decision on the
            // trigger: the coin comes back when you DEFEAT that enemy again, not merely meet
            // them). Keyed on the same raw enemyName the statistics record uses, so it survives
            // tiered display names. Arena is deliberately allowed to reclaim (only PAYING is
            // restricted to ordinary duels) - beating the enemy that holds your coin should
            // return it wherever that rematch happens.
            //
            // The reclaim itself MOVED OUT of this scene on 2026-09-01. It used to grant the item
            // right here, which worked but was invisible: the player saw the loot screen, no coin
            // on it, and had to open the inventory to discover the mechanic had fired at all
            // ("there was nothing that told me i got it back"). It is now appended as a loot tile
            // by whichever payout site this win reaches - WorldStage.setWinner (overworld),
            // MapStage.getReward (dungeon/town) or ArenaScene.done (bracket payout) - each of
            // which clears the mark and adds the tile in the same statement, so the two cannot
            // drift apart. Nothing is done here beyond leaving the mark standing for them.
            if ((enemy == null || enemy.getData().fixedDeck == null) && eventData == null && !drawn) { // r708: no record
                // Deck Tester + tournaments excluded (the deck is not the player's own, and event
                // matches are already counted through completedEvents). Round 166: the body moved to
                // recordStatistics() so the simulated guard fight records the same thing.
                recordStatistics(enemy, enemyName, winner);
            }
            forge.adventure.util.Doppelganger.onDuelEnded(doppelDuel, winner); // TFR round 879

            if (drawn) {
                // Round 1028: the AI took the player's draw offer because nothing had moved for 8 turns - not a loop.
                String noProgress = drawNoProgress ? forge.adventure.util.TfrTips.text("draw.noProgress",
                        "turns", forge.game.LoopBreaker.NO_PROGRESS_TURNS) : null;
                GameHUD.getInstance().addNotification(noProgress != null ? noProgress
                        : drawReason != null && !drawNoProgress
                        ? "The duel was stuck in a loop and ended in a draw. Nothing was won or lost."
                        : "The duel ended in a draw. Nothing was won or lost.");
                if (last instanceof IAfterMatch)
                    ((IAfterMatch) last).setDrawn(isArena);
            } else if (last instanceof IAfterMatch) {
                ((IAfterMatch) last).setWinner(winner, isArena);
            }
            forge.adventure.util.Ironman.onDuelResult(drawn ? "draw" : winner ? "won" : "lost", enemyName, last); // TFR round 1114
            if (!lost.isEmpty()) {
                Array<Reward> rewards = new Array<>();
                for (PaperCard card : lost)
                    rewards.add(new Reward(card));
                RewardScene.instance().loadRewards(rewards, RewardScene.Type.Lost, null);
                Forge.switchScene(RewardScene.instance());
            }
        });
    }

    /** Round 708: this duel's result - set by GameEnd() before anything reads it. */
    private boolean drawn;
    private String drawReason;
    private boolean drawNoProgress; // round 1028: LoopBreaker's no-progress draw

    /**
     * Round 708: did the last game end in a draw with the match still undecided? A drawn game never finishes a Forge match
     * (Match.isMatchOver() counts wins only, so getWinner() stays null), which is why a draw used to read as a loss here
     * and the end screen offered only "Next Game" or "Quit Match (will count as a loss)".
     */
    public boolean isLastGameDrawn() {
        if (hostedMatch == null || hostedMatch.getMatch() == null)
            return false;
        forge.game.GameOutcome last = hostedMatch.getMatch().getLastOutcome();
        return last != null && last.isDraw() && hostedMatch.getMatch().getWinner() == null;
    }

    public void exitDuelScene() {
        forge.adventure.util.DuelUndo.afterMatch(); // round 1097: Forge's undo again outside adventure duels
        forge.adventure.util.DuelYields.afterMatch(); // round 1105: Settings' auto-yield mode again outside adventure duels
        TransitionScreen transitionScreen = new TransitionScreen(endRunnable, ScreenUtil.getInstance().getLastScreenTexture(), false, false);
        transitionScreen.afterMatch = !isArena;
        transitionScreen.afterEvent = eventData != null;
        Forge.setTransitionScreen(transitionScreen);
    }

    /**
     * Round 123 (2026-09-05 code review S3-1): GameEnd() copies the in-match player's mana shards back over the
     * purse (Current.player().setShards(...) above), so any shard spend made from the match thread while a game
     * is running - the Ante Re-roll in MatchController.revealAnteCards() - must also be taken from the in-match
     * count, or the write-back refunds it when the match ends (every re-roll of an ordinary duel was free).
     * The game exists by the time the ante is chosen (HostedMatch.startGame() creates it synchronously before
     * Match.startGame() runs), so this finds the human seat by its RegisteredPlayer.
     */
    public void chargeInGameManaShards(int cost) {
        if (cost <= 0 || hostedMatch == null || hostedMatch.getGame() == null || humanPlayer == null)
            return;
        for (forge.game.player.Player p : hostedMatch.getGame().getPlayers()) {
            if (p.getRegisteredPlayer() == humanPlayer) {
                int before = p.getNumManaShards();
                p.setNumManaShards(Math.max(0, before - cost));
                System.out.println("[TFR-AnteReroll] in-match mana shards " + before + " -> " + p.getNumManaShards()
                        + " (purse already charged; keeps GameEnd()'s write-back consistent)");
                return;
            }
        }
        System.out.println("[TFR-AnteReroll] could not find the human seat to charge " + cost + " in-match shards");
    }

    private FOptionPane createFOption(String message, String title, FBufferedImage icon, Runnable runnable) {
        return new FOptionPane(message, null, title, icon, null, ImmutableList.of(Forge.getLocalizer().getMessage("lblOK")), -1, result -> {
            if (runnable != null)
                runnable.run();
        }){
            // Override FOptionPane keydown so it will not soft lock..
            @Override
            public boolean keyDown(final int keyCode) {
                switch (keyCode) {
                    case Input.Keys.ESCAPE:
                    case Input.Keys.BACK:
                        FButton button = this.getButton(0);
                        if (button != null)
                            button.trigger();
                        return true;
                }
                return super.keyDown(keyCode);
            }
        };
    }

    /**
     * Round 580: this loss's ante copies not yet recovered, each with the deck sections it was taken from
     * (AdventurePlayer.LostCardRemoval). A recovery consumes its entry, so a later whole-ante Bronze Coin ransom
     * never hands a bought-back card over a second time - the 2026-09-01 release review's double recovery (Buy
     * Back card A on popup 1, then the coin on popup 2 returned A again). DuelScene is a singleton, so GameEnd clears
     * this per duel.
     */
    private final List<AdventurePlayer.LostCardRemoval> anteRemovals = new ArrayList<>();

    /** Round 580: recovers one copy of {@code card}. The latest unrecovered loss of it goes first, so buying back one of
     *  two lost copies leaves the decks as a single loss would have. */
    private void recoverAnteCard(PaperCard card) {
        for (int i = anteRemovals.size() - 1; i >= 0; i--) {
            if (anteRemovals.get(i).card.equals(card)) {
                Current.player().restoreLostCard(anteRemovals.remove(i));
                return;
            }
        }
        System.out.println("[TFR-AnteRestore] " + card.getName() + " has no pending loss to recover");
    }

    // Round 775 (the Sol Ring leak): ante handed over the enemy's banned cards (restrictedCards - the Power 9, Sol Ring,
    // Signets...), which round 387 leaves in enemy decks on purpose. A banned win becomes another random card from the
    // same deck - not a basic land, not banned, not from a blocked set, as deck loot draws - or deckCardFallbackGold.
    private static List<PaperCard> withoutBannedAnteWins(List<PaperCard> won, Deck enemyDeck) {
        java.util.Set<String> banned = forge.adventure.util.CommanderCards.restricted();
        List<PaperCard> out = new ArrayList<>(won.size());
        List<PaperCard> pool = null;
        for (PaperCard card : won) {
            if (card == null || !banned.contains(card.getName())) {
                out.add(card);
                continue;
            }
            if (pool == null) {
                pool = new ArrayList<>();
                if (enemyDeck != null)
                    for (PaperCard pc : enemyDeck.getMain().getFilteredPool(forge.item.PaperCardPredicates.onlyPrintedInEditions(
                            Config.instance().getConfigData().restrictedEditions).negate()).toFlatList())
                        if (!pc.getRules().getType().isBasicLand() && !banned.contains(pc.getName()))
                            pool.add(pc);
            }
            if (!pool.isEmpty()) {
                PaperCard swap = pool.get(forge.util.MyRandom.getRandom().nextInt(pool.size()));
                out.add(swap);
                System.out.println("[TFR-RestrictedCards] ante: won " + card.getName() + " is banned - paid "
                        + swap.getName() + " from the same deck instead");
            } else {
                int gold = Math.max(1, Config.instance().getTuningData().deckCardFallbackGold);
                Current.player().giveGold(gold);
                System.out.println("[TFR-RestrictedCards] ante: won " + card.getName() + " is banned and the deck has no"
                        + " other card to give - paid " + gold + " gold instead");
            }
        }
        return out;
    }

    private void showAnteResults(List<PaperCard> wonCards, List<PaperCard> lostCards, Runnable onDone) {
        // Show won cards one at a time, then lost cards, then continue
        showAnteCardsSequentially(wonCards, 0, true, () ->
            showAnteCardsSequentially(lostCards, 0, false, onDone));
    }

    private void showAnteCardsSequentially(List<PaperCard> cards, int index, boolean won, Runnable onDone) {
        if (index >= cards.size()) {
            onDone.run();
            return;
        }
        PaperCard card = cards.get(index);
        Runnable next = () -> showAnteCardsSequentially(cards, index + 1, won, onDone);
        // Bronze Coin ante ransom (user spec 2026-08-29). ONE coin recovers the whole ante, not
        // one card - the user called this out explicitly ("Best out of 3 matches, you'd get both
        // back, so take that into account"). So paying it here refunds every card in this loss's
        // list and jumps straight to onDone, skipping the remaining per-card popups: there is
        // nothing left to decide about them, and showing "Card Lost" for a card just recovered
        // would be a lie.
        Runnable ransomAll = won ? null : () -> {
            payCoinRansomForAll();
            onDone.run();
        };
        showAnteCardPopup(won ? "Card Gained" : "Card Lost", card, won, next, ransomAll);
    }

    /**
     * Is the Bronze Coin ransom offered for this loss at all? Ordinary duels only (user spec):
     * never in Inn tournaments or Arena brackets - those already have their own entry-fee and
     * bracket economies - and never against a boss, so the mechanic can't be used to trivialize
     * a set-piece fight. NOTE: `boss` is the only "this is a special enemy" flag EnemyData
     * carries (78 entries); there is no separate "unique" marker to also exclude on.
     */
    private boolean coinRansomEligible() {
        return eventData == null && !isArena
                && enemy != null && !enemy.getData().boss
                && Current.player().hasItem(AdventurePlayer.BRONZE_COIN_ITEM)
                // ONE COIN PER ENEMY (user spec 2026-08-31). coinRansomedEnemies is a Set keyed by
                // enemy NAME, so a second coin paid to the same enemy was silently swallowed: it
                // left the inventory, the Set.add() returned false, and nothing recorded it - so
                // it could never be reclaimed. Two losses to the same fox cost two coins and
                // returned exactly one. Refusing the second ante is what the player expected the
                // mechanic to do, and it turns a silent coin sink into an explicit "not this
                // time". The key expression is character-identical to the pay path below and the
                // reclaim path, so the gate can never key differently from the mark.
                && !Current.player().owesCoinRansom(enemy.getName());
    }

    /** Pays one Bronze Coin: every ante card from this loss comes back, and the defeat's gold
     *  penalty is waived (life loss still applies - see AdventurePlayer.defeated()). */
    private void payCoinRansomForAll() {
        Current.player().payCoinRansom(enemy != null ? enemy.getName() : null);
        // Every copy not already bought back on an earlier popup of this loss (those left anteRemovals). Round 580: each
        // goes back to every deck it left - the 2026-08-20 in-place restore, for all decks, not only the selected one.
        while (!anteRemovals.isEmpty())
            Current.player().restoreLostCard(anteRemovals.remove(anteRemovals.size() - 1));
    }

    // Ante Buy Back price floor by rarity (2026-08-17 user report: 150% of a heavily
    // sellFactor-scaled Insane-difficulty sell price rounded to "3 gold"). Special/BasicLand/
    // anything else not called out explicitly falls back to the Common floor - the lowest tier,
    // never a reason to charge less than a Common would cost.
    private static int anteBuyBackMinPrice(PaperCard card) {
        TuningData tuning = Config.instance().getTuningData();
        CardRarity rarity = card.getRarity();
        if (rarity == CardRarity.MythicRare)
            return tuning.anteBuyBackMinMythic;
        if (rarity == CardRarity.Rare)
            return tuning.anteBuyBackMinRare;
        if (rarity == CardRarity.Uncommon)
            return tuning.anteBuyBackMinUncommon;
        return tuning.anteBuyBackMinCommon;
    }

    private void showAnteCardPopup(String title, PaperCard card, boolean won, Runnable onDone, Runnable onCoinRansom) {
        Localizer localizer = Forge.getLocalizer();
        CardView cardView = CardView.getCardForUi(card);

        cardDisplay.setCard(cardView);
        cardDisplay.setHeight(Forge.getScreenHeight() / 3f);

        int ownedCount = Current.player().getCollectionCards(true).count(card);
        String ownedInfo = won
                ? (ownedCount == 0 ? " (New!)" : " (Owned: " + ownedCount + ")")
                : (ownedCount > 0 ? " (Remaining: " + ownedCount + ")" : "");
        String message = card.getName() + ownedInfo;
        List<String> buttons;
        // Buy Back (2026-08-16 user request): anteBuyBackMultiplier (TuningData, default 150%) of
        // the card's normal sell value. Reuses cardSellPrice() as the base - the SAME
        // difficulty-scaled (sellFactor) calculation the sibling Auto-Sell button above already
        // uses - rather than introducing a second, separate difficulty multiplier:
        // EconomyBuildings.scaledCost()/difficultyPriceMultiplier() is documented as deliberately
        // NOT applied to card values (that's ShopActor's own reputation-tier scaling's job, and
        // there's no shop/town context here anyway).
        // Only offered when currently affordable - same "only offer when it makes sense" gate
        // the Auto-Sell branch already applies via its own sellPrice>0 check, since FOptionPane's
        // button list has no per-button disabled state to grey one out instead.
        int buyBackPrice = (!won && eventData == null)
                // Round 548: the base price - the Appraiser perk raises what a card sells for, not its buy-back.
                ? Math.max(Math.round(Current.player().cardBaseSellPrice(card) * Config.instance().getTuningData().anteBuyBackMultiplier),
                        anteBuyBackMinPrice(card))
                : 0;
        boolean offerBuyBack = buyBackPrice > 0 && Current.player().getGold() >= buyBackPrice;
        // Diagnostic companion to [TFR-AnteResult] - proves the lost-card popup was actually
        // built, and with which buttons.
        if (!won)
            System.out.println("[TFR-AnteBuyBack] card=" + card.getName() + " price=" + buyBackPrice
                    + " gold=" + Current.player().getGold() + " offering=" + offerBuyBack);
        // 2026-08-22 fix: buyBackPrice>0 but unaffordable used to fall through to a bare "OK"
        // popup with zero mention of Buy Back ever having been an option - indistinguishable from
        // the mechanic simply not existing here. A dungeon-loss report ("never offered") turned
        // out to be exactly this case (gold=280, price=300) rather than a code-level gate - see
        // MOD_CHANGELOG.md. Surface the price/shortfall in the message text itself so "broke" reads
        // differently from "broken."
        if (buyBackPrice > 0 && !offerBuyBack) {
            message += "\nBuy Back available for " + ResourceGlyphs.amount(buyBackPrice, "Gold") + " - you only have "
                    + Current.player().getGold() + ".";
        }
        // Bronze Coin ante ransom (user spec 2026-08-29), offered alongside Buy Back on a loss.
        // Recovers EVERY card lost this duel and waives the defeat gold penalty for one coin.
        boolean offerCoinRansom = onCoinRansom != null && coinRansomEligible();
        // FOptionPane has no per-button disabled state (see the Buy Back comment above), so the
        // requested "grey it out when you have no coin" is expressed the way this same dialog
        // already handles an unaffordable Buy Back (2026-08-22 fix): the button is omitted and
        // the message says the option existed, so "no coin" reads differently from "no such
        // feature". Only surfaced when a coin is the ONLY thing missing - not on bosses/events,
        // where the option genuinely does not apply and mentioning it would just confuse.
        if (!won && onCoinRansom != null && !offerCoinRansom
                && eventData == null && !isArena && enemy != null && !enemy.getData().boss) {
            // Two different reasons the button is missing, and they must not read the same
            // (2026-08-22: "no coin" has to look different from "no such feature"). The
            // one-coin-per-enemy rule added 2026-08-31 creates a THIRD case where the player does
            // have coins - saying "you have none" there would read as the mechanic being broken.
            if (Current.player().owesCoinRansom(enemy.getName())) {
                message += "\n" + enemy.getName() + " already holds one of your Bronze Challenge "
                        + "Coins. Beat them to win it back.";
            } else {
                int wouldSave = Current.player().defeatGoldLossNow(); // round 396
                message += "\nA Bronze Challenge Coin would buy back your whole ante"
                        + (wouldSave > 0 ? " and save " + ResourceGlyphs.amount(wouldSave, "Gold") : "") + " - you have none.";
            }
        }
        if (!won)
            System.out.println("[TFR-CoinRansom] offering=" + offerCoinRansom
                    + " enemy=" + (enemy == null ? "(null)" : enemy.getName())
                    + " boss=" + (enemy != null && enemy.getData().boss)
                    + " arena=" + isArena + " event=" + (eventData != null)
                    + " hasCoin=" + Current.player().hasItem(AdventurePlayer.BRONZE_COIN_ITEM)
                    + " alreadyOwes=" + (enemy != null && Current.player().owesCoinRansom(enemy.getName())));

        // Round 366 (the user's 4K report: "Use Bronze Coin" clipped at the right edge). The coin is the last button, i.e.
        // the bottom-right corner button, which breaks its text at the first space and has no right padding - "Use" over
        // "Bronze Coin" ran into the screen edge. "Bronze Coin" splits into two short lines.
        // Round 383: still touching the edge at 3840x2130 (and OK at the left one) - the missing padding is now in
        // FButton.draw's corner cases, for every corner button.
        // Round 396 (the user: "put in brackets, above the bronze coin, how much money you are about to lose ... Maybe
        // Save: xxxx Gold"): the gold the coin keeps - the defeat penalty on the gold carried right now, so a Buy Back
        // earlier in this loss is counted - on a line of its own over "Bronze Coin". FButton keeps a label's own line
        // break (it only splits a corner label at its first space when the label has none).
        int coinSaves = offerCoinRansom ? Current.player().defeatGoldLossNow() : 0;
        final String COIN_BUTTON = coinSaves > 0 ? "(Save: " + ResourceGlyphs.amount(coinSaves, "Gold") + ")\nBronze Coin" : "Bronze Coin";
        if (won && eventData == null) {
            int sellPrice = Current.player().cardSellPrice(card);
            buttons = sellPrice > 0
                    ? ImmutableList.of(localizer.getMessage("lblOK"), "Auto-Sell (" + ResourceGlyphs.amount(sellPrice, "Gold") + ")")
                    : ImmutableList.of(localizer.getMessage("lblOK"));
        } else if (offerBuyBack && offerCoinRansom) {
            buttons = ImmutableList.of(localizer.getMessage("lblOK"),
                    "Buy Back (" + ResourceGlyphs.amount(buyBackPrice, "Gold") + ")", COIN_BUTTON);
        } else if (offerBuyBack) {
            buttons = ImmutableList.of(localizer.getMessage("lblOK"), "Buy Back (" + ResourceGlyphs.amount(buyBackPrice, "Gold") + ")");
        } else if (offerCoinRansom) {
            buttons = ImmutableList.of(localizer.getMessage("lblOK"), COIN_BUTTON);
        } else {
            buttons = ImmutableList.of(localizer.getMessage("lblOK"));
        }
        // Which button index the coin lands on depends on whether Buy Back is also showing.
        final int coinButtonIndex = offerCoinRansom ? (offerBuyBack ? 2 : 1) : -1;

        FOptionPane popup = new FOptionPane(message, null, title, null, cardDisplay, buttons, 0, result -> {
            if (won && result == 1) {
                Current.player().autoSellCards.add(card);
            }
            if (coinButtonIndex >= 0 && result == coinButtonIndex) {
                // Recovers the WHOLE ante and skips the remaining per-card popups - onCoinRansom
                // calls the sequence's own onDone itself, so this must NOT also run onDone below.
                onCoinRansom.run();
                return;
            }
            if (offerBuyBack && result == 1) {
                Current.player().takeGold(buyBackPrice);
                // 2026-08-20 user report: "When you buy back your ante card you lose, it should
                // go to the current active deck. Currently going to inventory." Round 580: back to
                // the collection and to every deck the loss took it from (see anteRemovals), which
                // a Bronze Coin later in the same loss then skips.
                recoverAnteCard(card);
            }
            if (onDone != null) onDone.run();
        });
        forge.adventure.util.TfrButtonIcons.anteRow(popup, title, buttons); // TFR round 1007: the Card Lost row's icons
        FThreads.invokeInEdtNowOrLater(popup::show);
    }

    void addEffects(RegisteredPlayer player, Array<EffectData> effects) {
        applyEffects(player, effects);
    }

    /** Round 163: static so the headless guard-fight simulation (WorldStage.simulateGuardDuel via
     *  DeckTesterSimulator's per-seat hook) applies a guard's equipment with exactly this code - one
     *  rule for the watched fight and the simulated one. Body unchanged from addEffects(). */
    public static void applyEffects(RegisteredPlayer player, Array<EffectData> effects) {
        if (effects == null) return;
        //Apply various combat effects.
        int lifeMod = 0;
        int changeStartCards = 0;
        int extraManaShards = 0;
        Array<IPaperCard> startCards = new Array<>();
        Array<IPaperCard> startCardsTapped = new Array<>();
        Array<IPaperCard> startCardsInCommandZone = new Array<>();

        for (EffectData data : effects) {
            lifeMod += data.lifeModifier;
            changeStartCards += data.changeStartCards;
            startCards.addAll(data.startBattleWithCards());
            startCardsTapped.addAll(data.startBattleWithCardsTapped());
            startCardsInCommandZone.addAll(data.startBattleWithCardsInCommandZone());
            if (data.startBattleScript != null)
                player.addStartGameScript(Arrays.asList(data.startBattleScript));
            extraManaShards += data.extraManaShards;
        }
        // Round 160 diagnostic (user: "I don't think the Medal I'm wearing is working"): one line
        // per seat with everything the effects handed it, so an item that does nothing is provable
        // from the log rather than by watching the opponent's battlefield.
        if (effects.size > 0) {
            StringBuilder names = new StringBuilder();
            for (IPaperCard c : startCards)
                names.append(names.length() == 0 ? "" : ", ").append(c.getName());
            for (IPaperCard c : startCardsTapped)
                names.append(names.length() == 0 ? "" : ", ").append(c.getName()).append(" (tapped)");
            System.out.println("[TFR-DuelEffects] " + (player.getPlayer() == null ? "?" : player.getPlayer().getName())
                    + ": " + effects.size + " effect(s), lifeMod=" + lifeMod + ", extraStartCards=" + changeStartCards
                    + ", shards=" + extraManaShards + ", battlefield=[" + names + "]");
        }
        player.addExtraCardsOnBattlefield(startCards);
        player.addExtraCardsOnBattlefieldTapped(startCardsTapped);
        player.addExtraCardsInCommandZone(startCardsInCommandZone);
        if (lifeMod != 0)
            player.setStartingLife(Math.max(1, lifeMod + player.getStartingLife()));
        player.setStartingHand(Math.max(0, player.getStartingHand() + changeStartCards));
        player.setManaShards((player.getManaShards() + extraManaShards));
        player.setEnableETBCountersEffect(true); //enable etbcounters on starting cards like Ring of Three Wishes, etc...
    }

    /**
     * Round 390 (the user: "I'd like to add the land 'Wastes' to all Archmages as a starting land on the battlefield.
     * The only place this should not be added would be the Town/City/Capitol fights"): the start-of-duel cards of an
     * Archmage-tier (Mythic) enemy seat - TuningData.archmageStartCards - or null for any other tier or when the list is
     * empty. Callers decide where it applies: the watched duel below (not town, Ring City, capital or Capitol fights,
     * not Inn/Arena events) and WorldStage's headless guard fight, so a simulated one matches a watched one.
     */
    public static EffectData archmageStartEffect(EnemyData enemy) {
        if (enemy == null || EnemyData.tierRank(enemy.tier) < 3)
            return null;
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        if (tuning == null || tuning.archmageStartCards == null || tuning.archmageStartCards.length == 0)
            return null;
        EffectData effect = new EffectData();
        effect.startBattleWithCard = tuning.archmageStartCards;
        return effect;
    }

    /** The enemy's own opt-outs are applied when the duel starts, so callers pass only the place's layers and opt-out. */
    public void setEffectLayers(EffectData biomeEffect, EffectData dungeonEffect, boolean ignoreGlobalEffect) {
        this.biomeEffect = biomeEffect;
        this.dungeonEffect = dungeonEffect;
        this.ignoreGlobalEffect = ignoreGlobalEffect;
    }

    private static void addEffect(Array<EffectData> ownSide, Array<EffectData> otherSide, EffectData effect) {
        if (effect == null)
            return;
        ownSide.add(effect);
        if (effect.opponent != null)
            otherSide.add(effect.opponent);
    }

    /** Round 404: what the player is told when an enemy on a win streak starts with extra cards. Round 467: a new
     *  notice for each step of the streak (the user: "Give a new message"), the count of cards growing with it. */
    private static String streakNote(EnemyData e) {
        int steps = Current.player().winStreakSteps(e.getName());
        String who = e.getTieredDisplayName();
        String wins = " - you have beaten it " + Current.player().winStreak(e.getName()) + " times in a row. ";
        String inPlay = Current.player().winStreakCardNames(e.getName()) + " in play";
        String forgets = " One win for it, and it forgets.";
        if (steps <= 1)
            return who + " has learned your tricks" + wins + "It starts this duel with " + inPlay + "." + forgets;
        if (steps < Math.max(1, Config.instance().getTuningData().winStreakMaxSteps))
            return who + " has studied your every move" + wins + "It now starts with " + inPlay + "." + forgets;
        return who + " knows you better than you know yourself" + wins + "It now starts with " + inPlay
                + " - and it will not grow any stronger." + forgets;
    }

    /** True while enemy decks are being generated in the background (Forge.switchScene must keep the VS screen up). */
    public boolean isGeneratingDecks() {
        return pregenInFlight;
    }

    private boolean needsEnemyDeckGeneration() {
        if (chaosBattle) return false;
        //Sealed events build an opponent's deck the first time it is faced, see AdventureEventData.generateOpponentDeck.
        if (eventData != null) return eventData.needsOpponentDeck(eventData.nextOpponent); // TFR: no arenaBattleChallenge (round 125)
        // TFR round 994: no Arena branch (round 125: an Arena fighter plays its own deck, as in the wild), and the Deck
        // Tester's fixed deck needs nothing built
        return eventData == null && !enemy.getData().copyPlayerDeck && enemy.getData().fixedDeck == null;
    }

    private Deck generateEnemyDeck(EnemyData e) {
        // TFR round 994: upstream's Arena branch (a random genetic-AI deck) left out - round 125
        boolean useGeneticAI = Config.instance().getConfigData().enableGeneticAI
                && (Current.player().isUsingCustomDeck() || Current.player().isHardorInsaneDifficulty());
        return e.generateDeck(Current.player().isFantasyMode(), useGeneticAI);
    }

    private void startDeckPregeneration() {
        final int token = ++pregenToken;
        pregenInFlight = true;
        final long started = System.currentTimeMillis(); // TFR round 994
        new Thread(() -> {
            List<Deck> decks = new ArrayList<>();
            try {
                if (eventData != null) { // TFR: no arenaBattleChallenge (round 125)
                    //The opponent's deck is stored on the event participant, there is nothing to hand back in the list.
                    eventData.generateOpponentDeck(eventData.nextOpponent);
                } else {
                    EnemyData e = enemy.getData();
                    for (int i = 0; i < 9 && e != null; i++) {
                        decks.add(e.copyPlayerDeck || e.fixedDeck != null ? null : generateEnemyDeck(e)); // TFR round 994
                        e = e.nextEnemy;
                    }
                }
            } catch (Throwable t) {
                t.printStackTrace();
                decks = new ArrayList<>(); // empty: enter() falls back to inline generation
            }
            final List<Deck> result = decks;
            System.out.println("[TFR-DeckGen] " + result.size() + " enemy deck(s) built off the GL thread in "
                    + (System.currentTimeMillis() - started) + " ms"); // TFR round 994
            Gdx.app.postRunnable(() -> {
                if (token != pregenToken) return; // scene was left while generating
                pregenDecks = result;
                enter();
            });
        }, "AdventureDeckGen").start();
    }

    private Deck pregenDeck(List<Deck> list, int i) {
        return list != null && i < list.size() ? list.get(i) : null;
    }

    @Override
    public void enter() {
        ResourceGlyphs.register(); // round 881: the {Gold} of the ante popups
        winStreakNote = null; // round 404: set again below for each enemy seat on a win streak
        Adventure.getInstance().renderTransitionScreen = false;
        Localizer localizer = Forge.getLocalizer();
        SoundSystem.instance.stopBackgroundMusic();

        if (pregenDecks == null && needsEnemyDeckGeneration()) {
            startDeckPregeneration();
            return; // VS screen stays up; we re-enter when decks are ready
        }
        final boolean resumedAfterPregen = pregenDecks != null;
        final List<Deck> pregen = pregenDecks;
        pregenDecks = null;
        pregenInFlight = false;
        GameType mainGameType;
        boolean isDeckMissing = false;
        String isDeckMissingMsg = "";
        if (eventData != null && eventData.eventRules != null) {
            mainGameType = eventData.eventRules.gameType;
        } else if (AdventurePlayer.current().isCommanderMode()){
            mainGameType = GameType.Commander;
        } else {
            mainGameType = GameType.Adventure;
        }
        Set<GameType> appliedVariants = EnumSet.of(mainGameType);

        AdventurePlayer advPlayer = Current.player();

        List<RegisteredPlayer> players = new ArrayList<>();

        int playerCount = 1;
        EnemyData currentEnemy = enemy.getData();
        for (int i = 0; i < 8 && currentEnemy != null; i++) {
            playerCount++;
            currentEnemy = currentEnemy.nextEnemy;
        }

        Array<EffectData> playerEffects = new Array<>();
        Array<EffectData> oppEffects = new Array<>();

        // TFR round 994: the player's seat is registered after the effects are collected (upstream #12751), so the
        // Ascendance settings below wait for it
        float tfrTossWeight = 1f;
        boolean tfrFreeMulligan = false;

        // ROUND 156 BUG FIX (user playtest: "the guards all start with my items... That seems OP.
        // I don't think they should start with player equipment"). Correct, and the round-145
        // attempt at this missed: useGuardLoadout() clears `playerExtras`, a list of extra CARDS,
        // while equipment arrives as EffectData through `playerEffects` and is handed to the
        // RegisteredPlayer by addEffects() below - and useGuardLoadout runs after initDuels, so it
        // was clearing the wrong list too late. aiControlsPlayerSide is exactly the right test: if
        // the AI is playing the player's seat then the player is a spectator, and a spectator's
        // boots do not belong in the fight. It is set by initDuels before enter() runs.
        if (!aiControlsPlayerSide && (eventData == null || eventData.eventRules.allowsItems)) {
            //Collect and add items effects first.
            for (Long id : advPlayer.getEquippedItems()) {
                ItemData item = Current.player().getEquippedItem(id);
                if (item != null && item.effect != null) {
                    playerEffects.add(item.effect);
                    if (item.effect.opponent != null) oppEffects.add(item.effect.opponent);
                } else if (item == null) {
                    // Round 417: stock printed this for an item with no duel effect too (a Rally rune), and with no
                    // newline, gluing it to the next log line. Only a really missing item is worth a line.
                    System.err.println("Item " + id + " not found.");
                }
            }
            // Round 629: gear sets - 3, 5 or 7 worn pieces of one set add its bonus on top of the items' own; a Bane
            // set's life counts against an enemy of its color (util/ItemSets).
            playerEffects.addAll(forge.adventure.util.ItemSets.bonusEffects(forge.adventure.util.ItemSets.wornBy(advPlayer),
                    enemy != null && enemy.getData() != null ? enemy.getData().colors : null, "player"));
            // Round 718: Fully Kitted - a whole set worn into a duel (not Deck Tester's).
            if (enemy == null || enemy.getData() == null || enemy.getData().fixedDeck == null)
                forge.adventure.util.TfrAchievements.onDuelGear(forge.adventure.util.ItemSets.wornBy(advPlayer));
        }
        // Round 494: Ascendance's Morning Vigor (+life in the first duels each day) and Shardwell (+mana shards) - the
        // player's own duels only: not a spectated guard fight (aiControlsPlayerSide), not an Inn tournament. Round 516
        // (code review): nor a Deck Tester match (EnemyData.fixedDeck is only set on its synthetic opponent) - a test
        // game used up the day's Morning Vigor.
        boolean deckTester = enemy != null && enemy.getData() != null && enemy.getData().fixedDeck != null;
        if (!aiControlsPlayerSide && eventData == null && !deckTester) {
            int vigor = forge.adventure.util.Ascendance.morningVigorLife();
            int shardBonus = forge.adventure.util.Ascendance.duelStartShards();
            // Round 604: Pact of Embers (+cards, -life), Home Ground (+life on the player's land), Splinter Cache (tokens).
            int pactCards = forge.adventure.util.Ascendance.pactCards();
            int life = vigor - forge.adventure.util.Ascendance.pactLifeCost() + forge.adventure.util.Ascendance.homeGroundLifeHere();
            String[] tokens = forge.adventure.util.Ascendance.splinterTokens();
            if (life != 0 || shardBonus > 0 || pactCards > 0 || tokens.length > 0) {
                EffectData ascendance = new EffectData();
                ascendance.lifeModifier = life;
                ascendance.extraManaShards = shardBonus;
                ascendance.changeStartCards = pactCards;
                if (tokens.length > 0)
                    ascendance.startBattleWithCard = tokens;
                playerEffects.add(ascendance);
                if (pactCards > 0 || tokens.length > 0)
                    System.out.println("[TFR-Ascend] duel start: life " + (life >= 0 ? "+" : "") + life + ", hand +" + pactCards
                            + ", tokens " + java.util.Arrays.toString(tokens));
            }
            // Round 620: the win-ratio help - a poor record over the last 50 duels starts the player with a Treasure,
            // and a Clue too (SpawnTierWeighting.winRatioPlayerTokens; the cards say why).
            String[] help = forge.adventure.util.SpawnTierWeighting.winRatioPlayerTokens();
            if (help.length > 0) {
                EffectData ratioHelp = new EffectData();
                ratioHelp.startBattleWithCard = help;
                playerEffects.add(ratioHelp);
                System.out.println("[TFR-WinRatio] the player starts with " + String.join(", ", help) + " - "
                        + forge.adventure.util.SpawnTierWeighting.describeWinRatio());
            }
            // Round 525: Opening Gambit - the player's seat weighs more in the first game's coin toss (the engine's
            // GameAction.weightedCoinToss logs the roll).
            float tossWeight = forge.adventure.util.Ascendance.coinTossWeight();
            if (tossWeight != 1f) {
                tfrTossWeight = tossWeight;
                System.out.println("[TFR-Ascend] Opening Gambit: the coin toss favors the player "
                        + Math.round(100f * forge.adventure.util.Ascendance.openingTossChance()) + "%");
            }
            // Round 566: Focused - the player's first mulligan costs no card (the engine's MulliganService logs it).
            if (forge.adventure.util.Ascendance.freeMulligan())
                tfrFreeMulligan = true;
        }
        // Round 566: Guard Focus - a watched roaming guard's first mulligan costs no card (the headless fight sets the
        // same on its seat in WorldStage.simulateGuardDuel).
        if (guardDeck != null && forge.adventure.util.Ascendance.guardFreeMulligan())
            tfrFreeMulligan = true;
        // Round 163 (MOD_SCOPE #118): a roaming guard's own equipment. Its effects go on the guard's
        // seat and its items' opponent effects on the mage's, exactly as the player's do above.
        if (guardEffects != null) {
            for (EffectData effect : guardEffects) {
                if (effect == null)
                    continue;
                playerEffects.add(effect);
                if (effect.opponent != null)
                    oppEffects.add(effect.opponent);
            }
        }
        if (!aiControlsPlayerSide && (eventData == null || eventData.eventRules.allowsBlessings)) {
            //Collect and add player blessings. Round 156: a spectator's blessing is not in play
            //either - same reasoning as the equipment above.
            if (advPlayer.getBlessing() != null) {
                playerEffects.add(advPlayer.getBlessing());
                if (advPlayer.getBlessing().opponent != null) oppEffects.add(advPlayer.getBlessing().opponent);
            }
        }
        // Round 375 (the user: "Legends should all start with a Gemstone Mine in play"): a legend sighted on the
        // overworld - the legend table's, marked by its day clock - fights with legends.json startBattleWithCard in
        // play. Hand-placed dungeon legends and arena champions keep the balance of their own places.
        if (enemy.legendExpiryDay >= 0 && eventData == null) {
            EffectData legendEffect = forge.adventure.util.LegendSpawns.duelEffect();
            if (legendEffect != null)
                oppEffects.add(legendEffect);
        }
        //Every layer is written for the enemies, as dungeon effects always were, so its opponent block goes to the player.
        if (!ignoreGlobalEffect && !enemy.ignoreGlobalEffect)
            addEffect(oppEffects, playerEffects, Config.instance().getConfigData().globalEffect);
        if (eventData == null) {
            for (ModifierData modifier : advPlayer.getActiveModifiers())
                addEffect(oppEffects, playerEffects, modifier.effect);
        }
        if (!enemy.ignoreBiomeEffect)
            addEffect(oppEffects, playerEffects, biomeEffect);
        if (!enemy.ignoreDungeonEffect)
            addEffect(oppEffects, playerEffects, dungeonEffect);
        // TFR round 156 kept: a spectated duel (a watched guard fight, Deck Tester's AI-vs-AI) has no enemy effect, as before
        if (!aiControlsPlayerSide && (eventData == null || eventData.eventRules.allowsBlessings))
            addEffect(oppEffects, playerEffects, enemy.effect);

        applyAdventureDeckRules(mainGameType.getDeckFormat(), allowsIllegalCommander(playerEffects));
        humanPlayer = RegisteredPlayer.forVariants(playerCount, appliedVariants, playerDeck, null, false, null, null);
        // Deck Tester "Simulated" mode (2026-08-13, user spec) - the ONLY line that changes for a
        // fully-AI-vs-AI test duel; everything else below (avatar/name wiring, starting life/
        // shards, the humanPlayer RegisteredPlayer itself) is unaffected, since Forge's core
        // HostedMatch already treats a humanCount==0 match as a normal spectated game (same
        // MatchController screen, same AdventureWinLose win/lose flow) with no other plumbing
        // needed.
        // Round 161: the agent bridge's auto-battle pilots the PLAYER's seat with the AI but keeps
        // everything else the player's fight (equipment, ante, rewards, statistics) - unlike
        // aiControlsPlayerSide, which means "spectator / guard" and strips all of that.
        LobbyPlayer playerObject = aiControlsPlayerSide || forge.adventure.agent.AgentBridge.aiPilotsPlayer()
                ? forge.adventure.agent.AgentBridge.pilotSeat(GamePlayerUtil.createAiPlayer(advPlayer.getName(), ""), aiControlsPlayerSide) // round 1023: manual seat
                : GamePlayerUtil.getGuiPlayer();
        FSkin.getAvatars().put(playerAvatarKey, advPlayer.avatar());
        playerObject.setAvatarIndex(playerAvatarKey);
        humanPlayer.setPlayer(playerObject);
        humanPlayer.setTeamNumber(0);
        humanPlayer.setStartingLife(guardDeck != null ? guardStartingLife
                : eventData != null ? eventData.eventRules.startingLife : advPlayer.getLife());
        // Round 173 (code review G10): not when the AI plays the player's seat. A watched guard fight
        // handed the guard the PLAYER's whole shard purse, and the stock AI pays a PayShards cost with
        // PaymentDecision.number(0), so every shard ability on the guard's gear cards (Flame Sword,
        // Giant Scythe...) fired for free, as often as it liked - while the simulated fight, which has
        // no purse, could not use them at all. A spectator's purse stays out of the fight, like its
        // equipment and blessing below; the guard's own gear still adds its shards through
        // addEffects(). The Deck Tester's watched AI-vs-AI mode now matches its headless mode too.
        if (!aiControlsPlayerSide && (eventData == null || eventData.eventRules.allowsShards))
            humanPlayer.setManaShards(advPlayer.getShards());

        if (tfrTossWeight != 1f)
            humanPlayer.setCoinTossWeight(tfrTossWeight);
        if (tfrFreeMulligan)
            humanPlayer.setFreeMulligan(true);

        Map<DeckProxy, Pair<List<String>, List<String>>> deckProxyMapMap = null;
        DeckProxy deckProxy = null;
        if (chaosBattle) {
            deckProxyMapMap = DeckProxy.getAllQuestChallenges();
            deckProxy = Aggregates.random(deckProxyMapMap.keySet());
            //playerextras
            List<IPaperCard> playerCards = new ArrayList<>();
            for (String s : deckProxyMapMap.get(deckProxy).getLeft()) {
                playerCards.add(QuestUtil.readExtraCard(s));
            }
            humanPlayer.addExtraCardsOnBattlefield(playerCards);
        }

        addEffects(humanPlayer, playerEffects);

        currentEnemy = enemy.getData();
        boolean bossBattle = currentEnemy.boss;
        // Round 943: the Bounty's duels - the Temple's (WrathHunt.onDuelEnded's): not the Arena, an Inn match, a guard's
        // fight, a fixed-deck enemy (Deck Tester's too) or an AI-only test duel. Each seat is scored below.
        forge.adventure.util.StreakBounty.beginDuel();
        boolean bountyDuel = !isArena && eventData == null && guardDeck == null && !aiControlsPlayerSide && !chaosBattle
                && currentEnemy.fixedDeck == null;
        for (int i = 0; i < playerCount && currentEnemy != null; i++) {
            Deck deck;

            if (this.chaosBattle) { //random challenge for chaos mode
                if (deckProxyMapMap == null)
                    continue;
                //aiextras
                List<IPaperCard> aiCards = new ArrayList<>();
                for (String s : deckProxyMapMap.get(deckProxy).getRight()) {
                    aiCards.add(QuestUtil.readExtraCard(s));
                }
                this.AIExtras = aiCards;
                deck = deckProxy.getDeck();
            // Round 125 (2026-09-06, user "option 1"): the upstream Arena override is gone. On
            // Hard/Insane every Arena opponent used to play a random genetic-AI deck
            // (Aggregates.random(DeckProxy.getAllGeneticAIDecks()), one of 786 tournament lists)
            // regardless of who they were - the user's "Adept Green Wizard with an amazing
            // Eldrazi Tron deck". Arena fighters now resolve their deck exactly like the same
            // enemy met in the wild (the final branch below: their own EnemyData deck list, with
            // the same Hard/Insane genetic card-pool rule roaming enemies already get).
            } else if (this.eventData != null) {
                deck = eventData.nextOpponent.getDeck();
            } else if (currentEnemy.fixedDeck != null) {
                // Deck Tester (MOD_SCOPE.md #20, 2026-08-11): the AI plays an EXACT pre-built
                // Deck (one of the player's own saved decks, not the one they're currently
                // piloting) rather than anything resolved from `deck`/`randomizeDeck`/
                // `copyPlayerDeck` - see EnemyData.fixedDeck's own comment.
                deck = currentEnemy.fixedDeck;
            } else {
                if (currentEnemy.copyPlayerDeck) {
                    deck = this.playerDeck;
                } else {
                    deck = pregenDeck(pregen, i);
                    if (deck == null) deck = generateEnemyDeck(currentEnemy);
                }
            }
            if (deck == null) {
                isDeckMissing = true;
                boolean canUseGeneticAI = Config.instance().getConfigData().enableGeneticAI;
                isDeckMissingMsg = localizer.getMessage("advDeckMissingForEnemy", currentEnemy.getDisplayName())
                        + (this.eventData == null ? (canUseGeneticAI ? localizer.getMessage("advGeneticAiDeckWillBeUsed") : localizer.getMessage("advPlayerDeckWillBeUsed")) : localizer.getMessage("advPlayerDeckWillBeUsed"));
                System.err.println(isDeckMissingMsg);
                deck = this.eventData == null && canUseGeneticAI ? Aggregates.random(DeckProxy.getAllGeneticAIDecks()).getDeck() : this.playerDeck;
            }
            //A copy of the player's deck keeps the player's commander, already checked by applyAdventureDeckRules.
            if (deck != this.playerDeck && mainGameType.getDeckFormat().hasCommander() && !allowsIllegalCommander(oppEffects))
                deck = withoutIllegalCommanders(deck, mainGameType.getDeckFormat());
            Deck deckBuilt = deck; // round 897: the whole deck, for the Journal - the card below may leave it
            // Round 793: a permanent from this seat's own deck - picked now, so the seat registers with the deck that card
            // left (a copy; the Walls block below puts the card in play). Round 799: on top of the Walls, from the
            // difficulty's notoriety (NotorietyDeckCard.gate), never in the Arena.
            forge.adventure.util.NotorietyDeckCard.Pick deckCard = eventData == null && guardDeck == null && !chaosBattle
                    ? forge.adventure.util.NotorietyDeckCard.choose(currentEnemy, deck, i, isArena,
                    i == 0 && enemy != null && enemy.wrathHunter) : null; // round 814: the Wrath always gets one
            if (deckCard != null && deckCard.card != null)
                deck = deckCard.deck;
            RegisteredPlayer aiPlayer = RegisteredPlayer.forVariants(playerCount, appliedVariants, deck, null, false, null, null);

            // Tiered display name (user spec 2026-08-13, e.g. "Red Wizard (Adept)") - display-only,
            // gated on showEnemyTierInName inside the helper; the LobbyPlayer name is never used
            // for identity (winner detection is reference-equality on RegisteredPlayer, quest
            // matching goes through EnemyData.match() on the raw name field). Inn-tournament event
            // duels (eventData != null) stay RAW - EventScene's standings/bracket/vs-screen all
            // show raw participant names, and a tiered in-duel nameplate would give the same
            // opponent two different names within one event (2026-08-13 holistic review).
            boolean tierNames = eventData == null;
            LobbyPlayer enemyPlayer = GamePlayerUtil.createAiPlayer(
                    tierNames ? currentEnemy.getTieredDisplayName() : currentEnemy.getName(), selectAI(currentEnemy.ai, bossBattle && eventData == null));
            // The head sprite's display-name override (a .tmx displayNameOverride - how "The
            // Warden" is an Adept Black Wizard underneath) applies to seat 0 ONLY (2026-09-01
            // fix). It used to overwrite EVERY seat's name with the head's, so a 1-vs-2 against
            // a Fox chained with a Wolf showed "Fox" and "2nd Fox" - the old trailing comment
            // ("only supported for 1 enemy atm") was the original author admitting exactly this.
            // Later seats keep the name built from currentEnemy above; the engine de-dupes any
            // genuine same-name pack to "2nd ...".
            if (i == 0)
                enemyPlayer.setName(tierNames ? enemy.getTieredDisplayName() : enemy.getName());
            // Per-seat portrait (2026-09-01 fix). Three things changed here:
            //  - getAvatar(i) now clamps instead of throwing IndexOutOfBoundsException on the
            //    491-of-493 single-Avatar-frame atlases, which crashed every chained duel except
            //    Goblin Pack the moment this scene opened;
            //  - it can return null (umber_hulk.atlas has zero Avatar regions) - skip the wiring
            //    and let the default AI avatar stand rather than NPE on the flip;
            //  - the flip now happens on a COPY. The cached Sprite is shared process-wide
            //    (CharacterSprite.load() addAll's Config's cached instances), so flipping it in
            //    place made the portrait's facing ALTERNATE on every successive duel against the
            //    same enemy type - and with the clamp, two seats sharing one frame would have
            //    flipped it twice in a single fight.
            Sprite seatAvatar = enemy.getAvatar(i);
            if (seatAvatar != null) {
                TextureRegion enemyAvatar = new TextureRegion(seatAvatar);
                enemyAvatar.flip(true, false); //flip facing left
                FSkin.getAvatars().put(enemyAvatarKey + i, enemyAvatar);
                enemyPlayer.setAvatarIndex(enemyAvatarKey + i);
            }
            aiPlayer.setPlayer(enemyPlayer);
            aiPlayer.setTeamNumber(currentEnemy.teamNumber);
            // Round 719: the whole chain moved into enemyStartingLife(), which the Alt info plates (TfrPlates) call too.
            int enemyStartingLife = enemyStartingLife(currentEnemy, enemy, isArena, eventData != null, guardDeck != null,
                    aiControlsPlayerSide, true);
            // Round 719 (the user: "If you have battle them before, then it will also show his deck colors and life
            // total"): every rank a duel of the player's own starts against - won, lost, conceded or drawn, the Arena's
            // included - for the Alt info plates. Not an Inn match (the event's deck), Deck Tester or a guard's fight.
            if (eventData == null && guardDeck == null && !aiControlsPlayerSide && currentEnemy.fixedDeck == null)
                advPlayer.getStatistic().recordRankBattled(currentEnemy);
            // Round 897: and the deck it played, for the Realm Journal, when that deck is not a fixed list.
            if (eventData == null && guardDeck == null && !aiControlsPlayerSide && currentEnemy.fixedDeck == null
                    && !chaosBattle && !isDeckMissing)
                forge.adventure.util.RealmJournal.recordFought(advPlayer.getStatistic(), currentEnemy, deckBuilt);
            aiPlayer.setStartingLife(eventData != null ? eventData.eventRules.startingLife : enemyStartingLife);

            Array<EffectData> equipmentEffects = new Array<>();
            // Round 1030: an enemy item's opponent part goes straight onto the player's seat. It used to be added to
            // playerEffects, which addEffects(humanPlayer, ...) had already applied above, so it never reached the duel.
            Array<EffectData> onPlayerEffects = new Array<>();
            if (eventData != null && eventData.eventRules.allowsItems) {
                if (currentEnemy.equipment != null) {
                    for (String oppItem : currentEnemy.equipment) {
                        ItemData item = ItemListData.getItem(oppItem);
                        if (item == null || item.effect == null)
                            continue;
                        equipmentEffects.add(item.effect);
                        if (item.effect.opponent != null)
                            onPlayerEffects.add(item.effect.opponent);
                    }
                }
            }
            addEffects(aiPlayer, oppEffects);
            addEffects(aiPlayer, equipmentEffects);
            // Round 1030: Mirror Gear (util/MirrorGear) - a Master or Archmage seat starts with a copy of one or two of
            // the player's worn items once the save's gate is met. The duels of the Walls (not Inn or Arena events, not a
            // guard's fight), and not a boss, a town or Capitol fight, Deck Tester, a chaos battle or a spectator duel.
            int mirrorCopies = 0;
            if (eventData == null && !isArena && guardDeck == null && !aiControlsPlayerSide && !chaosBattle
                    && currentEnemy.fixedDeck == null && !forge.adventure.stage.WorldStage.getInstance().isTownOrCapitolFight()
                    && forge.adventure.util.MirrorGear.table() != null) {
                forge.adventure.util.MirrorGear.SeatCopies mirror = forge.adventure.util.MirrorGear.forSeat(currentEnemy, i);
                if (!mirror.items.isEmpty()) {
                    Array<EffectData> mirrored = new Array<>();
                    for (ItemData item : forge.adventure.util.MirrorGear.items(mirror.items)) {
                        mirrored.add(item.effect);
                        if (item.effect.opponent != null)
                            onPlayerEffects.add(item.effect.opponent);
                    }
                    addEffects(aiPlayer, mirrored);
                    mirrorCopies = mirrored.size;
                    String note = forge.adventure.util.MirrorGear.noticeOnce(currentEnemy.getTieredDisplayName(), mirror.items);
                    if (note != null)
                        winStreakNote = (winStreakNote == null ? "" : winStreakNote + "\n\n") + note;
                    System.out.println("[TFR-MirrorGear] " + currentEnemy.getName() + " (" + EnemyData.tierDisplayName(currentEnemy.tier)
                            + ", seat " + i + ") starts with a copy of " + String.join(" + ", mirror.items) + " - " + mirror.why
                            + (note != null ? " (notice shown)" : ""));
                } else if (EnemyData.tierRank(currentEnemy.tier) >= 2 && !currentEnemy.boss)
                    System.out.println("[TFR-MirrorGear] " + currentEnemy.getName() + " (" + EnemyData.tierDisplayName(currentEnemy.tier)
                            + ") copies nothing - " + mirror.why);
            }
            if (onPlayerEffects.size > 0)
                addEffects(humanPlayer, onPlayerEffects);
            // Round 390: an Archmage seat starts with TuningData.archmageStartCards in play - per seat, so only the
            // Archmages of a chained fight get them. Not in a town/Ring City/capital assault or the Capitol defense
            // (WorldStage.isTownOrCapitolFight), nor in Inn/Arena events, which play by their own rules.
            if (eventData == null && !forge.adventure.stage.WorldStage.getInstance().isTownOrCapitolFight()) {
                EffectData archmage = archmageStartEffect(currentEnemy);
                if (archmage != null)
                    addEffects(aiPlayer, Array.with(archmage));
            }
            // Round 404 (the user: "If you have 3 consecutive wins over one specific enemy, they will start the 4th+ duel
            // with a 'Wastes' land in play"): on top of the Archmage's own (two for an Archmage on a streak), in town and
            // Capitol fights too. Not in Inn tournaments, not in a roaming guard's fight, not on Easy (winStreakReached).
            if (eventData == null && guardDeck == null && Current.player().winStreakReached(currentEnemy.getName())) {
                EffectData streak = new EffectData();
                streak.startBattleWithCard = Current.player().winStreakCards(currentEnemy.getName());
                addEffects(aiPlayer, Array.with(streak));
                // Round 465 (the user): told once - on the first duel the streak applies; later ones just start with it.
                // Round 467: once more on the first duel of each further step.
                boolean tell = Current.player().winStreakJustReached(currentEnemy.getName());
                if (tell)
                    winStreakNote = (winStreakNote == null ? "" : winStreakNote + "\n\n") + streakNote(currentEnemy);
                System.out.println("[TFR-WinStreak] " + currentEnemy.getName() + " starts with "
                        + String.join(", ", streak.startBattleWithCard) + " in play - streak "
                        + Current.player().winStreak(currentEnemy.getName())
                        + (tell ? " (notice shown)" : " (notice given before - not repeated)"));
            }
            // Round 481 (the user: "On Hard and Insane, he should start with a Gemstone Mine in play"): an open invasion's
            // leader (InvasionQuests.leaderStartCards).
            if (eventData == null) {
                String[] leaderCards = forge.adventure.util.InvasionQuests.leaderStartCards(currentEnemy);
                if (leaderCards != null) {
                    EffectData leaderStart = new EffectData();
                    leaderStart.startBattleWithCard = leaderCards;
                    addEffects(aiPlayer, Array.with(leaderStart));
                    System.out.println("[TFR-Invasion] leader " + currentEnemy.getName() + " starts with "
                            + String.join(", ", leaderCards) + " in play");
                }
            }
            // Round 411 (the user: "Each 5 win streak will add/upgrade one of these. Starting at duel 6"): notoriety - the
            // player's wins in a row against anyone put ONE Wall token on this seat's battlefield, sized by the level and
            // kind by the seat's rank, for the ranks the difficulty reaches. The same duels as the win streak above.
            // Round 429: from 25 wins in a row a second Wall joins the first (AdventurePlayer.notorietyWallsFor).
            // Round 445: from 45 and 50 a third and a fourth, a flying 3/6 each, for every rank.
            // Round 772: "Disable Notoriety" in Settings - notorietyWallsFor gives none; say so when a level would have.
            if (eventData == null && guardDeck == null && forge.adventure.player.AdventurePlayer.notorietyDisabled()
                    && Current.player().notorietyLevel() > 0)
                System.out.println("[TFR-Notoriety] walls skipped: Notoriety is disabled in Settings (level "
                        + Current.player().notorietyLevel() + ", notoriety " + Current.player().notorietyStreak() + ")");
            if (eventData == null && guardDeck == null) {
                java.util.List<IPaperCard> walls = new java.util.ArrayList<>();
                java.util.List<String> shown = new java.util.ArrayList<>();
                for (String wallScript : Current.player().notorietyWallsFor(currentEnemy)) {
                    forge.item.PaperToken wall = forge.model.FModel.getMagicDb().getAllTokens().getToken(wallScript);
                    if (wall == null) {
                        System.err.println("[TFR-Notoriety] token script " + wallScript + " not found - no wall");
                        continue;
                    }
                    walls.add(wall);
                    shown.add(wallScript + " (" + wall.getRules().getPower() + "/" + wall.getRules().getToughness() + ")");
                }
                // Round 799: the deck card joins the Walls (choose() above; null = none for this seat).
                if (deckCard != null && deckCard.card != null) {
                    walls.add(deckCard.card);
                    shown.add(deckCard.card.getName() + " (deck card)");
                }
                if (!walls.isEmpty()) {
                    aiPlayer.addExtraCardsOnBattlefield(walls);
                    // Round 417 (the user: "remove the Notoriety notification on each duel. It gets annoying. The card text
                    // informs the player what's going on"): no notice - the Wall card's own Notoriety line explains it.
                    System.out.println("[TFR-Notoriety] " + currentEnemy.getName() + " (" + EnemyData.tierDisplayName(currentEnemy.tier)
                            + ") starts with " + String.join(" + ", shown) + " - notoriety " + Current.player().notorietyStreak()
                            + ", level " + Current.player().notorietyLevel()); // round 753: a score
                }
            }

            // Round 620: the win-ratio help for the enemy - a strong record over the player's last 50 duels starts each
            // enemy seat with a Clue, a Treasure, or both (SpawnTierWeighting.winRatioEnemyTokens). The Walls' duels.
            if (eventData == null && guardDeck == null && currentEnemy.fixedDeck == null) {
                java.util.List<IPaperCard> help = new java.util.ArrayList<>();
                for (String script : forge.adventure.util.SpawnTierWeighting.winRatioEnemyTokens()) {
                    forge.item.PaperToken token = forge.model.FModel.getMagicDb().getAllTokens().getToken(script);
                    if (token == null)
                        System.err.println("[TFR-WinRatio] token script " + script + " not found");
                    else
                        help.add(token);
                }
                // Round 717: Notorious - this seat starts with every bonus Wall and both help tokens (a 50+ streak).
                if (forge.adventure.util.TfrAchievements.fullyArmed(Current.player().notorietyWallsFor(currentEnemy),
                        forge.adventure.util.SpawnTierWeighting.winRatioEnemyTokens())) {
                    notoriousRank = Math.max(notoriousRank, EnemyData.tierRank(currentEnemy.tier));
                    System.out.println("[TFR-Achievement] " + currentEnemy.getName() + " (" + EnemyData.tierDisplayName(currentEnemy.tier)
                            + ") starts fully armed - a win counts for Notorious");
                }
                if (!help.isEmpty()) {
                    aiPlayer.addExtraCardsOnBattlefield(help);
                    System.out.println("[TFR-WinRatio] " + currentEnemy.getName() + " starts with "
                            + String.join(", ", forge.adventure.util.SpawnTierWeighting.winRatioEnemyTokens()) + " - "
                            + forge.adventure.util.SpawnTierWeighting.describeWinRatio());
                }
            }

            // Round 943: the Bounty - what this seat started with, from the same answers the blocks above used (the
            // Archmage's own Wastes is not a streak card; the Wrath's deck card below the gate is the Wrath's).
            if (bountyDuel)
                forge.adventure.util.StreakBounty.scoreSeat(currentEnemy, Current.player().notorietyWallsFor(currentEnemy),
                        deckCard != null && deckCard.card != null && forge.adventure.util.StreakBounty.deckCardGateMet(),
                        Current.player().winStreakReached(currentEnemy.getName())
                                ? Current.player().winStreakCards(currentEnemy.getName()).length : 0,
                        currentEnemy.fixedDeck == null ? forge.adventure.util.SpawnTierWeighting.winRatioEnemyTokens().length : 0,
                        mirrorCopies); // round 1030

            //add extra cards for challenger mode
            if (chaosBattle) {
                aiPlayer.addExtraCardsOnBattlefield(AIExtras);
            }

            players.add(aiPlayer);

            if (eventData == null) {
                Current.setLatestDeck(deck);
            }

            currentEnemy = currentEnemy.nextEnemy;
        }

        players.add(humanPlayer);

        if(eventData != null && eventData.draft != null) {
            for(RegisteredPlayer p : players)
                p.assignConspiracies();
        }

        final Map<RegisteredPlayer, IGuiGame> guiMap = new HashMap<>();
        guiMap.put(humanPlayer, MatchController.instance);

        hostedMatch = MatchController.hostMatch();

        GameRules rules;

        if (eventData != null) {
            rules = new GameRules(eventData.eventRules.gameType);
            rules.setGamesPerMatch(eventData.eventRules.gamesPerMatch);
            bossBattle = false;
        } else {
            rules = new GameRules(GameType.Adventure);
            rules.setGamesPerMatch(enemy.getData().gamesPerMatch);
        }
        // Arena matches disable ante regardless of the player's global setting (user spec
        // 2026-08-11) - see EnemyData.noAnte, set only on a per-fight clone by ArenaScene.
        // Inn tournament matches disable ante too (user spec 2026-08-17) - every match that is
        // part of an event (eventData != null) skips ante, both the human's own bracket match
        // (this line) and AI-vs-AI event pairings (already off unconditionally - see
        // DeckTesterSimulator's own rules.setPlayForAnte(false) used when "simulate AI matches"
        // is enabled; the default coin-flip AI-vs-AI resolution in EventScene.startRound() never
        // constructs a Game/GameRules at all).
        boolean playForAnte = eventData == null && !enemy.getData().noAnte && FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_ANTE);
        // Round 1046: no ante in the world's first anteGraceWeeks{D} weeks (TFR: week 1 on Easy and Normal) - no ante
        // card, no Re-roll prompt, nothing won or lost. Logs [TFR-AnteGrace] once per duel it applies to.
        if (playForAnte && !aiControlsPlayerSide && forge.adventure.util.AnteGrace.skipsAnte(enemy.getName()))
            playForAnte = false;
        rules.setPlayForAnte(playForAnte);
        rules.setMatchAnteRarity(FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_ANTE_MATCH_RARITY));
        rules.setAnteIncludeBasicLands(FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_ANTE_INCLUDE_BASIC_LANDS));
        rules.setManaBurn(false);
        rules.setWarnAboutAICards(false);

        //hostedMatch.setEndGameHook(() -> DuelScene.this.GameEnd());
        final boolean showIntro = chaosBattle || isDeckMissing || enemy.getData().boss
            || (enemy.getData().copyPlayerDeck && Current.player().isUsingCustomDeck())
            || winStreakNote != null; // round 612: our win-streak notice (round 404) holds the coin toss too
        MatchController.setIntroShowing(showIntro);
        forge.adventure.util.DuelUndo.beforeMatch(); // round 1097: two steps of Undo, the game thread's own random stream
        forge.adventure.util.DuelYields.beforeMatch(); // round 1105: this save's auto-yields, per ability, on TFR's plane
        hostedMatch.startMatch(rules, appliedVariants, players, guiMap, bossBattle ? MusicPlaylist.BOSS : MusicPlaylist.MATCH);
        // Round 735: a quit before this match ends is judged on the next load (ReloadJab) - the player's own duels, as
        // afterGameEnd's onDuelLost counts them: not a watched guard fight, not Deck Tester. Round 796: not the Arena.
        if (!aiControlsPlayerSide && guardDeck == null && enemy.getData().fixedDeck == null && !isArena)
            forge.adventure.util.DuelHeartbeat.start(hostedMatch, humanPlayer, enemy.getName(),
                    notorietyGate()); // round 795: a counted quit costs Notoriety where a loss would
        else
            forge.adventure.util.DuelHeartbeat.stop();
        MatchController.instance.setGameView(hostedMatch.getGameView());
        boolean showMessages = enemy.getData().boss || (enemy.getData().copyPlayerDeck && Current.player().isUsingCustomDeck());
        // the dungeon or plane already said so when it lifts the exclusions itself
        boolean enemyNotice = enemy.ignoreExcludedSets && !CardDb.areExclusionsLifted()
                && FModel.getMagicDb().getCommonCards().hasPrintExclusion();
        Runnable showEnemyNotice = () -> FOptionPane.showMessageDialog(localizer.getMessage("lblEnemyIgnoresExcludedSets"),
                localizer.getMessage("lblExcludedSets"));
        LoadingOverlay matchOverlay;
        if (winStreakNote != null && !(chaosBattle || showMessages || isDeckMissing)) {
            // Round 404: an ordinary duel with an enemy on a win streak - its own notice, the boss dialog's shape.
            final FBufferedImage fb = getFBEnemyAvatar();
            bossDialogue = createFOption(winStreakNote, enemy.getTieredDisplayName(), fb,
                    () -> MatchController.setIntroShowing(false)); // round 612: upstream's intro hold, released
            matchOverlay = new LoadingOverlay(() -> FThreads.delayInEDT(300, () -> FThreads.invokeInEdtNowOrLater(() ->
                    bossDialogue.show())), false, true);
        } else if (chaosBattle || showMessages || isDeckMissing) {
            final FBufferedImage fb = getFBEnemyAvatar();
            final Runnable introDone = () -> {
                MatchController.setIntroShowing(false);
                if (enemyNotice)
                    showEnemyNotice.run();
            };
            String Intro = enemy.getBossIntro();
            if (Intro != null && winStreakNote != null)
                Intro = Intro + "\n\n" + winStreakNote; // round 404: a boss on a win streak says both
            // Round 289: upstream's 09.22 getFBEnemyAvatar() returns a STATIC shared FBufferedImage
            // instead of a fresh one per dialog, which is why its own version passes null where this
            // used to pass fb::dispose. Disposing it here would blank the enemy avatar for every later
            // boss dialog in the session, so the dispose goes and the tiered name stays.
            if (Intro != null) {
                bossDialogue = createFOption((Intro), enemy.getTieredDisplayName(), fb, introDone);
            } else {
                int randomKey = Aggregates.randomInt(1, 35);
                String lookupKey = introKeysMap.get(randomKey);

                bossDialogue = createFOption((isDeckMissing ? isDeckMissingMsg : localizer.getMessage(lookupKey))
                                + (winStreakNote != null ? "\n\n" + winStreakNote : ""), // round 404
                        enemy.getTieredDisplayName(), fb, introDone);
            }
            matchOverlay = new LoadingOverlay(() -> FThreads.delayInEDT(300, () -> FThreads.invokeInEdtNowOrLater(() ->
                    bossDialogue.show())), false, true);
        } else if (enemyNotice) {
            matchOverlay = new LoadingOverlay(() -> FThreads.delayInEDT(300, showEnemyNotice), false, true);
        } else {
            matchOverlay = new LoadingOverlay(null);
        }
        for (final Player p : hostedMatch.getGame().getPlayers()) {
            if (p.getController() instanceof PlayerControllerHuman) {
                final PlayerControllerHuman humanController = (PlayerControllerHuman) p.getController();
                humanController.setGui(MatchController.instance);
                MatchController.instance.setOriginalGameController(p.getView(), humanController);
                MatchController.instance.openView(new TrackableCollection<>(p.getView()));
            }
        }
        super.enter();
        matchOverlay.show();
        if (resumedAfterPregen)
            Forge.clearTransitionScreen(true); // Forge.switchScene skipped this while we were generating
    }

    private static final String PLACEHOLDER_MAIN = "Wastes";
    private static final String PLACEHOLDER_COMMANDER = "Atogatog";
    private static final String PLACEHOLDER_ATTRACTION = "Coin-Operated Pony";
    private static final String PLACEHOLDER_CONTRAPTION = "Automatic Fidget Spinner";

    private static boolean allowsIllegalCommander(Array<EffectData> effects) {
        for (EffectData effect : effects) {
            if (effect.allowIllegalCommander)
                return true;
        }
        return false;
    }

    private static Deck withoutIllegalCommanders(Deck deck, DeckFormat format) {
        List<PaperCard> illegal = new ArrayList<>();
        for (PaperCard commander : deck.getCommanders()) {
            if (!format.isLegalCommander(commander.getRules()))
                illegal.add(commander);
        }
        if (illegal.isEmpty())
            return deck;
        //Edit a copy, because the deck can be one that is reused.
        Deck copy = new Deck(deck);
        copy.get(DeckSection.Commander).removeAllFlat(illegal);
        copy.getMain().add(illegal);
        return copy;
    }

    private void applyAdventureDeckRules(DeckFormat format, boolean allowIllegalCommander) {
        if(FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.DEV_MODE_ENABLED)
                && !FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.ENFORCE_DECK_LEGALITY))
            return;

        //Can't just keep the player from entering a battle if their deck is invalid. So instead we'll just edit their deck.
        CardPool mainSection = playerDeck.getMain(), attractions = playerDeck.get(DeckSection.Attractions), contraptions = playerDeck.get(DeckSection.Contraptions);

        if (eventData == null)
            removeCardsModifiersDisallow();

        if(format.hasCommander()) {
            applyAdventureCommandZoneRules(playerDeck, format, allowIllegalCommander);
        }

        removeExcessCopies(mainSection, format);
        removeExcessCopies(attractions, format);
        removeExcessCopies(contraptions, format);

        int mainSize = mainSection.countAll();

        int maxDeckSize = format == DeckFormat.Adventure ? Integer.MAX_VALUE : format.getMainRange().getMaximum();
        int minDeckSize = format == DeckFormat.Adventure ? Config.instance().getConfigData().minDeckSize : format.getMainRange().getMinimum();

        if(format.hasCommander() && playerDeck.has(DeckSection.Commander)) {
            //If they have a partner commander, it counts toward the 99.
            int commandExtras = Math.max(0, playerDeck.get(DeckSection.Commander).countAll() - 1);
            mainSize += commandExtras;
            maxDeckSize = applyCommanderSizeRule(playerDeck.getCommanders(), maxDeckSize);
        }
        if (eventData == null && Current.player().hasModifierRule(modifier -> modifier.noMaxDeckSize))
            maxDeckSize = Integer.MAX_VALUE;

        int excessCards = mainSize - maxDeckSize;
        if (excessCards > 0) {
            List<PaperCard> removals = Aggregates.random(mainSection.toFlatList(), excessCards);
            mainSection.removeAllFlat(removals);
        }

        int missingCards = minDeckSize - mainSize;
        if (missingCards > 0) { //Replace unknown cards for a Wastes.
            mainSection.add(PLACEHOLDER_MAIN, missingCards);
            // Round 983: initDuels swaps in a legal deck first, so this is the last resort (no deck is legal), an
            // event deck or the Deck Tester's pick.
            System.out.println("[TFR-DeckPad] " + missingCards + " placeholder " + PLACEHOLDER_MAIN + " added to \""
                    + playerDeckName + "\" (" + mainSize + " of " + minDeckSize + ")");
        }

        if(attractions != null && !attractions.isEmpty()) {
            int missingAttractions = 10 - attractions.countAll(); //TODO: These shouldn't be hard coded but DeckFormat's gonna need some reorganizing to fetch this dynamically
            if(missingAttractions > 0)
                attractions.add(PLACEHOLDER_ATTRACTION, missingAttractions);
        }
        if(contraptions != null && !contraptions.isEmpty()) {
            int missingContraptions = 15 - contraptions.countAll();
            if(missingContraptions > 0)
                contraptions.add(PLACEHOLDER_CONTRAPTION, missingContraptions);
        }
    }

    /** The rules after this replace a removed commander and fill the deck up to its minimum size. */
    private void removeCardsModifiersDisallow() {
        for (DeckSection section : List.of(DeckSection.Main, DeckSection.Commander)) {
            CardPool pool = playerDeck.get(section);
            if (pool != null)
                pool.retainIf(Current.player()::modifiersAllowCard);
        }
    }

    private static void removeExcessCopies(CardPool section, DeckFormat format) {
        if(section == null)
            return;
        Map<String, List<PaperCard>> removals = new HashMap<>();
        for(Map.Entry<PaperCard, Integer> e : section) {
            PaperCard card = e.getKey();
            String cardName = card.getCardName();
            if(removals.containsKey(cardName))
                continue; //Already processed.
            int amount = section.countByName(cardName);
            int limit = format.getMaxCardCopies(card);
            if(amount > limit) {
                removals.put(cardName, getItemsToRemove(section, cardName, amount - limit));
            }
        }
        for(List<PaperCard> list : removals.values())
            section.removeAllFlat(list);
    }

    private static List<PaperCard> getItemsToRemove(CardPool section, String cardName, int copies) {
        List<PaperCard> matchedList = new ArrayList<>();
        List<PaperCard> flatList = section.toFlatList();

        for (int i = 0; i < flatList.size(); i++) {
            PaperCard card = flatList.get(i);
            if (card != null && card.getCardName().equals(cardName)) {
                matchedList.add(card);
            }
        }

        Collections.shuffle(matchedList);
        if (matchedList.size() > copies) {
            return matchedList.subList(0, copies);
        }
        return matchedList;
    }

    //Applies DeckRule:Size:AdjustMax$ from any commander that has one (e.g. Whtz, the Bibliophile).
    private static int applyCommanderSizeRule(List<PaperCard> commanders, int maxDeckSize) {
        for(PaperCard commander : commanders) {
            for(DeckRule rule : DeckRule.parseAll(commander)) {
                if(!(rule instanceof DeckRuleSize) || !rule.isActiveFor(DeckSection.Commander))
                    continue;
                DeckRuleSize sizeRule = (DeckRuleSize) rule;
                if(sizeRule.removesMaxDeckSize())
                    maxDeckSize = Integer.MAX_VALUE;
                else if(maxDeckSize != Integer.MAX_VALUE)
                    maxDeckSize += sizeRule.getMaxDelta();
            }
        }
        return maxDeckSize;
    }

    private static void applyAdventureCommandZoneRules(Deck playerDeck, DeckFormat format, boolean allowIllegalCommander) {
        CardPool commandPool = playerDeck.getOrCreate(DeckSection.Commander);

        //1. Validate command section.
        List<PaperCard> removals = new ArrayList<>();
        List<PaperCard> commanders = playerDeck.getCommanders(); //ordered flat list
        boolean enforceLegality = !allowIllegalCommander && FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.ENFORCE_DECK_LEGALITY);
        if (enforceLegality && commanders.size() > 2) {
            removals.addAll(commanders.subList(2, commanders.size()));
            commanders = commanders.subList(0, 2);
        }
        if (!commanders.isEmpty()) {
            PaperCard mainCommander = commanders.get(0);
            if (!format.isAllowedCommander(mainCommander.getRules(), enforceLegality))
                removals.add(mainCommander);
            if (commanders.size() > 1) {
                PaperCard partnerCommander = commanders.get(1);
                if (removals.contains(mainCommander)) {
                    if (!format.isAllowedCommander(partnerCommander.getRules(), enforceLegality))
                        removals.add(partnerCommander); //Main is invalid but partner is valid.
                } else if (!format.isAllowedPartnership(playerDeck, mainCommander.getRules(), partnerCommander.getRules(), enforceLegality))
                    removals.add(partnerCommander); //Invalid partnership.
            }
        }
        commandPool.removeAllFlat(removals);
        CardPool mainPool = playerDeck.getMain();
        mainPool.add(removals); //Dump all the removed cards into the main pool.

        //2. If you're missing a commander, install a terrible one.
        if(commandPool.isEmpty()) {
            commandPool.add(PLACEHOLDER_COMMANDER, 1);
        }

        //3. Validate quantities across command zone and main section
        //In other words if it's your commander, make sure there isn't a copy in your main deck.
        for(Map.Entry<PaperCard, Integer> e : commandPool) {
            PaperCard card = e.getKey();
            int limit = format.getMaxCardCopies(card);
            int amountMain = mainPool.countByName(card);
            if(amountMain > 0) {
                int amountCommand = commandPool.countByName(card);
                int toRemove = Math.max(0, (amountMain + amountCommand) - limit);
                if(toRemove > 0) {
                    mainPool.removeAllFlat(getItemsToRemove(mainPool, card.getCardName(), toRemove));
                }
            }
        }

        //4. Filter for color identity.
        byte cmdCI = 0;
        int wildColors = 0; //For Prismatic Piper and friends.
        List<DeckRuleColorIdentity> ciRules = new ArrayList<>();
        for(PaperCard commander : playerDeck.getCommanders()) {
            cmdCI |= commander.getRules().getColorIdentity().getColor();
            wildColors += commander.getRules().getAddsWildCardColor() ? 1 : 0;
            for(DeckRule rule : DeckRule.parseAll(commander)) {
                if(rule instanceof DeckRuleColorIdentity && rule.isActiveFor(DeckSection.Commander))
                    ciRules.add((DeckRuleColorIdentity) rule);
            }
        }
        for(Map.Entry<PaperCard, Integer> e : mainPool) {
            PaperCard card = e.getKey();
            if(DeckFormat.allowsOffColorIdentity(ciRules, card.getRules())
                    || DeckFormat.approvesAdditionalColor(ciRules, card.getRules(), cmdCI))
                continue; //Exempted or covered by the commander's DeckRule:ColorIdentity.
            ColorSet missingColors = card.getRules().getColorIdentity().getMissingColors(cmdCI);
            if (missingColors.countColors() > 0) {
                if (missingColors.countColors() <= wildColors) {
                    wildColors -= missingColors.countColors();
                    cmdCI |= missingColors.getColor();
                } else {
                    mainPool.removeAll(card);
                }
            }
        }
    }

    @Override
    public FScreen getScreen() {
        return MatchController.getView();
    }

    @Override
    public boolean leave() {
        pregenToken++;
        pregenInFlight = false;
        pregenDecks = null;
        Adventure.getInstance().renderTransitionScreen = true;
        return super.leave();
    }

    /**
     * Round 719: the life an enemy starts a duel with - its life x the difficulty's enemyLifeFactor, the day/night
     * terrain (overworld roaming fights only), the early-week ramp (earlyWeekLife), Notoriety's extra life and Aura of
     * Fear / Challenger's Mark - moved out of enter() so the Alt info plates (TfrPlates) show the very number the duel
     * starts with. An Inn match still starts at its rules' life (enter() sets that). log: the [TFR-EnemyLife],
     * [TFR-DayNight], [TFR-EarlyLife] and [TFR-Ascend] lines, which only the duel writes - a plate asks every frame.
     */
    public static int enemyStartingLife(EnemyData data, EnemySprite sprite, boolean arena, boolean event, boolean guardFight,
                                        boolean aiSide, boolean log) {
        AdventurePlayer advPlayer = Current.player();
        int enemyStartingLife = Math.round((float) data.life * advPlayer.getDifficulty().enemyLifeFactor);
        int lifeBeforeTerrainModifier = enemyStartingLife;
        // Day/night terrain life modifier (user spec 2026-08-12): OVERWORLD roaming fights
        // only - events (Arena/Inn, eventData != null) use their own rules line below, and
        // town/dungeon interiors are excluded via isInMap(). The enemy sprite's own tile
        // decides the terrain; the whole nextEnemy chain fights on that same tile.
        if (!event && sprite != null && !MapStage.getInstance().isInMap() && Current.world() != null) {
            int tileSize = Current.world().getTileSize();
            enemyStartingLife = Current.world().applyDayNightTerrainLife(enemyStartingLife,
                    (int) sprite.getX() / tileSize, (int) sprite.getY() / tileSize, log);
        }
        enemyStartingLife = earlyWeekLife(enemyStartingLife, data, sprite, arena || event, aiSide, log); // round 383
        // Round 446 (the user: "+25% health" at 45 wins in a row, "+25% another" at 50): the notoriety bonus walls'
        // extra life - the same duels the walls go to (no event, no roaming guard), every rank.
        int notorietyLifePercent = !event && !guardFight ? advPlayer.notorietyBonusLifePercent() : 0;
        int lifeBeforeNotoriety = enemyStartingLife;
        if (notorietyLifePercent > 0)
            enemyStartingLife = Math.round(enemyStartingLife * (100 + notorietyLifePercent) / 100f);
        // Diagnostic logging standard (user request 2026-08-13) - unconditional (unlike
        // [TFR-DayNight] above, which only fires for the colored-terrain/day-night-enabled
        // subset of overworld fights), so difficulty-scaled starting life is verifiable for
        // EVERY fight, including neutral terrain, dungeons/towns, and Arena/Inn events.
        if (log)
            System.out.println("[TFR-EnemyLife] " + data.getName() + " rawLife=" + data.life
                    + " enemyLifeFactor=" + advPlayer.getDifficulty().enemyLifeFactor
                    + " -> difficultyScaled=" + lifeBeforeTerrainModifier
                    + (lifeBeforeNotoriety != lifeBeforeTerrainModifier ? " -> terrainAdjusted=" + lifeBeforeNotoriety : "")
                    + (notorietyLifePercent > 0 ? " -> notoriety +" + notorietyLifePercent + "%=" + enemyStartingLife : "")
                    + " (eventOverride=" + event + ")");
        // Round 596 (the user: "Aura of fear: 10% fewer hit points for enemies (cumulative 3 times)"): the player's own
        // duels - not an event (its rules set the life), not a roaming guard's fight - never under 1.
        float fear = !event && !guardFight ? forge.adventure.util.Ascendance.enemyLifeFactor() : 1f;
        // Round 604: Challenger's Mark raises it (x1.2) - the factor is not only ever below 1 now.
        if (fear != 1f) {
            int lifeBeforeFear = enemyStartingLife;
            enemyStartingLife = Math.max(1, Math.round(enemyStartingLife * fear));
            if (log)
                System.out.println("[TFR-Ascend] " + (fear < 1f ? "Aura of Fear: " : "Challenger's Mark: ") + data.getName()
                        + " starts at " + enemyStartingLife + " life, not " + lifeBeforeFear + " (x" + fear + ")");
        }
        // Round 726 follow-up (the user: "each time you re-load, the counter goes up, you add +1 life to enemies on Hard
        // and Insane"): +1 per reload after a lost duel (ReloadJab), flat, last - not an Inn match (its rules set the
        // life), not a roaming guard's fight. Round 732: capped at +10; round 796: +25 (ReloadJab.MAX_LIFE_BONUS).
        int reloadLife = !event && !guardFight ? forge.adventure.util.ReloadJab.enemyLifeBonus() : 0;
        if (reloadLife > 0) {
            enemyStartingLife += reloadLife;
            if (log)
                System.out.println("[TFR-ReloadJab] +" + reloadLife + " enemy life (Hard/Insane): " + data.getName()
                        + " starts at " + enemyStartingLife);
        }
        return enemyStartingLife;
    }

    /**
     * Round 383b (the user: "I feel like the new spawn from dungeons is going to make it a little harder to control the
     * monster level at the start of the game... week 1, enemy health is 50% normal, but not lower than 20 health
     * (unless they already have less). Week 2, 75%, but not less than 25"). Applied to the life the fight would start
     * with - after the difficulty factor and the day/night terrain - and never above it: life x factor, raised to the
     * floor, capped at the life it had. Every ordinary enemy, on the overworld and inside places. Not a boss, a legend
     * or roaming champion, an Arena or Inn fight, a territory mage (an attacker or the Capitol's challenger), the Wrath's
     * hunter (round 847), a duel
     * the AI fights for the player's side (a guard's), nor anything in New Game+. Settings earlyLifeWeek1/2Factor and
     * Floor; grep forge.log for [TFR-EarlyLife].
     */
    private static int earlyWeekLife(int life, EnemyData data, EnemySprite enemy, boolean arenaOrEvent, boolean aiControlsPlayerSide,
                                     boolean log) {
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        if (tuning == null || data == null || Current.world() == null)
            return life;
        int week = SpawnTierWeighting.currentWeek(Current.world());
        float factor;
        int floor;
        if (week == 1) {
            factor = tuning.earlyLifeWeek1Factor;
            floor = tuning.earlyLifeWeek1Floor;
        } else if (week == 2) {
            factor = tuning.earlyLifeWeek2Factor;
            floor = tuning.earlyLifeWeek2Floor;
        } else {
            return life;
        }
        if (factor >= 1f)
            return life;
        String exempt = null;
        if (data.boss)
            exempt = "a boss";
        else if (forge.adventure.util.LegendSpawns.isMember(data))
            exempt = "a legend";
        else if (arenaOrEvent)
            exempt = "an Arena or Inn fight";
        else if (enemy != null && enemy.territoryColor != null)
            exempt = "a territory mage";
        else if (enemy != null && enemy.wrathHunter) // round 847 (Fable review P3-1): a castle's mage, like the war mages
            exempt = "the Wrath's hunter";
        else if (aiControlsPlayerSide)
            exempt = "the AI's fight";
        else if (Current.player().getCharacterFlag("newGamePlus") > 0)
            exempt = "New Game+";
        if (exempt != null) {
            if (log)
                System.out.println("[TFR-EarlyLife] " + data.getName() + " week " + week + ": " + life + " kept (" + exempt + ")");
            return life;
        }
        int ramped = Math.min(life, Math.max(floor, Math.round(life * factor)));
        if (log)
            System.out.println("[TFR-EarlyLife] " + data.getName() + " week " + week + ": " + life + " -> " + ramped
                    + " (x" + factor + ", floor " + floor + ")");
        return ramped;
    }

    public void initDuels(PlayerSprite playerSprite, EnemySprite enemySprite) {
        initDuels(playerSprite, enemySprite, false, null);
    }

    public void initDuels(PlayerSprite playerSprite, EnemySprite enemySprite, boolean isArena, AdventureEventData eventData) {
        initDuels(playerSprite, enemySprite, isArena, eventData, false);
    }

    /** Deck Tester "Simulated" mode (user spec, 2026-08-13): aiControlsPlayerSide lets the
     *  "player" seat itself be AI-piloted too, for a fully-simulated AI-vs-AI match between two
     *  of the player's own decks (as opposed to the existing mode where the player pilots one
     *  side). See enter()'s own playerObject construction for the one line this actually changes -
     *  everything else (avatar wiring, life/shard totals, win/lose flow via MatchController/
     *  AdventureWinLose) already works unmodified for an AI-controlled seat, since Forge's core
     *  HostedMatch already supports a fully-AI (humanCount==0) match as a normal spectated game. */
    public void initDuels(PlayerSprite playerSprite, EnemySprite enemySprite, boolean isArena, AdventureEventData eventData, boolean aiControlsPlayerSide) {
        this.player = playerSprite;
        this.enemy = enemySprite;
        //Discard the previous opponent's cached portrait before the next duel.
        enemyAvatar.clear();
        this.isArena = isArena;
        this.eventData = eventData;
        this.aiControlsPlayerSide = aiControlsPlayerSide;
        // Round 726: a new duel - the last loss stands. Round 934 (Fable P3-17): the player's own duels only. A watched guard
        // fight or a Deck Tester game cleared the pending loss and banked it honest, so a reload after it was free.
        if (!aiControlsPlayerSide && (enemySprite == null || enemySprite.getData() == null
                || enemySprite.getData().fixedDeck == null))
            forge.adventure.util.ReloadJab.onDuelStarted();
        this.guardDeck = null;       // round 145 - never carry a guard's loadout into another duel
        this.guardStartingLife = 0;
        this.guardEffects = null;    // round 163
        //Each caller sets the layers of its own place after this call.
        setEffectLayers(null, null, false);
        if (eventData != null && eventData.eventRules == null)
            eventData.eventRules = new AdventureEventData.AdventureEventRules(AdventureEventController.EventFormat.Constructed);
        if (eventData != null && eventData.registeredDeck != null) {
            this.playerDeck = (Deck) eventData.registeredDeck.copyTo("EventDeckCopy");
            this.playerDeckName = eventData.registeredDeck.getName();
        } else {
            Deck source = Current.player().getSelectedDeck();
            // Round 983 (logs-1106b P2-1): a player left the deck list on an empty slot, walked into a duel with 40
            // placeholder Wastes and conceded - and the ante took a Wastes. A deck under the minimum now sits out:
            // the last legal deck plays instead. Not the Deck Tester (its pick is deliberate) and not a watched
            // fight (the AI's seat; a guard's own deck replaces this in useGuardLoadout).
            boolean ownDuel = !aiControlsPlayerSide && (enemySprite == null || enemySprite.getData() == null
                    || enemySprite.getData().fixedDeck == null);
            if (ownDuel && !Current.player().isDuelLegal(source)) {
                Deck fallback = Current.player().duelFallbackDeck();
                int size = Current.player().duelDeckSize(source), min = Current.player().duelMinDeckSize();
                System.out.println("[TFR-DeckFallback] \"" + source.getName() + "\" (slot "
                        + (Current.player().getSelectedDeckIndex() + 1) + ") has " + size + " of " + min + " cards - "
                        + (fallback == null ? "no legal deck to use instead, it gets padded"
                        : "fighting with \"" + fallback.getName() + "\" instead"));
                if (fallback != null) {
                    GameHUD.getInstance().addNotification("\"" + source.getName() + "\" has " + size + " of " + min
                            + " cards, so you fought with \"" + fallback.getName() + "\".");
                    source = fallback;
                }
            } else if (ownDuel) {
                Current.player().noteLegalDuelDeck(source);
            }
            this.playerDeck = (Deck) source.copyTo("PlayerDeckCopy");
            this.playerDeckName = source.getName();
        }
        // Round 160 (code review): round 145 moved these three lines into useGuardLoadout(), which
        // only a guard duel calls - so ordinary duels stopped recomputing chaosBattle and the flag
        // stuck at whatever the previous fight left it. Back where v1.08 had them.
        this.chaosBattle = this.enemy.getData().copyPlayerDeck && Current.player().isFantasyMode();
        this.AIExtras.clear();
        this.playerExtras.clear();
        this.notoriousRank = -1;
    }

    /** Round 717: the highest rank (0 Apprentice .. 3 Archmage) of a seat that started this duel with every Wall and
     *  token notoriety and the win ratio can give (TfrAchievements.fullyArmed), or -1 - for Notorious. */
    private int notoriousRank = -1;

    /**
     * Round 145 (MOD_SCOPE #116): stage the next duel as a roaming guard's fight. Call immediately
     * AFTER initDuels() - initDuels clears these, which is what keeps a guard's loadout from
     * leaking into the player's own next duel.
     */
    public void useGuardLoadout(Deck deck, int startingLife, Array<EffectData> effects) {
        this.guardDeck = deck == null ? null : (Deck) deck.copyTo("GuardDeckCopy");
        this.guardStartingLife = Math.max(1, startingLife);
        this.guardEffects = effects; // round 163: the guard's equipment (MOD_SCOPE #118)
        if (this.guardDeck != null) {
            this.playerDeck = this.guardDeck;
            this.playerDeckName = deck.getName();
        }
        this.chaosBattle = this.enemy.getData().copyPlayerDeck && Current.player().isFantasyMode();
        this.AIExtras.clear();
        this.playerExtras.clear();
    }

    /**
     * Decide the opponent's AI profile. An enemy that names a profile in its data gets that one. Otherwise bosses
     * (and the minions that fight next to them) always use the hardest profile, whatever the player has chosen for
     * regular games, and everybody else follows the user's AI setting.
     */
    private String selectAI(String ai, boolean boss) {
        String AI = ""; //Use user settings if it's null.
        if (ai != null) {
            AI = switch (ai.toLowerCase()) { //We use this way to ensure capitalization is exact.
                //We don't want misspellings here.
                case "default" -> "Default";
                case "reckless" -> "Reckless";
                case "cautious" -> "Cautious";
                case "experimental" -> "Experimental";
                case "hard" -> "Hard";
                case "hardest" -> "Hardest";
                default -> ""; //User settings.
            };
        }
        if (AI.isEmpty() && boss && !Config.instance().getConfigData().bossAiFollowsSetting) {
            AI = "Hardest";
        }
        return AI;
    }

    /**
     * Round 290: the boss dialogs' portrait. Since the 09.22 merge it is ONE shared image - upstream's
     * allocation refactor - and an FBufferedImage renders its frame buffer the first time it is drawn and
     * then keeps it. Nothing ever cleared it, so every boss dialog after the first in a session showed the
     * FIRST boss's portrait. clear() drops the cached render (disposing it on the EDT) and the next draw
     * re-renders from the current duel's avatar, FSkin avatar key 90001, which the duel set up before any
     * of these dialogs is built. Round 289 removed the dispose() calls that would have blanked it instead.
     */
    private FBufferedImage getFBEnemyAvatar() {
        enemyAvatar.clear(); // Force a redraw of cached profile image
        return enemyAvatar;
    }
}
