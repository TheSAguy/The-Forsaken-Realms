package forge.screens.match.views;

import com.badlogic.gdx.graphics.Color;
import forge.Forge;
import org.apache.commons.lang3.StringUtils;

import com.badlogic.gdx.utils.Align;

import forge.Graphics;
import forge.assets.FSkinColor;
import forge.assets.FSkinColor.Colors;
import forge.assets.FSkinFont;
import forge.assets.TextRenderer;
import forge.card.CardZoom;
import forge.game.card.CardView;
import forge.menu.FMagnifyView;
import forge.toolbox.FButton;
import forge.toolbox.FButton.Corner;
import forge.toolbox.FContainer;
import forge.toolbox.FDisplayObject;
import forge.toolbox.FEvent.FEventHandler;
import forge.util.TextBounds;
import forge.util.Utils;
import com.badlogic.gdx.math.MathUtils;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.model.FModel;
import forge.screens.match.MatchController;
import forge.gamemodes.match.YieldController;
import forge.toolbox.FEvent;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureAtlas;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import forge.assets.FImage;
import forge.assets.FTextureRegionImage;

public class VPrompt extends FContainer {
    public static final float HEIGHT = Utils.AVG_FINGER_HEIGHT;
    public static final float BTN_WIDTH = HEIGHT * 1.5f;
    public static final float PADDING = Utils.scale(2);
    private static final Color COMPACT_SCRIM = new Color(30 / 255f, 35 / 255f, 40 / 255f, 0.62f);
    private static final Color MENU_BTN_ON = new Color(1f, 1f, 1f, 0.28f);
    private static final Color MENU_BTN_OFF = new Color(1f, 1f, 1f, 0.14f);
    private static final java.util.regex.Pattern FROSTED_BREAKS = java.util.regex.Pattern.compile("\\s*\\n+\\s*");
    private String frostedSource, frostedText; //the frosted message block is fitted once per message and size, not every frame
    private float frostedW, frostedH;
    private FSkinFont frostedFont;
    public static final FSkinFont FONT = FSkinFont.get(14);
    public static FSkinColor getBackColor() {
        if (Forge.isMobileAdventureMode)
            return FSkinColor.get(Colors.ADV_CLR_THEME2);
        return FSkinColor.get(Colors.CLR_THEME2);
    }
    public static FSkinColor getForeColor() {
        if (Forge.isMobileAdventureMode)
            return FSkinColor.get(Colors.ADV_CLR_TEXT);
        return FSkinColor.get(Colors.CLR_TEXT);
    }

    private final FButton btnOk, btnCancel;
    private final MessageLabel lblMessage;
    private String message;
    private CardView card;

    private static final float UNDO_SIZE = HEIGHT * 0.62f;
    private static final float UNDO_GAP = Utils.scale(10);
    private final UndoButton btnUndo;
    private final MenuButton btnMenu;
    private boolean menuShown;       //the compact layout hides the top menu, so this prompt carries the button that shows it
    private Runnable menuAction;
    private boolean undoShown;      //whether the undo button is currently part of the layout
    private boolean undoRequested;  //the game labelled Cancel as Undo, so there is something to undo

    private static final boolean UNDO_ICON_MIRRORED = false; //flip this if the arrow points the wrong way
    private static TextureAtlas undoAtlas;
    private static FImage undoIcon;

    private static FImage getUndoIcon() {
        TextureAtlas atlas = null;
        try {
            atlas = Forge.getAssets().getTransformAtlas(); //kept by the asset manager, so a reloaded atlas is noticed
        } catch (Exception ignored) { }
        if (atlas != undoAtlas) { //first use, or the atlas was reloaded
            undoAtlas = atlas;
            undoIcon = null;
            TextureRegion region = atlas == null ? null : atlas.findRegion("rotate");
            if (region != null) {
                if (UNDO_ICON_MIRRORED) {
                    region = new TextureRegion(region);
                    region.flip(true, false);
                }
                undoIcon = new FTextureRegionImage(region);
            }
        }
        return undoIcon;
    }

