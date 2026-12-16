package forge.adventure.scene;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Pixmap;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.NinePatch;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.math.Interpolation;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.actions.Actions;
import com.badlogic.gdx.scenes.scene2d.actions.TemporalAction;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.NinePatchDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import forge.Forge;
import forge.adventure.data.ItemData;
import forge.adventure.stage.ConsoleCommandInterpreter;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.MapStage;
import forge.adventure.util.*;
import forge.deck.Deck;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;

public class InventoryScene extends UIScene {
    TextraButton leave;
    Button equipButton;
    TextraButton useButton;
    TextraLabel itemDescription;
    private final ScrollPane itemDescriptionPane;
    private final Table inventory;
    private final Array<Button> inventoryButtons = new Array<>();
    private final HashMap<String, Button> equipmentSlots = new HashMap<>();
    HashMap<Button, Pair<String, ItemData>> itemLocation = new HashMap<>();
    HashMap<Button, Deck> deckLocation = new HashMap<>();
    Button selected;
    Button deleteButton;
    TextraButton repairButton;
    private String repairStockText; // TFR round 992: the button's own text, and where it sat, for the priced label
    private float repairCenterX, repairStockWidth;
    // Sell equipment (user spec 2026-08-23): 25% of ItemData.cost, same "% of the purchase-price
    // field" idea InventoryScene already uses for repair (initialCost = data.cost * 0.4f, see
    // repair() below) - no equipment-specific sellFactor exists anywhere in this codebase to
    // scale by instead (cards have one, AdventurePlayer.cardSellPrice(), but it's never applied
    // to ItemData), so a flat 25% matches the one precedent that does exist rather than inventing
    // a new difficulty-scaling rule.
    TextraButton sellButton;
    Button treasureMapsButton; // round 478
    Button setsButton; // round 631
    Texture equipOverlay, unusableOverlay;
    Dialog useDialog, deleteDialog, sellDialog;
    int columns = 0;
    private String selectedSlot = null;
    private NinePatchDrawable slotBorderDrawable = null;
    private static final String SLOT_BORDER_NAME = "slotBorder";
    private static final String SLOT_ITEM_NAME = "slotItem";

    private NinePatchDrawable getSlotBorderDrawable() {
        if (slotBorderDrawable == null) {
            int border = 4;
            int size = border * 2 + 2; // 10px total; center is 2x2 transparent
            Pixmap pm = new Pixmap(size, size, Pixmap.Format.RGBA8888);
            pm.setColor(new Color(1f, 0.9f, 0.05f, 1f)); // bright yellow
            pm.fill();
            pm.setBlending(Pixmap.Blending.None); // write transparent pixels directly, no alpha blending
            pm.setColor(0f, 0f, 0f, 0f);
            pm.fillRectangle(border, border, size - border * 2, size - border * 2);
            Texture tex = new Texture(pm);
            pm.dispose();
            slotBorderDrawable = new NinePatchDrawable(new NinePatch(tex, border, border, border, border));
        }
        return slotBorderDrawable;
    }

    private void addSlotBorder(Button button) {
        Image border = new Image(getSlotBorderDrawable());
        border.setName(SLOT_BORDER_NAME);
        border.setSize(button.getWidth(), button.getHeight());
        button.addActor(border);
    }

    private void removeSlotBorder(Button button) {
        Actor border = button.findActor(SLOT_BORDER_NAME);
        if (border != null) border.remove();
    }

    /**
     * Round 292 (user, with a screenshot of the Rally rune's description running off the box: "Can we make the
     * box bigger or wrap it differently"). setWrap(true) in the constructor never took effect here: TextraLabel
     * 0.8.2's setText() re-parses the markup at the layout's existing target width, and its layout() re-wraps
     * only when the label's WIDTH changes - and this label keeps one width while its text changes with every
     * selection. So every description stayed one line and the box clipped it; the Rally rune's is the longest.
     * The wrap width is the BOX's - the scroll pane's - not the label's: measured in the agent game, the label
     * was still 714.75 wide from before any wrapping while the box is about 305, and when the pane later sizes
     * the label to itself, TextraLabel.setSize() only stores the new target width, it does not re-wrap. (A table
     * cell sizes a label through setBounds(), which does re-wrap - why the wraps elsewhere work.) A description
     * taller than the box scrolls up and down.
     */
    private void setDescription(String text) {
        itemDescription.setText(text);
        // Round 978: upstream #12687 does the same re-wrap to the pane's width, with padding and a bounce when the text
        // scrolls; our callers (round 383's empty slots, rounds 493/502's item limits) keep this one way in.
        refreshItemDescriptionLayout();
    }

