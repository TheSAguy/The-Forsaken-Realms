package forge.adventure.scene;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Scaling;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.AdventureEventData;
import forge.adventure.data.DialogData;
import forge.adventure.data.ItemData;
import forge.adventure.data.ItemListData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.IAfterMatch;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.AdventureEventController;
import forge.adventure.util.InnRoundState;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.Current;
import forge.adventure.util.DeckTesterSimulator;
import forge.adventure.world.WorldSave;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.gui.FThreads;
import forge.screens.TransitionScreen;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.util.Localizer;
import forge.util.MyRandom;
import forge.util.ScreenUtil;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static forge.adventure.util.AdventureEventController.EventStatus.*;

public class EventScene extends MenuScene implements IAfterMatch {
    TextraLabel money, shards;
    TextraButton advance, back, editDeck, nextPage, previousPage, reroll;
    private Table scrollContainer;
    private float rerollLift, rerollJoinDrop, rerollJoinWiden;
    private boolean rerollLayout;
    ScrollPane scroller;
    Table root, headerTable, metaDraftTable;
    int pageIndex = 0;
    Scene lastGameScene;

    Table[] eventPages;

    static AdventureEventData currentEvent;
    static PointOfInterestChanges changes;

    private Array<DialogData> entryDialog;
    private AdventureEventData.AdventureEventMatch humanMatch = null;

    private int packsSelected = 0; //Used for meta drafts, booster drafts will use existing logic.