    private boolean overMatch; //the match screen's own prompts float over the background in the compact layout, a dialog's prompt does not

    public void setOverMatch(boolean value) { overMatch = value; }

    /** @return true while the match screen is showing in the compact layout, so its prompts and dialogs use the frosted look */
    public static boolean isFrostedMatch() {
        return VPlayerPanel.isFrosted() && Forge.getCurrentScreen() instanceof forge.screens.match.MatchScreen;
    }

    public static final Color GLASS_SOLID = new Color(30 / 255f, 35 / 255f, 40 / 255f, 0.95f);
    public static final Color GLASS_EDGE = new Color(1f, 1f, 1f, 0.14f);

    /** Shows or hides the round menu button beside the OK button; pressing it runs the action. */
    public void setMenuButton(boolean shown, Runnable action) {
        menuAction = action;
        if (menuShown != shown) {
            menuShown = shown;
            revalidate();
        }
    }

    private class MenuButton extends FDisplayObject {
        boolean pressed;

        @Override
        public boolean press(float x, float y) { pressed = true; return true; }

        @Override
        public boolean release(float x, float y) {
            if (pressed) { pressed = false; return true; }
            return false;
        }

        @Override
        public boolean tap(float x, float y, int count) {
            if (menuAction != null) { menuAction.run(); }
            return true;
        }

        @Override
        public void draw(Graphics g) {
            final float cx = getWidth() / 2, cy = getHeight() / 2;
            final float r = Math.min(getWidth(), getHeight()) / 2f * 0.9f;
            g.fillCircle(pressed || isHovered() ? MENU_BTN_ON : MENU_BTN_OFF, cx, cy, r);
            g.drawCircle(Utils.scale(1), GLASS_EDGE, cx, cy, r);
            final float lineW = r * 1.0f, lineH = Math.max(1.5f, r * 0.14f), gap = r * 0.36f;
            final Color c = Color.WHITE;
            for (int i = -1; i <= 1; i++) { //three bars
                g.fillRect(c, cx - lineW / 2, cy + i * gap - lineH / 2, lineW, lineH);
            }
        }
    }

    public void setCardView(final CardView card) {
        this.card = card;
    }

    public VPrompt(String okText, String cancelText, FEventHandler okCommand, FEventHandler cancelCommand) {
        lblMessage = add(new MessageLabel());
        lblMessage.setLeft(BTN_WIDTH);
        lblMessage.setHeight(HEIGHT);
        btnOk = add(new FButton(okText, okCommand));
        btnCancel = add(new CancelButton(cancelText, e -> onCancelPressed(cancelCommand, e)));
        btnUndo = add(new UndoButton());
        btnMenu = add(new MenuButton());
        btnMenu.setVisible(false);
        btnGoldUndo = add(new GoldUndoButton());
        btnGoldUndo.setVisible(false);
        btnOk.setSize(BTN_WIDTH, HEIGHT);
        btnCancel.setSize(BTN_WIDTH, HEIGHT);
        btnOk.setCorner(Corner.BottomLeft);
        btnCancel.setCorner(Corner.BottomRight);
        btnOk.setEnabled(false); //disable buttons until first input queued
        btnCancel.setEnabled(false);
    }

    public FButton getBtnOk() {
        return btnOk;
    }

    public FButton getBtnCancel() {
        return btnCancel;
    }

    public String getMessage() {
        return message;
    }
    public void setMessage(String message0) {
        message = message0;
        card = null;
    }
    public void setMessage(String message0, CardView card0) {
        message = message0;
        card = card0;
    }

    /** Flashes animation on input panel if play is currently waiting on input. */
    public void remind() {
        //SDisplayUtil.remind(view);
    }

    /** Small round undo button that sits beside the End Turn button. */
    private class UndoButton extends FDisplayObject {
        boolean pressed;
        @Override
        public boolean press(float x, float y) {
            if (isVisible() && isEnabled()) {
                pressed = true;
                return true;
            }
            return false;
        }

        @Override
        public boolean release(float x, float y) {
            if (pressed) {
                pressed = false;
                return true;
            }
            return false;
        }

