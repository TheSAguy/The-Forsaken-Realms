package forge.adventure.stage;

import com.badlogic.gdx.Input;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.OrthographicCamera;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.ui.Button;
import com.badlogic.gdx.scenes.scene2d.ui.Cell;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Scaling;
import com.badlogic.gdx.utils.Timer;
import com.badlogic.gdx.utils.viewport.ScalingViewport;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingAdapter;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.Graphics;
import forge.adventure.character.CharacterSprite;
import forge.adventure.character.MapActor;
import forge.adventure.character.PlayerSprite;
import forge.adventure.data.DialogData;
import forge.adventure.data.EffectData;
import forge.adventure.data.PointOfInterestData;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.scene.RewardScene;
import forge.adventure.scene.Scene;
import forge.adventure.scene.StartScene;
import forge.adventure.scene.TileMapScene;
import forge.adventure.scene.UIScene;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.Current;
import forge.adventure.util.KeyBinding;
import forge.adventure.util.MapDialog;
import forge.adventure.util.Paths;
import forge.adventure.util.TerritoryControl;
import forge.adventure.world.WorldSave;
import forge.assets.FBufferedImage;
import forge.assets.FImageComplex;
import forge.assets.FSkinImage;
import forge.card.CardImageRenderer;
import forge.card.CardRenderer;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.deck.DeckProxy;
import forge.game.GameType;
import forge.gui.FThreads;
import forge.gui.GuiBase;
import forge.screens.CoverScreen;
import forge.util.MyRandom;
import forge.util.ScreenUtil;

import java.util.HashMap;
import java.util.Map;

/**
 * Base class to render a player sprite on a map
 * used for the over world and dungeons
 */
public abstract class GameStage extends Stage {

    private final OrthographicCamera camera;
    private boolean zoomChanged;
    Group backgroundSprites;
    SpriteGroup foregroundSprites;
    PlayerSprite player;
    private float touchX = -1;
    private float touchY = -1;
    private final float timer = 0;
    private float animationTimeout = 0;
    // Round 292 (user: "Can we increase how far one can Zoom out on the Main / Overworld map?"): 1.5 -> 2.0.
    // 2.0 is the ceiling the overworld can honor as it stands. WorldBackground keeps the 3x3 block of chunks
    // around the player loaded, and a chunk is max(screen w, h) / tile = 30 tiles, so the loaded ground
    // reaches at least 30 tiles past the player's own chunk in every direction. At zoom z the view's half-width
    // is 15z tiles (480 px / 16 / 2), so past 2.0 a player standing at a chunk's edge would see unloaded black
    // at the screen's side. Going further means loading a wider ring of chunks - upstream's pooled chunk list
    // is sized for 3x3 (18 points) - which is a bigger change, not a number.
    public static float maximumScrollDistance = 2.0f;
    public static float minimumScrollDistance = 0.3f;
    private final Vector2 keyboardInput = new Vector2();
    private final Vector2 controllerInput = new Vector2();
    private final Vector2 touchInput = new Vector2();
    protected final Vector2 touchKnobInput = new Vector2();

    private static final String SCROLLING_TEXT = "scrollingText";
    private String extraAnnouncement = "";

    protected final Dialog dialog;
    protected Stage dialogStage;
    protected boolean dialogOnlyInput;
    protected final Array<TextraButton> dialogButtonMap = new Array<>();
    TextraButton selectedKey;
    private final Vector2 inputPriorityDir = new Vector2();
    private final Vector2 touchConversionVec = new Vector2();
    private final Vector2 touchDiffVec = new Vector2();
    private final Vector2 collisionAdjX = new Vector2();
    private final Vector2 collisionAdjY = new Vector2();
    private final Rectangle collisionBounds = new Rectangle();

    public Dialog getDialog() {
        return dialog;
    }

    public boolean isDialogOnlyInput() {
        return dialogOnlyInput;
    }

    public void setDialogStage(Stage dialogStage) {
        this.dialogStage = dialogStage;
    }

    public void showDialog() {
        if (dialogStage == null) {
            setDialogStage(GameHUD.getInstance());
        }
        GameHUD.getInstance().playerIdle();
        // Halt any in-flight movement too, not just the animation - without this the player kept
        // walking toward their last destination behind the dialog (reported while rebuilding
        // buildings in towns, 2026-08-08 late; OnCollide's rebuild path already did its own
        // stop(), this generalizes it to every dialog on any stage).
        if (getPlayerSprite() != null)
            getPlayerSprite().stop();
        dialogButtonMap.clear();
        // CRASH FIX 2026-08-30: this used to blind-cast every button-table cell to TextraButton.
        // That held only while the table contained nothing but buttons - the same day's
        // scrollable-option-list change (MapDialog, for the 200-entry shop chooser) puts a
        // ScrollPane in that table and every long dialog threw ClassCastException on open.
        // Descends into ScrollPane/Table instead, so controller and keyboard focus still find
        // every real button wherever it is nested.
        for (int i = 0; i < dialog.getButtonTable().getCells().size; i++) {
            collectDialogButtons(dialog.getButtonTable().getCells().get(i).getActor());
        }
        dialog.show(dialogStage, Actions.show());
        dialog.setPosition((dialogStage.getWidth() - dialog.getWidth()) / 2, (dialogStage.getHeight() - dialog.getHeight()) / 2);
        dialogOnlyInput = true;

        if (Forge.hasExternalInput() && !dialogButtonMap.isEmpty())
            dialogStage.setKeyboardFocus(dialogButtonMap.first());
    }

    /** Gathers every TextraButton under an actor for dialogButtonMap, descending through the
     *  ScrollPane/Table wrappers a long option list is nested in. Anything else is ignored. */
    private void collectDialogButtons(Actor actor) {
        if (actor instanceof TextraButton) {
            dialogButtonMap.add((TextraButton) actor);
        } else if (actor instanceof ScrollPane) {
            collectDialogButtons(((ScrollPane) actor).getActor());
        } else if (actor instanceof Table) {
            for (Cell<?> cell : ((Table) actor).getCells())
                collectDialogButtons(cell.getActor());
        }
    }

