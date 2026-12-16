package forge.adventure.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.graphics.GL20;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Stage;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Null;
import com.badlogic.gdx.utils.Scaling;
import com.badlogic.gdx.utils.Timer;
import com.badlogic.gdx.utils.viewport.ScalingViewport;
import com.github.tommyettinger.textra.TextraLabel;
import forge.Forge;
import forge.FrameRate;
import forge.adventure.stage.GameHUD;
import forge.adventure.util.*;

import java.time.LocalTime;

/**
 * Base class for an GUI scene where the elements are loaded from a json file
 */
public class UIScene extends Scene {
    protected UIActor ui;
    private boolean textboxOpen;
    private static final InputEvent touchDownEvent = new InputEvent();
    private static final InputEvent touchUpEvent = new InputEvent();
    private static final InputEvent enterEvent = new InputEvent();
    private static final InputEvent exitEvent = new InputEvent();

    static {
        touchDownEvent.setPointer(-1);
        touchDownEvent.setType(InputEvent.Type.touchDown);

        touchUpEvent.setPointer(-1);
        touchUpEvent.setType(InputEvent.Type.touchUp);

        enterEvent.setPointer(-1);
        enterEvent.setType(InputEvent.Type.enter);

        exitEvent.setPointer(-1);
        exitEvent.setType(InputEvent.Type.exit);
    }

    public static class Selectable<T extends Actor> {
        public T actor;

        public float getY() {
            Actor act = actor;
            float y = 0;
            while (act != null) {
                y += act.getY();
                act = act.getParent();
            }
            return y;
        }

        public float getX() {
            Actor act = actor;
            float x = 0;
            while (act != null) {
                x += act.getX();
                act = act.getParent();
            }
            return x;
        }

        public Selectable(T newActor) {
            actor = newActor;
        }

        public void onSelect(UIScene scene) {
        }

        public void onDeSelect() {
            //actor.fire(UIScene.eventExit());
        }

        public void onPressDown(UIScene scene, int keycode) {
            if (actor instanceof TextField && Input.Keys.ENTER != keycode) {
                scene.requestTextInput(((TextField) actor).getText(), text -> ((TextField) actor).setText(text));

            }
            actor.fire(UIScene.eventTouchDown());
        }

        public void onPressUp() {
            actor.fire(UIScene.eventTouchUp());
        }

        public float yDiff(Selectable finalOne) {
            return Math.abs(finalOne.getY() - getY());
        }

        public float xDiff(Selectable finalOne) {
            return Math.abs(finalOne.getX() - getX());
        }
    }

    public void showDialog(Dialog dialog) {
        stage.addActor(dialog);
        possibleSelectionStack.add(new Array<>());
        addToSelectable(dialog.getContentTable());
        addToSelectable(dialog.getButtonTable());
        dialog.getColor().a = 0;
        stage.setKeyboardFocus(dialog);
        stage.setScrollFocus(dialog);
        // bypass iterator object gen
        for (int i = 0; i < dialogs.size; i++) {
            dialogs.get(i).hide();
        }
        dialogs.add(dialog);
        selectFirst();
        dialog.show(stage);
        dialog.toFront(); // round 120: above whatever the scene added meanwhile (RewardScene's card grid in portrait)
    }

    /** Show an error message using the Adventure scene's own dialog layer. */
    public void showImageLoadFailureDialog(String title, String message) {
        Dialog errorDialog = createGenericDialog(title, message.replace("[", "[["),
                Forge.getLocalizer().getMessage("lblOK"), null,
                this::removeDialog, null, false, "", true);
        showDialog(errorDialog);
    }

    protected void requestTextInput(String text, KeyBoardDialog.ScreenKeyboardFinished e) {
        KeyBoardDialog keyboardDialog=new KeyBoardDialog()
        {
            @Override
            protected void result(@Null Object object) {
                removeDialog();
            }
        };
        keyboardDialog.setText(text);
        keyboardDialog.setOnFinish(e);
        showDialog(keyboardDialog);
        //possibleSelection=keyboardDialog.keys();
    }

    public Array<Array<Selectable>> possibleSelectionStack = new Array<>();
    public Array<Dialog> dialogs = new Array<>();