        @Override
        public boolean tap(float x, float y, int count) {
            MatchController.instance.getGameController().undoLastAction();
            return true;
        }

        @Override
        public void draw(Graphics g) {
            float cx = getWidth() / 2, cy = getHeight() / 2;
            FImage icon = getUndoIcon();
            if (icon != null) { //round art from the zoom atlas: dim at rest, bright on hover, blue tint while pressed
                float d = Math.min(getWidth(), getHeight()) * (isHovered() || pressed ? 1f : 0.9f);
                Batch b = g.getBatch();
                float oldColor = b.getPackedColor();
                float a = g.getfloatAlphaComposite();
                if (pressed) {
                    b.setColor(0.45f, 0.7f, 1f, a);
                } else {
                    b.setColor(1f, 1f, 1f, a * (isHovered() ? 1f : 0.75f));
                }
                g.drawImage(icon, cx - d / 2, cy - d / 2, d, d);
                b.setPackedColor(oldColor);
                return;
            }
            float r = Math.min(getWidth(), getHeight()) / 2f * (isHovered() ? 1f : 0.9f);
            boolean adv = Forge.isMobileAdventureMode;
            FSkinColor fill = FSkinColor.get(isHovered() && !pressed
                ? (adv ? Colors.ADV_CLR_PHASE_INACTIVE_ENABLED : Colors.CLR_PHASE_INACTIVE_ENABLED)
                : isHovered() && pressed ? (adv ? Colors.ADV_CLR_PHASE_ACTIVE_ENABLED : Colors.CLR_PHASE_ACTIVE_ENABLED)
                : (adv ? Colors.ADV_CLR_INACTIVE : Colors.CLR_INACTIVE));
            FSkinColor fore = getForeColor();
            float line = Utils.scale(1.5f);
            g.fillCircle(fill, cx, cy, r);
            g.drawCircle(Utils.scale(1), fore, cx, cy, r);

            //counter-clockwise arc with an arrowhead
            float ar = r * 0.45f, start = 25f, end = 255f;
            int steps = 14;
            float px = cx + ar * MathUtils.cosDeg(start), py = cy - ar * MathUtils.sinDeg(start);
            for (int i = 1; i <= steps; i++) {
                float a = start + (end - start) * i / steps;
                float nx = cx + ar * MathUtils.cosDeg(a), ny = cy - ar * MathUtils.sinDeg(a);
                g.drawLine(line, fore, px, py, nx, ny);
                px = nx;
                py = ny;
            }
            float dx = -MathUtils.sinDeg(end), dy = -MathUtils.cosDeg(end); //direction of travel on screen
            float head = r * 0.38f;
            drawHead(g, fore, line, px, py, dx, dy, head, 150f);
            drawHead(g, fore, line, px, py, dx, dy, head, -150f);
        }

        private void drawHead(Graphics g, FSkinColor c, float line, float px, float py, float dx, float dy, float len, float deg) {
            float rx = dx * MathUtils.cosDeg(deg) - dy * MathUtils.sinDeg(deg);
            float ry = dx * MathUtils.sinDeg(deg) + dy * MathUtils.cosDeg(deg);
            g.drawLine(line, c, px, py, px + rx * len, py + ry * len);
        }
    }

    /** Round 1097 (TFR 2's duel-undo ported): the gold Undo, left of End Turn while you have priority in an adventure
     *  duel on TFR's plane (DuelUndo), greyed with its reason when it can't undo; in the round undo button's place. */
    private final GoldUndoButton btnGoldUndo;
    private forge.adventure.util.DuelUndo.State goldUndo;
    private static final Color GOLD = new Color(232 / 255f, 184 / 255f, 74 / 255f, 1f);
    private static final Color GOLD_FILL = new Color(40 / 255f, 31 / 255f, 14 / 255f, 0.96f);
    private static final Color GOLD_FILL_ON = new Color(70 / 255f, 54 / 255f, 22 / 255f, 0.98f);
    private static final Color UNDO_GREY = new Color(150 / 255f, 146 / 255f, 136 / 255f, 1f);
    private static final Color UNDO_GREY_SUB = new Color(125 / 255f, 121 / 255f, 112 / 255f, 1f);

