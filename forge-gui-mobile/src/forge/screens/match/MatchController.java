package forge.screens.match;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Collectors;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.utils.Timer;
import com.google.common.collect.Lists;
import com.google.common.collect.Maps;
import forge.screens.match.views.VAffectedCardsDialog;
import forge.animation.FlipOntoBattlefieldAnimation;
import forge.game.ability.effects.FlipOntoBattlefieldEffect;
import forge.screens.LoadingOverlay;
import forge.toolbox.FOverlay;
import org.apache.commons.lang3.StringUtils;

import forge.adventure.data.TuningData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.scene.DuelScene;
import forge.adventure.util.Config;
import forge.adventure.util.EconomyBuildings;
import forge.game.GameState;
import forge.deck.Deck;
import forge.game.player.Player;
import forge.game.player.PlayerController.FullControlFlag;
import forge.util.collect.FCollection;
import forge.Forge;
import forge.Graphics;
import forge.GuiMobile;
import forge.LobbyPlayer;
import forge.gamemodes.net.client.FGameClient;
import forge.screens.online.OnlineLobbyScreen;
import forge.assets.FImage;
import forge.assets.FSkin;
import forge.assets.FSkinImage;
import forge.assets.FTextureRegionImage;
import forge.assets.ImageCache;
import forge.card.CardAvatarImage;
import forge.card.CardSleeveImage;
import forge.card.CardZoom;
import forge.card.GameEntityPicker;
import forge.deck.CardPool;
import forge.deck.FSideboardDialog;
import forge.game.GameEntityView;
import forge.game.card.CardView;
import forge.game.phase.PhaseType;
import forge.game.player.DelayedReveal;
import forge.game.player.IHasIcon;
import forge.game.player.PlayerView;
import forge.game.spellability.SpellAbilityView;
import forge.game.zone.ZoneType;
import forge.gamemodes.match.DrawOfferMessage;
import forge.gamemodes.match.Selection;
import forge.gamemodes.match.YieldMarker;
import forge.gamemodes.net.NetworkGuiGame;
import forge.gamemodes.match.HostedMatch;
import forge.interfaces.IGameController;
import forge.interfaces.IMacroSystem;
import forge.gui.FThreads;
import forge.gui.GuiBase;
import forge.gui.util.SGuiChoose;
import forge.gui.util.SOptionPane;
import forge.item.PaperCard;
import forge.localinstance.properties.ForgePreferences;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.localinstance.skin.FSkinProp;
import forge.menu.FCheckBoxMenuItem;
import forge.menu.FMenuItem;
import forge.menu.FPopupMenu;
import forge.model.FModel;
import forge.player.PlayerZoneUpdate;
import forge.player.PlayerZoneUpdates;
import forge.screens.match.views.VAssignCombatDamage;
import forge.screens.match.views.VCardDisplayArea;
import forge.screens.match.views.VAssignGenericAmount;
import forge.screens.match.views.VDrawOfferDialog;
import forge.screens.match.views.VPhaseIndicator;
import forge.screens.match.views.VPlayerPanel;
import forge.screens.match.views.VPlayerPanel.InfoTab;
import forge.screens.match.views.VPrompt;
import forge.screens.match.winlose.ViewWinLose;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.toolbox.FButton;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FOptionPane;
import forge.trackable.TrackableCollection;
import forge.util.FSerializableFunction;
import forge.util.ITriggerEvent;
import forge.util.WaitCallback;
import forge.util.collect.FCollectionView;

public class MatchController extends NetworkGuiGame {
    private MatchController() { }
    static {
        // the mobile board knows where the cards are, so it can handle 3-4 card corner hits
        FlipOntoBattlefieldEffect.boardDecidesHits = true;
    }
    public static final MatchController instance = new MatchController();

    private static HostedMatch hostedMatch;
    private static MatchScreen view;
    private static GameState phaseGameState;
    private static boolean introShowing;      // EDT only

    private final Map<PlayerView, InfoTab> zonesToRestore = Maps.newHashMap();
    private Map<PlayerView, Object> selectionZonesBackup;
    private final List<CardView> revealedCards = new ArrayList<>(); // GL thread only, newest first
    // a panel with no tab selected backs up as this, so a restore can tell it from an entry openZones never touched
    private static final Object NO_TAB = new Object();

    public static MatchScreen getView() {
        return view;
    }

    public List<CardView> getRevealedCards() {
        return revealedCards;
    }

    @Override
    public void showRevealedCards(final Iterable<CardView> cards) {
        final List<CardView> revealed = Lists.newArrayList(cards);
        FThreads.invokeInEdtNowOrLater(() -> revealedCards.addAll(0, revealed));
    }

    @Override
    protected void updateCurrentPlayer(final PlayerView player) {
        FThreads.invokeInEdtNowOrLater(() -> {
            for (final PlayerView other : getLocalPlayers()) {
                if (!other.equals(player)) {
                    updatePromptForAwait(other);
                }
            }
        });
    }

    private VDrawOfferDialog drawOfferDialog;

    @Override
    public void updateDrawOffer(final DrawOfferMessage.Status update) {
        FThreads.invokeInEdtNowOrLater(() -> {
            if (update.result() != null) {
                if (drawOfferDialog == null) { drawOfferDialog = new VDrawOfferDialog(); }
                drawOfferDialog.showResult(update);
                drawOfferDialog = null;
                return;
            }
            PlayerView localTarget = null;
            for (final PlayerView lp : getLocalPlayers()) {
                if (update.isPending(lp)) {
                    localTarget = lp;
                    break;
                }
            }
            if (localTarget != null) {
                // a local player still owes a vote — always (re)present it, even if previously hidden
                if (drawOfferDialog == null) {
                    drawOfferDialog = new VDrawOfferDialog();
                }
                drawOfferDialog.refresh(update, localTarget);
            } else {
                // only watchers locally — show the read-only tally but respect dismissal
                if (drawOfferDialog == null) {
                    drawOfferDialog = new VDrawOfferDialog();
                } else if (!drawOfferDialog.isVisible()) {
                    return;
                }
                drawOfferDialog.refresh(update, null);
            }
        });
    }