    /**
     * Show a one-button message using the stage's existing modal dialog. Returns false when
     * another Adventure dialog is already active so the caller can retry without losing it.
     */
    public boolean showImageLoadFailureDialog(String title, String message) {
        if (dialogOnlyInput) {
            return false;
        }

        dialog.getButtonTable().clear();
        dialog.getContentTable().clear();
        dialog.clearListeners();

        TextraButton ok = Controls.newTextButton(Forge.getLocalizer().getMessage("lblOK"), this::hideDialog);
        dialog.getButtonTable().add(ok).width(240f);
        TypingLabel label = Controls.newTypingLabel(title + "\n\n" + message.replace("[", "[["));
        label.setWrap(true);
        label.skipToTheEnd();
        addScrollingText(label, 250f);
        dialog.setKeepWithinStage(true);
        showDialog();
        return true;
    }

    public void hideDialog() {
        dialog.hide(Actions.sequence(Actions.sizeTo(dialog.getOriginX(), dialog.getOriginY(), 0.3f), Actions.hide()));
        dialogOnlyInput = false;
        selectedKey = null;
        dialog.clearListeners();
        // Full movement stop, not just the showDialog()-time one (2026-08-29 user report: after
        // repairing/interacting with a building, the player kept walking toward wherever they'd
        // been heading before the collision). showDialog()'s stop() only zeroes the player's
        // current direction/animation - it never clears touchX/touchY (the stored click-to-walk
        // target), which isDialogOnlyInput() also leaves untouched while the dialog is up. The
        // instant dialogOnlyInput flips back to false above, act()'s input recompute reads that
        // still-stale target and resumes movement toward it. stop() (already used by
        // touchUp/touchCancelled for the same reason) clears the target and every input vector
        // for both player singletons, so every dialog close - building, quest, or NPC - now
        // leaves the player standing still.
        stop();
    }

    /**
     * Triggered when the hud is showing a dialog, which is tracked separately
     *
     * @param isShowing Whether a dialog is currently showing
     */
    public void hudIsShowingDialog(boolean isShowing) {
        dialogOnlyInput = isShowing;
    }

    public void effectDialog(EffectData effectData) {
        effectDialog(effectData.getIntro(Forge.getLocalizer().getMessage("lblEffectDialogDescription")), effectData.getEnemySideDescription(), null);
    }