    public Array<Selectable> getPossibleSelection() {
        if (possibleSelectionStack.isEmpty())
            possibleSelectionStack.add(ui.selectActors);
        return possibleSelectionStack.get(possibleSelectionStack.size - 1);
    }

    protected Stage stage;

    String uiFile;

    public static InputEvent eventTouchUp() {
        return touchUpEvent;
    }

    public static InputEvent eventTouchDown() {
        return touchDownEvent;
    }

    public static InputEvent eventExit() {
        return exitEvent;
    }

    public static InputEvent eventEnter() {
        return enterEvent;
    }

    @Override
    public boolean buttonUp(Controller controller, int keycode) {
        return stage.keyUp(KeyBinding.controllerButtonToKey(controller, keycode));
    }

    @Override
    public boolean buttonDown(Controller controller, int keycode) {
        return stage.keyDown(KeyBinding.controllerButtonToKey(controller, keycode));
    }

    protected void addToSelectable(Table table) {
        for (Cell cell : table.getCells()) {
            if (cell.getActor() != null && cell.getActor().getClass() != Actor.class && !(cell.getActor() instanceof Label) && !(cell.getActor() instanceof TextraLabel))
                getPossibleSelection().add(new Selectable(cell.getActor()));
        }
    }

    protected void addToSelectable(Button button)//prevent to addToSelectable(Table) fallback
    {
        getPossibleSelection().add(new Selectable(button));
    }

    protected void addToSelectable(Actor button) {
        getPossibleSelection().add(new Selectable(button));
    }

    protected void addToSelectable(Selectable selectable) {
        getPossibleSelection().add(selectable);
    }

    protected void clearSelectable() {
        getPossibleSelection().clear();
    }

    public UIScene(String uiFilePath) {
        textboxOpen = false;
        uiFile = uiFilePath;
        stage = new Stage(new ScalingViewport(Scaling.stretch, getUIWidth(), getUIHeight()), Forge.getGraphics().getBatch()) {
            @Override
            public boolean keyUp(int keycode) {
                keyReleased(keycode);
                return super.keyUp(keycode);
            }

            @Override
            public boolean keyDown(int keyCode) {
                keyPressed(keyCode);
                return super.keyDown(keyCode);
            }

            @Override
            public boolean mouseMoved(int screenX, int screenY) {
                pointerMoved(screenX, screenY);
                return super.mouseMoved(screenX, screenY);
            }
        };
        ui = new UIActor(Config.instance().getFile(uiFile));
        for (Actor actor : ui.getChildren()) {
            if (actor instanceof ScrollPane)
                stage.setScrollFocus(actor);
        }
        possibleSelectionStack.add(ui.selectActors);
        screenImage = ui.findActor("lastScreen");
        stage.addActor(ui);
    }

    public void removeDialog() {
        textboxOpen = false;
        if (dialogs.size > 0) {
            dialogs.get(dialogs.size - 1).remove();
            dialogs.removeIndex(dialogs.size - 1);

            if (dialogs.size > 0)
                dialogs.get(dialogs.size - 1).show(stage);
        }
        if (possibleSelectionStack.isEmpty()) {
            getPossibleSelection();
        } else {
            possibleSelectionStack.removeIndex(possibleSelectionStack.size - 1);
        }
    }

    public Dialog createGenericDialog(String title, String label, String stringYes, String stringNo, Runnable runnableYes, Runnable runnableNo) {
        return createGenericDialog(title, label, stringYes, stringNo, runnableYes, runnableNo, false, "", false);
    }

    /** Widest a generic dialog's body label may get before it is wrapped, in stage units.
     *  <p>
     *  Derived from the LIVE viewport, never a constant: Scene.getIntendedWidth() is config.json's
     *  screenWidth (480) in landscape but screenHeight (270) in portrait, and EventScene, InnScene
     *  and SettingsScene all ship *_portrait.json layouts - so a fixed 400f would leave the very
     *  dialog this repairs off-screen on a phone, which is the whole failure being fixed. 400f
     *  matches what WorldStandingsScene.showInfoDialog() has shipped in landscape since the first
     *  report; the 60f margin keeps the window inside the stage with its padding. */
    protected float dialogBodyMaxWidth() {
        return Math.min(400f, stage.getWidth() - 60f);
    }