    public static Deck getPlayerDeck(final PlayerView playerView) {
        try {
            for (Player p : instance.getGameView().getGame().getPlayers()) {
                if (p.getView() == playerView) {
                    return p.getRegisteredPlayer().getDeck();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    public static FImage getPlayerAvatar(final PlayerView p) {
        final String lp = p.getLobbyPlayerName();
        FImage avatar = Forge.getAssets().avatarImages().get(lp);
        if (avatar == null) {
            if (StringUtils.isEmpty(p.getAvatarCardImageKey())) {
                avatar = new FTextureRegionImage(FSkin.getAvatars().get(p.getAvatarIndex()));
            } else { //handle lobby players with art from cards
                avatar = new CardAvatarImage(p.getAvatarCardImageKey());
            }
        }
        return avatar;
    }

    public static FImage getPlayerSleeve(final PlayerView p) {
        if (p == null)
            return FSkinImage.UNKNOWN;
        final String artKey = p.getSleeveArtKey();
        if (!StringUtils.isEmpty(artKey)) {
            return new CardSleeveImage(artKey, p.getSleeveArtOffset()); // card-art sleeve: cover-cropped to the sleeve aspect
        }
        return new FTextureRegionImage(FSkin.getSleeves().get(p.getSleeveIndex()));
    }

    @Override
    public void refreshCardDetails(final Iterable<CardView> cards) {
        for (final VPlayerPanel pnl : view.getPlayerPanels().values()) {
            //ensure cards appear in the correct row of the field
            pnl.getField().update(true);
            //ensure flashback zone has updated info ie Snapcaster Mage, etc..
            pnl.updateZone(ZoneType.Flashback);
        }
    }

    @Override
    public void refreshField() {
        if(!GuiBase.isNetPlay(this))
            return;
        refreshCardDetails(null);
    }

    public boolean hotSeatMode() {
        return FModel.getPreferences().getPrefBoolean(FPref.MATCH_HOT_SEAT_MODE);
    }

    @Override
    public void openView(final TrackableCollection<PlayerView> myPlayers) {
        final boolean noHumans = !hasLocalPlayers();

        FCollectionView<PlayerView> players = getGameView().getPlayers();
        if (players.size() == 2 && myPlayers != null && myPlayers.size() == 1 && myPlayers.get(0).equals(players.get(1))) {
            players = new FCollection<>(new PlayerView[]{players.get(1), players.get(0)});
        }
        final List<VPlayerPanel> playerPanels = new ArrayList<>();
        boolean init = false;
        for (final PlayerView p : players) {
            final boolean isLocal = isLocalPlayer(p);
            final VPlayerPanel playerPanel = new VPlayerPanel(p, isLocal || noHumans, players.size());
            if (isLocal && !init) {
                playerPanels.add(0, playerPanel); //ensure local player always first among player panels
                playerPanel.setBottomPlayer(true);
                init = true;
            }
            else {
                playerPanels.add(playerPanel);
                if (playerPanel.equals(playerPanels.get(0)))
                    playerPanel.setBottomPlayer(true);
            }
        }
        view = new MatchScreen(playerPanels);
        DiceOverlay.getInstance().attach(getGameView().getGame()); // mobile-only dice animations
        if(GuiBase.isNetPlay(this))
            view.resetFields();
        selectionZonesBackup = null;
        revealedCards.clear();
        setSelection(Selection.NONE);  //fix uncleared selection

        if (noHumans) {
            //add special object that pauses game if screen touched
            view.add(new FDisplayObject() {
                @Override
                public void draw(final Graphics g) {
                    //don't draw anything
                }

                @Override
                public void buildTouchListeners(final float screenX, final float screenY, final List<FDisplayObject> listeners) {
                    if (screenY < view.getHeight() - VPrompt.HEIGHT) {
                        hostedMatch.pause();
                    }
                }
            });
        }

        actuateMatchPreferences();
        //reset daytime every match
        updateDayTime(null);
        Forge.openScreen(view);
    }

    public void showPromptMessageNoCancel(final PlayerView player, final String message) {
        view.getPrompt(player).setMessage(message);
    }

    @Override
    public void showPromptMessage(final PlayerView player, final String message, final CardView card) {
        cancelAwaitNextInput();
        view.getPrompt(player).setMessage(message, card);
    }

    @Override
    public void updateButtons(final PlayerView owner, final String label1, final String label2, final boolean enable1, final boolean enable2, final boolean focus1) {
        updateButtons(owner, label1, label2, enable1, enable2, focus1, false);
    }

    @Override
    public void updateButtons(final PlayerView owner, final String label1, final String label2, final boolean enable1, final boolean enable2, final boolean focus1, final boolean undoAvailable) {
        final VPrompt prompt = view.getPrompt(owner);
        final FButton btn1 = prompt.getBtnOk(), btn2 = prompt.getBtnCancel();
        prompt.setUndoAvailable(undoAvailable);
        // during playback OK pauses or steps it and Cancel stops it, whatever the prompt is
        final IMacroSystem macros = getGameController() == null ? null : getGameController().macros();
        if (macros != null && macros.isReplaying()) {
            btn1.setText(Forge.getLocalizer().getMessage(macros.isPaused() ? "lblMacroNextStepButton" : "lblMacroPause"));
            btn2.setText(Forge.getLocalizer().getMessage("lblCancel"));
            btn1.setEnabled(true);
            btn2.setEnabled(true);
            return;
        }
        btn1.setText(label1);
        btn2.setText(label2);
        btn1.setEnabled(enable1);
        btn2.setEnabled(enable2);
    }

    public static void setIntroShowing(final boolean showing) {
        introShowing = showing;
    }

    private static boolean coinBlocked() {
        return introShowing
                || Forge.getTransitionScreen() != null                 // match-entry transition still running
                || FOverlay.getTopOverlay() instanceof LoadingOverlay; // loading overlay still up
    }

    /** EDT only. Re-checks every 0.2s, then gives up after. */
    private static void runCoinWhenClear(final Runnable show, final int tries) {
        if (!coinBlocked() || tries <= 0) {
            show.run();
            return;
        }
        Timer.schedule(new Timer.Task() {
            @Override public void run() {
                FThreads.invokeInEdtLater(() -> runCoinWhenClear(show, tries - 1));
            }
        }, 0.2f);
    }

    @Override
    public void showCoinFlip(final boolean heads, final String caption, final boolean waitForTap) {
        if (FThreads.isGuiThread()) {
            return;
        }
        // Round 464 (The Forsaken Realms; the user: "have it start without a tap"): in the Adventure the opening toss
        // closes on its own after the flip and its result, like a card's coin flip - a run has hundreds of duels, and
        // each one stood waiting for a tap. A tap still skips it.
        final boolean tapToClose = waitForTap && !Forge.isMobileAdventureMode;
        final CountDownLatch latch = new CountDownLatch(1);
        FThreads.invokeInEdtLater(() -> runCoinWhenClear(() -> {
            try {
                new CoinFlipOverlay(heads, caption, tapToClose, latch::countDown).show();
                SoundSystem.instance.play(SoundEffectType.FlipCoin, SoundEffectType.FlipCoin.isSynced()); // upstream #13291
            } catch (RuntimeException e) {
                latch.countDown();
            }
        }, 300));
        try {
            latch.await();   // block the game thread until the overlay is dismissed
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void showFlipOntoBattlefield(CardView flipped, CardView target, List<CardView> hit, List<CardView> battlefield, int timesFlipped) {
        if (!FModel.getPreferences().getPrefBoolean(FPref.UI_ANIMATED_CARD_TAPUNTAP)) {
            return;
        }
        final CountDownLatch done = new CountDownLatch(1);
        Gdx.app.postRunnable(() -> new FlipOntoBattlefieldAnimation(flipped, target, hit, battlefield, timesFlipped, done::countDown).start());
        try {
            done.await(6, java.util.concurrent.TimeUnit.SECONDS);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void endFlipOntoBattlefield(CardView flipped) {
        FlipOntoBattlefieldAnimation.markResolved(flipped);
    }

    @Override
    public void flashIncorrectAction() {
        //SDisplayUtil.remind(VPrompt.SINGLETON_INSTANCE); //TODO
    }
    @Override
    public void alertUser() {
        //TODO
    }

    private List<PlayerView> lastPlayers = new ArrayList<>();
    @Override
    public void updatePhase(boolean saveState) {
        final PhaseType ph = getGameView().getPhase();
        if (ph != null) {
            // a team that shares its turns shows the phase on each of its players
            final List<PlayerView> takingTurn = getGameView().getPlayers().stream().filter(p -> p.sharesTeamWith(getGameView().getPlayerTurn())).collect(Collectors.toList());
            if (ph.isBefore(PhaseType.END_OF_TURN))
                lastPlayers = takingTurn;
            //reset phase labels
            view.resetAllPhaseButtons();
            for (final PlayerView p : PhaseType.CLEANUP.equals(ph) && !lastPlayers.isEmpty() ? lastPlayers : takingTurn) {
                //set phaselabel
                final VPhaseIndicator.PhaseLabel phaseLabel = view.getPlayerPanel(p).getPhaseIndicator().getLabel(ph);
                if (phaseLabel != null)
                    phaseLabel.setActive(true);
            }
        }

        if (ph != null && saveState && ph.isMain()) {
            phaseGameState = new GameState();
            try {
                phaseGameState.initFromGame(getGameView().getGame());
            } catch (Exception e) {
            }
        }
    }

    public void showWinlose() {
        if (view.getViewWinLose() != null)
            view.getViewWinLose().setVisible(true);
    }

    @Override
    public void updateTurn(final PlayerView player) {
        // TFR round 995 (logs-1109b P2-1): runs on the GL thread once a turn (FControlGameEventHandler.processEvents);
        // a duplicate or null left in libGDX's glyph run pool by an off-thread layout breaks text until it is cleared
        forge.util.GlyphPoolGuard.heal("turn start");
    }

    @Override
    public void updatePlayerControl() {
        //show/hide hand for top player based on whether the opponent is controlled
        if (getLocalPlayerCount() == 1) {
            final PlayerView player = view.getTopPlayerPanel().getPlayer();
            if (player.getMindSlaveMaster() != null) {
                view.getTopPlayerPanel().setSelectedZone(ZoneType.Hand);
            } else {
                view.getTopPlayerPanel().setSelectedTab(null);
            }
        }
    }

    @Override
    public void finishGame() {
        if (Forge.isMobileAdventureMode) {
            if (Config.instance().getSettingData().disableWinLose) {
                MatchController.writeMatchPreferences();
                // TFR round 932 (Fable P2-5): a drawn game ends the duel as a draw (round 708's rule, which only
                // AdventureWinLose applied); isMatchOver() counts wins, so the draw was replayed.
                if (getGameView().isMatchOver() || DuelScene.instance().isLastGameDrawn()){
                    Forge.setCursor(null, "0");
                    DuelScene.instance().GameEnd();
                    if (!DuelScene.instance().hasCallbackExit())
                        DuelScene.instance().exitDuelScene();

                    return;
                }
                else{
                    try { MatchController.getHostedMatch().continueMatch();
                    } catch (NullPointerException e) {}
                    return;
                }
            }
        }
        if (hasLocalPlayers() || getGameView().isMatchOver()) {
            view.setViewWinLose(new ViewWinLose(getGameView()));
            view.getViewWinLose().setVisible(true);
        }
    }

    @Override
    public boolean canPickStackTargets() {
        return true; // stack entries are tapped in the stack view (VStack)
    }

    @Override
    public void onSnapshotRestored() {
        VCardDisplayArea.CardAreaPanel.resetForUndo();
    }

    @Override
    public void updateStack() {
        view.getStack().update();
    }

    @Override
    public void setPanelSelection(final CardView c) {
        //GuiUtils.setPanelSelection(c); //TODO
    }

    @Override
    public SpellAbilityView getAbilityToPlay(final CardView hostCard, final List<SpellAbilityView> abilities, final ITriggerEvent triggerEvent) {
        if (abilities.isEmpty()) {
            return null;
        }
        if (abilities.size() == 1) {
            return abilities.get(0);
        }
        return SGuiChoose.oneOrNone(Forge.getLocalizer().getMessage("lblChooseAbilityToPlay"), abilities);
    }

    @Override
    public void showCombat() {
    }

    // TFR round 1004 (logs-1110 P2-3): InputPayMana calls show/hide on the game thread, and setSelectedTab re-lays out
    // the whole match screen, measuring text through libGDX's unsynchronized glyph pool while the GL thread draws (the
    // End Turn smear, logs-1109b P2-1). Both bodies run on the GL thread, and zonesToRestore is touched there only.
    // Both always post (never "now"): hide often comes from the GL thread (InputSyncronizedBase.stop after a click), and
    // running it at once could put it ahead of a show the game thread had just queued. One queue keeps show before hide.
    @Override
    public void showManaPool(final PlayerView player) {
        FThreads.invokeInEdtLater(() -> {
            final VPlayerPanel playerPanel = view == null ? null : view.getPlayerPanel(player);
            if (playerPanel == null) {
                return; // the match screen changed before this ran
            }
            final InfoTab selectedTab = playerPanel.getSelectedTab(), manaPoolTab = playerPanel.getManaPoolTab();
            if (!manaPoolTab.equals(selectedTab)) {
                //if mana pool was selected previously, we don't need to switch back to anything
                zonesToRestore.put(player, selectedTab);
            }
            playerPanel.setSelectedTab(manaPoolTab);
        });
    }

    @Override
    public void hideManaPool(final PlayerView player) {
        FThreads.invokeInEdtLater(() -> {
            final VPlayerPanel playerPanel = view == null ? null : view.getPlayerPanel(player);
            if (playerPanel == null) {
                zonesToRestore.remove(player);
                return; // the match screen changed before this ran
            }
            // value may be null so explicit containsKey call is necessary
            final boolean doRestore = zonesToRestore.containsKey(player);
            final InfoTab zoneToRestore = zonesToRestore.remove(player);
            if (!playerPanel.getManaPoolTab().equals(playerPanel.getSelectedTab()) || !doRestore) {
                return; //if player switched away from mana pool already, don't change anything
            }

            playerPanel.setSelectedTab(zoneToRestore);
        });
    }

    @Override
    public void openZones(PlayerView controller, final Collection<ZoneType> zones, final Map<PlayerView, Object> playersWithTargetables) {
        if (zones.size() == 1) {
            final ZoneType zoneType = zones.iterator().next();
            switch (zoneType) {
                case Battlefield:
                case Command:
                    playersWithTargetables.clear(); //clear since no zones need to be restored
                default:
                    //open zone tab for given zone if needed
                    for (final PlayerView player : playersWithTargetables.keySet()) {
                        final VPlayerPanel playerPanel = view.getPlayerPanel(player);
                        final InfoTab previous = playerPanel.getSelectedTab();
                        playersWithTargetables.put(player, previous == null ? NO_TAB : previous); //backup selected tab before changing it
                        playerPanel.setSelectedZone(zoneType);
                    }
            }
        }
    }

    /** Restores the tabs openZones backed up into the caller's own map, leaving entries it never touched alone. */
    public void restoreOldZones(final Map<PlayerView, Object> backup) {
        for (final Map.Entry<PlayerView, Object> e : backup.entrySet()) {
            if (e.getKey() == null || e.getKey().getHasLost()) {
                continue;
            }
            final Object previous = e.getValue();
            if (previous == NO_TAB) {
                view.getPlayerPanel(e.getKey()).setSelectedTab(null);
            } else if (previous instanceof InfoTab tab) {
                view.getPlayerPanel(e.getKey()).setSelectedTab(tab);
            }
        }
    }

    @Override
    public Map<CardView, Integer> assignCombatDamage(final CardView attacker, final List<CardView> blockers, final int damage, final GameEntityView defender, final boolean overrideOrder, final boolean maySkip) {
        return new WaitCallback<Map<CardView, Integer>>() {
            @Override
            public void run() {
                final VAssignCombatDamage v = new VAssignCombatDamage(attacker, blockers, damage, defender, overrideOrder, maySkip, this);
                v.show();
            }
        }.invokeAndWait();
    }

    @Override
    public Map<Object, Integer> assignGenericAmount(final CardView effectSource, final Map<Object, Integer> targets,
            final int amount, final boolean atLeastOne, final String amountLabel) {
        return new WaitCallback<Map<Object, Integer>>() {
            @Override
            public void run() {
                final VAssignGenericAmount v = new VAssignGenericAmount(effectSource, targets, amount, atLeastOne, amountLabel, this);
                v.show();
            }
        }.invokeAndWait();
    }

    @Override
    public void updateManaPool(final Iterable<PlayerView> manaPoolUpdate) {
        for (final PlayerView p : manaPoolUpdate) {
            view.getPlayerPanel(p).updateManaPool();
        }
    }

    @Override
    public void updateLives(final Iterable<PlayerView> livesUpdate) {
        for (final PlayerView p : livesUpdate) {
            view.getPlayerPanel(p).updateLife();
        }
    }

    @Override
    public void updateShards(final Iterable<PlayerView> livesUpdate) {
        for (final PlayerView p : livesUpdate) {
            view.getPlayerPanel(p).updateShards();
        }
    }

    @Override
    public void updateZones(final Iterable<PlayerZoneUpdate> zonesToUpdate) {
        view.updateZones(zonesToUpdate);
    }

    @Override
    public void updateCards(final Iterable<CardView> cards) {
        for (final CardView card : cards) {
            view.updateSingleCard(card);
        }
    }

    @Override
    public void setSelection(final Selection selection) {
        final Selection prev = getSelection();
        super.setSelection(selection);
        final boolean stackOffered = selection.offersStackItems() && !prev.offersStackItems();
        FThreads.invokeInEdtLater(() -> {
            if (stackOffered && !view.getStack().isVisible()) { // stack items are picked in the stack view, so bring it up
                view.getStack().show();
            }
            if (selection.offersStackItems()) {
                view.getStack().update();
            }
            Gdx.graphics.requestRendering();
        });
        if (prev.cards().equals(selection.cards())) {
            if (!prev.actionable().equals(selection.actionable())) {
                FThreads.invokeInEdtNowOrLater(() -> {
                    for (final PlayerView p : getGameView().getPlayers()) {
                        updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                        updateCardsNetSafe(p.getCards(ZoneType.Hand));
                    }
                });
            }
            return;
        }
        if (selection.cards().isEmpty()) {
            clearSelectableCards();
            return;
        }
        final PlayerZoneUpdates zones = selection.max() > 0 ? getZonesHolding(selection.cards()) : new PlayerZoneUpdates();
        // update zones on tabletop and floating zones - non-selectable cards may be rendered differently
        FThreads.invokeInEdtNowOrLater(() -> {
            for (final PlayerView p : getGameView().getPlayers()) {
                updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                updateCardsNetSafe(p.getCards(ZoneType.Hand));
            }
            final Set<ZoneType> zoneTypes = EnumSet.noneOf(ZoneType.class);
            final Map<PlayerView, Object> players = Maps.newHashMap();
            for (final PlayerZoneUpdate update : zones) {
                for (final ZoneType zone : update.getZones()) {
                    // Command has no tab to switch to, and letting it reach openZones would empty this backup
                    if (zone == ZoneType.Command) {
                        continue;
                    }
                    zoneTypes.add(zone);
                    players.put(update.getPlayer(), null);
                }
            }
            if (zoneTypes.isEmpty()) {
                return;
            }
            updateZones(zones);
            openZones(getCurrentPlayer(), zoneTypes, players);
            // the selectable cards can change while one prompt is open; the first backup is the one to keep
            if (selectionZonesBackup == null) {
                selectionZonesBackup = players;
            }
        });
    }

    private void clearSelectableCards() {
        // update zones on tabletop and floating zones - non-selectable cards may be rendered differently
        FThreads.invokeInEdtNowOrLater(() -> {
            for (final PlayerView p : getGameView().getPlayers()) {
                updateCardsNetSafe(p.getCards(ZoneType.Battlefield));
                updateCardsNetSafe(p.getCards(ZoneType.Hand));
            }
            if (selectionZonesBackup != null) {
                restoreOldZones(selectionZonesBackup);
                selectionZonesBackup = null;
            }
        });
    }

    @Override
    public void afterGameEnd() {
        super.afterGameEnd();
        // TFR round 304: between the games of an adventure match that no local seat plays (the agent bridge's
        // auto-battle; a watched guard fight or the Deck Tester's AI-vs-AI mode would be the same, but both are
        // best-of-1), HostedMatch starts the next game by itself and calls this for its spectator first. back()
        // would close the only match screen, and in adventure mode no screen means "return to the last scene"
        // (Forge.setCurrentScreen(null) -> switchToLast()): the DuelScene was popped while the match played on, the
        // real end popped once more - to the title screen - and setWinner() never ran, so the win paid nothing.
        // Keep the screen: the next game's openView() opens on top of it and DuelScene's exit clears the stack.
        // A human seat keeps the stock path - DuelScene.enter() opens a second match screen for it, so its back()
        // lands on that one and never reaches the null branch (the [TFR-NextGame] line shows which screen it got).
        boolean betweenGames = Forge.isMobileAdventureMode && getGameView() != null && !getGameView().isMatchOver();
        // Round 1096 (upstream #13006): the screen work runs on the EDT, after a zoomed card is closed; whether this is
        // between games is still read here, when the game ends.
        FThreads.invokeInEdtNowOrLater(() -> {
            DiceOverlay.getInstance().skipAll();
            CardZoom.resetForMatchEnd();
            if (betweenGames && !hasLocalPlayers()) {
                System.out.println("[TFR-NextGame] " + gamesOverLabel() + ", no local seat: the match screen stays, scene "
                        + currentSceneName());
            } else {
                Forge.back(true);
                if (betweenGames) {
                    forge.screens.FScreen screen = Forge.getCurrentScreen();
                    System.out.println("[TFR-NextGame] " + gamesOverLabel() + ", local seat: back() -> screen "
                            + (screen == null ? "none" : screen.getClass().getSimpleName()) + ", scene " + currentSceneName());
                }
            }
            if (Forge.disposeTextures)
                ImageCache.getInstance().disposeTextures();
        });
        //view = null;
    }

    /** Round 304: "game 1 of up to 3 over" for the [TFR-NextGame] lines. */
    private static String gamesOverLabel() {
        HostedMatch hosted = getHostedMatch();
        forge.game.Match match = hosted == null ? null : hosted.getMatch();
        return match == null ? "a game over" : "game " + match.getOutcomes().size() + " of up to "
                + match.getRules().getGamesPerMatch() + " over";
    }

    private static String currentSceneName() {
        return Forge.getCurrentScene() == null ? "none" : Forge.getCurrentScene().getClass().getSimpleName();
    }

    public void resetPlayerPanels() {
        if (view != null)
            view.forceRevalidate();
    }

    private static void actuateMatchPreferences() {
        final ForgePreferences prefs = FModel.getPreferences();
        final List<VPlayerPanel> panels = view.getPlayerPanelsList();
        final PhaseType[] phases = PhaseType.values();

        for (final VPlayerPanel panel : panels) {
            final PlayerView player = panel.getPlayer();
            final FPref[] keys = instance.isLocalPlayer(player)
                    ? FPref.PHASES_HUMAN : FPref.PHASES_AI;
            final VPhaseIndicator pi = panel.getPhaseIndicator();
            for (int p = 1; p < phases.length; p++) {
                final PhaseType phase = phases[p];
                final VPhaseIndicator.PhaseLabel label = pi.getLabel(phase);
                label.setStopAtPhase(prefs.getPrefBoolean(keys[p - 1]));
                label.setOnToggled(() -> instance.pushSkipPhaseToControllers(player, phase));
                label.setOnLongPress(() -> instance.handleYieldMarkerToggle(player, phase, () -> {
                    label.setStopAtPhase(true);
                    instance.pushSkipPhaseToControllers(player, phase);
                }));
            }
        }

        instance.seedYieldStateOnHost();
    }

    public static void writeMatchPreferences() {
        if (Forge.lifecycleClosing)
            return;
        final ForgePreferences prefs = FModel.getPreferences();
        final List<VPlayerPanel> panels = view.getPlayerPanelsList();
        final PhaseType[] phases = PhaseType.values();

        for (final VPlayerPanel panel : panels) {
            final FPref[] keys = instance.isLocalPlayer(panel.getPlayer())
                    ? FPref.PHASES_HUMAN : FPref.PHASES_AI;
            final VPhaseIndicator pi = panel.getPhaseIndicator();
            for (int p = 1; p < phases.length; p++) {
                prefs.setPref(keys[p - 1], String.valueOf(pi.getLabel(phases[p]).getStopAtPhase()));
            }
        }
        prefs.save();
    }

    @Override
    public void message(final String message, final String title) {
        SOptionPane.showMessageDialog(message, title);
    }

    @Override
    public boolean showPlanarDiceResult(final CardView source, final String message, final String title) {
        if (DiceOverlay.getInstance().consumePlanarDiceAnimationStarted()) {
            return true;
        }
        if (source != null) {
            return confirm(source, message, true, List.of(Forge.getLocalizer().getMessage("lblOK")));
        }
        message(message, title);
        return true;
    }

    @Override
    public void showErrorDialog(final String message, final String title) {
        SOptionPane.showErrorDialog(message, title);
    }

    @Override
    public boolean showConfirmDialog(final String message, final String title, final String yesButtonText, final String noButtonText, final boolean defaultYes) {
        return SOptionPane.showConfirmDialog(message, title, yesButtonText, noButtonText, defaultYes);
    }

    @Override
    public int showOptionDialog(final String message, final String title, final FSkinProp icon, final List<String> options, final int defaultOption) {
        return SOptionPane.showOptionDialog(message, title, icon, options, defaultOption);
    }

    @Override
    public String showInputDialog(final String message, final String title, final FSkinProp icon, final String initialInput, final List<String> inputOptions, boolean isNumeric) {
        return SOptionPane.showInputDialog(message, title, icon, initialInput, inputOptions, isNumeric);
    }

    // TFR round 1103: in an adventure duel the concede confirm logs [TFR-Concede], and in week 1 of a TFR world it says
    // plainly what conceding costs (util/ConcedeConfirm). Stock's single confirm, reworded - never a second dialog.
    @Override
    protected boolean confirmConcede() {
        if (!Forge.isMobileAdventureMode)
            return super.confirmConcede();
        forge.adventure.util.ConcedeConfirm.Prompt p = forge.adventure.util.ConcedeConfirm.prompt(getGameView().getGame());
        boolean yes = forge.adventure.util.ConcedeConfirm.reworded(p)
                ? showConfirmDialog(p.message, p.title, p.yes, p.no)
                : super.confirmConcede();
        forge.adventure.util.ConcedeConfirm.answered(p, yes);
        return yes;
    }

    // Ante Re-roll (2026-08-16 user request, Adventure mode only). Deliberately reuses reveal()
    // UNCHANGED for the actual "these cards were chosen to ante" display - that card-art
    // rendering is shared with network play and every other Forge client, zero reason to touch
    // it. Layers a simple blocking Yes/No loop on top via this class's own showConfirmDialog()
    // override two methods above (same SOptionPane-backed blocking dialog every other in-match
    // confirm in this class already uses), rather than building new dialog/threading machinery.
    // Every non-Adventure IGuiGame implementation (network play, any future one) never reaches
    // this override at all - IGuiGame.revealAnteCards()'s default just calls reveal() directly.
    @Override
    public void revealAnteCards(final String title, final List<CardView> items, final java.util.function.Supplier<List<CardView>> reroll) {
        if (!Forge.isMobileAdventureMode) {
            reveal(title, items);
            return;
        }
        // Round 161: with the agent bridge's auto-battle the AI pilots the player's seat, and both
        // the reveal and the Re-roll offer are modal prompts waiting for a click nobody is there
        // to give (the first live agent duel sat on this prompt for ten minutes). Keep the ante.
        if (forge.adventure.agent.AgentBridge.aiPilotsPlayer()) {
            System.out.println("[TFR-AnteReroll] agent pilots this seat - ante kept, no prompt");
            return;
        }
        List<CardView> currentItems = items;
        // Escalating cost (2026-08-16, user spec: "add +50% shards, per re-roll, starting at the
        // 50 shards we currently have") - rerollCount tracks how many times THIS ante reveal has
        // already been re-rolled; cost = scaledCost(base) * rate^rerollCount, so reroll 1 is the
        // plain base cost, reroll 2 is 1.5x that, reroll 3 is 1.5x again, etc. Resets to the base
        // cost fresh the next time a duel's ante is rolled (a new call to this method entirely).
        int rerollCount = 0;
        while (true) {
            reveal(title, currentItems);
            AdventurePlayer player = AdventurePlayer.current();
            if (player == null) {
                System.out.println("[TFR-AnteReroll] AdventurePlayer.current() is null - skipping offer entirely");
                break;
            }
            TuningData tuning = Config.instance().getTuningData();
            int baseCost = EconomyBuildings.scaledCost(tuning.anteRerollBaseShardCost);
            int cost = Math.round(baseCost * (float) Math.pow(tuning.anteRerollEscalationRate, rerollCount));
            // Round 604, Law of Stakes: the first re-roll each day is free (and the paid ones after it start at the base).
            boolean free = forge.adventure.util.Ascendance.freeAnteRerollToday();
            if (free)
                cost = 0;
            // ALWAYS offer the confirm (2026-08-17 user report: "I did not see the Ante Re-roll
            // option") - the previous version pre-checked affordability and silently skipped the
            // whole dialog when the player couldn't afford it, which reads identically to "the
            // feature doesn't exist" from the player's side. Now the player always sees the cost
            // and gets a clear "not enough Shards" message if they pick Re-roll anyway, instead of
            // the option just never appearing with no explanation.
            System.out.println("[TFR-AnteReroll] offering reroll " + (rerollCount + 1) + " - cost=" + cost
                    + " shards, player has " + player.getShards());
            // Buttons deliberately ordered Keep (left) / Re-roll (right) - user request
            // 2026-08-20 ("put the Re-roll button on the right and Keep on the left");
            // default selection stays on Keep, same as the old defaultYes=false.
            boolean wantsReroll = SOptionPane.showOptionDialog(
                    free ? "Re-roll this ante for free? (Law of Stakes, once a day)" : "Re-roll this ante for " + forge.adventure.util.ResourceGlyphs.amount(cost, "Shards") + "?",
                    "Re-roll Ante", null,
                    java.util.Arrays.asList("Keep", "Re-roll")) == 1;
            if (!wantsReroll)
                break;
            if (player.getShards() < cost) {
                System.out.println("[TFR-AnteReroll] declined - insufficient shards");
                message("You don't have enough Shards for this Re-roll (need " + forge.adventure.util.ResourceGlyphs.amount(cost, "Shards")
                        + ", have " + forge.adventure.util.ResourceGlyphs.amount(player.getShards(), "Shards") + ").", "Not Enough Shards");
                break;
            }
            if (free) {
                forge.adventure.util.Ascendance.useFreeAnteReroll();
                currentItems = reroll.get();
                continue;
            }
            player.takeShards(cost);
            // Round 123 (code review S3-1): the purse deduction alone was undone by DuelScene.GameEnd()'s
            // shard write-back from the in-match player; charge that count too.
            DuelScene.instance().chargeInGameManaShards(cost);
            currentItems = reroll.get();
            rerollCount++;
        }
    }

    @Override
    public boolean confirmWithCards(final CardView host, final List<CardView> affected, final String question, final boolean defaultIsYes, final List<String> options) {
        final List<String> buttons = options.size() == 2 ? options
                : List.of(Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"));
        return new WaitCallback<Integer>() {
            @Override
            public void run() {
                new VAffectedCardsDialog(host, affected, question, buttons, defaultIsYes ? 0 : 1, this).show();
            }
        }.invokeAndWait() == 0;
    }

    @Override
    public boolean confirm(final CardView c, final String question, final boolean defaultIsYes, final List<String> options) {
        return FOptionPane.showCardOptionDialog(c, question, "", SOptionPane.INFORMATION_ICON, options, defaultIsYes ? 0 : 1) == 0;
    }

    @Override
    public <T> List<T> getChoices(final String message, final int min, final int max, final List<T> choices, final List<T> selected, final FSerializableFunction<T, String> display) {
        return GuiBase.getInterface().getChoices(message, min, max, choices, selected, display);
    }

    @Override
    public <T> OrderResult<T> order(final String title, final String top, final int remainingObjectsMin, final int remainingObjectsMax, final List<T> sourceChoices, final List<T> destChoices, final CardView referenceCard, final boolean sideboardingMode, final boolean showRememberCheckbox) {
        return ((GuiMobile) GuiBase.getInterface()).order(title, top, remainingObjectsMin, remainingObjectsMax, sourceChoices, destChoices, showRememberCheckbox);
    }

    @Override
    public List<PaperCard> sideboard(final CardPool sideboard, final CardPool main, final String message) {
        return new WaitCallback<List<PaperCard>>() {
            @Override
            public void run() {
                final FSideboardDialog sideboardDialog = new FSideboardDialog(sideboard, main, this, message);
                sideboardDialog.show();
            }
        }.invokeAndWait();
    }

    @Override
    public GameEntityView chooseSingleEntityForEffect(final String title, final List<? extends GameEntityView> optionList, final DelayedReveal delayedReveal, final boolean isOptional) {
        if (delayedReveal == null || delayedReveal.getCards().isEmpty()) {
            if (isOptional) {
                return SGuiChoose.oneOrNone(title, optionList);
            }
            return SGuiChoose.one(title, optionList);
        }

        //use special dialog for choosing card and offering ability to see all revealed cards at the same time
        return new WaitCallback<GameEntityView>() {
            @Override
            public void run() {
                final GameEntityPicker picker = new GameEntityPicker(title, optionList, delayedReveal, isOptional, this);
                picker.show();
            }
        }.invokeAndWait();
    }

    @Override
    public List<GameEntityView> chooseEntitiesForEffect(String title, List<? extends GameEntityView> optionList, int min, int max, DelayedReveal delayedReveal) {
        if (delayedReveal != null) {
            reveal(delayedReveal.getMessagePrefix(), delayedReveal.getCards());
        }
        final int m1 = max >= 0 ? optionList.size() - max : -1;
        final int m2 = min >= 0 ? optionList.size() - min : -1;
        return SGuiChoose.order(title, Forge.getLocalizer().getMessage("lblSelected"), m1, m2, (List<GameEntityView>) optionList, null);
    }

    @Override
    public List<CardView> manipulateCardList(final String title, final Iterable<CardView> cards, final Iterable<CardView> manipulable, final ZoneType secondPile) {
        System.err.println("Not implemented yet - should never be called");
        return null;
    }

    @Override
    public void setCard(final CardView card) {
        // doesn't need to do anything
    }

    @Override
    public void setPlayerAvatar(final LobbyPlayer player, final IHasIcon ihi) {
        Forge.getAssets().avatarImages().put(player.getName(), ImageCache.getInstance().getIcon(ihi));
    }

    @Override
    public boolean isUiSetToSkipPhase(final PlayerView playerTurn, final PhaseType phase) {
        final PlayerView master = playerTurn.getMindSlaveMaster();
        if (master != null && view.stopAtPhase(master, phase)) {
            return false;
        }
        return !view.stopAtPhase(playerTurn, phase);
    }

    @Override
    public void refreshYieldUi(final PlayerView player) {
        FThreads.invokeInEdtNowOrLater(() -> {
            if (view == null) {
                return;
            }
            // Marker only rendered for the local player's view.
            PlayerView local = getCurrentPlayer();
            if (!player.equals(local)) {
                return;
            }
            for (final VPlayerPanel panel : view.getPlayerPanelsList()) {
                for (VPhaseIndicator.PhaseLabel l : panel.getPhaseIndicator().allLabels()) {
                    l.setYieldMarked(false);
                }
            }
            IGameController controller = getGameController(local);
            YieldMarker marker = controller != null ? controller.getYieldController().getAutoPassUntilMarker() : null;
            if (marker == null) {
                return;
            }
            VPlayerPanel markedPanel = view.getPlayerPanel(marker.getPhaseOwner());
            if (markedPanel == null) {
                return;
            }
            VPhaseIndicator markedPi = markedPanel.getPhaseIndicator();
            if (markedPi == null) {
                return;
            }
            VPhaseIndicator.PhaseLabel target = markedPi.getLabel(marker.getPhase());
            if (target != null) {
                target.setYieldMarked(true);
            }
        });
    }

    public static HostedMatch hostMatch() {
        hostedMatch = new HostedMatch();
        return hostedMatch;
    }

    public static HostedMatch getHostedMatch() {
        return hostedMatch;
    }

    public void showFullControl(PlayerView selected, float x, float y) {
        if (selected.isAI()) {
            return;
        }
        Set<FullControlFlag> controlFlags = getGameView().getGame().getPlayer(selected).getController().getFullControl();
        // TFR round 1012 (logs-1111 P3-22): VAvatar.longPress calls this on the game thread, and building and showing
        // the menu measures every label through libGDX's unsynchronized glyph pool while the GL thread draws (round
        // 1004's race, a second caller). The flags are read above, where they always were; the menu is built and shown
        // on the GL thread. Each item's toggle already ran there (a tap), so the flag set is touched as before.
        FThreads.invokeInEdtLater(() -> {
            if (getView() == null || getView().getPlayerPanel(selected) == null) {
                return; // the match screen changed before this ran
            }
            FPopupMenu menu = new FPopupMenu() {
                @Override
                protected void buildMenu() {
                    addItem(new FMenuItem("- " + Forge.getLocalizer().getMessage("lblFullControl") + " -", null, false));
                    addItem(getFullControlMenuEntry("lblChooseCostOrder", FullControlFlag.ChooseCostOrder, controlFlags));
                    addItem(getFullControlMenuEntry("lblChooseCostReductionOrder", FullControlFlag.ChooseCostReductionOrderAndVariableAmount, controlFlags));
                    addItem(getFullControlMenuEntry("lblNoPaymentFromManaAbility", FullControlFlag.NoPaymentFromManaAbility, controlFlags));
                    addItem(getFullControlMenuEntry("lblNoFreeCombatCostHandling", FullControlFlag.NoFreeCombatCostHandling, controlFlags));
                    addItem(getFullControlMenuEntry("lblAllowPaymentStartWithMissingResources", FullControlFlag.AllowPaymentStartWithMissingResources, controlFlags));
                    addItem(getFullControlMenuEntry("lblLayerTimestampOrder", FullControlFlag.LayerTimestampOrder, controlFlags));
                }
            };

            menu.show(getView(), getView().getPlayerPanel(selected).localToScreenX(x), getView().getPlayerPanel(selected).localToScreenY(y));
        });
    }

    private FCheckBoxMenuItem getFullControlMenuEntry(String label, FullControlFlag flag, Set<FullControlFlag> controlFlags) {
        return new FCheckBoxMenuItem(Forge.getLocalizer().getMessage(label), controlFlags.contains(flag),
                e -> {
                    if (controlFlags.contains(flag)) {
                        controlFlags.remove(flag);
                    } else {
                        controlFlags.add(flag);
                    }
                });
    }

    private ReconnectModals.ReconnectingHandle reconnectingHandle;
    private boolean userDismissedReconnectDialog;

    @Override
    public void onReconnectStateChanged(final FGameClient.ReconnectState state, final int attemptIndex, final int nextDelaySeconds) {
        FThreads.invokeInEdtLater(() -> {
            final FGameClient client = OnlineLobbyScreen.getfGameClient();
            switch (state) {
                case RECONNECTING:
                    if (userDismissedReconnectDialog) break;
                    if (reconnectingHandle == null && client != null) {
                        reconnectingHandle = ReconnectModals.showReconnecting(client,
                                () -> {
                                    userDismissedReconnectDialog = true;
                                    reconnectingHandle = null;
                                },
                                MatchController::returnToMainMenu);
                    }
                    if (reconnectingHandle != null) {
                        reconnectingHandle.update(attemptIndex, FGameClient.getTotalReconnectAttempts(), nextDelaySeconds);
                    }
                    break;
                case CONNECTED:
                    if (reconnectingHandle != null) {
                        reconnectingHandle.dismiss();
                        reconnectingHandle = null;
                    }
                    if (userDismissedReconnectDialog) {
                        FOptionPane.showMessageDialog(Forge.getLocalizer().getMessage("lblReconnectedToast"));
                    }
                    userDismissedReconnectDialog = false;
                    break;
                case FAILED:
                    if (reconnectingHandle != null) { reconnectingHandle.dismiss(); reconnectingHandle = null; }
                    userDismissedReconnectDialog = false;
                    if (client != null) ReconnectModals.showFailed(client, MatchController::returnToMainMenu);
                    break;
                case SEAT_LOST:
                    if (reconnectingHandle != null) { reconnectingHandle.dismiss(); reconnectingHandle = null; }
                    userDismissedReconnectDialog = false;
                    if (client != null) ReconnectModals.showSeatLost(client, MatchController::returnToMainMenu);
                    break;
            }
        });
    }

    private static void returnToMainMenu() {
        OnlineLobbyScreen.clearGameLobby();
        if (OnlineLobbyScreen.getfGameClient() != null) {
            OnlineLobbyScreen.closeClient();
        }
        Forge.openHomeScreen(Forge.lastButtonIndex, Forge.getCurrentScreen());
    }
}