    private EventScene() {
        super(Forge.isLandscapeMode() ? "ui/event.json" : "ui/event_portrait.json");
        Localizer localizer = Forge.getLocalizer();
        // TODO: Add translation
        // TFR round 987: every entry fee through Ascendance.innFee (town price x Tournament Regular), so the option shown,
        // its condition and the amount charged agree - and AdventureEventData's description says the same.
        if (forge.adventure.util.Ascendance.innFeeFactor() < 1f)
            System.out.println("[TFR-TournamentRegular] " + currentEvent.format + " entry at "
                    + forge.adventure.util.DungeonSources.displayNameOf(currentEvent.sourceID)
                    + ": town price x" + (changes == null ? 1f : changes.getTownPriceModifier()) + ", fees x"
                    + forge.adventure.util.Ascendance.innFeeFactor() + " (rank " + forge.adventure.util.Ascendance.tournamentRegularRank()
                    + ") - " + currentEvent.eventRules.goldToEnter + " gold -> "
                    + forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.goldToEnter, changes) + ", "
                    + currentEvent.eventRules.shardsToEnter + " shards -> "
                    + forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.shardsToEnter, changes) + "; coin options unchanged");
        DialogData introDialog = new DialogData();
        introDialog.text = "Enter this event?";
        DialogData enterWithCoin = new DialogData();

        DialogData enterWithShards = new DialogData();
        // Round 335 (the user, with a mock-up: "add in brackets next to the entry fee how much of each you have"): every
        // option ends with the balance it draws on. An option the player cannot pay stays hidden, as before.
        enterWithShards.name = String.format("Spend %d [+shards] (%d)",
                forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.shardsToEnter, changes), Current.player().getShards());
        DialogData enterWithGold = new DialogData();
        enterWithGold.name = String.format("Spend %d [+gold] (%d)",
                forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.goldToEnter, changes), Current.player().getGold());

        DialogData.ConditionData hasGold = new DialogData.ConditionData();
        hasGold.hasGold = forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.goldToEnter, changes);
        enterWithGold.condition = new DialogData.ConditionData[]{hasGold};

        DialogData.ConditionData hasShards = new DialogData.ConditionData();
        hasShards.hasShards = forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.shardsToEnter, changes);
        enterWithShards.condition = new DialogData.ConditionData[]{hasShards};

        // Which Coin item (if any) this entry option redeems - captured here so
        // enterWithCoin.callback below can record it on currentEvent (2026-08-29 tutorial nudge:
        // a Coin-only refund on an early loss needs to know which item to give back).
        final String[] coinItemBox = new String[1];

        if (currentEvent.eventRules.acceptsChallengeCoin) {
            enterWithCoin.name = localizer.getMessage("advRedeemChallengeCoin") + " (" + Current.player().countItem("Challenge Coin") + ")";

            DialogData.ConditionData hasCoin = new DialogData.ConditionData();
            hasCoin.item = "Challenge Coin";
            enterWithCoin.condition = new DialogData.ConditionData[]{hasCoin};

            DialogData.ActionData giveCoin = new DialogData.ActionData();
            giveCoin.removeItem = hasCoin.item;
            enterWithCoin.action = new DialogData.ActionData[]{giveCoin};
            coinItemBox[0] = hasCoin.item;
        } else if (currentEvent.eventRules.acceptsSilverChallengeCoin) {
            enterWithCoin.name = localizer.getMessage("advRedeemSilverChallengeCoin") + " (" + Current.player().countItem("Silver Challenge Coin") + ")";
            DialogData.ConditionData hasCoin = new DialogData.ConditionData();
            hasCoin.item = "Silver Challenge Coin";
            enterWithCoin.condition = new DialogData.ConditionData[]{hasCoin};

            DialogData.ActionData giveCoin = new DialogData.ActionData();
            giveCoin.removeItem = hasCoin.item;
            enterWithCoin.action = new DialogData.ActionData[]{giveCoin};
            coinItemBox[0] = hasCoin.item;
        } else if (currentEvent.eventRules.acceptsBronzeChallengeCoin) {
            enterWithCoin.name = localizer.getMessage("advRedeemBronzeChallengeCoin") + " (" + Current.player().countItem("Bronze Challenge Coin") + ")";
            DialogData.ConditionData hasCoin = new DialogData.ConditionData();
            hasCoin.item = "Bronze Challenge Coin";
            enterWithCoin.condition = new DialogData.ConditionData[]{hasCoin};

            DialogData.ActionData giveCoin = new DialogData.ActionData();
            giveCoin.removeItem = hasCoin.item;
            enterWithCoin.action = new DialogData.ActionData[]{giveCoin};
            coinItemBox[0] = hasCoin.item;

        } else {
            DialogData.ConditionData alwaysFalse = new DialogData.ConditionData();
            alwaysFalse.item = "NonexistentItem";
            enterWithCoin.condition = new DialogData.ConditionData[]{alwaysFalse};
        }

        DialogData.ActionData spendGold = new DialogData.ActionData();
        spendGold.addGold = -forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.goldToEnter, changes);
        enterWithGold.action = new DialogData.ActionData[]{spendGold};

        DialogData.ActionData spendShards = new DialogData.ActionData();
        spendShards.addShards = -forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.shardsToEnter, changes);
        enterWithShards.action = new DialogData.ActionData[]{spendShards};


        DialogData decline = new DialogData();
        //todo: add translation
        decline.name = "Do not enter event";

        enterWithCoin.callback = (result) -> {
            currentEvent.enteredWithCoinItem = coinItemBox[0];
            currentEvent.eventStatus = AdventureEventController.EventStatus.Entered;
            refresh();
        };
        enterWithShards.callback = (result) -> {
            currentEvent.enteredWithCoinItem = null; // paid with shards, not a Coin - no refund-on-early-loss applies
            currentEvent.entryPaidShards = -spendShards.addShards; // round 334
            currentEvent.entryPaidGold = 0;
            currentEvent.eventStatus = AdventureEventController.EventStatus.Entered;
            refresh();
        };
        enterWithGold.callback = (result) -> {
            currentEvent.enteredWithCoinItem = null; // paid with gold, not a Coin - no refund-on-early-loss applies
            currentEvent.entryPaidGold = -spendGold.addGold; // round 334
            currentEvent.entryPaidShards = 0;
            currentEvent.eventStatus = AdventureEventController.EventStatus.Entered;
            refresh();
        };

        introDialog.options = new DialogData[4];
        introDialog.options[0] = enterWithCoin;
        introDialog.options[1] = enterWithShards;
        introDialog.options[2] = enterWithGold;
        introDialog.options[3] = decline;

        entryDialog = new Array<>();
        entryDialog.add(introDialog);

        // Split the description right before "Pay 1 Entry Fee" (present whenever eventStatus is
        // Available - the state this checkbox actually matters most in, since that's before the
        // player has committed) so the AI-sim checkbox sits above the entry-fee/Prizes text
        // instead of below it (user follow-up 2026-08-17: first attempt - splitting before
        // "Prizes" instead - still left the checkbox below the fold since the Event Type/Block/
        // Boosters/Competition Style/Entry Fee text alone already exceeds the panel's visible
        // height; "move it up, above 'Pay 1 Entry Fee'" is explicit this time). Falls back to
        // showing the whole description on top with the checkbox right after it whenever
        // "Pay 1 Entry Fee" isn't present (event already joined/started, no entry fee shown) -
        // that text is short enough on its own to not need scrolling anyway.
        String fullDescription = currentEvent.getDescription(changes);
        int entryFeeIndex = fullDescription.indexOf("Pay 1 Entry Fee");
        // Round 397 (the user, from a joined event: "I want it above the Prize Section, so you don't need to scroll to
        // see it"): once entered there is no entry-fee line, and the checkbox fell to the bottom - split before the
        // Prizes block instead (every prize text starts with "Prizes\n").
        if (entryFeeIndex < 0)
            entryFeeIndex = fullDescription.indexOf("Prizes\n");
        String topDescription = entryFeeIndex >= 0 ? fullDescription.substring(0, entryFeeIndex) : fullDescription;
        String bottomDescription = entryFeeIndex >= 0 ? fullDescription.substring(entryFeeIndex) : "";

        TypingLabel blessingScrollTop = Controls.newTypingLabel("[BLACK]" + topDescription);
        blessingScrollTop.skipToTheEnd();
        blessingScrollTop.setAlignment(Align.topLeft);
        blessingScrollTop.setWrap(true);

        TypingLabel blessingScrollBottom = Controls.newTypingLabel("[BLACK]" + bottomDescription);
        blessingScrollBottom.skipToTheEnd();
        blessingScrollBottom.setAlignment(Align.topLeft);
        blessingScrollBottom.setWrap(true);

        // AI-vs-AI match simulation toggle (user report 2026-08-17: the round-15 Settings-screen
        // checkbox wasn't discoverable - "I did not see update 3... There should be a check-box
        // in the Inn Tournaments"). Surfaced directly on the tournament screen itself, right where
        // the player decides whether to enter/advance the event; still backed by the same
        // Config.instance().getSettingData().simulateInnTournamentAIMatches global preference
        // (default off) that EventScene.startRound() already reads. Label forced black (2026-08-17
        // follow-up report) - Controls.newCheckBox() uses the skin's default (light) font color,
        // unreadable against this panel's tan/parchment background that every other label here
        // already fixes via a leading "[BLACK]" TypingLabel tag.
        CheckBox simulateAiMatches = Controls.newCheckBox("Simulate AI vs AI matches (slower, more accurate than a coin flip)");
        simulateAiMatches.getLabel().setColor(Color.BLACK);
        simulateAiMatches.setChecked(Config.instance().getSettingData().simulateInnTournamentAIMatches);
        simulateAiMatches.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().simulateInnTournamentAIMatches = simulateAiMatches.isChecked();
                Config.instance().saveSettings();
            }
        });

        ui.onButtonPress("return", EventScene.this::back);
        ui.onButtonPress("advance", EventScene.this::advance);
        ui.onButtonPress("editDeck", EventScene.this::editDeck);

        back = ui.findActor("return");
        advance = ui.findActor("advance");
        nextPage = ui.findActor("nextPage");
        nextPage.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (nextPage.isDisabled())
                    return;
                nextPage(false);
            }
        });

        previousPage = ui.findActor("previousPage");
        previousPage.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (previousPage.isDisabled())
                    return;
                nextPage(true);
            }
        });

        editDeck = ui.findActor("editDeck");

        ui.onButtonPress("reroll", EventScene.this::reroll);
        reroll = ui.findActor("reroll");
        if (reroll != null) {
            rerollLift = reroll.getY() - back.getY();
            rerollJoinDrop = advance.getY() - (reroll.getY() - 4 - advance.getHeight());
            rerollJoinWiden = back.getRight() - advance.getRight();
        }

        Window window = ui.findActor("scrollWindow");
        root = ui.findActor("enemies");


        Window header = ui.findActor("header");
        header.toFront();
        headerTable = new Table(Controls.getSkin());
        headerTable.add("Event Standings").expand();
        header.add(headerTable).expand();

        ScrollPane blessing = ui.findActor("blessingInfo");
        Table blessingContainer = new Table(Controls.getSkin());
        blessingScrollTop.setWidth(blessing.getWidth() - 5);
        blessingScrollBottom.setWidth(blessing.getWidth() - 5);
        // Round 402 (Android button check): a portrait phone shows about five lines of this pane, and the event's type,
        // block, boosters and competition style fill them - the checkbox round 397 put above the Prizes was still below
        // the fold. In portrait it heads the pane; landscape keeps it after the event's details.
        boolean checkboxFirst = !Forge.isLandscapeMode();
        if (!checkboxFirst) {
            blessingContainer.add(blessingScrollTop).growX().top();
            blessingContainer.row();
        }
        // Round 366 (the user's 4K screenshots: "8 players, ma", "The Lord of the Rings: Tale", "(slow" cut at the right
        // edge - at every resolution, not only 4K). The checkbox's one-line label measured ~290 units against the
        // 144-unit pane, and a pane that may scroll sideways sizes its table to the widest child - so the wrapped
        // labels above wrapped at ~300 and the pane showed the first 144. The label wraps now, and the pane never
        // scrolls sideways, so everything in it wraps at its width.
        simulateAiMatches.getLabel().setWrap(true);
        simulateAiMatches.getLabel().setAlignment(Align.left);
        simulateAiMatches.getLabelCell().growX();
        simulateAiMatches.getImageCell().top(); // the box beside the first line, not the middle of three
        blessingContainer.add(simulateAiMatches).growX().left().padTop(5).padBottom(10);
        blessingContainer.row();
        if (checkboxFirst) {
            blessingContainer.add(blessingScrollTop).growX().top();
            blessingContainer.row();
        }
        if (!bottomDescription.isEmpty()) {
            blessingContainer.add(blessingScrollBottom).growX().top();
        }
        blessing.setScrollingDisabled(true, false);
        blessing.setActor(blessingContainer);
        blessing.layout();
        // Round 1096 (the 11.23 engine): upstream #12992's scroll bar and more-arrow for a long description, on round
        // 366's container (TFR builds the pane from two text parts and the AI-simulation checkbox, not one label).
        if (blessingContainer.getPrefHeight() > blessing.getHeight()) {
            Color ink = new Color(0.12f, 0.11f, 0.09f, 1);
            blessing.setStyle(RewardScene.thinScrollBarStyle(ink));
            blessing.setFadeScrollBars(false);
            blessing.setScrollingDisabled(true, false);
            Table padded = new Table();
            padded.add(blessingContainer).growX().top().padRight(6);
            blessing.setActor(padded);
            // the bar sits 12 below the page's top and 8 in from its thin right edge, and the arrow on the page below the text
            Actor page = ui.findActor("stats");
            RewardScene.MoreArrow arrow = new RewardScene.MoreArrow(blessing);
            arrow.setColor(ink);
            float bottom = page.getY() + 8 + arrow.getHeight() + 4;
            blessing.setBounds(blessing.getX(), bottom, page.getRight() - 8 - blessing.getX(), page.getTop() - 12 - bottom);
            arrow.setPosition(blessing.getX() + (blessing.getWidth() - arrow.getWidth()) / 2, page.getY() + 8);
            blessing.layout();
            blessing.getParent().addActor(arrow);
        }
        window.add(root);

        metaDraftTable = ui.findActor("metaDraftTable");
        root.add(metaDraftTable);
        metaDraftTable.setVisible(false);

        refresh();
    }

    private void refresh() {
        if (metaDraftTable.isVisible()) {
            scrollContainer = metaDraftTable;
            headerTable.clear();
            //todo: add translation
            headerTable.add("Pack Selection");

            if (currentEvent.eventStatus == Entered) {
                loadMetaDraft();
            }

        } else {
            scrollContainer = new Table(Controls.getSkin());
            scrollContainer.row();

            Arrays.sort(currentEvent.participants);

            for (AdventureEventData.AdventureEventParticipant participant : currentEvent.participants) {
                Image avatar = participant.getAvatar();
                avatar.setScaling(Scaling.stretch);
                scrollContainer.add(avatar).pad(5).size(16).fillY();
                scrollContainer.add().width(16);

                boolean notEliminated = !currentEvent.eventStatus.equals(AdventureEventController.EventStatus.Started) || !currentEvent.matches.containsKey(currentEvent.currentRound) || currentEvent.matches.get(currentEvent.currentRound).stream().anyMatch(q -> q.p1.equals(participant) || q.p2.equals(participant));
                TextraLabel participantName = Controls.newTextraLabel((notEliminated ? "" : "[RED]") + participant.getName());
                participantName.setWrap(true);

                scrollContainer.add(participantName).fillX().pad(5).width(120);
                scrollContainer.add().width(16);
                scrollContainer.add(String.format("%d-%d", participant.wins, participant.losses)).pad(5);
                scrollContainer.row();
            }

            eventPages = new Table[currentEvent.rounds + 1];
            eventPages[0] = scrollContainer;
            for (int i = 0; i < currentEvent.rounds; i++) {

                Table round = new Table(Controls.getSkin());
                round.row();

                List<AdventureEventData.AdventureEventMatch> matches = currentEvent.getMatches(i + 1);

                if (matches == null) {
                    round.add(Controls.newTextraLabel(Forge.getLocalizer().getMessage("advPairingsNotGenerated")));
                } else {
                    Table roundScrollContainer = new Table(Controls.getSkin());
                    for (AdventureEventData.AdventureEventMatch match : matches) {

                        Table p1Table = new Table(Controls.getSkin());

                        Image p1Avatar = match.p1.getAvatar();
                        p1Avatar.setScaling(Scaling.stretch);

                        p1Table.add(p1Avatar).pad(5).size(16).fillY().top();
                        String color = match.winner == null ? "" : match.winner.equals(match.p1) ? "[GREEN]" : match.winner.equals(match.p2) ? "[RED]" : "";
                        TypingLabel p1Name = Controls.newTypingLabel(color + match.p1.getName());
                        p1Name.skipToTheEnd();
                        p1Name.setWrap(true);
                        p1Table.add(p1Name).width(50).expandX().top();

                        roundScrollContainer.add(p1Table).left().uniformY().top().padBottom(10);

                        Table verbTable = new Table(Controls.getSkin());

                        //todo: add translations
                        if (match.p2 == null) {
                            verbTable.add("has a bye").expand().fillX().top();
                        } else if (match.winner != null && match.winner.equals(match.p1)) {
                            verbTable.add("defeated").expand().fillX().top();
                        } else if (match.winner != null && match.winner.equals(match.p2)) {
                            verbTable.add("defeated by").expand().fillX().top();
                        } else {
                            verbTable.add("versus").expand().fillX().top();
                        }

                        roundScrollContainer.add(verbTable).padLeft(10).padRight(10).top();

                        Table p2Table = new Table(Controls.getSkin());
                        if (match.p2 != null) {
                            Image p2Avatar = match.p2.getAvatar();
                            p2Avatar.setScaling(Scaling.stretch);
                            String color2 = match.winner == null ? "" : match.winner.equals(match.p2) ? "[GREEN]" : match.winner.equals(match.p1) ? "[RED]" : "";
                            TypingLabel p2Name = Controls.newTypingLabel(color2 + match.p2.getName());
                            p2Name.skipToTheEnd();
                            p2Name.setWrap(true);
                            p2Table.add(p2Name).width(50).expandX().top();
                            p2Table.add(p2Avatar).pad(5).size(16).fillY().top();
                        }
                        roundScrollContainer.add(p2Table).right().uniformY().top().padBottom(10);
                        roundScrollContainer.row();
                    }
                    round.add(roundScrollContainer).expandX().fillX();
                    round.row();
                }
                eventPages[i + 1] = round;
            }
        }
        performTouch(scrollPaneOfActor(scrollContainer)); //can use mouse wheel if available to scroll

        root.clear();
        scrollContainer.layout();
        scroller = new ScrollPane(scrollContainer);

        root.add(scroller).fill().prefWidth(root.getWidth());

        root.layout();
        scroller.layout();

        scroller.clear();
        scroller.setActor(eventPages[pageIndex]);
        performTouch(scroller);

        if (reroll != null) {
            int price = Config.instance().getConfigData().eventRerollPrice;
            reroll.setVisible(canReroll());
            layoutForReroll(canReroll());
            reroll.setText("[+Refresh][+shards]" + price);
            reroll.setDisabled(Current.player().getShards() < price);
        }

        //todo: add translations
        switch (currentEvent.eventStatus) {
            case Available:
                nextPage.setDisabled(true);
                previousPage.setDisabled(true);
                editDeck.setDisabled(true);
                editDeck.setVisible(false);
                advance.setText("Join Event");
                advance.setVisible(true);
                break;
            case Entered:
                nextPage.setDisabled(true);
                previousPage.setDisabled(true);
                editDeck.setDisabled(true);
                editDeck.setVisible(false);
                if (currentEvent.getDraft() != null) {
                    advance.setText("Enter Draft");
                } else if (currentEvent.format == AdventureEventController.EventFormat.Sealed) {
                    advance.setText("Create Deck");
                } else {
                    advance.setText("Select Deck");
                }
                advance.setVisible(true);
                break;
            case Ready:
                advance.setText("Start Event");
                advance.setVisible(true);
                editDeck.setDisabled(false);
                editDeck.setVisible(true);
                nextPage.setDisabled(false);
                previousPage.setDisabled(false);
                break;
            case Started:
                advance.setText("Play round " + currentEvent.currentRound);
                advance.setVisible(true);
                editDeck.setDisabled(false);
                editDeck.setVisible(true);
                nextPage.setDisabled(false);
                previousPage.setDisabled(false);
                break;
            case Completed:
                advance.setText("Collect Rewards");
                advance.setVisible(true);
                editDeck.setDisabled(true);
                editDeck.setVisible(false);
                nextPage.setDisabled(false);
                previousPage.setDisabled(false);
                break;
            case Awarded:
            case Abandoned:
                advance.setVisible(false);
                editDeck.setDisabled(true);
                editDeck.setVisible(false);
                nextPage.setDisabled(false);
                previousPage.setDisabled(false);
                AdventureEventController.instance().finalizeEvent(currentEvent);
                break;
        }
    }

    private static EventScene object;

    public static EventScene instance(Scene lastGameScene, AdventureEventData event, PointOfInterestChanges localChanges) {
        currentEvent = event;
        changes = localChanges;
        // if (object == null)
        object = new EventScene();
        if (lastGameScene != null)
            object.lastGameScene = lastGameScene;
        return object;
    }

    private void nextPage(boolean reverse) {
        //todo: add translations
        headerTable.clear();
        if (!reverse && ++pageIndex >= eventPages.length) {
            pageIndex = 0;
        } else if (reverse && --pageIndex < 0) {
            pageIndex = eventPages.length - 1;
        }
        if (pageIndex == 0) {
            headerTable.add("Event Standings").expand();
        } else {
            headerTable.add("Round " + (pageIndex) + " of " + (eventPages.length - 1));
        }

        refresh();
    }

    @Override
    public void enter() {
        super.enter();
        GameHUD.getInstance().updateBGM();
        scrollContainer.clear();

        if (money != null) {
            WorldSave.getCurrentSave().getPlayer().onGoldChange(() -> money.setText("[+Gold] [BLACK]" + AdventurePlayer.current().getGold()));
        }
        if (shards != null) {
            WorldSave.getCurrentSave().getPlayer().onShardsChange(() -> shards.setText("[+Shards] [BLACK]" + AdventurePlayer.current().getShards()));
        }
        performTouch(scrollPaneOfActor(scrollContainer)); //can use mouse wheel if available to scroll

        if (currentEvent.eventStatus == Entered) {
            loadMetaDraft();
        }

        refresh();
    }

    public void editDeck() {
        TextureRegion textureRegion = null;
        if (lastGameScene instanceof UIScene uiScene)
            textureRegion = uiScene.getUIBackground();
        DeckEditScene.getInstance(textureRegion).loadEvent(currentEvent);
        Forge.switchScene(DeckEditScene.getInstance(textureRegion));
    }

    private boolean canReroll() {
        return reroll != null && Config.instance().getConfigData().eventRerollPrice > 0 && currentEvent.eventStatus == Available;
    }

    // Puts Back beside the reroll button with a full width Join Event below, and shortens the info panel above.
    private void layoutForReroll(boolean show) {
        if (show == rerollLayout)
            return;
        rerollLayout = show;
        int sign = show ? 1 : -1;
        back.moveBy(0, sign * rerollLift);
        advance.moveBy(0, -sign * rerollJoinDrop);
        advance.setWidth(advance.getWidth() + sign * rerollJoinWiden);
        for (String name : Forge.isLandscapeMode() ? new String[]{"stats", "blessingInfo"} : new String[]{"scrollWindow"}) {
            Actor panel = ui.findActor(name);
            panel.setHeight(panel.getHeight() - sign * rerollLift);
            panel.moveBy(0, sign * rerollLift);
        }
    }

    private void reroll() {
        AdventureEventData rerolled = null;
        //A realm with few event sets can still offer the same event after these tries.
        for (int attempt = 0; attempt < 5; attempt++) {
            AdventureEventData candidate = AdventureEventController.instance().createEvent(Current.world().getRandom().nextLong());
            if (candidate == null)
                continue;
            rerolled = candidate;
            if (candidate.format != currentEvent.format || !candidate.cardBlockName.equals(currentEvent.cardBlockName))
                break;
        }
        if (rerolled == null)
            return;

        Current.player().takeShards(Config.instance().getConfigData().eventRerollPrice);
        SoundSystem.instance.play(SoundEffectType.Shuffle, false);
        Current.player().removeEvent(currentEvent);
        AdventureEventController.instance().initializeEvent(rerolled, currentEvent.sourceID, currentEvent.eventOrigin, changes);
        Forge.switchScene(EventScene.instance(lastGameScene, rerolled, changes));
    }

    public void advance() {
        switch (currentEvent.eventStatus) {
            case Available:
                activate(entryDialog); //Entry fee pop-up
                break;
            case Entered: //Start draft or select deck
                //Show progress / wait indicator? Draft can take a while to generate
                switch (currentEvent.format) {
                    case Draft:
                        editDeck();
                        break;
                    case Sealed:
                        if (currentEvent.registeredDeck.get(DeckSection.Sideboard) == null) {
                            currentEvent.generateSealedPool();
                        }
                        currentEvent.eventStatus = Ready;
                        editDeck();
                        break;
                    case Jumpstart:
                        // Round 334: an event with no packs to pick from used to leave this button doing nothing
                        // (the user, at a "Marvel Super Heroes Jumpstart" event: "When I click on the select deck
                        // button, nothing happens"). Deal again; a product with no packs voids the event and returns
                        // the entry fee.
                        if (currentEvent.jumpstartBoosters.isEmpty() && !currentEvent.redealJumpstartPacks()) {
                            voidUndealableEvent();
                            break;
                        }
                        loadMetaDraft();
                }
                break;
            case Ready: //Commit to selected deck
                if(!validateDeck())
                    break;
                currentEvent.startEvent();
            case Started: //Play next round
                if(!validateDeck())
                    break;
                advance.setDisabled(true);
                startRound();
                break;
            case Completed://Show results, allow collection of rewards
            case Awarded: //Show results but don't allow any further interaction
                advance.setDisabled(true);
                currentEvent.giveRewards();
                break;

            case Abandoned: //Show results but don't allow any interaction
                break;
        }
        refresh();
    }

    @Override
    public boolean back() {
        if (currentEvent.eventStatus.equals(Awarded)) {
            AdventureEventController.instance().finalizeEvent(currentEvent);
            currentEvent = null;
        }
        Forge.switchScene(lastGameScene == null ? GameScene.instance() : lastGameScene);
        return true;
    }

    public void startRound() {
        // AI Match Simulation (2026-08-17 user spec, default off - SettingData.
        // simulateInnTournamentAIMatches): AI-vs-AI pairings are collected here instead of
        // resolved inline, since DeckTesterSimulator.runBatch() is asynchronous (its own
        // background thread + a callback) - the coin-flip path below is entirely synchronous and
        // stays byte-for-byte unchanged when the setting is off, so nothing about default
        // behavior changes.
        boolean simulate = Config.instance().getSettingData().simulateInnTournamentAIMatches;
        List<AdventureEventData.AdventureEventMatch> aiMatchesToSimulate = new ArrayList<>();
        List<AdventureEventData.AdventureEventMatch> roundMatches = currentEvent.getMatches(currentEvent.currentRound);
        if (roundMatches == null) {
            // Round 1057 (notes/logs-1119b.md P2-6): a Bracket event cannot pair a round while a match in the round
            // before has no winner, and getMatches returns null. Before this round, a walk out of the Inn during the
            // AI simulation moved the event past the player's unplayed match and this loop crashed on the next tap.
            // An event saved in that state goes back to the open round and plays it; anything else is refused.
            int back = InnRoundState.stuckBehindRound(currentEvent.matches, currentEvent.currentRound);
            if (back > 0) {
                System.out.println("[TFR-Event] round " + currentEvent.currentRound + " cannot be paired: round " + back
                        + " still has a match with no winner - the event goes back to round " + back);
                currentEvent.currentRound = back;
                roundMatches = currentEvent.getMatches(back);
            }
            if (roundMatches == null) {
                System.out.println("[TFR-Event] round " + currentEvent.currentRound + "/" + currentEvent.rounds
                        + " has no pairings (style=" + currentEvent.style + ") - not started");
                advance.setDisabled(false);
                refresh();
                return;
            }
        }
        for (AdventureEventData.AdventureEventMatch match : roundMatches) {
            match.round = currentEvent.currentRound;
            if (match.winner != null) continue;

            if (match.p2 == null) {
                //shouldn't happen under current setup, but this would be a bye
                match.winner = match.p1;
                match.p1.wins += 1;
            }

            if (match.p1 instanceof AdventureEventData.AdventureEventHuman) {
                humanMatch = match;
            } else if (match.p2 instanceof AdventureEventData.AdventureEventHuman) {
                AdventureEventData.AdventureEventParticipant placeholder = match.p1;
                match.p1 = match.p2;
                match.p2 = placeholder;
                humanMatch = match;
            } else if (simulate) {
                aiMatchesToSimulate.add(match);
            } else {
                //Todo: Actually run match simulation here
                if (MyRandom.percentTrue(50)) {
                    match.p1.wins++;
                    match.p2.losses++;
                    match.winner = match.p1;
                } else {
                    match.p1.losses++;
                    match.p2.wins++;
                    match.winner = match.p2;
                }
            }
        }

        if (humanMatch != null && humanMatch.round != currentEvent.currentRound)
            humanMatch = null;

        if (aiMatchesToSimulate.isEmpty()) {
            proceedAfterAiResolution();
            return;
        }
        // Round 587: these are already being simulated - the player walked out of the Inn and back in while they ran.
        // The running batch finishes the round (and proceeds on this, the scene on screen); simulating them again would
        // count each match twice.
        SimRun running = simRun;
        if (running != null && running.event == currentEvent && running.round == currentEvent.currentRound
                && running.pending.get() > 0) {
            System.out.println("[TFR-InnAISim] round " + currentEvent.currentRound + ": " + running.pending.get()
                    + " simulation(s) still running - this round waits for them");
            advance.setDisabled(true);
            return;
        }

        // Each pairing runs gamesPerMatch (this event's own bo-N rules) independent single games
        // via the same real Match/Game engine the Arena's Deck Tester uses - not a proper
        // best-of-N with sideboarding (DeckTesterSimulator has no concept of that, by its own
        // design - see its class doc), just "whichever deck won more of the N games" as a
        // reasonable stand-in. Every pairing launches its own background batch concurrently; a
        // shared counter gates the SAME post-loop logic (launch the human's duel, or
        // finishRound()) until every batch has reported back - this exactly reproduces the
        // synchronous code's own control flow once all AI results are actually in, it just takes
        // longer to get there.
        System.out.println("[TFR-InnAISim] round " + currentEvent.currentRound + ": simulating "
                + aiMatchesToSimulate.size() + " AI-vs-AI match(es)");
        int gamesPerMatch = Math.max(1, currentEvent.eventRules.gamesPerMatch);
        SimRun run = new SimRun(currentEvent, currentEvent.currentRound, aiMatchesToSimulate.size());
        simRun = run;
        for (AdventureEventData.AdventureEventMatch match : aiMatchesToSimulate) {
            DeckTesterSimulator.runBatch(match.p1.getName(), match.p1.getDeck(), match.p2.getName(), match.p2.getDeck(),
                    gamesPerMatch, null, result -> {
                        // Round 587: a result for a tournament or round no longer on screen changes nothing. The user's
                        // log: round 3's simulation was still running when they loaded a save from round 2; it came back
                        // afterwards, its scene had no human match queued, and finishRound() moved the LOADED event -
                        // currentEvent is static - to round 3, so their round-2 win was taken for the Final.
                        if (simRun != run || currentEvent != run.event || run.event.currentRound != run.round) {
                            System.out.println("[TFR-InnAISim] " + match.p1.getName() + " vs " + match.p2.getName()
                                    + " finished for round " + run.round + " of a tournament state no longer on screen"
                                    + " (a save was loaded, or the round moved on) - ignored");
                            return;
                        }
                        boolean p1Wins;
                        if (result.deckAWins != result.deckBWins)
                            p1Wins = result.deckAWins > result.deckBWins;
                        else
                            p1Wins = MyRandom.percentTrue(50); // tied simulation result - same 50/50 the old coin flip used
                        if (p1Wins) {
                            match.p1.wins++;
                            match.p2.losses++;
                            match.winner = match.p1;
                        } else {
                            match.p1.losses++;
                            match.p2.wins++;
                            match.winner = match.p2;
                        }
                        System.out.println("[TFR-InnAISim] " + match.p1.getName() + " vs " + match.p2.getName()
                                + " -> " + match.p1.getName() + " " + result.deckAWins + ", " + match.p2.getName()
                                + " " + result.deckBWins + " (" + result.draws + " draws) - winner: " + match.winner.getName());
                        if (run.pending.decrementAndGet() == 0) {
                            simRun = null;
                            // Round 587: the scene on screen proceeds (a walk out and back in built a new one); none
                            // when the player has left the Inn - the round's AI matches now have winners, so the next
                            // press of the button goes straight on.
                            if (object != null && Forge.getCurrentScene() == object)
                                object.proceedAfterAiResolution();
                            else
                                System.out.println("[TFR-InnAISim] round " + run.round + " simulated while away from the"
                                        + " Inn - it goes on at the next visit");
                        }
                    });
        }
    }

    /**
     * Round 587: the AI-vs-AI simulations in flight - the tournament and round they belong to, and how many are still
     * running. Static like currentEvent and the scene instance, so a result that arrives after a save was loaded, or
     * after the player walked out and a new EventScene was built, can tell whether it still belongs to what is on screen.
     */
    private static final class SimRun {
        final AdventureEventData event;
        final int round;
        final AtomicInteger pending;

        SimRun(AdventureEventData event, int round, int count) {
            this.event = event;
            this.round = round;
            this.pending = new AtomicInteger(count);
        }
    }

    private static SimRun simRun;

    /** The tail end of the old startRound() (launch the human's duel, or advance the round
     *  immediately) - factored out 2026-08-17 so both the synchronous coin-flip path and the
     *  async AI-simulation path converge on identical behavior once every AI-vs-AI match in the
     *  round actually has a winner. */
    private void proceedAfterAiResolution() {
        recoverHumanMatch("the AI simulation finished");
        if (humanMatch != null) {
            DuelScene duelScene = DuelScene.instance();
            EnemySprite enemy = humanMatch.p2.getSprite();
            currentEvent.nextOpponent = humanMatch.p2;
            advance.setDisabled(true);
            TransitionScreen transitionScreen = new TransitionScreen(() -> {
                duelScene.initDuels(WorldStage.getInstance().getPlayerSprite(), enemy, false, currentEvent);
                duelScene.setEffectLayers(null, null, MapStage.getInstance().ignoresGlobalEffect());
                advance.setDisabled(false);
                Forge.switchScene(duelScene);
            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false,"",
            Current.player().avatar(), enemy.getAtlasPath(), Current.player().getName(), enemy.getName(), humanMatch.p1.getRecord(), humanMatch.p2.getRecord());
            transitionScreen.eventDuel = true;
            FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(transitionScreen));
        } else {
            finishRound();
            advance.setDisabled(false);
        }
    }

    /**
     * Round 1057 (notes/logs-1119b.md P2-6): the player's match lives in the event, not in this scene. instance() builds
     * a new scene on every entry, so a scene the player walked back into has no humanMatch even though the round's
     * match is still waiting; read it back from currentEvent (the open match with the human in it) before trusting the
     * field's null. Before this, the new scene took the "no human match" branch and finishRound() skipped the match.
     */
    private void recoverHumanMatch(String when) {
        if (humanMatch != null || currentEvent == null || currentEvent.matches == null)
            return;
        AdventureEventData.AdventureEventMatch open =
                InnRoundState.openHumanMatch(currentEvent.matches.get(currentEvent.currentRound));
        if (open == null)
            return;
        open.round = currentEvent.currentRound;
        humanMatch = open;
        System.out.println("[TFR-Event] round " + currentEvent.currentRound + ": " + when + " on a scene with no match"
                + " queued (rebuilt after a walk out of the Inn) - the player's match vs "
                + (open.p2 == null ? "?" : open.p2.getName()) + " recovered from the event");
    }

    // Inn-tournament tutorial nudge (2026-08-29 user request, main quest "Win a duel" epilogue):
    // main-quest id 74 auto-issues right after the player's first duel win, prompting them to
    // try an Inn tournament. While that quest is still active (i.e. this is the player's first
    // attempt since being nudged), an early loss refunds the Coin entry fee, and a win gets a
    // plain acknowledgment - neither applies once the quest completes, so this stays a one-time
    // tutorial lifeline, not a standing rule for every future tournament.
    public static final int INN_TOURNAMENT_TUTORIAL_QUEST_ID = 74; // public since round 245: AdventurePlayer.addQuest(), AdventureQuestController.showQuestDialogs()

    /**
     * The Coin refund is a ONE-TIME safety net, not a standing rule of the Inn - user decision,
     * re-confirmed 2026-09-01 after they hit exactly the confusion it causes.
     * <p>
     * Quest 74's only objective is {@code EventFinish} with a count of 1, so the quest completes
     * the moment the player finishes their FIRST tournament - including by being knocked out of
     * it. A player who loses round 1, gets the Coin back, and then enters a second tournament has
     * already spent the net, and that second one refunds nothing. Correct, but it reads as a bug
     * from the outside - which is why the quest prologue and the refund dialog now both say
     * plainly that it fires once, and why [TFR-InnRefund] names every gate on each loss.
     * Do NOT "fix" this by dropping the gate without asking: Coin entry staying a real risk after
     * the tutorial is the point.
     * <p>
     * Round 639 (the user, who skipped the introduction, lost their first tournament and kept no Coin: "make the
     * one-time refund apply to every player's first tournament, tutorial or not"): "Skip the introduction" never runs
     * the tutorial that hands quest 74 out, so that player never had the net. It now also opens for a player who has
     * never finished a tournament and never had quest 74 (firstTournamentNetOpen) - still once per player: the
     * INN_TOURNAMENT_QUEST_FLAG it reads is set when the net is used and when any tournament finishes
     * (PlayerStatistic.setResult), and it outlives a New Game+.
     */
    private boolean innTutorialQuestActive() {
        return AdventurePlayer.current().getQuests().stream().anyMatch(q ->
                q.getID() == INN_TOURNAMENT_TUTORIAL_QUEST_ID && !q.completed && !q.failed);
    }

    /** Round 639: the first-tournament net for a player the tutorial never reached (see above). */
    private boolean firstTournamentNetOpen() {
        AdventurePlayer player = AdventurePlayer.current();
        return player.getCharacterFlag(AdventurePlayer.INN_TOURNAMENT_QUEST_FLAG) == 0
                && player.getStatistic().completedEventCount() == 0;
    }

    public void setWinner(boolean winner, boolean isArena) {
        recoverHumanMatch("a duel result came back");
        if (humanMatch == null) {
            System.out.println("[TFR-Event] duel result (won=" + winner + ") but the event has no open match for the"
                    + " player in round " + (currentEvent == null ? "?" : currentEvent.currentRound) + " - ignored");
            refresh();
            return;
        }
        if (winner) {
            humanMatch.winner = humanMatch.p1;
            humanMatch.p1.wins++;
            humanMatch.p2.losses++;
            currentEvent.matchesWon++;
            if (innTutorialQuestActive()) {
                // Deferred and shown as a dialog for exactly the reason the refund message was
                // (2026-09-01 release review): GameHUD's stage is neither acted nor drawn while
                // this scene is up, so the notification animated and expired against a screen
                // nobody was looking at. Round 77 fixed the refund message and missed its sibling
                // four lines away.
                // FINAL ROUND ONLY (user spec 2026-09-01): "It gave me a message after winning
                // round 1... We don't need that message. The player is still busy with the
                // tournament and did not yet receive the booster." It used to fire on EVERY round
                // win, interrupting a run in progress to talk about loot the player has not been
                // handed yet - the boosters arrive when the event finishes, not per round.
                if (isFinalRound())
                    pendingFinalRoundNudge = true;
            }
        } else {
            humanMatch.winner = humanMatch.p2;
            humanMatch.p2.wins++;
            humanMatch.p1.losses++;
            currentEvent.matchesLost++;
            // Refund while the player has NOT yet earned a Coin of their own from this event
            // (user spec 2026-09-01: "check at what round the player gets his coin back and refund
            // it if he loses before that round"). Derived from the event's own reward table rather
            // than assumed - see coinRewardWinThreshold().
            // Diagnostic (2026-09-01): this refund has THREE independent gates and used to print
            // nothing at all, so a player reporting "I lost round 2 and got no coin back" could not
            // be diagnosed from forge.log - which is exactly the situation the project's standing
            // [TFR-*] logging rule exists to prevent. One line per loss, naming every gate.
            boolean paidWithCoin = currentEvent.enteredWithCoinItem != null;
            boolean alreadyEarned = hasEarnedCoinFromEvent();
            boolean tutorialActive = innTutorialQuestActive();
            boolean firstTournament = firstTournamentNetOpen(); // round 639
            boolean refund = paidWithCoin && !alreadyEarned && (tutorialActive || firstTournament);
            System.out.println("[TFR-InnRefund] loss in round " + currentEvent.currentRound + "/"
                    + currentEvent.rounds + " wins=" + currentEvent.matchesWon
                    + " coinRewardAt=" + coinRewardWinThreshold()
                    + " | paidWithCoin=" + paidWithCoin
                    + (paidWithCoin ? "(" + currentEvent.enteredWithCoinItem + ")" : "")
                    + " alreadyEarnedCoin=" + alreadyEarned
                    + " tutorialQuestActive=" + tutorialActive
                    + " firstTournament=" + firstTournament
                    + " -> refund=" + refund);
            if (refund) {
                // Round 639: the net is spent - this player's next tournament, in this run or a New Game+, risks the Coin.
                AdventurePlayer.current().setCharacterFlag(AdventurePlayer.INN_TOURNAMENT_QUEST_FLAG, 1);
                AdventurePlayer.current().addItem(currentEvent.enteredWithCoinItem);
                // Deferred to the end of setWinner - see showPendingCoinRefundDialog().
                pendingCoinRefundItem = currentEvent.enteredWithCoinItem;
                // ONE refund per entry (2026-09-01 release review). enteredWithCoinItem was never
                // cleared, so in a RoundRobin pod - where the player plays every round and can
                // therefore lose more than one - the Coin was handed back TWICE and the player
                // finished holding more Coins than they entered with. The quest prologue promises
                // one safety net, not one per losable round.
                currentEvent.enteredWithCoinItem = null;
            }
            // A loss IN the Final ends the tournament, so it gets the same wrap-up as a win there
            // (user spec: "Win or lose in round 3, say good you got a lot more cards now").
            // Losing earlier says nothing extra beyond the Coin refund above.
            // The refund takes precedence when both would fire - possible in a RoundRobin pod,
            // where the player plays every round and can reach the Final on fewer than the two
            // wins that earn a Coin. One dialog per round: the refund is the more actionable news,
            // and stacking two modals is what produced the 2026-09-01 soft-lock.
            if (isFinalRound() && pendingCoinRefundItem == null && innTutorialQuestActive())
                pendingFinalRoundNudge = true;
        }

//        if (winner) {
//            AdventureQuestController.instance().updateQuestsWin(currentMob,enemies);
//            AdventureQuestController.instance().showQuestDialogs(MapStage.this);
//        } else {
//           AdventureQuestController.instance().updateQuestsLose(currentMob);
//           AdventureQuestController.instance().showQuestDialogs(MapStage.this);
//        }

        finishRound();
        // Shown last, after finishRound() has rebuilt the bracket display, so the dialog is not
        // wiped by the refresh() that follows a round change. Still mutually exclusive, but for a
        // different reason since 2026-09-01: the Coin refund fires only on a loss BEFORE the
        // Final, and the wrap-up fires only ON the Final - so no round can raise both.
        showPendingCoinRefundDialog();
        showPendingFinalRoundDialog();
    }

    /**
     * Is the round that just finished the LAST one of this event?
     * <p>
     * Called from setWinner(), which runs BEFORE finishRound() - and finishRound() is what either
     * advances currentRound or ends the event. So at this point currentRound still names the round
     * just played, and comparing it to the event's total is exactly "was that the Final".
     */
    private boolean isFinalRound() {
        return currentEvent != null && currentEvent.currentRound == currentEvent.rounds;
    }

    /**
     * How many match wins this event requires before it hands the player a Coin of its own, or -1
     * if this format never does.
     * <p>
     * Read from the event's OWN reward table rather than hardcoded, because it genuinely differs
     * by format (user request 2026-09-01, after noting they had never played a RoundRobin and the
     * old fixed "round 3" rule was an assumption):
     * <ul>
     *   <li><b>Draft</b> - 2 wins pays a "Challenge Coin" (setupDraftRewards, tier r2);</li>
     *   <li><b>Sealed</b> - 2 wins pays a "Silver Challenge Coin" (setupSealedRewards, tier r2);</li>
     *   <li><b>Jumpstart</b> - never. Its three tiers pay gold only (100/200/500).</li>
     * </ul>
     * Matched on the item name containing "Coin" so a future reward table that pays a Bronze or
     * some new Coin is picked up automatically instead of silently falling through.
     */
    private int coinRewardWinThreshold() {
        if (currentEvent == null || currentEvent.rewards == null)
            return -1;
        int lowest = -1;
        for (AdventureEventData.AdventureEventReward reward : currentEvent.rewards) {
            if (reward == null || reward.itemRewards == null)
                continue;
            for (String item : reward.itemRewards) {
                if (item == null || !item.contains("Coin"))
                    continue;
                if (lowest < 0 || reward.minWins < lowest)
                    lowest = reward.minWins;
            }
        }
        return lowest;
    }

    /**
     * Has the player already won enough matches that this event owes them a Coin regardless? If so
     * the tutorial safety net stands down - they are not walking away empty-handed.
     * <p>
     * Keyed on WINS, not rounds, which is what makes it correct for both pairing styles: under
     * SingleElimination wins and rounds-survived are the same number, but under RoundRobin the
     * player plays every round and can reach the last one with any record.
     * <p>
     * A format that never pays a Coin (Jumpstart) returns false always, so the net covers every
     * loss there - the player has no other route back to the Coin they paid.
     */
    private boolean hasEarnedCoinFromEvent() {
        int threshold = coinRewardWinThreshold();
        return threshold >= 0 && currentEvent.matchesWon >= threshold;
    }

    /** Set when the FINAL round resolves, win or lose; consumed after finishRound(). */
    private boolean pendingFinalRoundNudge;

    /** Tutorial wrap-up, shown once the tournament is actually over - see isFinalRound(). */
    private void showPendingFinalRoundDialog() {
        if (!pendingFinalRoundNudge)
            return;
        pendingFinalRoundNudge = false;
        showDialog(createGenericDialog("Tournament Over",
                "However that went, you are walking out with a good deal more cards than you "
                        + "walked in with.\n\nNow is the time to work them into your deck.",
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
    }

    /** The Coin item refunded by the tutorial safety net this round, or null. Held rather than
     *  announced inline so the dialog can be raised after finishRound(); see setWinner(). */
    private String pendingCoinRefundItem;

    /**
     * Tells the player, unmissably, that the tutorial safety net just handed their Coin back
     * (user report 2026-09-01: "Currently they don't know they are getting it back").
     * <p>
     * Round 68 already named the refund, but did it through
     * {@code GameHUD.addNotification(...)} - and GameHUD's stage is NOT being rendered while the
     * player is sitting in this scene. That notification is a timed slide-in Action queued onto
     * that stage, so it animated and expired against a screen nobody was looking at. Exactly the
     * failure mode round 66 found for the duel-win Wood/Stone message: the right words attached
     * to the wrong stage. A blocking dialog on THIS scene cannot be missed.
     * <p>
     * The icon token and the name both come from the item itself, so this stays correct for the
     * Bronze, Silver and Gold Coins alike - the entry option the player actually used decides
     * which one is refunded.
     */
    private void showPendingCoinRefundDialog() {
        if (pendingCoinRefundItem == null)
            return;
        String item = pendingCoinRefundItem;
        pendingCoinRefundItem = null;
        ItemData coin = ItemListData.getItem(item);
        String icon = coin != null && coin.iconName != null && !coin.iconName.isEmpty()
                ? "[+" + coin.iconName + "] " : "";
        showDialog(createGenericDialog("Coin Returned",
                icon + "Tough luck - this one's on me.\n\n"
                        + "Here's your " + item + " back, so you are no worse off for trying. "
                        + "That was the one on the house, mind - from here on, the Coin "
                        + "you put down is the Coin you stand to lose.",
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
    }

    public void finishRound() {
        // TODO: Handle the scenario where a 3-match duel includes a draw. 
        // Currently, the system does not account for draws, which may lead to incorrect behavior.
        // Consider adding logic to track and resolve draw matches, ensuring the overall match outcome is determined correctly.
        if (currentEvent.currentRound == currentEvent.rounds) {
            finishEvent();
        } else currentEvent.currentRound += 1;
        refresh();
    }

    public void finishEvent() {
        currentEvent.eventStatus = AdventureEventController.EventStatus.Completed;
    }

    /**
     * Round 334: a Jumpstart event whose product this engine has no packs for (MSH in the 09.23 daily) cannot be
     * played. The Inn hands the entry back - the Coin it took, or the shards or gold it charged; an event entered
     * before those amounts were recorded is refunded the gold price - and the event ends as Abandoned, so the Inn
     * rolls a fresh one at its next turn.
     */
    private void voidUndealableEvent() {
        String refunded;
        if (currentEvent.enteredWithCoinItem != null && !currentEvent.enteredWithCoinItem.isEmpty()) {
            Current.player().addItem(currentEvent.enteredWithCoinItem);
            refunded = "your " + currentEvent.enteredWithCoinItem;
        } else if (currentEvent.entryPaidShards > 0) {
            Current.player().addShards(currentEvent.entryPaidShards);
            refunded = currentEvent.entryPaidShards + " [+Shards]";
        } else {
            int gold = currentEvent.entryPaidGold;
            if (gold <= 0) {
                gold = forge.adventure.util.Ascendance.innFee(currentEvent.eventRules.goldToEnter, changes);
            }
            Current.player().giveGold(gold);
            refunded = gold + " [+Gold]";
        }
        currentEvent.eventStatus = AdventureEventController.EventStatus.Abandoned;
        System.out.println("[TFR-Event] Jumpstart event on " + currentEvent.cardBlockName + " voided - no packs to deal;"
                + " entry returned: " + refunded);
        showDialog(createGenericDialog("No packs for this tournament", "This version of the game has no Jumpstart"
                + " packs for " + currentEvent.cardBlockName + ", so the tournament cannot be held. The Inn returns "
                + refunded + " and will hold a different event next time.", Forge.getLocalizer().getMessage("lblOK"),
                null, this::removeDialog, null));
        refresh();
    }

    public void loadMetaDraft() {
        if(currentEvent.jumpstartBoosters.isEmpty()) {
            metaDraftTable.setVisible(false);
            return;
        }

        metaDraftTable.setVisible(true);

        metaDraftTable.clear();
        for (Deck deckOption : currentEvent.jumpstartBoosters) {
            if (metaDraftTable.hasChildren())
                metaDraftTable.row();

            final TypingLabel packName = Controls.newTypingLabel(deckOption.getName().replaceFirst("^[A-Z]([A-Z|\\d]){2}\\s", ""));
            packName.skipToTheEnd();

            metaDraftTable.add(packName);
            //TODO: Replace with translations

            TextraButton previewButton = Controls.newTextButton("Preview");
            previewButton.addListener(new ClickListener() {
                public void clicked(InputEvent event, float x, float y) {
                    Forge.switchScene(DeckPreviewScene.getInstance(deckOption));
                }
            });

            TextraButton selectButton = Controls.newTextButton("Select");
            if (deckOption.getTags().contains("Selected")) {
                packName.setColor(Color.FOREST);
                selectButton.setColor(Color.FOREST);
                selectButton.setDisabled(true);
            } else {
                selectButton.addListener(new ClickListener() {
                    public void clicked(InputEvent event, float x, float y) {
                        selectButton.clearListeners();
                        deckOption.getTags().add("Selected");
                        if (!selectedJumpstartPackIsLast(deckOption)) {
                            loadMetaDraft();
                        } else {
                            metaDraftTable.setVisible(false);
                        }
                    }
                });
            }

            metaDraftTable.add(previewButton).padLeft(10);
            metaDraftTable.add(selectButton).padLeft(10);
        }
        eventPages[0] = metaDraftTable;
    }

    private boolean validateDeck() {
        String deckError = currentEvent.format.getDeckFormat().getDeckConformanceProblem(currentEvent.registeredDeck);

        if(deckError != null) {
            DialogData warning = new DialogData();
            warning.locname = "lblInvalidDeck";
            warning.text = "Deck " + deckError; //Needs localization but so does getDeckConformanceProblem.

            DialogData dismiss = new DialogData();
            dismiss.locname = "lblOK";
            warning.options = new DialogData[]{dismiss};

            loadDialog(warning);
            return false;
        }
        return true;
    }

    private boolean selectedJumpstartPackIsLast(Deck selectedPack) {
        int packsToPick = 3;
        int packsPicked = 0;
        Deck currentPicks = new Deck();
        for (Deck deckOption : currentEvent.jumpstartBoosters) {
            if (deckOption.getTags().contains("Selected")) {
                packsPicked++;
                currentPicks.getMain().addAll(deckOption.getAllCardsInASinglePool());
            }
            if (packsPicked >= packsToPick) {
                currentEvent.registeredDeck.getMain().clear();
                currentEvent.registeredDeck.getMain().addAll(currentPicks.getAllCardsInASinglePool());
                metaDraftTable.setVisible(false);
                currentEvent.eventStatus = Ready;
                refresh();
                return true;
            }
        }
        return false;
    }


}
