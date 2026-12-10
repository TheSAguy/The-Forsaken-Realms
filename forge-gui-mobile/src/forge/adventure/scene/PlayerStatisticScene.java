package forge.adventure.scene;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.ui.Window;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.SpriteDrawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Scaling;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Adventure;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.BiomeData;
import forge.adventure.data.EffectData;
import forge.adventure.data.EnemyData;
import forge.adventure.data.ItemData;
import forge.adventure.data.ItemListData;
import forge.adventure.data.WorldData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.Current;
import forge.adventure.util.Paths;
import forge.adventure.world.WorldSave;
import forge.assets.FBufferedImage;
import forge.card.ColorSet;
import forge.game.GameType;
import forge.localinstance.achievements.Achievement;
import forge.localinstance.achievements.AchievementCollection;
import forge.localinstance.achievements.CardActivationAchievements;
import forge.localinstance.achievements.PlaneswalkerAchievements;
import forge.model.FModel;
import forge.player.GamePlayerUtil;
import org.apache.commons.lang3.tuple.Pair;

import java.util.Map;

public class PlayerStatisticScene extends UIScene {
    Image avatar, avatarBorder;
    Image colorFrame;
    TextraLabel money, life, shards;
    TextraLabel wins, totalWins, eventWins, eventMatchWins;
    TextraLabel loss, totalLoss, eventLosses, eventMatchLosses;
    TextraLabel winloss, lossWinRatio, eventLossWinRatio, eventMatchLossWinRatio;
    TextraLabel headerAchievements, headerAvatar, headerName, headerWinLoss;
    TypingLabel playerName;
    TextraButton back, toggleAward;
    private final Table scrollContainer, achievementContainer;
    TextraLabel blessingScroll;
    ScrollPane scroller;
    Table root;
    boolean toggle = false;
    AchievementCollection planeswalkers, achievements, cardActivation;
    Scene lastGameScene;