    /** @param details the effect text, starting with the header that says which side gets it */
    public void effectDialog(String intro, String details, Runnable onClose) {
        dialog.getButtonTable().clear();
        dialog.getContentTable().clear();
        dialog.clearListeners();
        TextraButton ok = Controls.newTextButton("OK", () -> {
            hideDialog();
            if (onClose != null)
                onClose.run();
        });
        ok.setVisible(false);
        TypingLabel L = Controls.newTypingLabel("{GRADIENT=CYAN;WHITE;1;1}" + intro + "{ENDGRADIENT}\n" + details);
        L.setTypingListener(new TypingAdapter() {
            @Override
            public void end() {
                ok.setVisible(true);
            }
        });
        dialog.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                L.skipToTheEnd();
                super.clicked(event, x, y);
            }
        });
        dialog.getButtonTable().add(ok).width(240f);
        addScrollingText(L, 250f);
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    /** Adds the dialog's text last, scrolling with a more-arrow when the rest of the dialog leaves too little room. */
    public void addScrollingText(TypingLabel label, float width) {
        label.setWrap(true);
        label.setWidth(width);
        label.layout();
        float room = GameHUD.getInstance().getHeight() - dialog.getPrefHeight() - 30;
        boolean overflows = label.getPrefHeight() > room;
        Table text = new Table();
        if (overflows) {
            // 6 gap + 2 scroll bar + 5 right margin keeps the dialog at the same width
            label.setWidth(width - 13);
            label.layout();
            text.add(label).width(width - 13).padRight(6);
            // typing would carry on below the visible part, so show it all at once
            label.skipToTheEnd();
        } else {
            text.add(label).width(width);
        }
        ScrollPane pane = new ScrollPane(text, RewardScene.thinScrollBarStyle());
        pane.setName(SCROLLING_TEXT);
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        // a ScrollPane only takes scroll focus on touch-down, so hovering hands it the mouse wheel
        pane.addListener(new InputListener() {
            @Override
            public void enter(InputEvent event, float x, float y, int pointer, Actor fromActor) {
                if (pointer == -1)
                    event.getStage().setScrollFocus(pane);
            }
        });
        Table content = dialog.getContentTable();
        if (overflows) {
            int column = content.add(pane).width(width - 5).height(room - 5).padTop(5).padRight(5).getColumn();
            content.row();
            for (int i = 0; i < column; i++)
                content.add();
            content.add(new RewardScene.MoreArrow(pane)).padTop(4);
        } else {
            content.add(pane).width(width).height(label.getPrefHeight()).row();
        }
    }

    /** Scrolls the dialog's text half a page, for keys and controllers. @return false when the text has nothing to scroll */
    protected boolean scrollDialogText(boolean down) {
        if (!(dialog.findActor(SCROLLING_TEXT) instanceof ScrollPane pane) || pane.getMaxY() <= 0)
            return false;
        pane.setScrollY(pane.getScrollY() + (down ? 0.5f : -0.5f) * pane.getHeight());
        return true;
    }

    public boolean dialogInput(int keycode) {
        if (dialogOnlyInput) {
            if (KeyBinding.Up.isPressed(keycode) && !scrollDialogText(false)) {
                selectPreviousDialogButton();
            }
            if (KeyBinding.Down.isPressed(keycode) && !scrollDialogText(true)) {
                selectNextDialogButton();
            }
            if (KeyBinding.ScrollUp.isPressed(keycode)) {
                scrollDialogText(false);
            }
            if (KeyBinding.ScrollDown.isPressed(keycode)) {
                scrollDialogText(true);
            }
            if (KeyBinding.Use.isPressed(keycode)) {
                performTouch(dialogStage.getKeyboardFocus());
            }
        }
        return true;
    }

    public void performTouch(Actor actor) {
        if (actor == null)
            return;
        actor.fire(UIScene.eventTouchDown());
        Timer.schedule(new Timer.Task() {
            @Override
            public void run() {
                actor.fire(UIScene.eventTouchUp());
            }
        }, 0.10f);
    }

    private void selectNextDialogButton() {
        if (dialogButtonMap.size < 2)
            return;
        if (!(dialogStage.getKeyboardFocus() instanceof Button)) {
            dialogStage.setKeyboardFocus(dialogButtonMap.first());
            return;
        }
        for (int i = 0; i < dialogButtonMap.size; i++) {
            if (dialogStage.getKeyboardFocus() == dialogButtonMap.get(i)) {
                i += 1;
                i %= dialogButtonMap.size;
                dialogStage.setKeyboardFocus(dialogButtonMap.get(i));
                return;
            }
        }
    }

    private void selectPreviousDialogButton() {
        if (dialogButtonMap.size < 2)
            return;
        if (!(dialogStage.getKeyboardFocus() instanceof Button)) {
            dialogStage.setKeyboardFocus(dialogButtonMap.first());
            return;
        }
        for (int i = 0; i < dialogButtonMap.size; i++) {
            if (dialogStage.getKeyboardFocus() == dialogButtonMap.get(i)) {
                i -= 1;
                if (i < 0)
                    i = dialogButtonMap.size - 1;
                dialogStage.setKeyboardFocus(dialogButtonMap.get(i));
                return;
            }
        }
    }

    public void showImageDialog(String message, FBufferedImage fb, Runnable runnable) {
        showImageDialog(message, fb, runnable, false);
    }

    // Round 658 (the user, of the defeat dialog: "On the Victory and Defeat screens, can we add a link to the 'History'
    // / Replay, so they can view that before they exit"): a dialog that sends the player to the History replay is shown
    // again, exactly as it was, when they come back - this stage's enter() re-shows it.
    private Runnable pendingDialogReshow;

    /** Round 658: leave a dialog for the History replay; {@code reshow} puts the dialog back on return (at once when
     *  there is no replay to open). */
    public void historyFromDialog(Runnable reshow) {
        hideDialog();
        if (!forge.adventure.scene.HistoryScene.canShow()) {
            reshow.run();
            return;
        }
        pendingDialogReshow = reshow;
        System.out.println("[TFR-History] opened from a result dialog - it returns when the replay is closed");
        forge.adventure.scene.HistoryScene.show();
    }

    /** Round 658: the History button under a result dialog's own buttons, when there is a replay to open. */
    protected void addHistoryButton(Dialog dialog, Runnable reshow) {
        if (!forge.adventure.scene.HistoryScene.canShow())
            return;
        dialog.getButtonTable().row();
        dialog.getButtonTable().add(Controls.newTextButton("History", () -> historyFromDialog(reshow))).width(240f).row();
    }

    /** {@code withHistory} (round 658): a History button under OK - the death and boss-defeat dialogs. */
    public void showImageDialog(String message, FBufferedImage fb, Runnable runnable, boolean withHistory) {
        showImageDialog(message, fb, runnable, withHistory, true);
    }

    /** Round 727: an "Achievement Earned" dialog - Forge's (GuiMobile.showImageDialog) and TFR's own (TfrAchievements).
     *  The trophy is flipped upright only: the mirror flip of the other image dialogs drew the card's text backwards
     *  (the user's screenshot of The Grand Evolution); the Statistics list already flips it this way. */
    public void showAchievementDialog(String message, FBufferedImage fb, Runnable runnable) {
        showImageDialog(message, fb, runnable, false, false);
    }

    private void showImageDialog(String message, FBufferedImage fb, Runnable runnable, boolean withHistory, boolean mirror) {
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        if (fb != null && fb.getTexture() != null) {
            TextureRegion tr = new TextureRegion(fb.getTexture());
            tr.flip(mirror, true);
            Image image = new Image(tr);
            image.setScaling(Scaling.fit);
            Cell<Image> imageCell = dialog.getContentTable().add(image).height(100);
            if (fb instanceof DefeatBadge)
                imageCell.width(DefeatBadge.CELL_WIDTH); // round 912: else the cell takes the buffer's width and the dialog widens
            dialog.getContentTable().row();
        }
        TypingLabel L = Controls.newTypingLabel(message);
        L.skipToTheEnd();
        dialog.getButtonTable().add(Controls.newTextButton("OK", () -> {
            hideDialog();
            Timer.schedule(new Timer.Task() {
                @Override
                public void run() {
                    if (fb != null)
                        fb.dispose();
                }
            }, 0.5f);
            if (runnable != null) {
                runnable.run();
            }
        })).width(240f);
        if (withHistory)
            addHistoryButton(dialog, () -> showImageDialog(message, fb, runnable, true)); // fb kept: only OK disposes it
        addScrollingText(L, 250f); // upstream #12992: the text goes in last, scrolling when it is too tall
        dialog.setKeepWithinStage(true);
        setDialogStage(GameHUD.getInstance());
        showDialog();
    }

    public void showDeckAwardDialog(String message, Deck deck, Runnable runnable) {
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        DeckProxy dp = new DeckProxy(deck, "Constructed", GameType.Constructed, null);
        FImageComplex cardArt = CardRenderer.getCardArt(dp.getHighestCMCCard());
        if (cardArt != null && cardArt.getTextureRegion() != null) {
            TextureRegion textureRegion = cardArt.getTextureRegion();
            if (CardImageRenderer.forgeArt == cardArt)
                textureRegion.flip(false, true); // fix inverted
            Image art = new Image(textureRegion);
            art.setWidth(58);
            art.setHeight(46);
            art.setPosition(25, 43);
            Image image = new Image(FSkinImage.ADV_DECKBOX.getTextureRegion());
            image.setWidth(60);
            image.setHeight(80);
            image.setPosition(24, 10);
            ColorSet colorSet = DeckProxy.getColorIdentity(deck);
            TypingLabel deckColors = Controls.newTypingLabel(Controls.colorIdToTypingString(colorSet, true).toUpperCase());
            deckColors.skipToTheEnd();
            deckColors.setAlignment(Align.center);
            deckColors.setPosition(14, 44);
            TextraLabel deckname = Controls.newTextraLabel(deck.getName());
            deckname.setAlignment(Align.center);
            deckname.setWrap(true);
            deckname.setWidth(80);
            deckname.setPosition(14, 28);
            Group group = new Group();
            group.addActor(art);
            group.addActor(image);
            group.addActor(deckColors);
            group.addActor(deckname);
            dialog.getContentTable().add(group).height(100).width(100).center();
            dialog.getContentTable().row();
        } else {
            TypingLabel label = Controls.newTypingLabel("[%120]" + Controls.colorIdToTypingString(DeckProxy.getColorIdentity(deck)).toUpperCase() + "\n[%]" + deck.getName());
            label.skipToTheEnd();
            label.setAlignment(Align.center);
            dialog.getContentTable().add(label).align(Align.center);
            dialog.getContentTable().row();
        }

        TypingLabel L = Controls.newTypingLabel(message);
        L.skipToTheEnd();

        dialog.getButtonTable().add(Controls.newTextButton("OK", () -> {
            hideDialog();
            if (runnable != null)
                runnable.run();
        })).width(240);
        addScrollingText(L, 250f);
        dialog.setKeepWithinStage(true);
        setDialogStage(GameHUD.getInstance());
        showDialog();
    }

    public boolean axisMoved(Controller controller, int axisIndex, float value) {
        if (MapStage.getInstance().isDialogOnlyInput() || isPaused()) {
            return true;
        }
        controllerInput.set(controller.getAxis(0), -controller.getAxis(1));
        return true;
    }

    public void setTouchKnobInput(float x, float y) {
        touchKnobInput.set(x, y);
    }

    enum PlayerModification {
        Sprint,
        Hide,
        Fly

    }

    HashMap<PlayerModification, Float> currentModifications = new HashMap<>();

    public void modifyPlayer(PlayerModification mod, float value) {
        currentModifications.merge(mod, value, Float::sum);
    }

    public void flyFor(float value) {
        modifyPlayer(PlayerModification.Fly, value);
        player.playEffect(Paths.EFFECT_FLY);
    }

    public void hideFor(float value) {
        modifyPlayer(PlayerModification.Hide, value);
        player.setColor(player.getColor().r, player.getColor().g, player.getColor().b, 0.5f);
        player.playEffect(Paths.EFFECT_HIDE);
    }

    public void sprintFor(float value) {
        modifyPlayer(PlayerModification.Sprint, value);
        player.playEffect(Paths.EFFECT_SPRINT);
    }

    public void startPause(float i) {
        startPause(i, null);
    }

    public void startPause(float i, Runnable runnable) {
        onEndAction = runnable;
        animationTimeout = i;
        player.setMovementDirection(Vector2.Zero);
    }

    public boolean isPaused() {
        return animationTimeout > 0;
    }

    // Round 126 (2026-09-06, user report: "when you load a game after losing in a dungeon, the
    // dungeon disappears when you enter"): the match-result follow-up is DEFERRED - setWinner()
    // parks it in startPause()'s onEndAction (behind a libGDX Timer task first, on a win) and
    // act() runs it once the hit/attack animation has played. A save loaded inside that window
    // (the user reloads after every loss) leaves the callback armed on this stage, and the loaded
    // game then pays for a loss it never had the next time the stage acts - for MapStage that is
    // the next dungeon entered, whose rootPoint gets DungeonRotation.onDungeonDefeat() + the life
    // loss + exitDungeon() (log: "[DungeonRotation] Mages' Fort despawned" right after
    // "[TFR-Life] load"). The defeat follow-ups (resetPlayerLocation's teleport-to-Spawn +
    // autosave, defeatedFromBoss' dialog) sit behind Timer tasks with the same exposure.
    // WorldStage.clearCache() cancels both stages' pending actions on every load and new game.
    protected Timer.Task pendingResultTask;

    protected void scheduleResultTask(Timer.Task task, float delaySeconds) {
        pendingResultTask = task;
        Timer.schedule(task, delaySeconds);
    }

    /** Round 302: a match result still waiting behind its Timer task. The agent bridge's idle test reads it - its
     *  settle() returned inside this window, and the test's save/load then dropped the win's rewards (clearCache()). */
    public boolean hasPendingResultTask() {
        return pendingResultTask != null && pendingResultTask.isScheduled();
    }

    // Round 129 (user report 2026-09-06: "I pick up some resources in a dungeon. Then the next
    // time I enter a town, I see the little '+2 Shards' text on the screen, as if I just picked up
    // those resources from before in the town... I think it's text only"). Exactly right, on both
    // counts. AdventurePlayer.addStatusMessage() builds the floating "+2 Shards" label and adds it
    // STRAIGHT TO THE STAGE - not to MapStage's `actors` list, and not to foregroundSprites - so
    // MapStage.loadMap()'s actor sweep never touched it. The label removes itself at the end of a
    // 3-second move+fade action, and actions only advance while the stage is being acted; walk out
    // of the dungeon inside those 3 seconds and the label is simply frozen mid-action on a stage
    // nobody is rendering. MapStage is a process singleton, so the next map loaded into it - the
    // town - resumes the leftover action, and the old dungeon's pickup floats up over the town.
    // The reward itself was granted once, at pickup (addReward() runs immediately, nowhere near
    // this label), which is why it was text only. Tracked here so both the map swap and a save
    // load can drop them; same class of bug as the shop-registry corpses loadMap() already clears.
    private final Array<Actor> statusMessages = new Array<>();

    public void addStatusMessage(Actor label) {
        // Prune the ones that already finished and removed themselves, so a long stay in one map
        // cannot grow this list without bound.
        for (int i = statusMessages.size - 1; i >= 0; i--) {
            if (statusMessages.get(i).getStage() == null)
                statusMessages.removeIndex(i);
        }
        statusMessages.add(label);
        addActor(label);
    }

    public void clearStatusMessages() {
        int dropped = 0;
        for (Actor label : statusMessages) {
            if (label.getStage() != null) {
                label.clearActions();
                label.remove();
                dropped++;
            }
        }
        statusMessages.clear();
        if (dropped > 0)
            System.out.println("[TFR-StatusMessage] " + getClass().getSimpleName() + ": discarded "
                    + dropped + " unfinished pickup label(s) from the previous map");
    }

    public void cancelPendingActions() {
        boolean hadAction = onEndAction != null || animationTimeout > 0;
        boolean hadTask = pendingResultTask != null && pendingResultTask.isScheduled();
        if (pendingResultTask != null)
            pendingResultTask.cancel();
        pendingResultTask = null;
        onEndAction = null;
        animationTimeout = 0;
        if (hadAction || hadTask)
            System.out.println("[TFR-LoadReset] " + getClass().getSimpleName() + ": discarded a pending stage action on load"
                    + " (pause callback=" + hadAction + ", timer task=" + hadTask + ")");
    }

    public GameStage() {
        super(new ScalingViewport(Scaling.stretch, Scene.getIntendedWidth(), Scene.getIntendedHeight(), new OrthographicCamera()), Forge.getGraphics().getBatch());
        WorldSave.getCurrentSave().onLoad(() -> {
            // Real, reported bug: currentModifications (fly/sprint/hide debug timers) is a
            // runtime-only field, never part of a save - but this singleton wasn't told the timer
            // was now stale either, so loading a save mid-session (no app restart) left an active
            // "fly 999" console command still flying afterward. No onRemoveEffect() cleanup needed
            // here: the player Actor itself is discarded and recreated fresh below, so any visual
            // side effect (Hide's alpha, Fly/Sprint's particle) goes with it.
            currentModifications.clear();
            if (player == null)
                return;
            foregroundSprites.removeActor(player);
            player = null;
            GameStage.this.getPlayerSprite();
        });
        camera = (OrthographicCamera) getCamera();
        forge.adventure.util.StageViewports.track(this); // TFR round 990: kept in step with the window (logs-1108b P2-1)

        backgroundSprites = new Group();
        foregroundSprites = new SpriteGroup();


        addActor(backgroundSprites);
        addActor(foregroundSprites);

        dialog = Controls.newDialog("");
    }

    public void setWinner(boolean b, boolean a) {
    }

    /** Round 708: a drawn duel - see IAfterMatch.setDrawn(); WorldStage and MapStage override it. */
    public void setDrawn(boolean isArena) {
        setWinner(false, isArena);
    }

    /** The saved world camera zoom, set by the World Scale setting and the mouse wheel. */
    public static float getWorldZoom() {
        float zoom = Config.instance().getSettingData().worldZoom;
        return zoom <= 0 ? 1f : MathUtils.clamp(zoom, minimumScrollDistance, maximumScrollDistance);
    }

    /** Saves a mouse-wheel zoom, once on leaving rather than on every wheel step. */
    public void saveWorldZoom() {
        if (!zoomChanged)
            return;
        zoomChanged = false;
        Config.instance().saveSettings();
    }

    public void setBounds(float width, float height) {
        getViewport().setWorldSize(width, height);
    }

    public PlayerSprite getPlayerSprite() {
        if (player == null) {
            player = new PlayerSprite(this);
            foregroundSprites.addActor(player);
        }
        return player;
    }

    public SpriteGroup getSpriteGroup() {
        return foregroundSprites;
    }

    public Group getBackgroundSprites() {
        return backgroundSprites;
    }


    Runnable onEndAction;

    @Override
    public final void act(float delta) {
        super.act(delta);

        if (animationTimeout >= 0) {
            animationTimeout -= delta;
            return;
        }

        Array<PlayerModification> modsToRemove = new Array<>();
        for (Map.Entry<PlayerModification, Float> mod : currentModifications.entrySet()) {
            mod.setValue(mod.getValue() - delta);
            if (mod.getValue() < 0)
                modsToRemove.add(mod.getKey());
        }
        for (PlayerModification mod : modsToRemove) {
            currentModifications.remove(mod);
            onRemoveEffect(mod);
        }

        if (onEndAction != null) {
            onEndAction.run();
            onEndAction = null;
        }

        // Upstream 08.26 input rewrite: this central every-frame gate zeroes all input sources
        // while a dialog is up, which subsumes the mod's 2026-08-09 dialogOnlyInput gates that
        // used to sit on the touch-steering block here and on keyDown's movement keys.
        // Round 971 (Fable P2-9): and while a duel result waits behind its Timer task (a win's attack animation, at least
        // 1 s). The player could walk in that second, into stairs, an exit or a second enemy, and the result then landed on
        // the next map or on the wrong enemy. The defeat follow-ups already freeze controls; this covers the win, on the
        // world map as well.
        if (isPaused() || isDialogOnlyInput() || Forge.advFreezePlayerControls || hasPendingResultTask()) {
            keyboardInput.setZero();
            controllerInput.setZero();
            touchInput.setZero();
            touchKnobInput.setZero();
            player.getMovementDirection().setZero();
            player.stop();
        } else {
            keyboardInput.setZero();
            if (KeyBinding.Left.isPressed())  keyboardInput.x -= 1;
            if (KeyBinding.Right.isPressed()) keyboardInput.x += 1;
            if (KeyBinding.Up.isPressed())    keyboardInput.y += 1;
            if (KeyBinding.Down.isPressed())  keyboardInput.y -= 1;

            // Input priority: touch > controller > keyboard
            inputPriorityDir.setZero();
            if (touchX >= 0 && touchInput.len() > 0.2f) {
                inputPriorityDir.set(touchInput);
            } else if (controllerInput.len() > 0.2f) {
                inputPriorityDir.set(controllerInput);
            } else if (touchKnobInput.len() > 0.2f) {
                inputPriorityDir.set(touchKnobInput);
            } else {
                inputPriorityDir.set(keyboardInput);
            }

            if (inputPriorityDir.len() < 0.01f) {
                player.stop();
            } else {
                player.getMovementDirection().set(inputPriorityDir);
            }

            if (touchX >= 0) {
                Vector2 target = this.screenToStageCoordinates(touchConversionVec.set(touchX, touchY));
                target.x -= player.getWidth() / 2f;
                touchDiffVec.set(target.sub(player.pos()));

                if (touchDiffVec.len() < 2) {
                    touchInput.setZero();
                    player.stop();
                } else {
                    touchInput.set(touchDiffVec);
                }
            }
        }

        float halfWidth = Scene.getIntendedWidth() * camera.zoom / 2f;
        float halfHeight = Scene.getIntendedHeight() * camera.zoom / 2f;
        float mapWidth = getViewport().getWorldWidth();
        float mapHeight = getViewport().getWorldHeight();
        // a map smaller than the zoomed-out view is centred rather than pinned to one edge
        camera.position.x = mapWidth < 2 * halfWidth ? mapWidth / 2 : MathUtils.clamp(player.pos().x, halfWidth, mapWidth - halfWidth);
        camera.position.y = mapHeight < 2 * halfHeight ? mapHeight / 2 : MathUtils.clamp(player.pos().y, halfHeight, mapHeight - halfHeight);

        // Capitol defense (MOD_SCOPE.md #7 forced duel, user request 2026-08-10): checked here
        // rather than in either subclass's onActing() specifically so it fires "regardless of
        // where the player is" - both WorldStage (overworld) and MapStage (towns/dungeons) share
        // this base act(), so a pending forced duel triggers the moment either one is on screen
        // and nothing else (a dialog, an existing duel/scene transition, pause) is in the way.
        // While inside a non-GameStage scene (Inn, shop, an ordinary duel, etc.) this simply never
        // runs until the player returns to one of these two - the natural "next safe point".
        // Round 931 (Fable P1-2): the world map only, with nothing of its own pending. Started from a town or dungeon,
        // the duel's result went to MapStage and was set aside, and the stale Capitol flag then ended the run on the
        // next ordinary world-map loss; started in the second after a win, it took that win's currentMob. The entry
        // lambda above can switch to a place in this same act, hence the scene check.
        boolean capitolDuelCanStart = this == WorldStage.getInstance()
                && Forge.getCurrentScene() == forge.adventure.scene.GameScene.instance()
                && !isPaused() && onEndAction == null && !hasPendingResultTask();
        if (capitolDuelCanStart && !isDialogOnlyInput() && !Forge.advFreezePlayerControls)
            TerritoryControl.checkPendingCapitolDefense();
        else
            TerritoryControl.notePendingCapitolDefenseWaiting(); // round 356: one log line per held-back duel

        onActing(delta);
    }

    private void onRemoveEffect(PlayerModification mod) {
        switch (mod) {
            case Hide:
                player.setColor(player.getColor().r, player.getColor().g, player.getColor().b, 1f);
                break;
            case Fly:
                player.removeEffect(Paths.EFFECT_FLY);
                break;
            case Sprint:
                player.removeEffect(Paths.EFFECT_SPRINT);
                break;
        }
    }

    abstract protected void onActing(float delta);

    @Override
    public boolean keyDown(int keycode) {
        super.keyDown(keycode);
        if (isPaused())
            return true;
        if (KeyBinding.Left.isPressed(keycode)) {
            keyboardInput.x = -1;
        }
        if (KeyBinding.Right.isPressed(keycode)) {
            keyboardInput.x = +1;
        }
        if (KeyBinding.Up.isPressed(keycode)) {
            keyboardInput.y = +1;
        }
        if (KeyBinding.Down.isPressed(keycode)) {
            keyboardInput.y = -1;
        }
        if (keycode == Input.Keys.F5 && !forge.adventure.util.Ironman.refusedWithNotice("F5 (quick save)"))//todo config; TFR round 1113
        {
            if (TileMapScene.instance().currentMap().isInMap()) {
                DialogData noQuicksave = new DialogData();
                DialogData noQuicksaveOK = new DialogData();
                noQuicksave.text = Forge.getLocalizer().getMessageorUseDefault("lblQuicksaveOnlyOnWorldMap", "Game not saved. Quicksave is only available on the world map.");
                noQuicksaveOK.name = Forge.getLocalizer().getMessage("lblOK");
                noQuicksave.options = new DialogData[]{noQuicksaveOK};
                MapDialog noQuicksaveDialog = new MapDialog(noQuicksave, MapStage.getInstance(), -1, null);
                showDialog();
                noQuicksaveDialog.activate();
            } else {
                getPlayerSprite().storePos();
                WorldSave.requestPreview(true); // saved right away, so no stale preview and no cooldown
                WorldSave.getCurrentSave().quickSave();
            }
        }
        if (keycode == Input.Keys.F8 && !forge.adventure.util.Ironman.refusedWithNotice("F8 (quick load)"))//todo config; TFR round 1113
        {
            if (!TileMapScene.instance().currentMap().isInMap()) {
                // Round 183 (code review E4): a failed quick load is rolled back (or blocks saving) - say so
                // instead of silently carrying on.
                if (!WorldSave.getCurrentSave().quickLoad()) {
                    String why = WorldSave.getLastLoadError();
                    WorldSave.clearLastLoadError();
                    GameHUD.getInstance().addNotification("[RED]Quick load failed" + (why == null ? "." : ": " + why), true);
                }
                enter();
            }
        }
        if (keycode == Input.Keys.F11) {
            debugCollision(false);
        }
        if (keycode == Input.Keys.F12) {
            // Round 186: a real toggle. F12 only ever switched the overlay ON, so the only way back
            // out was F11 - a key nothing advertises. F11 is kept as an explicit off.
            debugCollision(!collisionDebug);
        }
        if (keycode == Input.Keys.F2) {
            // prevent going to Debug Zone by accident if Debug Map isn't enabled..
            if (GameHUD.getInstance().isDebugMap()) {
                TileMapScene S = TileMapScene.instance();
                PointOfInterestData P = PointOfInterestData.getPointOfInterest("DEBUGZONE");
                if (P != null) {
                    PointOfInterest PoI = new PointOfInterest(P, new Vector2(0, 0), MyRandom.getRandom());
                    S.load(PoI);
                    Forge.switchScene(S);
                }
            } else {
                System.out.println("Enable Debug Map for Debug Zone.");
            }
        }
        return true;
    }

    /**
     * Whether the F12 collision overlay is currently on. MapStage reads this after a map load: the
     * stage is a process singleton and outlives every map it shows, so the flags below have to be
     * re-applied deliberately rather than left wherever the last map put them.
     */
    protected boolean collisionDebug = false;

    public boolean isCollisionDebug() {
        return collisionDebug;
    }

    public void debugCollision(boolean b) {
        collisionDebug = b;
        for (Actor actor : foregroundSprites.getChildren()) {
            if (actor instanceof MapActor) {
                ((MapActor) actor).setBoundDebug(b);
            }
        }
        setDebugAll(b);
        if (player != null)
            player.setBoundDebug(b);
    }

    @Override
    public boolean scrolled(float amountX, float amountY) {
        if (isPaused())
            return true;
        camera.zoom += (amountY * 0.03);
        if (camera.zoom < minimumScrollDistance)
            camera.zoom = minimumScrollDistance;
        if (camera.zoom > maximumScrollDistance)
            camera.zoom = maximumScrollDistance;
        Config.instance().getSettingData().worldZoom = camera.zoom;
        zoomChanged = true;
        return super.scrolled(amountX, amountY);
    }

    @Override
    public boolean touchDragged(int screenX, int screenY, int pointer) {
        if (isPaused() || dialogOnlyInput)
            return true;
        if (!GuiBase.isAndroid()) {
            touchX = screenX;
            touchY = screenY;
        }

        return true;
    }

    @Override
    public boolean touchDown(int screenX, int screenY, int pointer, int button) {
        if (isPaused() || dialogOnlyInput)
            return true;
        if (forge.adventure.scene.JournalScene.altClick(this, screenX, screenY, button)) // round 915
            return true;
        if (!GuiBase.isAndroid()) {
            touchX = screenX;
            touchY = screenY;
        }


        return true;
    }

    public void stop() {
        WorldStage.getInstance().getPlayerSprite().setMovementDirection(Vector2.Zero);
        MapStage.getInstance().getPlayerSprite().setMovementDirection(Vector2.Zero);
        touchInput.setZero();
        touchKnobInput.setZero();
        keyboardInput.setZero();
        controllerInput.setZero();
        touchX = -1;
        touchY = -1;
        player.stop();
    }

    @Override
    public boolean touchUp(int screenX, int screenY, int pointer, int button) {
        stop();
        return true;
    }

    @Override
    public boolean keyUp(int keycode) {
        if (isPaused())
            return true;
        if (KeyBinding.Left.isPressed(keycode) || KeyBinding.Right.isPressed(keycode)) {
            player.getMovementDirection().x = 0;
            if (!player.isMoving())
                stop();
        }
        if (KeyBinding.Down.isPressed(keycode) || KeyBinding.Up.isPressed(keycode)) {
            player.getMovementDirection().y = 0;
            if (!player.isMoving())
                stop();
        }
        return false;
    }

    @Override
    public boolean touchCancelled(int screenX, int screenY, int pointer, int button) {
        stop();
        return super.touchCancelled(screenX, screenY, pointer, button);
    }

    public void openMenu() {
        if (Forge.advFreezePlayerControls)
            return;
        WorldSave.requestPreview();
        Forge.switchScene(StartScene.instance());
    }

    public void enter() {
        stop();
        if (pendingDialogReshow != null) { // round 658: back from the History replay - the dialog it was opened from
            Runnable reshow = pendingDialogReshow;
            pendingDialogReshow = null;
            reshow.run();
        }
        camera.zoom = getWorldZoom();
        if (!extraAnnouncement.isEmpty()) {
            showImageDialog(extraAnnouncement, null, this::clearExtraAnnouncement);
        }
    }

    public void leave() {
        stop();
    }

    public boolean isColliding(Rectangle boundingRect) {
        return false;
    }

    public void prepareCollision(Vector2 pos, Vector2 direction, Rectangle boundingRect) {
    }

    public Vector2 adjustMovement(Vector2 direction, Rectangle boundingRect) {
        // populate our local cars in-place via .set() instead of .cpy()
        collisionAdjX.set(direction);
        collisionAdjY.set(direction);
        boolean foundX = false;
        boolean foundY = false;

        while (true) {
            collisionBounds.set(boundingRect.x + collisionAdjX.x, boundingRect.y + collisionAdjX.y, boundingRect.width, boundingRect.height);
            if (!isColliding(collisionBounds)) {
                foundX = true;
                break;
            }
            if (collisionAdjX.x == 0)
                break;

            if (collisionAdjX.x >= 0)
                collisionAdjX.x = Math.max(0, collisionAdjX.x - 0.2f);
            else
                collisionAdjX.x = Math.min(0, collisionAdjX.x + 0.2f);
        }

        while (true) {
            collisionBounds.set(boundingRect.x + collisionAdjY.x, boundingRect.y + collisionAdjY.y, boundingRect.width, boundingRect.height);
            if (!isColliding(collisionBounds)) {
                foundY = true;
                break;
            }
            if (collisionAdjY.y == 0)
                break;

            if (collisionAdjY.y >= 0)
                collisionAdjY.y = Math.max(0, collisionAdjY.y - 0.2f);
            else
                collisionAdjY.y = Math.min(0, collisionAdjY.y + 0.2f);
        }

        if (foundY && foundX) {
            return collisionAdjX.len() > collisionAdjY.len() ? collisionAdjX : collisionAdjY;
        } else if (foundY) {
            return collisionAdjY;
        } else if (foundX) {
            return collisionAdjX;
        }

        collisionAdjX.setZero();
        return collisionAdjX;
    }

    protected void teleported(Vector2 position) {

    }

    public void setPosition(Vector2 position) {
        getPlayerSprite().setPosition(position);
        teleported(position);
    }

    public void resetPlayerLocation() {
        // Round 253: home, not the cave the game began in - the Capitol once it stands, else Orazca at the centre
        // of the star (pre-253 worlds have neither and fall back to "Spawn", which is what this always was).
        PointOfInterest poi = forge.adventure.util.TownRestoration.findHome();
        if (poi != null) {
            Forge.advFreezePlayerControls = true;
            PlayerSprite playerSprite = getPlayerSprite();
            playerSprite.setAnimation(CharacterSprite.AnimationTypes.Death);
            playerSprite.playEffect(Paths.EFFECT_BLOOD, 0.5f);
            float deathDuration = playerSprite.getActionAnimationDuration(CharacterSprite.AnimationTypes.Death, 1f);
            // Round 758: the death dialog says where you wake, whether you are healed there and the gold the loss took.
            final int goldLost = Current.player().takeLastDeathGoldLost();
            final boolean healed = homeHeals(poi);
            System.out.println("[TFR-Defeat] died at " + Current.player().getLife() + "/" + Current.player().getMaxLife()
                    + " life: wakes in " + poi.getDisplayName() + (healed ? ", healed" : ", NOT healed (color reputation)")
                    + ", lost " + goldLost + " gold");
            scheduleResultTask(new Timer.Task() {
                @Override
                public void run() {
                showImageDialog(Current.generateDeathMessage(poi.getDisplayName(), healed, goldLost), getDefeatBadge(),
                    () -> FThreads.invokeInEdtNowOrLater(() -> Forge.setTransitionScreen(new CoverScreen(() -> {
                        Forge.advFreezePlayerControls = false;
                        WorldStage.getInstance().setPosition(new Vector2(poi.getPosition().x - 16f, poi.getPosition().y + 16f));
                        WorldStage.getInstance().loadPOI(poi);
                        WorldSave.getCurrentSave().autoSave();
                        Forge.clearTransitionScreen();
                    }, ScreenUtil.getInstance().takeScreenshot()))), true); // round 658: History under OK
                }
            }, deathDuration);
        }//Spawn shouldn't be null
    }

    /** Round 758: does walking into this home heal you? TileMapScene.enter()'s free heal - towns and capitals only -
     *  unless the home's color blocks it (ColorReputation; a player-owned town is exempt). */
    private static boolean homeHeals(PointOfInterest poi) {
        String type = poi.getData() == null ? null : poi.getData().type;
        if (!"town".equals(type) && !"capital".equals(type)) // TileMapScene.AUTO_HEAL_LOCATIONS
            return false;
        String color = forge.adventure.util.ColorReputation.colorOfTown(poi.getData());
        if (color == null || !forge.adventure.util.ColorReputation.isFreeHealBlocked(color))
            return true;
        return forge.adventure.util.TownRestoration.isTownRestored(
                WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID()));
    }

    public void defeatedFromBoss() {
        if (!Current.player().hasEquippedItem())
            return;
        System.out.println("[TFR-Defeat] boss defeat at " + Current.player().getLife() + "/" + Current.player().getMaxLife()
                + " life"); // round 758
        Forge.advFreezePlayerControls = true;
        PlayerSprite playerSprite = getPlayerSprite();
        playerSprite.setAnimation(CharacterSprite.AnimationTypes.Hit);
        playerSprite.playEffect(Paths.EFFECT_BLOOD, 0.5f);
        float hitDuration = playerSprite.getActionAnimationDuration(CharacterSprite.AnimationTypes.Hit, 1f);
        scheduleResultTask(new Timer.Task() {
            @Override
            public void run() {
                showImageDialog(Current.generateDefeatMessage(false), getDefeatBadge(), () -> Forge.advFreezePlayerControls = false, true); // round 658: History
            }
        }, hitDuration);
    }

    private FBufferedImage getDefeatBadge() {
        FileHandle defeat = Config.instance().getFile("ui/defeat.png");
        if (defeat.exists()) {
            TextureRegion tr = new TextureRegion(Forge.getAssets().getTexture(defeat, true, false));
            tr.flip(true, false);
            return new DefeatBadge(tr);
        }
        return null;
    }

    /** Round 912: the ROUTED badge's buffer matches its 352x400 art, so every art pixel lands (a smaller buffer drops
     *  pixels, the stock badge's crumbled look), and it draws about 1:1 on a 1920-wide window. CELL_WIDTH is the width
     *  of the old 176x200 buffer's dialog cell, which keeps the dialog as wide as it was. */
    private static final class DefeatBadge extends FBufferedImage {
        private static final float WIDTH = 352f, HEIGHT = 400f, CELL_WIDTH = 176f;
        private final TextureRegion art;

        private DefeatBadge(TextureRegion art) {
            super(WIDTH, HEIGHT);
            this.art = art;
        }

        @Override
        protected void draw(Graphics g, float w, float h) {
            g.drawImage(art, 0, 0, w, h);
        }
    }

    public void setExtraAnnouncement(String message) {
        extraAnnouncement = message;
    }

    public void clearExtraAnnouncement() {
        extraAnnouncement = "";
    }
}