    public Dialog createGenericDialog(String title, String label, String stringYes, String stringNo, Runnable runnableYes, Runnable runnableNo, boolean cancelButton, String stringCancel) {
        return createGenericDialog(title, label, stringYes, stringNo, runnableYes, runnableNo, cancelButton, stringCancel, false);
    }

    // Round 403 (the 10.01 engine merge): upstream's `wrap` (#12088, its data-backup screens) asks for a wrapped body
    // outright; without it the body still wraps when it would overflow (ours, 2026-09-01).
    public Dialog createGenericDialog(String title, String label, String stringYes, String stringNo, Runnable runnableYes, Runnable runnableNo, boolean cancelButton, String stringCancel, boolean wrap) {
        Dialog dialog = new Dialog(title == null ? "" : title, Controls.getSkin());
        textboxOpen = true;

        if (label != null) {
            // Wrap ONLY what actually overflows (2026-09-01). An unwrapped label let Dialog.pack()
            // size the window to the label's full single-line width, so a long body grew the
            // dialog past the stage and carried its own OK button off the edge - an undismissable
            // dialog. Reported twice now: 2026-08-12 (World Standings wiki texts, fixed locally in
            // WorldStandingsScene.showInfoDialog) and 2026-09-01 (the Inn coin refund). Fixing it
            // HERE instead of at the call site covers the 10 call sites a sweep found carrying
            // 95-150 character bodies, and every future one.
            //
            // Measure first, wrap second: TextraLabel.getPrefWidth() returns 0 once wrap is on, so
            // a wrapped label must be handed an explicit cell width - and giving every dialog that
            // width would stretch the short one-line confirms that are the common caller. The
            // constructor has already run Font.markup(), so this is the real laid-out width and
            // already accounts for resolved "[+Icon]" glyphs.
            // Deliberately no .row() here: SettingsScene.createNewPlane and DeckSelectScene.rename
            // append further cells to this same content table and call row() themselves.
            TextraLabel body = Controls.newTextraLabel(label);
            float maxWidth = dialogBodyMaxWidth();
            if (wrap || body.getPrefWidth() > maxWidth) {
                body.setWrap(true);
                dialog.getContentTable().add(body).width(maxWidth);
            } else {
                dialog.getContentTable().add(body);
            }
        }

        dialog.button(Controls.newTextButton(stringYes, runnableYes));

        if (stringNo != null)
            dialog.button(Controls.newTextButton(stringNo, runnableNo));

        if (cancelButton)
            dialog.button(Controls.newTextButton(stringCancel, this::removeDialog));

        return dialog;
    }

    static float timeOfDay = 8.0f;
    float targetTime = 8.0f;

    public static float getTimeOfDay() {
        return timeOfDay;
    }

    public void setTargetTime(float val) {
        targetTime = val;
    }

    public void setTimeOfDay(float val) {
        timeOfDay = val;
    }

    @Override
    public void dispose() {
        if (stage != null)
            stage.dispose();
    }

    @Override
    public void act(float delta) {
        stage.act(delta);
        // Round 120 (Android tester report: "hire guard buttons behind items"): RewardScene rebuilds its card actors
        // with stage.addActor() while a dialog is open, which re-orders them above the dialog - the modal dialog then
        // neither draws on top nor blocks the cards' touches. Re-assert the top dialog's z-order every frame.
        if (!dialogs.isEmpty()) {
            Dialog top = dialogs.get(dialogs.size - 1);
            if (top.getStage() == stage)
                keepDialogInFront(stage.getRoot(), top, a -> a instanceof SelectBox.SelectBoxScrollPane
                        && ((SelectBox.SelectBoxScrollPane<?>) a).getSelectBox().isDescendantOf(top));
        }
        if (timeOfDay < targetTime) {
            timeOfDay += (delta * 1.5f);
            if (timeOfDay > targetTime)
                timeOfDay = targetTime;
        } else if (timeOfDay > targetTime) {
            timeOfDay -= (delta * 1.5f);
            if (timeOfDay < targetTime)
                timeOfDay = targetTime;
        }
    }