    private PlayerStatisticScene() {
        super(Forge.isLandscapeMode() ? "ui/statistic.json" : "ui/statistic_portrait.json");
        planeswalkers = PlaneswalkerAchievements.instance;
        achievements = FModel.getAchievements(GameType.Adventure);
        cardActivation = CardActivationAchievements.instance;
        scrollContainer = new Table(Controls.getSkin());
        scrollContainer.row();
        achievementContainer = new Table(Controls.getSkin());
        blessingScroll = Controls.newTextraLabel("");
        blessingScroll.setAlignment(Align.topLeft);
        blessingScroll.setWrap(true);
        ui.onButtonPress("return", PlayerStatisticScene.this::back);
        ui.onButtonPress("quests", PlayerStatisticScene.this::quests);
        avatar = ui.findActor("avatar");
        avatarBorder = ui.findActor("avatarBorder");
        playerName = ui.findActor("playerName");
        life = ui.findActor("lifePoints");
        money = ui.findActor("money");
        shards = ui.findActor("shards");
        wins = ui.findActor("wins");
        colorFrame = ui.findActor("colorFrame");
        totalWins = ui.findActor("totalWins");
        loss = ui.findActor("loss");
        totalLoss = ui.findActor("totalLoss");
        winloss = ui.findActor("winloss");
        lossWinRatio = ui.findActor("lossWinRatio");

        eventMatchWins = ui.findActor("eventMatchWins");
        eventMatchLosses = ui.findActor("eventMatchLosses");
        eventMatchLossWinRatio = ui.findActor("eventMatchLossWinRatio");

        eventWins = ui.findActor("eventWins");
        eventLosses = ui.findActor("eventLosses");
        eventLossWinRatio = ui.findActor("eventLossWinRatio");

        totalWins = ui.findActor("totalWins");
        loss = ui.findActor("loss");
        totalLoss = ui.findActor("totalLoss");
        winloss = ui.findActor("winloss");
        lossWinRatio = ui.findActor("lossWinRatio");


        back = ui.findActor("return");
        toggleAward = ui.findActor("toggleAward");
        forge.adventure.util.TfrScreenTips.character(this, loss, toggleAward); // TFR round 1000: hover tips
        headerAchievements = Controls.newTextraLabel("[%110]" + Forge.getLocalizer().getMessage("lblAchievements"));
        headerAvatar = Controls.newTextraLabel("[%110]" + Forge.getLocalizer().getMessage("lblAvatar"));
        headerName = Controls.newTextraLabel("[%110]" + Forge.getLocalizer().getMessage("lblName"));
        headerWinLoss = Controls.newTextraLabel("[%110]" + Forge.getLocalizer().getMessage("lblWinProper") + "/" + Forge.getLocalizer().getMessage("lblLossProper"));
        toggleAward.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                toggleScroller();
            }
        });

        Window window = ui.findActor("scrollWindow");
        root = ui.findActor("enemies");
        root.add(headerAvatar).pad(5).center();
        root.add(headerName).fillX().pad(5).width(100).center();
        root.add(headerWinLoss).pad(5).center();
        root.row();
        scroller = new ScrollPane(scrollContainer);
        root.add(scroller).colspan(3);
        ScrollPane blessing = ui.findActor("blessingInfo");
        blessing.setActor(blessingScroll);
        window.add(root);
        // Round 899 (the user: "remove the old win/loss ratio, the Journal replaces that now. So you will only see the
        // Achievements."): the left panel stays on them and the toggle's slot closes up; the row's width is kept.
        if (forge.adventure.util.RealmJournal.enabled()) {
            toggleScroller();
            toggleAward.setVisible(false);
            TextraButton questsButton = ui.findActor("quests");
            float left = toggleAward.getX();
            if (Forge.isLandscapeMode()) {
                float half = (back.getRight() - left) / 2f;
                questsButton.setBounds(left, questsButton.getY(), half, questsButton.getHeight());
                back.setBounds(left + half, back.getY(), half, back.getHeight());
            } else {
                questsButton.setBounds(left, questsButton.getY(), questsButton.getRight() - left, questsButton.getHeight());
            }
        }
        // Round 897: the Journal's button. Portrait's blessing box is too small for a second button: it takes half of Quests.
        if (forge.adventure.util.RealmJournal.enabled() && !Forge.isLandscapeMode()) {
            TextraButton questsButton = ui.findActor("quests");
            float half = questsButton.getWidth() / 2f;
            questsButton.setWidth(half - 1f);
            TextraButton journal = Controls.newTextButton("Journal", JournalScene::show);
            journal.setBounds(questsButton.getX() + half + 1f, questsButton.getY(), half - 1f, questsButton.getHeight());
            ui.addActor(journal);
        }
    }

    // Round 910: the sheet's own buttons get keys. Plain checks, not KeyBinding entries: nothing new in the layouts' bindings.
    @Override
    public boolean keyPressed(int keycode) {
        if (dialogs.isEmpty()) {
            if (keycode == Input.Keys.J && forge.adventure.util.RealmJournal.enabled()) {
                JournalScene.show();
                return true;
            }
            if (keycode == Input.Keys.L && forge.adventure.util.Ascendance.isActive()) {
                levelSheet();
                return true;
            }
        }
        return super.keyPressed(keycode);
    }

    /** Round 910: the key on a button, as text (KeyHintLabel needs a KeyBinding, this font has no key glyphs); landscape only, as Quests' Q. */
    private static String keyHint(String key) {
        return Forge.isLandscapeMode() && !forge.gui.GuiBase.isAndroid()
                && com.badlogic.gdx.controllers.Controllers.getCurrent() == null ? " (" + key + ")" : "";
    }

    /** Round 897: landscape's blessing box holds the Journal's button. */
    private static boolean journalInBox() {
        return forge.adventure.util.RealmJournal.enabled() && Forge.isLandscapeMode();
    }

    private static PlayerStatisticScene object;

    public static PlayerStatisticScene instance(Scene lastGameScene) {
        if (object == null)
            object = new PlayerStatisticScene();
        if (lastGameScene != null)
            object.lastGameScene=lastGameScene;
        return object;
    }

    @Override
    public void dispose() {
        if (achievements != null) {
            for (Achievement a : achievements)
                ((FBufferedImage) a.getImage()).dispose();
        }
        if (planeswalkers != null) {
            for (Achievement a : planeswalkers)
                ((FBufferedImage) a.getImage()).dispose();
        }
        if (cardActivation != null) {
            for (Achievement a : cardActivation)
                ((FBufferedImage) a.getImage()).dispose();
        }
        if (forge.adventure.util.TfrAchievements.isEnabled()) {
            for (Achievement a : forge.adventure.util.TfrAchievements.get())
                ((FBufferedImage) a.getImage()).dispose();
        }
    }

    private void toggleScroller() {
        toggle = !toggle;
        if (toggle) {
            root.clear();
            root.add(headerAchievements).pad(5).colspan(2).center().expand();
            root.row();
            root.add(scroller).expand();
            scroller.setActor(achievementContainer);
            toggleAward.setText("[%125][+VS]");
        } else {
            root.clear();
            root.add(headerAvatar).pad(5).center();
            root.add(headerName).fillX().pad(5).width(100).center();
            root.add(headerWinLoss).pad(5).center();
            root.row();
            root.add(scroller).colspan(3);
            scroller.setActor(scrollContainer);
            toggleAward.setText("[%125][+AWARD]");
        }
        performTouch(scroller);
    }

    private TextureRegion getColorFrame(ColorSet color) {
        String colorName = "color_";
        if (color.hasWhite())
            colorName += "w";
        if (color.hasBlue())
            colorName += "u";
        if (color.hasBlack())
            colorName += "b";
        if (color.hasRed())
            colorName += "r";
        if (color.hasGreen())
            colorName += "g";
        return Config.instance().getAtlas(Paths.COLOR_FRAME_ATLAS).findRegion(colorName);
    }

    @Override
    public void enter() {
        Adventure.getInstance().renderTransitionScreen = false;
        super.enter();
        GameHUD.getInstance().updateBGM();
        achievementContainer.clear();
        achievements = FModel.getAchievements(GameType.Adventure); //always use the current collection
        recentlyEarned(); // round 727
        // Round 717: TFR's own achievements first, under their own heading, then Forge's duel ones.
        if (forge.adventure.util.TfrAchievements.isEnabled()) {
            achievementHeading("The Forsaken Realms");
            updateAchievements(forge.adventure.util.TfrAchievements.get(), false);
            achievementHeading("Duels");
        }
        updateAchievements(cardActivation, true);
        updateAchievements(planeswalkers, true);
        updateAchievements(achievements, false);
        scrollContainer.clear();

        if (playerName != null) {
            String gender = Current.player().isFemale() ? "{GRADIENT=MAGENTA;MAUVE;1;1}\u2640{ENDGRADIENT}[BLACK] " : "{GRADIENT=CYAN;BLUE;1;1}\u2642{ENDGRADIENT}[BLACK] ";
            playerName.setText(gender + GamePlayerUtil.getGuiPlayer().getName());
            playerName.skipToTheEnd();
        }
        if (avatar != null) {
            avatar.setDrawable(new TextureRegionDrawable(Current.player().avatar()));
        }
        if (life != null) {
            AdventurePlayer.current().onLifeChange(() -> life.setText("[+Life] [BLACK]" + AdventurePlayer.current().getLife() + "/" + AdventurePlayer.current().getMaxLife()));
        }
        if (money != null) {
            WorldSave.getCurrentSave().getPlayer().onGoldChange(() -> money.setText("[+Gold] [BLACK]" + AdventurePlayer.current().getGold()));
        }
        if (shards != null) {
            WorldSave.getCurrentSave().getPlayer().onShardsChange(() -> shards.setText("[+Shards] [BLACK]" + AdventurePlayer.current().getShards()));
        }
        // Round 803 (the user: "add the player's Notoriety level on his info page. Maybe condense win/loss and ration
        // into one line"): the Win row carries "Win: 9  Loss: 8  (53%)", the Loss row the Notoriety line, and the old
        // Win/Loss ratio row stays blank - the shared layouts' labels are reused, so nothing else on the page moves.
        String size = Forge.isLandscapeMode() ? "" : "[%80]"; // portrait has 72px before the blessing box
        if (wins != null) {
            int w = Current.player().getStatistic().totalWins();
            int l = Current.player().getStatistic().totalLoss();
            String percent = w + l == 0 ? "-" : Math.round(100f * w / (w + l)) + "%";
            wins.setText(size + Forge.getLocalizer().getMessage("lblWinProper") + ": " + w + "  "
                    + Forge.getLocalizer().getMessage("lblLossProper") + ": " + l + "  (" + percent + ")");
        }
        if (loss != null) {
            // Only on a plane with Notoriety Walls (the gate Settings' "Disable Notoriety" uses); blank elsewhere.
            forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
            boolean notoriety = tuning != null && tuning.notorietyWinsPerLevel > 0 && tuning.notorietyWallsPlain != null
                    && tuning.notorietyWallsPlain.length > 0;
            AdventurePlayer player = AdventurePlayer.current();
            loss.setText(!notoriety ? "" : size + "Notoriety: " + player.notorietyStreak()
                    + (AdventurePlayer.notorietyDisabled() ? " (off)" : " (level " + player.notorietyLevel() + ")"));
        }
        if (totalWins != null) {
            totalWins.setText("");
        }
        if (totalLoss != null) {
            totalLoss.setText("");
        }
        if (winloss != null) {
            // Round 838 (the user: "Could we somehow show what difficulty that are playing on?"): the old Win/Loss
            // ratio row names the save's difficulty in Settings' own words - "Difficulty: Insane", "Custom (Hard)".
            // Round 939: a run that changed level adds a small "(from Hard)" - the full "started on Hard" text ran off the sheet,
            // and a second line covered Notoriety; Settings' Difficulty row tells the whole story.
            String note = forge.adventure.util.CustomDifficulty.levelNote(AdventurePlayer.current(), "from ");
            winloss.setText(size + "Difficulty: " + forge.adventure.util.CustomDifficulty.levelName(AdventurePlayer.current())
                    + (note == null ? "" : " [%60](" + note + ")"));
        }
        if (lossWinRatio != null) {
            lossWinRatio.setText("");
        }
        if (eventMatchWins != null) {
            eventMatchWins.setText(String.valueOf(Current.player().getStatistic().eventWins()));
        }
        if (eventMatchLosses != null) {
            eventMatchLosses.setText(String.valueOf(Current.player().getStatistic().eventMatchLosses()));
        }
        if (eventMatchLossWinRatio != null) {
            eventMatchLossWinRatio.setText(Float.toString(Current.player().getStatistic().eventMatchWinLossRatio()));
        }
        if (eventWins != null) {
            eventWins.setText(String.valueOf(Current.player().getStatistic().eventWins()));
        }
        if (eventLosses != null) {
            eventLosses.setText(String.valueOf(Current.player().getStatistic().eventLosses()));
        }
        if (eventLossWinRatio != null) {
            eventLossWinRatio.setText(Float.toString(Current.player().getStatistic().eventWinLossRatio()));
        }

        if (colorFrame != null) {
            colorFrame.setDrawable(new TextureRegionDrawable(getColorFrame(Current.player().getColorIdentity())));
        }
        if (blessingScroll != null) {
            MapStage map = MapStage.getInstance();
            StringBuilder effects = new StringBuilder();
            String modifiers = Current.player().getModifiersDescription();
            if (!modifiers.isEmpty())
                effects.append("\n").append(Forge.getLocalizer().getMessage("lblModifiers")).append("\n").append(modifiers);
            BiomeData worldBiome = map.isInMap() ? null : WorldStage.getInstance().getStoredBiome();
            boolean ignoreGlobal = map.isInMap() ? map.ignoresGlobalEffect() : worldBiome != null && worldBiome.ignoreGlobalEffect;
            if (!ignoreGlobal)
                appendEffect(effects, "lblPlaneEffect", Config.instance().getConfigData().globalEffect, false);
            appendEffect(effects, "lblBiomeEffect", map.isInMap() ? map.getBiomeEffect() : worldBiome == null ? null : worldBiome.effect, false);
            appendEffect(effects, "lblDungeonEffect", map.getDungeonEffect(), false);
            appendEffect(effects, "lblBlessingEffect", Current.player().getBlessing(), true);
            // TFR round 1031 (the 11.13 merge): upstream's "Active effects" list replaces the blessing text; round 903's
            // portrait size and round 879's Doppelganger heading kept.
            String active = "[BLACK]" + Forge.getLocalizer().getMessage("lblActiveEffects") + "\n"
                    + (effects.length() == 0 ? Forge.getLocalizer().getMessage("lblNoActiveEffects") : effects.toString());
            blessingScroll.setText(size + active);
            forge.adventure.util.Doppelganger.headBlessing(blessingScroll, Current.player(), size, active); // TFR round 879
        }
        // Round 496 (the user: "On the character sheet is should show current level and progress, how much is needed for
        // next" and "We should add a Level sheet that shows what you picked on each level"): Ascendance heads the
        // blessing box - level, title, Power toward the next level, and the Level sheet's button - built in code, so the
        // shared statistic layouts are not forked.
        ScrollPane blessingBox = ui.findActor("blessingInfo");
        if (blessingBox != null && blessingScroll != null) {
            if (forge.adventure.util.Ascendance.isActive()) {
                float width = Math.max(60f, blessingBox.getWidth() - 6f);
                int[] progress = forge.adventure.util.Ascendance.progress();
                String title = forge.adventure.util.Ascendance.title();
                // Round 903: portrait's box is 80px tall, and a long title or 4-digit Power pushed the Level sheet button
                // out of it, so there the heading is 90%, the title takes its own line and Power is its icon and the amount, one line at any value.
                boolean landscape = Forge.isLandscapeMode();
                TextraLabel ascendance = Controls.newTextraLabel((landscape ? "" : "[%90]") + "[BLACK]Ascendance " + forge.adventure.util.Ascendance.level()
                        + (title.isEmpty() ? "" : (landscape ? " - " : "\n[BLACK]") + title) + "\n[BLACK][%85][WHITE]" + forge.adventure.util.Ascendance.ICON
                        + (landscape ? "[BLACK] Power " : "[BLACK] ") + progress[0] + " / " + progress[1] // round 517: the icon in its own colors
                        + (landscape ? " to level " + (forge.adventure.util.Ascendance.level() + 1) : ""));
                ascendance.setWrap(true);
                Table box = new Table();
                box.add(ascendance).width(width).left().row();
                Table buttons = new Table(); // round 897: the Journal beside it
                buttons.add(Controls.newTextButton("[%80]Level sheet" + keyHint("L"), this::levelSheet));
                if (journalInBox())
                    buttons.add(Controls.newTextButton("[%80]Journal" + keyHint("J"), JournalScene::show)).padLeft(3f);
                box.add(buttons).left().padTop(2f).padBottom(landscape ? 6f : 1f).row();
                box.add(blessingScroll).width(width).left().row();
                blessingBox.setActor(box);
            } else if (journalInBox()) { // round 897
                Table box = new Table();
                box.add(Controls.newTextButton("[%80]Journal" + keyHint("J"), JournalScene::show)).left().padBottom(6f).row();
                box.add(blessingScroll).width(Math.max(60f, blessingBox.getWidth() - 6f)).left().row();
                blessingBox.setActor(box);
            } else {
                blessingBox.setActor(blessingScroll);
            }
        }

        if (forge.adventure.util.RealmJournal.enabled()) { // round 899: no list to build
            performTouch(scroller);
            return;
        }
        for (Map.Entry<String, Pair<Integer, Integer>> entry : Current.player().getStatistic().getWinLossRecord().entrySet()) {
            EnemyData data = WorldData.getEnemy(entry.getKey());
            if (data == null) continue;
            // Round 897: the baked sheet's face. A new EnemySprite loads the enemy's whole atlas, and nothing frees it: 800 MB
            // at 195 names. A plane with no sheet goes on as before.
            TextureRegion face = forge.adventure.util.EnemyAvatars.region(data);
            Image enemyImage = face != null ? new Image(face) : new Image(new EnemySprite(data).getAvatar());
            enemyImage.setScaling(Scaling.stretch);
            scrollContainer.add(enemyImage).pad(5).size(16).fillY();
            // Bronze Coin marker (user spec 2026-08-31: "put a little star/coin next to the enemy
            // that has one of your bronze coins, so you know"). This enemy is holding a coin you
            // handed over as an ante ransom - beating them returns it.
            //
            // Drawn into the 16px spacer cell this row already reserved, so no other row moves and
            // the column alignment is untouched. Keyed on the statistic's own map key, which is the
            // same enemy name DuelScene stamps the ransom with, so the two cannot disagree; if a
            // name ever did drift the marker simply would not appear, rather than pointing at the
            // wrong row.
            if (Current.player().owesCoinRansom(entry.getKey())) {
                ItemData coinItem = ItemListData.getItem(AdventurePlayer.BRONZE_COIN_ITEM);
                Sprite coinSprite = coinItem == null ? null : coinItem.sprite();
                if (coinSprite != null) {
                    Image coinImage = new Image(new SpriteDrawable(coinSprite));
                    coinImage.setScaling(Scaling.fit);
                    scrollContainer.add(coinImage).pad(2).size(16).fillY();
                } else {
                    scrollContainer.add().width(16);
                }
            } else {
                scrollContainer.add().width(16);
            }
            scrollContainer.add(data.getDisplayName()).fillX().pad(5).width(120);
            scrollContainer.add(entry.getValue().getLeft().toString() + "/" + entry.getValue().getRight().toString()).pad(5);
            scrollContainer.row();
        }
        performTouch(scrollPaneOfActor(scrollContainer)); //can use mouse wheel if available to scroll
    }

    /** Round 717: a heading row over a group of trophies. */
    private void achievementHeading(String text) {
        achievementContainer.add(Controls.newTextraLabel("[%110]" + text)).colspan(2).left().pad(5);
        achievementContainer.row();
    }

    // Round 727 (the user: "the achievement I did get was not on the achievement board/list on the character sheet"): it
    // was - The Grand Evolution, a card ultimate - but below TFR's 16 entries, the unearned ones included, so the list
    // read as TFR's only. The newest RECENT_COUNT earned trophies of every group now head the list.
    private static final int RECENT_COUNT = 5;

    private void recentlyEarned() {
        java.util.List<Achievement> earned = new java.util.ArrayList<>();
        if (forge.adventure.util.TfrAchievements.isEnabled())
            for (Achievement a : forge.adventure.util.TfrAchievements.get())
                if (a.isActive())
                    earned.add(a);
        for (AchievementCollection group : new AchievementCollection[]{cardActivation, planeswalkers, achievements})
            if (group != null)
                for (Achievement a : group)
                    if (a.isActive() && (group != achievements || GameType.smartValueOf(a.getKey()) == null))
                        earned.add(a);
        if (earned.isEmpty())
            return;
        earned.sort((x, y) -> Long.compare(y.getTimestamp(), x.getTimestamp()));
        achievementHeading("Recently earned");
        for (Achievement a : earned.subList(0, Math.min(RECENT_COUNT, earned.size())))
            addAchievementRow(a);
        System.out.println("[TFR-Achievement] character sheet: " + earned.size() + " earned, newest " + earned.get(0).getKey());
    }

    private static void appendEffect(StringBuilder text, String labelKey, EffectData effect, boolean playerSide) {
        if (effect == null)
            return;
        text.append("\n").append(Forge.getLocalizer().getMessage(labelKey)).append("\n");
        if (effect.description != null)
            text.append(effect.description).append("\n");
        text.append(playerSide ? effect.getPlayerSideDescription() : effect.getEnemySideDescription());
    }

    void updateAchievements(AchievementCollection achievementCollection, boolean isActive) {
        for (Achievement a : achievementCollection) {
            if (isActive) {
                if (!a.isActive()) //skip inactive
                    continue;
            } else {
                GameType g = GameType.smartValueOf(a.getKey());
                if (g != null) //skip variants
                    continue;
            }
            addAchievementRow(a);
        }
    }

    private void addAchievementRow(Achievement a) {
        ((FBufferedImage) a.getImage()).dispose(); // engine merge 12.09 (upstream #13184): free the old buffer, rebuilt below
        a.updateTrophyImage();
        float alpha = a.isActive() ? 1f : 0.25f;
        if (((FBufferedImage) a.getImage()).getTexture() != null) {
            TextureRegion textureRegion = new TextureRegion(((FBufferedImage) a.getImage()).getTexture());
            textureRegion.flip(false, true);
            Image image = new Image(textureRegion);
            image.getColor().a = alpha;
            achievementContainer.add(image).height(50).width(40).center().pad(5);
        }
        String value = "[%105]" + (a instanceof forge.adventure.util.TfrAchievement
                ? ((forge.adventure.util.TfrAchievement) a).shownName() : a.getDisplayName()) + "[%98]"; // round 717: hidden ones
        String subTitle = a.getSubTitle(true);
        if (subTitle != null)
            value += "\n" + subTitle;
        TextraLabel label = Controls.newTextraLabel(value);
        label.getColor().a = alpha;
        // Round 899 (follow-up): the text wraps at the panel's edge, whichever layout's panel: 76 is the trophy's 50 and the
        // pads, the frame and the scroll bar.
        label.setWrap(true);
        achievementContainer.add(label).left().pad(5).width(ui.findActor("scrollWindow").getWidth() - 76f);
        achievementContainer.row();
    }

    public boolean quests() {
        Forge.switchScene(QuestLogScene.instance(lastGameScene),true);
        return true;
    }

    /** Round 533 (the user: "when you click on the 'Level Sheet', it should basically take you to the same spot as if you
     *  clicked on the 'Asc' on the main HUD. If you have a current level select pending"): with a reward waiting, back to
     *  the town or world and its choice opens there, as the HUD panel's tap does; else the sheet over this screen. */
    private void levelSheet() {
        if (forge.adventure.util.Ascendance.pendingChoices() <= 0) {
            forge.adventure.util.AscendanceUI.openLevelSheet(this);
            return;
        }
        System.out.println("[TFR-Ascend] character sheet's Level sheet with " + forge.adventure.util.Ascendance.pendingChoices()
                + " reward(s) waiting - back to the map for the choice");
        back();
        com.badlogic.gdx.Gdx.app.postRunnable(forge.adventure.util.AscendanceUI::openFromHud);
    }

    @Override
    public boolean leave() {
        forge.adventure.util.EnemyAvatars.release(); // round 897: enter builds the rows again
        return super.leave();
    }

    @Override
    public boolean back(){
        Adventure.getInstance().renderTransitionScreen = true;
        Scene target = lastGameScene == null ? GameScene.instance() : lastGameScene;
        if (!Forge.switchBackTo(target))
            Forge.switchScene(target);
        return true;
    }

}