    /**
     * Round 383 (the user: "show the Blessing slot on the character"): picking an empty slot names it and what it takes,
     * since the four special slots - Blessing, Heart, Token, Pocket - have no picture of their own on the doll.
     */
    private static String emptySlotText(String slot) {
        String what;
        switch (slot) {
            case "Blessing": what = "Blessing - a special slot for a blessing, such as a Blessing of Speed. Passive."; break;
            case "Heart": what = "Heart - a special slot for a captive soul."; break;
            case "Token": what = "Token - a special slot for a token you bring into every duel."; break;
            case "Pocket": what = "Pocket - a special slot, for a Generous Ingot."; break;
            case "Medal": what = "Medal - a medal that sets a duel's handicap and its rewards."; break;
            case "Ability1": what = "Staff - a colored staff you use from the HUD."; break;
            case "Ability2": case "Ability3": what = "Utility - a rune, a torch or a staff you use from the HUD."; break;
            case "Left2": case "Right2": what = "Second hand - granted by the gauntlet you wear."; break;
            case "Head": what = "Head - a helm, a mask, a hat or a crown. A main item."; break; // round 607
            case "Legs": what = "Legs - pants, a skirt, breeches or greaves. A main item."; break; // round 607
            default: what = slot; break;
        }
        return what + "\n[%98]Empty. The items that fit are listed on the right.";
    }

    public InventoryScene() {
        super(Forge.isLandscapeMode() ? "ui/inventory.json" : "ui/inventory_portrait.json");
        equipOverlay = Forge.getAssets().getTexture(Config.instance().getFile(Paths.ITEMS_EQUIP));
        unusableOverlay = Forge.getAssets().getTexture(Config.instance().getFile(Paths.ITEMS_UNUSABLE));
        ui.onButtonPress("return", this::done);
        leave = ui.findActor("return");
        repairButton = ui.findActor("repair");
        repairStockText = repairButton.getText().toString(); // TFR round 992
        repairCenterX = repairButton.getX() + repairButton.getWidth() / 2;
        repairStockWidth = repairButton.getWidth();
        ui.onButtonPress("repair", this::repair);
        ui.onButtonPress("delete", this::showConfirm);
        ui.onButtonPress("equip", this::equip);
        ui.onButtonPress("use", this::use);
        ui.onButtonPress("sell", this::showSellConfirm);
        equipButton = ui.findActor("equip");
        useButton = ui.findActor("use");
        useButton.setDisabled(true);
        deleteButton = ui.findActor("delete");
        sellButton = ui.findActor("sell");
        // Round 192, user: "Let's make it that you can only sell items in the storage interface.
        // Hide the sell button otherwise." Selling now lives solely in ArmoryScene, which is the
        // screen with the storage panel and keeps its own sell button. This is the plain inventory
        // reached from the HUD - no storage here, so no selling.
        //
        // Hidden rather than removed: the widget is declared in the shared ui layout, the press
        // handler above is left wired, and the existing null guards on every sellButton call site
        // stay as they are - so nothing downstream has to learn about this, and restoring it is one
        // line. A hidden button cannot be pressed, so showSellConfirm() is unreachable from here.
        if (sellButton != null)
            sellButton.setVisible(false);
        itemDescription = ui.findActor("item_description");
        itemDescription.setAlignment(Align.topLeft);
        itemDescription.setWrap(true);

        float topPad = 4f;
        float bottomPad = 8f;
        float sidePad = 5f;
        float descX = itemDescription.getX();
        float descY = itemDescription.getY() + bottomPad;
        float descW = itemDescription.getWidth() - sidePad;
        float descH = itemDescription.getHeight() - topPad - bottomPad;
        itemDescription.setPosition(0, 0);
        itemDescriptionPane = new ScrollPane(itemDescription);
        itemDescriptionPane.setBounds(descX, descY, descW, descH);
        itemDescriptionPane.setScrollingDisabled(true, false);
        itemDescriptionPane.setFadeScrollBars(false);

        itemDescriptionPane.addCaptureListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                stopScrollAvailableHint();
                return false;
            }