    /**
     * Round 1053: round 120's per-frame re-assert, minus the dialog's own drop-down. A SelectBox opens its list as a
     * popup added to the stage root, above the dialog; pulling the dialog back over it every frame hid the list (the
     * New Game+ dialog's Difficulty picker since round 837), and the modal dialog took the click meant for an item, so
     * the list closed with no change. Now the dialog comes to the front only when something else sits above it, and
     * its own popup is put back above it. {@code ownPopup} says which actors are the dialog's popups.
     */
    static void keepDialogInFront(com.badlogic.gdx.scenes.scene2d.Group root, Actor top,
                                  java.util.function.Predicate<Actor> ownPopup) {
        com.badlogic.gdx.utils.SnapshotArray<Actor> all = root.getChildren();
        Actor popup = null;
        boolean misplaced = false;
        for (int i = top.getZIndex() + 1; i < all.size; i++) {
            Actor a = all.get(i);
            if (ownPopup.test(a))
                popup = a;
            else
                misplaced = true;
        }
        if (!misplaced)
            return;
        top.toFront();
        if (popup != null)
            popup.toFront();
    }

    @Override
    public void render() {
        Gdx.gl.glClearColor(0, 0, 0, 1);
        Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT);
        stage.draw();
        FrameRate.getInstance().sampleAdventure(stage.getBatch(), Forge.showFPS);
    }

    public UIActor getUI() {
        return ui;
    }


    public boolean back() {
        GameHUD.getInstance().getTouchpad().setVisible(false);
        Forge.switchToLast();
        return true;
    }

    public Selectable getSelected() {
        for (Selectable selectable : getPossibleSelection()) {
            if (stage.getKeyboardFocus() == selectable.actor)
                return selectable;
        }
        return null;
    }

    /** Round 491: the Back key whose press just closed a dialog - its release must not ALSO fire the scene's own
     *  Esc-bound button (the dialog is gone by then), or one Esc took two steps: the dialog AND the screen behind it. */
    private int backClosedDialog = -1;

    public boolean keyReleased(int keycode) {
        ui.pressUp(keycode);
        if (keycode == backClosedDialog) {
            backClosedDialog = -1;
            return true;
        }
        if (!dialogShowing()) {
            Button pressedButton = ui.buttonPressed(keycode);
            if (pressedButton != null) {
                if (pressedButton.isVisible())
                    pressedButton.fire(eventTouchUp());
            }
        }
        if (KeyBinding.Use.isPressed(keycode)) {
            if (getSelected() != null)
                getSelected().onPressUp();//order is important, this might remove a dialog

        }

        return true;
    }

    public boolean keyPressed(int keycode) {
        ui.pressDown(keycode);
        // Round 491: Esc / Back closes the top dialog through its own Back / Close / Cancel button - the scene's own
        // Esc-bound buttons are (rightly) ignored while a dialog is up, so nested windows had no way out by key.
        if (dialogShowing() && KeyBinding.Back.isPressed(keycode)
                && forge.adventure.util.Controls.pressDialogClose(dialogs.get(dialogs.size - 1))) {
            backClosedDialog = keycode;
            return true;
        }

        Selectable selection = getSelected();
        if (KeyBinding.Use.isPressed(keycode)) {
            if (selection != null) {
                selection.onPressDown(this, keycode);
            }
        }

        if (stage.getKeyboardFocus() instanceof SelectBox) {
            SelectBox box = (SelectBox) stage.getKeyboardFocus();
            if (box.getScrollPane().hasParent()) {
                if (KeyBinding.Use.isPressed(keycode)) {
                    box.getSelection().choose(box.getList().getSelected());
                    box.getScrollPane().hide();
                }
                return false;
            }
        }

        if (KeyBinding.Back.isPressed(keycode) && selection != null) {
            selection.onDeSelect();
            stage.setKeyboardFocus(null);
        }
        // Round 910: a page at a time, 80% of the pane (20px was an eighth of a trophy row); setScrollY clamps at the ends.
        if (KeyBinding.ScrollUp.isPressed(keycode)) {
            Actor focus = stage.getScrollFocus();
            if (focus != null && focus instanceof ScrollPane) {
                ScrollPane scroll = ((ScrollPane) focus);
                scroll.setScrollY(scroll.getScrollY() - Math.max(20f, scroll.getHeight() * 0.8f));
            }
        }
        if (KeyBinding.ScrollDown.isPressed(keycode)) {
            Actor focus = stage.getScrollFocus();
            if (focus != null && focus instanceof ScrollPane) {
                ScrollPane scroll = ((ScrollPane) focus);
                scroll.setScrollY(scroll.getScrollY() + Math.max(20f, scroll.getHeight() * 0.8f));
            }
        }
        if (!textboxOpen) {
            //Allow letter S for TextField since this is binded on down keys
            if (KeyBinding.Down.isPressed(keycode, !(stage.getKeyboardFocus() instanceof TextField))
                    || KeyBinding.Down.isPressed(keycode, Input.Keys.S != keycode))
                selectNextDown();
            //Allow letter W for TextField since this is binded on up keys
            if (KeyBinding.Up.isPressed(keycode, !(stage.getKeyboardFocus() instanceof TextField))
                    || KeyBinding.Up.isPressed(keycode, Input.Keys.W != keycode))
                selectNextUp();
            // Allow Right & Left keybinds if not Selector, Slider or Textfield
            if (KeyBinding.Right.isPressed(keycode, !(stage.getKeyboardFocus() instanceof Selector)
                    && !(stage.getKeyboardFocus() instanceof TextField) && !(stage.getKeyboardFocus() instanceof Slider)))
                selectNextRight();
            if (KeyBinding.Left.isPressed(keycode, !(stage.getKeyboardFocus() instanceof Selector)
                    && !(stage.getKeyboardFocus() instanceof TextField) && !(stage.getKeyboardFocus() instanceof Slider)))
                selectNextLeft();
        }
        if (!dialogShowing()) {
            Button pressedButton = ui.buttonPressed(keycode);
            if (pressedButton != null) {
                if (pressedButton.isVisible())
                    pressedButton.fire(eventTouchDown());
            }
        }
        return true;
    }

    private boolean dialogShowing() {
        return !dialogs.isEmpty();
    }


    @Override
    public void disconnected(final Controller controller) {
        ui.controllerDisconnected();
    }

    @Override
    public void connected(final Controller controller) {
        selectFirst();
        ui.controllerConnected();
    }

    public boolean pointerMoved(int screenX, int screenY) {
        unselectActors();
        return false;
    }

    public void performTouch(Actor actor) {
        if (actor == null)
            return;
        actor.fire(eventTouchDown());
        Timer.schedule(new Timer.Task() {
            @Override
            public void run() {
                actor.fire(eventTouchUp());
            }
        }, 0.10f);
    }

    public void unselectActors() {
        for (Selectable selectable : getPossibleSelection()) {
            selectable.onDeSelect();
        }
    }

    Array<Selectable> visibleSelection() {
        Array<Selectable> selectables = new Array<>();
        for (Selectable selectable : getPossibleSelection()) {
            if (selectable.actor.isVisible()) {
                if (selectable.actor instanceof Button) {
                    if (!((Button) selectable.actor).isDisabled())
                        selectables.add(selectable);
                } else {
                    selectables.add(selectable);
                }
            }
        }
        return selectables;
    }

    public void selectNextDown() {
        if (getSelected() == null) {
            selectFirst();
        } else {
            Selectable current = getSelected();
            Array<Selectable> candidates = new Array<>();
            for (Selectable selectable : visibleSelection()) {
                if (selectable.xDiff(current) < 0.1 && selectable != current)
                    candidates.add(selectable);
            }
            if (candidates.isEmpty())
                candidates.addAll(visibleSelection());
            Selectable finalOne = null;
            Selectable fallback = null;
            for (Selectable candidate : candidates) {
                if (fallback == null || candidate.getY() > fallback.getY())
                    fallback = candidate;
                if (candidate.getY() < current.getY() && (finalOne == null || current.yDiff(candidate) < current.yDiff(finalOne))) {
                    finalOne = candidate;
                }
            }
            if (finalOne == null)
                for (Selectable candidate : visibleSelection()) {
                    if (candidate.getY() < current.getY() && (finalOne == null || current.yDiff(candidate) < current.yDiff(finalOne))) {
                        finalOne = candidate;
                    }
                }
            if (finalOne != null)
                selectActor(finalOne);
            else if (fallback != null)
                selectActor(fallback);

        }
    }

    private void selectNextLeft() {
        if (getSelected() == null) {
            selectFirst();
        } else {
            Selectable current = getSelected();
            Array<Selectable> candidates = new Array<>();
            for (Selectable selectable : visibleSelection()) {
                if (selectable.yDiff(current) < 0.1 && selectable != current)
                    candidates.add(selectable);
            }
            if (candidates.isEmpty())
                candidates.addAll(visibleSelection());
            Selectable finalOne = null;
            Selectable fallback = null;
            for (Selectable candidate : candidates) {
                if (fallback == null || candidate.getX() > fallback.getX())
                    fallback = candidate;
                if (candidate.getX() < current.getX() && (finalOne == null || current.xDiff(candidate) < current.xDiff(finalOne))) {
                    finalOne = candidate;
                }
            }
            if (finalOne == null)
                for (Selectable candidate : visibleSelection()) {
                    if (candidate.getX() < current.getX() && (finalOne == null || current.xDiff(candidate) < current.xDiff(finalOne))) {
                        finalOne = candidate;
                    }
                }
            if (finalOne != null)
                selectActor(finalOne);
            else if (fallback != null)
                selectActor(fallback);

        }
    }

    private void selectNextRight() {
        if (getSelected() == null) {
            selectFirst();
        } else {
            Selectable current = getSelected();
            Array<Selectable> candidates = new Array<>();
            for (Selectable selectable : visibleSelection()) {
                if (selectable.yDiff(current) < 0.1 && selectable != current)
                    candidates.add(selectable);
            }
            if (candidates.isEmpty())
                candidates.addAll(visibleSelection());
            Selectable finalOne = null;
            Selectable fallback = null;
            for (Selectable candidate : candidates) {
                if (fallback == null || candidate.getX() < fallback.getX())
                    fallback = candidate;
                if (candidate.getX() > current.getX() && (finalOne == null || current.xDiff(candidate) < current.xDiff(finalOne))) {
                    finalOne = candidate;
                }
            }
            if (finalOne == null)
                for (Selectable candidate : visibleSelection()) {
                    if (candidate.getX() > current.getX() && (finalOne == null || current.xDiff(candidate) < current.xDiff(finalOne))) {
                        finalOne = candidate;
                    }
                }
            if (finalOne != null)
                selectActor(finalOne);
            else if (fallback != null)
                selectActor(fallback);

        }
    }


    public void selectNextUp() {
        if (getSelected() == null) {
            selectFirst();
        } else {
            Selectable current = getSelected();
            Array<Selectable> candidates = new Array<>();
            for (Selectable selectable : visibleSelection()) {
                if (selectable.xDiff(current) < 0.1 && selectable != current)
                    candidates.add(selectable);
            }
            if (candidates.isEmpty())
                candidates.addAll(visibleSelection());
            Selectable finalOne = null;
            Selectable fallback = null;
            for (Selectable candidate : candidates) {
                if (fallback == null || candidate.getY() < fallback.getY())
                    fallback = candidate;
                if (candidate.getY() > current.getY() && (finalOne == null || current.yDiff(candidate) < current.yDiff(finalOne))) {
                    finalOne = candidate;
                }
            }
            if (finalOne == null)//allowAllNow
                for (Selectable candidate : visibleSelection()) {
                    if (candidate.getY() > current.getY() && (finalOne == null || current.yDiff(candidate) < current.yDiff(finalOne))) {
                        finalOne = candidate;
                    }
                }
            if (finalOne != null)
                selectActor(finalOne);
            else if (fallback != null)
                selectActor(fallback);

        }
    }

    private void selectFirst() {
        Selectable result = null;
        for (Selectable candidate : getPossibleSelection()) {
            if (result == null || candidate.getY() > result.getY()) {
                result = candidate;
            }
        }
        selectActor(result);
    }

    ScrollPane scrollPaneOfActor(Actor actor) {
        while (actor != null) {
            if (actor.getParent() instanceof ScrollPane) {
                return (ScrollPane) actor.getParent();
            }
            actor = actor.getParent();
        }
        return null;
    }

    public void selectActor(Selectable actor) {
        unselectActors();
        if (actor == null) return;
        stage.setKeyboardFocus(actor.actor);
        ScrollPane scrollPane = scrollPaneOfActor(actor.actor);
        if (scrollPane != null) {
            scrollPane.scrollTo(actor.actor.getX(), actor.actor.getY(), actor.actor.getWidth(), actor.actor.getHeight(), false, false);
        }
        actor.onSelect(this);
    }

    Image screenImage;

    @Override
    public boolean leave() {
        stage.cancelTouchFocus();
        updateInput();
        return super.leave();
    }

    @Override
    public void enter() {
        // Forge.lastPreview is null until the first screenshot of a session exists - a fresh
        // game's very first popup (the welcome dialog) always hit the IllegalArgumentException
        // inside the catch below, printing a full stack trace into every new game's log
        // (2026-08-26 log-review cleanup; behavior unchanged, the trace was already non-fatal).
        // Round 165 merge note: upstream's 09.09 daily replaced the body below with a pixelating
        // shader drawable (b09a3d3f009); the null guard is the mod's and stays on top of it.
        ui.fitToUICanvas(); // engine merge 12.16 (upstream #13269, UI Scaling)
        if (screenImage != null && Forge.lastPreview != null) {
            try {
                if (Forge.lastPreview != null) {
                    // set shaderDrawable to screenImage
                    screenImage.setDrawable(getLastPreviewDrawable(new TextureRegion(Forge.lastPreview)));
                }
            } catch (Exception e) {
                e.printStackTrace();
            }
        }
        Gdx.input.setInputProcessor(stage);
        updateBG(false);
        super.enter();
    }

    void updateBG(boolean animate) {
        if (Config.instance().getSettingData().dayNightBG) {
            int hour = LocalTime.now().getHour();
            if (animate)
                setTimeOfDay(hour + 3 > 23 ? hour + 3 - 23 : hour + 3);
            switch (hour) {
                case 8:
                case 9:
                    setTargetTime(6f);
                    break;
                case 10:
                case 11:
                    setTargetTime(7f);
                    break;
                case 12:
                case 13:
                    setTargetTime(8f);
                    break;
                case 14:
                case 15:
                    setTargetTime(11f);
                    break;
                case 16:
                case 17:
                    setTargetTime(12f);
                    break;
                case 18:
                case 19:
                    setTargetTime(14f);
                    break;
                case 20:
                case 21:
                    setTargetTime(15f);
                    break;
                case 22:
                case 23:
                    setTargetTime(16f);
                    break;
                case 0:
                case 1:
                    setTargetTime(17f);
                    break;
                case 2:
                case 3:
                    setTargetTime(20f);
                    break;
                case 4:
                case 5:
                    setTargetTime(23f);
                    break;
                case 6:
                case 7:
                    setTargetTime(28f);
                    break;
            }
        }
    }

    public TextureRegion getUIBackground() {
        try {
            Actor actor = ui.getChild(0);
            if (actor instanceof Image image) {
                Drawable originalDrawable = image.getDrawable();
                if (originalDrawable instanceof TextureRegionDrawable textureRegionDrawable) {
                    return textureRegionDrawable.getRegion();
                } else if (originalDrawable instanceof ShaderDrawable shaderDrawable) {
                    return shaderDrawable.getRegion();
                }
            }
        } catch (Exception e) {
            return null;
        }
        return null;
    }

    public void setUIBackground(Drawable drawable) {
        try {
            Actor actor = ui.getChild(0);
            if (actor instanceof Image image) {
                Drawable originalDrawable = image.getDrawable();
                image.setDrawable(drawable);
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    public Drawable getBGDrawable() {
        try {
            Actor actor = ui.getChild(0);
            if (actor instanceof Image image) {
                return image.getDrawable();
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
        return null;
    }

    @Override
    public void updateInput() {
        super.updateInput();
        Gdx.input.setInputProcessor(stage);
    }

    @Override
    public void resize(int width, int height) {
        stage.getViewport().update(width, height, true);
    }
}