    /** MatchScreen, each frame: the gold Undo's state (null: not shown). */
    public void setDuelUndo(forge.adventure.util.DuelUndo.State s) {
        if (!java.util.Objects.equals(goldUndo, s)) {
            if ((goldUndo == null) != (s == null) || s != null && goldUndo.enabled() != s.enabled())
                System.out.println("[TFR-Undo] the prompt bar's Undo: " + (s == null ? "hidden" : s.enabled()
                        ? "Undo (" + s.left() + ")" : "greyed, " + s.reason()) + (Forge.isLandscapeMode() ? "" : " (portrait)"));
            goldUndo = s;
            revalidate();
        }
    }

    /** The agent's undo probe: the gold Undo's own tap, as a touch would. False when it is not shown. */
    public boolean pressDuelUndo() {
        if (goldUndo == null || !btnGoldUndo.isVisible())
            return false;
        btnGoldUndo.tap(0, 0, 1);
        return true;
    }

    private class GoldUndoButton extends FDisplayObject {
        boolean pressed;

        @Override
        public boolean press(float x, float y) { pressed = true; return true; }

        @Override
        public boolean release(float x, float y) {
            if (pressed) { pressed = false; return true; }
            return false;
        }

        @Override
        public boolean tap(float x, float y, int count) {
            forge.adventure.util.DuelUndo.press(goldUndo);
            return true;
        }

        @Override
        public void draw(Graphics g) {
            forge.adventure.util.DuelUndo.State st = goldUndo;
            if (st == null)
                return;
            float w = getWidth(), h = getHeight(), line = Utils.scale(1.5f);
            boolean on = st.enabled();
            g.fillRect(on && (pressed || isHovered()) ? GOLD_FILL_ON : GOLD_FILL, 0, 0, w, h);
            g.drawRect(line, on ? GOLD : UNDO_GREY, line / 2, line / 2, w - line, h - line);
            String big = on && st.left() > 0 ? "Undo (" + st.left() + ")" : "Undo";
            if (Forge.isLandscapeMode()) {
                FSkinFont bf = FSkinFont.get(on ? 16 : 14), small = fitted(st.reason(), 10, w - Utils.scale(6));
                if (on) {
                    g.drawText(big, bf, GOLD, 0, 0, w, h, false, Align.center, true);
                } else {
                    float bh = bf.getLineHeight(), sh = small.getLineHeight(), top = (h - bh - sh) / 2;
                    g.drawText(big, bf, UNDO_GREY, 0, top, w, bh, false, Align.center, true);
                    g.drawText(st.reason(), small, UNDO_GREY_SUB, 0, top + bh, w, sh, false, Align.center, true);
                }
            } else {   // portrait: two lines, "Undo" over its count or reason
                FSkinFont f = FSkinFont.get(13), small = fitted(st.reason(), 9, w - Utils.scale(4));
                FSkinFont second = on ? f : small;
                float lh = f.getLineHeight(), sh = second.getLineHeight(), top = (h - lh - sh) / 2;
                g.drawText("Undo", f, on ? GOLD : UNDO_GREY, 0, top, w, lh, false, Align.center, true);
                g.drawText(on ? (st.left() > 0 ? "(" + st.left() + ")" : "") : st.reason(), second,
                        on ? GOLD : UNDO_GREY_SUB, 0, top + lh, w, sh, false, Align.center, true);
            }
        }
    }

    /** The largest font from {@code size} down to 6 that fits {@code text} in {@code room}. */
    private static FSkinFont fitted(String text, int size, float room) {
        FSkinFont f = FSkinFont.get(size);
        while (text != null && size > 6 && f.getBounds(text).width > room)
            f = FSkinFont.get(--size);
        return f;
    }

    /** Round 1097: the gold Undo replaces the round one (DuelUndo's rules are set only in an adventure duel on TFR's plane). */
    private static boolean goldUndoOn() {
        return forge.game.undo.UndoManager.tfr2 != null;
    }

    private static int separateUndoCache = -1;