            @Override
            public boolean scrolled(InputEvent event, float x, float y, float amountX, float amountY) {
                stopScrollAvailableHint();
                return false;
            }
        });
        ui.addActor(itemDescriptionPane);

        Array<Actor> children = ui.getChildren();
        for (int i = 0, n = children.size; i < n; i++) {
            if (children.get(i).getName() != null && children.get(i).getName().startsWith("Equipment")) {
                String slotName = children.get(i).getName().split("_")[1];
                equipmentSlots.put(slotName, (Button) children.get(i));
                Actor slot = children.get(i);
                slot.addListener(new ChangeListener() {
                    @Override
                    public void changed(ChangeEvent event, Actor actor) {
                        Button button = ((Button) actor);
                        if (button.isChecked()) {
                            for (Button otherButton : equipmentSlots.values()) {
                                if (button != otherButton && otherButton.isChecked()) {
                                    otherButton.setChecked(false);
                                }
                            }
                            selectedSlot = slotName;
                            updateInventory();
                            Long id = Current.player().itemInSlot(slotName);
                            if (id != null) {
                                Button changeButton = null;
                                for (Button invButton : inventoryButtons) {
                                    if (itemLocation.get(invButton) == null)
                                        continue;
                                    ItemData data = itemLocation.get(invButton).getRight();
                                    if (data != null && id.equals(data.longID)) {
                                        changeButton = invButton;
                                        break;
                                    }
                                }
                                if (changeButton != null)
                                    changeButton.setChecked(true);
                            } else {
                                setSelected(null);
                                setDescription(emptySlotText(slotName)); // round 383: say what goes here
                            }
                        } else {
                            removeSlotBorder(button);
                            boolean anyChecked = false;
                            for (Button otherButton : equipmentSlots.values()) {
                                if (otherButton.isChecked()) {
                                    anyChecked = true;
                                    break;
                                }
                            }
                            if (!anyChecked) {
                                selectedSlot = null;
                                updateInventory();
                            }
                        }
                    }
                });
            }
        }
        // Round 478 (the user's mock-up: a map at the paperdoll's bottom right - "one map button that when clicked, will open
        // a new interface showing the 6 biome maps"): not an equipment slot, a button. Shown once a piece is found.
        treasureMapsButton = ui.findActor("treasureMaps");
        if (treasureMapsButton != null) {
            Sprite mapIcon = Config.instance().getItemSprite("DungeonMap");
            if (mapIcon != null) {
                Image icon = new Image(mapIcon);
                icon.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
                icon.setPosition((treasureMapsButton.getWidth() - icon.getWidth()) / 2, (treasureMapsButton.getHeight() - icon.getHeight()) / 2);
                treasureMapsButton.addActor(icon);
            }
            // A click, not a ChangeListener: setChecked(false) inside the change handler fired it a second time, and the
            // maps opened twice (Back had to be pressed twice - the user's report).
            treasureMapsButton.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
                @Override
                public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                    treasureMapsButton.setChecked(false);
                    TreasureMapScene.show();
                }
            });
        }
        // Round 631: the gear sets' page, from the doll's bottom-left square (the treasure maps' twin at the bottom right).
        setsButton = ui.findActor("setsButton");
        if (setsButton != null) {
            Sprite setsIcon = Config.instance().getItemSprite("GoldArmor");
            if (setsIcon != null) {
                Image icon = new Image(setsIcon);
                icon.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
                icon.setPosition((setsButton.getWidth() - icon.getWidth()) / 2, (setsButton.getHeight() - icon.getHeight()) / 2);
                setsButton.addActor(icon);
            }
            setsButton.addListener(new com.badlogic.gdx.scenes.scene2d.utils.ClickListener() {
                @Override
                public void clicked(com.badlogic.gdx.scenes.scene2d.InputEvent event, float x, float y) {
                    setsButton.setChecked(false);
                    SetsScene.show(null);
                }
            });
        }
        inventory = new Table(Controls.getSkin());
        ScrollPane scrollPane = ui.findActor("inventory");
        scrollPane.setScrollingDisabled(true, false);
        scrollPane.setActor(inventory);
        columns = (int) (scrollPane.getWidth() / createInventorySlot().getWidth());
        columns -= 1;
        if (columns <= 0) columns = 1;
        scrollPane.setActor(inventory);
    }

    private void showConfirm() {
        if (deleteDialog == null) {
            deleteDialog = createGenericDialog("", Forge.getLocalizer().getMessage("lblDelete"),
                Forge.getLocalizer().getMessage("lblYes"),
                Forge.getLocalizer().getMessage("lblNo"), () -> {
                    this.delete();
                    removeDialog();
                }, this::removeDialog);
        }
        showDialog(deleteDialog);
    }

    // Sell equipment (2026-08-23) - same confirm-dialog shape as showConfirm()/delete() above,
    // rebuilt fresh each time (not cached like deleteDialog) since the price text changes per
    // selected item.
    private void showSellConfirm() {
        if (selected == null || itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data == null || data.questItem)
            return;
        final int price = sellPrice(data);
        sellDialog = createGenericDialog("", "Sell " + data.name + " for " + price + "[+GoldCoin]?",
            Forge.getLocalizer().getMessage("lblYes"),
            Forge.getLocalizer().getMessage("lblNo"), () -> {
                this.sell();
                removeDialog();
            }, this::removeDialog);
        showDialog(sellDialog);
    }

    private static int sellPrice(ItemData data) {
        return (int) (data.cost * 0.25f);
    }

    private void repair() {
        if (selected == null)
            return;
        if (itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data == null)
            return;
        int initialCost;
        try {
            // TODO: Apply modifiers from reputation..
            initialCost = repairCost(data);
        } catch (Exception e) {
            initialCost = 500;
        }
        if (Current.player().getGold() < initialCost) {
            showDialog(createGenericDialog("", Forge.getLocalizer().getMessage("lblNotEnoughCredits") + "\n[+GoldCoin] " + initialCost,
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
            return;
        }
        final int cost = initialCost;
        // Round 517: a 32-px icon (the neck pendants) is left out of the line - inline it overran the item's name.
        String icon = Config.instance().isTextGlyph(data.iconName) ? "[+" + data.iconName + "] " : "";
        showDialog(createGenericDialog("", icon + data.getDisplayName() + "\n" +
            Forge.getLocalizer().getMessage("lblRepairCost", "[+GoldCoin] " + cost),
            Forge.getLocalizer().getMessage("lblYes"),
            Forge.getLocalizer().getMessage("lblNo"), () -> {
                if (data.isCracked) {
                    data.isCracked = false;
                    updateInventory();
                    reselect(data); // round 934 (Fable P3-16): the rebuilt button, not the detached old one
                    Current.player().takeGold(cost);
                }
                removeDialog();
            }, this::removeDialog)
        );
    }

    /** 0.4x the item's cost; round 508: times Ascendance's Mechanic (repairs 75% cheaper). */
    private static int repairCost(ItemData data) {
        return (int) (data.cost * 0.4f * forge.adventure.util.Ascendance.repairCostFactor());
    }

    private static InventoryScene object;

    public static InventoryScene instance() {
        if (object == null)
            object = new InventoryScene();
        return object;
    }

    public void done() {
        selectedSlot = null;
        for (Button slot : equipmentSlots.values()) {
            removeSlotBorder(slot);
            slot.setChecked(false);
        }
        GameHUD.getInstance().getTouchpad().setVisible(false);
        Forge.switchToLast();
    }

    public void delete() {
        if (selected == null)
            return;
        if (itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data != null) {
            data.isEquipped = false;
            Current.player().removeItem(data);
        }
        updateInventory();
        setSelected(null); // round 141: the item is gone - drop the stale selection with it
    }

    // Sell equipment (2026-08-23 user spec): 25% of ItemData.cost, gold-granted then removed the
    // same way delete() removes it - Current.player().removeItem() already detects and clears an
    // equipped slot on its own (AdventurePlayer.removeItem()), so there's no separate unequip
    // step needed here beyond what delete() already relies on.
    public void sell() {
        if (selected == null)
            return;
        if (itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data != null && !data.questItem) {
            // Round 141: pay only for an item the player actually still holds. Belt and braces
            // next to the itemLocation.clear() in updateInventory() - this is the branch that
            // hands out gold, so it should not depend on a lookup map staying honest.
            if (!Current.player().getItems().contains(data)) {
                System.out.println("[TFR-Sell] refused: " + data.name + " is no longer in the inventory");
                updateInventory();
                setSelected(null);
                return;
            }
            Current.player().giveGold(sellPrice(data));
            Current.player().removeItem(data);
            System.out.println("[TFR-Shop] sold item " + data.name + " for " + sellPrice(data) + " gold (gold now " + Current.player().getGold() + ")"); // round 966
        }
        updateInventory();
        setSelected(null); // round 141: see delete()
    }

    public void equip() {
        if (selected == null)
            return;
        if (itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data == null) return;
        if (!Current.player().equip(data)) { // round 493: Ascendance's main-item limit
            showDialog(createGenericDialog("", forge.adventure.util.Ascendance.refusalFor(Current.player(), data), "OK",
                    null, this::removeDialog, null, false, "", true));
            return;
        }
        updateInventory();
        // Round 160 (code review): updateInventory() rebuilds every button and (since round 141)
        // clears itemLocation, so `selected` pointed at a detached actor and the SECOND press of
        // Equip - the unequip - silently did nothing. Re-select the same item's new button.
        reselect(data);
    }

    /** Point the selection at the freshly built button for {@code data} after a rebuild. */
    private void reselect(ItemData data) {
        for (Map.Entry<Button, Pair<String, ItemData>> entry : itemLocation.entrySet()) {
            if (entry.getValue().getRight() == data) {
                entry.getKey().setChecked(true);
                setSelected(entry.getKey());
                return;
            }
        }
        setSelected(null);
    }

    @Override
    public void act(float delta) {
        stage.act(delta);
    }

    private void triggerUse() {
        if (selected == null)
            return;
        if (itemLocation.get(selected) == null)
            return;
        ItemData data = itemLocation.get(selected).getRight();
        if (data == null) return;
        Current.player().addShards(-data.shardsNeeded);
        done();
        if (data.commandOnUse != null && !data.commandOnUse.isEmpty())
            ConsoleCommandInterpreter.getInstance().useItem(data); // round 331: a no-op use refunds the shards
        if (data.dialogOnUse != null && data.dialogOnUse.text != null && !data.dialogOnUse.text.isEmpty()) {
            MapDialog dialog = new MapDialog(data.dialogOnUse, MapStage.getInstance(),0,null);
            MapStage.getInstance().showDialog();
            dialog.activate();
            ChangeListener listen = new ChangeListener() {
                @Override
                public void changed(ChangeEvent changeEvent, Actor actor) {
                    AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
                }
            };
            dialog.addDialogCompleteListener(listen);
        }
        AdventureQuestController.instance().updateItemUsed(data);
    }

    private void openBooster() {
        if (selected == null) return;

        Deck data = (deckLocation.get(selected));
        if (data == null) return;

        //done();
        setSelected(null);
        RewardScene.instance().loadRewards(data, RewardScene.Type.EventReward, null, data.getTags().contains("noSell"));
        Forge.switchScene(RewardScene.instance());
        Current.player().getBoostersOwned().removeValue(data, true);
    }

    private void use() {
        if (itemLocation.containsKey(selected)) {
            ItemData data = itemLocation.get(selected).getRight();
            if (data == null)
                return;
            // ROUND 152 BUG FIX (user playtest: "When I try to use the Colorless Rune, it says
            // Rally Rune. Also, the text for this is off the screen"). Both symptoms, one cause:
            // the dialog was built ONCE and cached in a field, so it kept the name and description
            // of whichever item was used FIRST for the rest of the session. Rebuilt every time now,
            // and the label wraps to the dialog width instead of running off the screen edge.
            // Round 460 (the 10.06 merge): upstream's localized "Use" and item display name taken; its build-once
            // cache (the round 152 bug) is not.
            useDialog = createGenericDialog("", null, Forge.getLocalizer().getMessage("lblYes"),
                    Forge.getLocalizer().getMessage("lblNo"), () -> {
                        this.triggerUse();
                        removeDialog();
                    }, this::removeDialog);
            com.github.tommyettinger.textra.TextraLabel useLabel = Controls.newTextraLabel(
                    Forge.getLocalizer().getMessage("lblUse") + " " + data.getDisplayName() + "?\n" + data.getDescription());
            useLabel.setWrap(true);
            useDialog.getContentTable().add(useLabel).width(Forge.isLandscapeMode() ? 250f : 230f).row();
            showDialog(useDialog);
        }
        if (deckLocation.containsKey(selected)){
            Deck data = deckLocation.get(selected);
            if (data == null)
                return;
            this.openBooster();
        }
    }

    public void clearItemDescription() {
        setDescription("");
    }

    private void refreshItemDescriptionLayout() {
        float width = itemDescriptionPane.getWidth();
        String text = itemDescription.storedText == null ? "" : itemDescription.storedText.stripTrailing();
        itemDescription.setWidth(width);
        itemDescription.layout.setTargetWidth(width);
        itemDescription.getFont().markup(text, itemDescription.layout.clear());
        itemDescription.layout();
        // Extra pad so icon glyphs on the last line aren't clipped by the pane edge.
        // ScrollPane sizes Layout actors from getPrefHeight(), so keep that in sync.
        float prefHeight = itemDescription.getPrefHeight();
        float paneHeight = itemDescriptionPane.getHeight();
        float contentHeight = prefHeight > paneHeight ? prefHeight + 4f : prefHeight;
        itemDescription.setHeight(contentHeight);
        stopScrollAvailableHint();
        itemDescriptionPane.cancel();
        itemDescriptionPane.setScrollY(0);
        itemDescriptionPane.updateVisualScroll();
        itemDescriptionPane.invalidate();
        itemDescriptionPane.layout();
        playScrollAvailableHint();
    }

    private void stopScrollAvailableHint() {
        itemDescriptionPane.clearActions();
    }

    private void playScrollAvailableHint() {
        float maxY = itemDescriptionPane.getMaxY();
        // Ignore sub-pixel / rounding overflow; stripTrailing already removes blank-line fakes.
        if (maxY <= 2f) {
            return;
        }
        float bounce = Math.min(6f, maxY);
        itemDescriptionPane.addAction(Actions.sequence(
                Actions.delay(0.04f),
                new TemporalAction(0.28f, Interpolation.sineOut) {
                    @Override
                    protected void update(float percent) {
                        if (itemDescriptionPane.isPanning() || itemDescriptionPane.isDragging()) {
                            stopScrollAvailableHint();
                            return;
                        }
                        itemDescriptionPane.setScrollY(bounce * percent);
                        itemDescriptionPane.updateVisualScroll();
                    }
                },
                new TemporalAction(0.36f, Interpolation.sineIn) {
                    @Override
                    protected void update(float percent) {
                        if (itemDescriptionPane.isPanning() || itemDescriptionPane.isDragging()) {
                            stopScrollAvailableHint();
                            return;
                        }
                        itemDescriptionPane.setScrollY(bounce * (1f - percent));
                        itemDescriptionPane.updateVisualScroll();
                    }
                },
                Actions.run(() -> {
                    itemDescriptionPane.setScrollY(0);
                    itemDescriptionPane.updateVisualScroll();
                })
        ));
    }
    private void setSelected(Button actor) {
        selected = actor;
        if (actor == null) {
            clearItemDescription();
            deleteButton.setDisabled(true);
            equipButton.setDisabled(true);
            useButton.setDisabled(true);
            // 2026-08-29 crash fix: null-guarded, not just here for symmetry - see the other two
            // sellButton call sites below for why this can genuinely be null at runtime.
            if (sellButton != null) sellButton.setDisabled(true);
            repairButton.setVisible(false);
            for (Button button : inventoryButtons) {
                button.setChecked(false);
            }
            return;
        }
        if (itemLocation.containsKey(actor)) {
            ItemData data = itemLocation.get(actor).getRight();
            if (data == null) return;

            deleteButton.setDisabled(data.questItem);
            // 2026-08-29 (user crash report, clicking a booster/deck entry): a stale/wrong-plane
            // UI resource cache could leave this null - see setSelected()'s null-actor branch
            // above for the same guard. Root cause under separate investigation; this keeps a
            // missing "sell" widget from taking down the whole inventory screen either way.
            if (sellButton != null) {
                sellButton.setDisabled(data.questItem);
                sellButton.setText("Sell " + sellPrice(data) + "[+GoldCoin]");
                sellButton.layout();
            }

            boolean isInPoi = MapStage.getInstance().isInMap();
            useButton.setDisabled(!(isInPoi && data.usableInPoi || !isInPoi && data.usableOnWorldMap));
            if (data.shardsNeeded == 0)
                useButton.setText(Forge.getLocalizer().getMessage("lblUse"));
            else
                useButton.setText(Forge.getLocalizer().getMessage("lblUse") + " " + data.shardsNeeded + "[+Shards]");
            useButton.layout();
            if (Current.player().getShards() < data.shardsNeeded)
                useButton.setDisabled(true);

            if (data.equipmentSlot == null || data.equipmentSlot.isEmpty() || data.isCracked) {
                equipButton.setDisabled(true);
            } else {
                equipButton.setDisabled(false);
                if (equipButton instanceof TextraButton) {
                    TextraButton button = (TextraButton) equipButton;
                    Long id = Current.player().itemInSlot(data.equipmentSlot);
                    if (id != null && id.equals(data.longID) && data.isEquipped) {
                        button.setText("Unequip");
                    } else {
                        button.setText(Forge.getLocalizer().getMessage("lblEquip"));
                    }
                    button.layout();
                }
            }
            repairButton.setVisible(data.isCracked);
            if (data.isCracked && forge.adventure.util.TfrLabels.on()) { // TFR round 992: "[+ToolBox] Repair [+Gold] N"
                repairButton.setText(forge.adventure.util.TfrLabels.repairButton(repairStockText, repairCost(data)));
                repairButton.getTextraLabel().layout();
                float w = Math.max(repairStockWidth, repairButton.getTextraLabel().getPrefWidth() + 8);
                repairButton.setWidth(w);
                repairButton.setX(Math.max(2, repairCenterX - w / 2));
                repairButton.layout();
            }
            // Greyed out when unaffordable (2026-08-26 user request: "apply this logic to all
            // buy/upgrade/re-roll buttons") - repair() already re-checks this itself and shows a
            // "not enough credits" dialog instead of repairing, but nothing previously reflected
            // it in the button's own visual state. Same 0.4x-of-item-cost formula repair() uses.
            repairButton.setDisabled(Current.player().getGold() < repairCost(data));
            String status = data.isCracked ? " (" + Forge.getLocalizer().getMessage("lblCracked") + ")" : "";
            setDescription(data.getDisplayName() + status + "\n[%98]" // round 460: upstream's display name
                    + forge.adventure.util.Ascendance.withItemLimits(Current.player(), data, data.getDescription())); // rounds 493 + 502
        }
        else if (deckLocation.containsKey(actor)){
            Deck data = (deckLocation.get(actor));
            if (data == null) return;

            deleteButton.setDisabled(true);
            useButton.setDisabled(false);
            useButton.setText(Forge.getLocalizer().getMessage("lblOpen"));
            useButton.layout();
            equipButton.setDisabled(true);
            // 2026-08-29 crash fix: this exact line was the reported crash - clicking a booster/
            // deck entry with sellButton null (see setSelected()'s other null-actor branch).
            if (sellButton != null) sellButton.setDisabled(true);
            repairButton.setVisible(false);

            setDescription(data.getName() + "\n[%98]" + (data.getComment() == null?"":data.getComment()+" - ") + data.getAllCardsInASinglePool(true, true).countAll() + " cards");
        }

        for (Button button : inventoryButtons) {
            if (actor != button && button.isChecked()) {
                button.setChecked(false);
            }
        }

        if (stage != null) {
            stage.setScrollFocus(itemDescriptionPane);
        }
    }

    private void updateInventory() {
        clearSelectable();
        // Round 141 (user report 2026-09-07: "I sold a Scythe. But the sell button was still active
        // after I sold it, allowing me to sell again"). itemLocation was NEVER cleared, and this
        // method builds brand-new Button actors every time - so the entry mapping the OLD button to
        // the sold ItemData survived here forever. `selected` still pointed at that detached button,
        // so sell() found it, paid out again and called removeItem() on an item that was already
        // gone: repeatable gold for one item. Clearing the map is the actual fix; setSelected(null)
        // in sell()/delete() is what makes the panel and the four buttons agree with it.
        itemLocation.clear();
        inventoryButtons.clear();
        inventory.clear();
        repairButton.setVisible(false);

        int itemSlotsUsed = 0;
        ArrayList<ItemData> items = new ArrayList<>();
        for (int i = 0; i < Current.player().getItems().size(); i++) {
            ItemData item = Current.player().getItems().get(i);
            if (item == null) {
                continue;
            }
            if (item.sprite() == null) {
                System.err.print("Can not find sprite name " + item.iconName + "\n");
                continue;
            }
            if (selectedSlot != null && !forge.adventure.player.AdventurePlayer.slotTakes(selectedSlot, item)) { // round 383
                continue;
            }
            items.add(item);
        }
        // Sort these by slot type and name
        items.sort((o1, o2) -> {
            if (o1.equipmentSlot == null && o2.equipmentSlot == null) {
                return o1.name.compareTo(o2.name);
            } else if (o1.equipmentSlot == null) {
                return 1;
            } else if (o2.equipmentSlot == null) {
                return -1;
            } else {
                int slotCompare = o1.equipmentSlot.compareTo(o2.equipmentSlot);
                if (slotCompare != 0) {
                    return slotCompare;
                }
                return o1.name.compareTo(o2.name);
            }
        });

        for (int i = 0; i < items.size(); i++) {
            if (i % columns == 0)
                inventory.row();
            Button newActor = createInventorySlot();
            inventory.add(newActor).top().left().space(1);
            addToSelectable(new Selectable(newActor) {
                @Override
                public void onSelect(UIScene scene) {
                    setSelected(newActor);
                    super.onSelect(scene);
                }
            });
            inventoryButtons.add(newActor);

            ItemData item = items.get(i);
            Image img = Controls.itemIcon(item.sprite()); // round 506: the sprite's size (32-px icons)
            img.setX((newActor.getWidth() - img.getWidth()) / 2);
            img.setY((newActor.getHeight() - img.getHeight()) / 2);
            newActor.addActor(img);
            itemLocation.put(newActor, Pair.of(item.name, item));
            if (item.isEquipped && item.longID != null && Current.player().getEquippedItems().contains(item.longID)) {
                Image overlay = new Image(equipOverlay);
                overlay.setX((newActor.getWidth() - img.getWidth()) / 2);
                overlay.setY((newActor.getHeight() - img.getHeight()) / 2);
                newActor.addActor(overlay);
            } else if (item.isCracked) {
                Image overlay = new Image(unusableOverlay);
                overlay.setX((newActor.getWidth() - img.getWidth()) / 2);
                overlay.setY((newActor.getHeight() - img.getHeight()) / 2);
                newActor.addActor(overlay);
            }
            newActor.addListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    if (((Button) actor).isChecked()) {
                        setSelected((Button) actor);
                    }
                }
            });
            newActor.addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    if (getTapCount() == 2) {
                        setSelected(newActor);
                        if (!equipButton.isDisabled())
                            equip();
                    }
                }
            });
            itemSlotsUsed++;
        }

        if (selectedSlot == null) {
            for (int i = 0; i < Current.player().getBoostersOwned().size; i++) {
                if ((i + itemSlotsUsed) % columns == 0)
                    inventory.row();
                Button newActor = createInventorySlot();
                inventory.add(newActor).top().left().space(1);
                addToSelectable(new Selectable(newActor) {
                    @Override
                    public void onSelect(UIScene scene) {
                        setSelected(newActor);
                        super.onSelect(scene);
                    }
                });
                inventoryButtons.add(newActor);
                Deck deck = Current.player().getBoostersOwned().get(i);
                if (deck == null || deck.isEmpty()) {
                    System.err.print("Can not add null / empty booster " + Current.player().getBoostersOwned().get(i) + "\n");
                    continue;
                }
                Sprite deckSprite = Config.instance().getItemSprite("Deck");

                Image img = new Image(deckSprite);
                img.setX((newActor.getWidth() - img.getWidth()) / 2);
                img.setY((newActor.getHeight() - img.getHeight()) / 2);
                newActor.addActor(img);
                deckLocation.put(newActor, Current.player().getBoostersOwned().get(i));
                newActor.addListener(new ChangeListener() {
                    @Override
                    public void changed(ChangeEvent event, Actor actor) {
                        if (((Button) actor).isChecked()) {
                            setSelected((Button) actor);
                        }
                    }
                });
            }
        }

        // Round 137: an extra hand slot is only on the doll while a gauntlet grants it.
        // ROUND 153 BUG FIX (user playtest: "My ability slot 2 seems missing"). That check was
        // `slot.getKey().endsWith("2")`, which was written for the gauntlets' Left2/Right2 and also
        // matched EQUIPMENT_ABILITY2 - so the Ability2 slot has been invisible for every player
        // since round 137, with whatever was equipped in it stuck there and unreachable. Only two
        // slot names are ever granted (Dextral -> Left2, Sinistral -> Right2) and 22 items use
        // Ability2, so the test is against those two names now rather than a name shape.
        java.util.Set<String> grantedSlots = Current.player().grantedEquipmentSlots();
        for (Map.Entry<String, Button> slot : equipmentSlots.entrySet()) {
            Button slotButton = slot.getValue();
            if ("Left2".equals(slot.getKey()) || "Right2".equals(slot.getKey()))
                slotButton.setVisible(grantedSlots.contains(slot.getKey()));
            // Remove the previous item image and border by name (order-independent)
            Actor oldItem = slotButton.findActor(SLOT_ITEM_NAME);
            if (oldItem != null) oldItem.remove();
            removeSlotBorder(slotButton);

            Long id = Current.player().itemInSlot(slot.getKey());
            if (id != null) {
                ItemData item = Current.player().getEquippedItem(id);
                if (item != null) {
                    Image img = Controls.itemIcon(item.sprite()); // round 506: the sprite's size (32-px icons)
                    img.setName(SLOT_ITEM_NAME);
                    img.setX((slotButton.getWidth() - img.getWidth()) / 2);
                    img.setY((slotButton.getHeight() - img.getHeight()) / 2);
                    slotButton.addActor(img);
                }
            }
            // Re-add border on top if this slot is currently selected
            if (slot.getKey().equals(selectedSlot)) {
                addSlotBorder(slotButton);
            }
        }
        // Make sure repair is clickable
        repairButton.setZIndex(ui.getChildren().size);
        refreshSetsButton(); // round 637: an equip or unequip can show or hide it
    }

    /** Rounds 631 + 637 + 686: the Sets key shows once the player owns a piece of some set, worn or not. */
    private void refreshSetsButton() {
        if (setsButton != null)
            setsButton.setVisible(SetsScene.available() && forge.adventure.util.ItemSets.ownsAnySet(Current.player()));
    }

    @Override
    public void enter() {
        // TFR round 1000: hover tips - here, not in the constructor: the scene is built before the plane's config loads
        forge.adventure.util.TfrScreenTips.inventory(this, treasureMapsButton, setsButton);
        selectedSlot = null;
        for (Button slot : equipmentSlots.values()) {
            removeSlotBorder(slot);
            slot.setChecked(false);
        }
        clearItemDescription();
        updateInventory();
        if (treasureMapsButton != null) // round 478
            treasureMapsButton.setVisible(TreasureHunt.anyPieces(Current.world()));
        refreshSetsButton();
        // the text was moved into a pane made in code, so the pane takes any move a UI Scaling change gives the text
        float textX = itemDescription.getX();
        float textY = itemDescription.getY();
        super.enter();
        itemDescriptionPane.moveBy(itemDescription.getX() - textX, itemDescription.getY() - textY);
        itemDescription.setPosition(textX, textY);
    }

    public Button createInventorySlot() {
        return new ImageButton(Controls.getSkin(), "item_frame");
    }
}