    /** @return true if undo has its own round button and Cancel stays End Turn (otherwise the old look is kept) */
    public static boolean isSeparateUndo() {
        if (goldUndoOn()) { return true; }   // round 1097: the gold Undo is separate, Cancel stays End Turn
        if (separateUndoCache < 0) { reloadSeparateUndo(); }
        return separateUndoCache == 1;
    }

    /** Call when the setting changes. */
    public static void reloadSeparateUndo() {
        separateUndoCache = FModel.getPreferences().getPrefBoolean(FPref.UI_SEPARATE_UNDO_BUTTON) ? 1 : 0;
    }

    /** Sets whether the current Cancel button represents an available undo action. */
    public void setUndoAvailable(boolean available) {
        boolean requested = available
                && !ForgeConstants.UNDO_MODE_OFF.equals(
                        FModel.getPreferences().getPref(FPref.UI_UNDO_MODE));
        boolean showUndo = requested && isSeparateUndo() && !goldUndoOn();   // round 1097: the gold one instead

        if (undoRequested == requested && undoShown == showUndo) {
            return;
        }

        undoRequested = requested;
        undoShown = showUndo;
        revalidate();
    }

    /**
     * The Cancel button. While an undo is possible the game labels it "Undo (n)"; with the separate undo button that
     * turns into the round undo button and Cancel stays End Turn.
     */
    private class CancelButton extends FButton {
        private CancelButton(String text, FEventHandler command) {
            super(text, command);
        }

        private static String msg(String key) {
            try {
                return Forge.getLocalizer().getMessage(key);
            } catch (NullPointerException e) { // localizer not ready (startup / teardown)
                return null;
            }
        }

        @Override
        public void setText(String text0) {
            if (undoRequested && isSeparateUndo()
                    && !ForgeConstants.UNDO_MODE_OFF.equals(FModel.getPreferences().getPref(FPref.UI_UNDO_MODE))) {
                String endTurn = msg("lblEndTurn");
                if (endTurn != null) {
                    text0 = endTurn;
                }
            }
            super.setText(text0);
        }
    }

    private void onCancelPressed(FEventHandler command, FEvent e) {
        if (undoRequested && isSeparateUndo()) {
            // With a separate Undo button, Cancel has been repurposed as End Turn.
            YieldController.endTurn(MatchController.instance.getGameController(), MatchController.instance.getCurrentPlayer());
        } else if (undoRequested) {
            // Without a separate Undo button, Cancel itself performs Undo.
            MatchController.instance.getGameController().undoLastAction();
        } else if (command != null) {
            command.handleEvent(e);
        }
    }

    @Override
    protected void doLayout(float width, float height) {
        boolean showUndo = undoShown;
        btnUndo.setVisible(showUndo);
        float undoSpace = showUndo ? UNDO_SIZE + 2 * UNDO_GAP : 0;

        // TFR round 853: each corner by its own width - a dialog widens a corner to fit its label (FDialog); the
        // match prompt keeps BTN_WIDTH for both
        final float leftW = Forge.reversedPrompt ? btnCancel.getWidth() : btnOk.getWidth();
        final float rightW = Forge.reversedPrompt ? btnOk.getWidth() : btnCancel.getWidth();
        float labelLeft = leftW;
        float undoX;
        if (Forge.reversedPrompt) { //End Turn on the left
            btnOk.setCorner(Corner.BottomRight);
            btnCancel.setCorner(Corner.BottomLeft);
            btnCancel.setLeft(0);
            btnOk.setLeft(width - rightW);
            undoX = leftW + UNDO_GAP;
            labelLeft = leftW + undoSpace;
        } else { //End Turn on the right
            btnOk.setCorner(Corner.BottomLeft);
            btnCancel.setCorner(Corner.BottomRight);
            btnOk.setLeft(0);
            btnCancel.setLeft(width - rightW);
            undoX = width - rightW - UNDO_GAP - UNDO_SIZE;
        }
        final boolean showMenu = menuShown;
        btnMenu.setVisible(showMenu);
        final float menuSpace = showMenu ? UNDO_SIZE + 2 * UNDO_GAP : 0;
        float menuX;
        if (Forge.reversedPrompt) { menuX = width - rightW - UNDO_GAP - UNDO_SIZE; }
        else { menuX = leftW + UNDO_GAP; labelLeft += menuSpace; }
        btnMenu.setBounds(menuX, (height - UNDO_SIZE) / 2, UNDO_SIZE, UNDO_SIZE);
        // Round 1097: the gold Undo left of End Turn (right of it, with the prompt reversed), the message narrower
        final boolean showGold = goldUndo != null;
        btnGoldUndo.setVisible(showGold);
        float goldSpace = 0;
        if (showGold) {
            float uw = Forge.isLandscapeMode() ? BTN_WIDTH * 1.35f : BTN_WIDTH * 0.95f, gap = Utils.scale(4);
            if (Forge.reversedPrompt) {
                btnGoldUndo.setBounds(leftW + gap, Utils.scale(3), uw, height - Utils.scale(6));
                labelLeft += uw + 2 * gap;
            } else {
                btnGoldUndo.setBounds(width - rightW - gap - uw, Utils.scale(3), uw, height - Utils.scale(6));
            }
            goldSpace = uw + 2 * gap;
        }
        lblMessage.setLeft(labelLeft);
        lblMessage.setWidth(width - leftW - rightW - undoSpace - menuSpace - goldSpace);
        btnUndo.setBounds(undoX, (height - UNDO_SIZE) / 2, UNDO_SIZE, UNDO_SIZE);
    }

    @Override
    protected void drawBackground(Graphics g) {
        if (isFrostedMatch()) {
            //the match's own prompt lets the background show through, a dialog's prompt must hide what is behind it
            g.fillRect(overMatch ? COMPACT_SCRIM : GLASS_SOLID, 0, 0, getWidth(), getHeight());
            return;
        }
        g.fillRect(getBackColor(), 0, 0, getWidth(), getHeight());
    }
    
    private class MessageLabel extends FDisplayObject {
        private final TextRenderer renderer = new TextRenderer();

        @Override
        public boolean tap(float x, float y, int count) {
            //if not enough room for prompt at given size, show magnify view
            float maxWidth = getWidth() - 2 * PADDING;
            float maxHeight = getHeight() - 2 * PADDING;
            TextBounds textBounds = renderer.getWrappedBounds(message, FONT, maxWidth);
            if (textBounds.height > maxHeight) {
                FMagnifyView.show(this, message, getForeColor(), getBackColor(), FONT, false);
            }
            return true;
        }

        @Override
        public boolean fling(float x, float y) {
            if (card != null) {
                CardZoom.show(card);
            }
            return true;
        }

        @Override
        public boolean longPress(float x, float y) {
            if (card != null) {
                CardZoom.show(card);
            }
            return true;
        }

        @Override
        public void draw(Graphics g) {
            if (!StringUtils.isEmpty(message)) {
                float x = PADDING;
                float y = PADDING;
                float w = getWidth() - 2 * PADDING;
                float h = getHeight() - 2 * PADDING;
                if (isFrostedMatch()) { //one tidy block: the biggest font that fits two lines, centred
                    if (!message.equals(frostedSource) || w != frostedW || h != frostedH) {
                        frostedSource = message;
                        frostedW = w;
                        frostedH = h;
                        frostedText = FROSTED_BREAKS.matcher(message.trim()).replaceAll("  \u00b7  ");
                        FSkinFont font = FONT;
                        for (int size = 14; size >= 11; size--) {
                            font = FSkinFont.get(size);
                            if (renderer.getWrappedBounds(frostedText, font, w).height <= Math.min(h, font.getLineHeight() * 2.1f)) { break; }
                        }
                        frostedFont = font;
                    }
                    renderer.drawText(g, frostedText, frostedFont, getForeColor(), x, y, w, h, y, h, true, Align.center, true);
                    return;
                }
                renderer.drawText(g, message, FONT, getForeColor(), x, y, w, h, y, h, true, Align.center, true);
            }
        }
    }
}
