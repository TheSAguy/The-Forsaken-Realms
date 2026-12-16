package forge.adventure.scene;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.controllers.Controller;
import com.badlogic.gdx.controllers.Controllers;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.Touchable;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.scenes.scene2d.utils.Drawable;
import com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.character.ShopActor;
import forge.adventure.stage.MapStage;
import forge.adventure.util.MapDialog;
import forge.haptic.HapticEngine;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.adventure.data.RewardData;
import forge.adventure.data.ShopData;
import forge.adventure.data.WorldData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.stage.GameHUD;
import forge.adventure.util.*;
import forge.adventure.world.WorldSave;
import forge.assets.ImageCache;
import forge.card.CardDb;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.util.ItemPool;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Displays the rewards of a fight or a treasure
 */
public class RewardScene extends UIScene {
    private TextraButton doneButton, detailButton, restockButton, destroyButton, guardsButton, upgradeButton, rerollButton, shopTypeRerollButton, buyBlueprintButton, storageButton;
    private TextraLabel playerGold, playerShards;
    private Actor goldSpot;
    private TypingLabel headerLabel;
    private Vector2 headerLabelOrigPos;
    private boolean autoSell;
    private boolean exclusionNoticePending;

    private ShopActor shopActor;
    private static RewardScene object;

    private PointOfInterestChanges changes;

    public static RewardScene instance() {
        if (object == null)
            object = new RewardScene();
        return object;
    }

    public enum Type {
        Shop,
        Loot,
        QuestReward,
        RewardChoice,
        EventReward,
        Lost
    }

    Type type;
    Array<Actor> generated = new Array<>(32);
    private final List<RewardActor> rewardList = new ArrayList<>(32);
    static public final float CARD_WIDTH = 550f;
    static public final float CARD_HEIGHT = 400f;
    static public final float CARD_WIDTH_TO_HEIGHT = CARD_WIDTH / CARD_HEIGHT;
    ItemPool<PaperCard> collectionPool = null;
    private int remainingSelections = 0;
    // Priced RewardChoice (2026-08-25, Chest's Thief Merchant event - user spec: "not free... at
    // 0.75x their normal value"). 0 keeps the original free behavior every other RewardChoice
    // caller (MapDialog's quest-authored grantRewardsChoice) relies on - explicit per-call so
    // nothing can silently inherit a stale multiplier from RewardScene's singleton state.
    private float selectionPriceMultiplier = 0f;
    public Image marketBackgroundImg = null;
    private Actor cachedCardsContainerActor = null;
    private Drawable origDrawable = null;
    // Below this card height the grid stops shrinking and scrolls instead, so screens of up to about 24 cards keep their layout.
    private static final float MIN_CARD_HEIGHT = 60f;
    // Room under a scrolling grid for the more-cards arrow, which is 6 units tall at the top of its bob, with 10 clear above and 6 below.
    private static final float CHEVRON_SPACE = 22f;
    private final Group cardGroup = new Group();
    private final ScrollPane cardScroller = new ScrollPane(cardGroup);
    private final MoreArrow cardArrow = new MoreArrow(cardScroller);
    private final TypingLabel deckSlotLabel;
    private final Array<Deck> pendingDecks = new Array<>();
    private ShopActor deckShop;
    private String deckSlotMessage;

    private RewardScene() {
        super(Forge.isLandscapeMode() ? "ui/items.json" : "ui/items_portrait.json");

        goldSpot = ui.findActor("playerGold"); // round 402: where the gold readout is drawn - see layoutPortraitModButtons()
        playerGold = Controls.newAccountingLabel(ui.findActor("playerGold"), false);
        playerShards = Controls.newAccountingLabel(ui.findActor("playerShards"), true);
        headerLabel = ui.findActor("shopName");
        headerLabelOrigPos = new Vector2(headerLabel.getX(), headerLabel.getY());
        if (ui.findActor("market_background") instanceof Image image)
            this.marketBackgroundImg = image;
        this.cachedCardsContainerActor = ui.findActor("cards");
        ui.onButtonPress("done", this::done);
        ui.onButtonPress("detail", this::toggleToolTip);
        ui.onButtonPress("restock", this::restockShop);
        detailButton = ui.findActor("detail");
        detailButton.setVisible(false);
        doneButton = ui.findActor("done");
        restockButton = ui.findActor("restock");
        // Destroy Building lives ON the shop page (mod feature, user revision 2026-08-09 - see
        // ShopActor.isDestroyable() for which shops qualify) - built programmatically rather than
        // added to the shared ui/items.json, which every plane's shops load. Positioned above the
        // done/checkmark button.
        destroyButton = Controls.newTextButton("Destroy Building", this::promptDestroyShop);
        placeModButton(destroyButton, 1);
        destroyButton.setVisible(false);
        ui.addActor(destroyButton);
        // Manage Guards (mod feature, user spec 2026-08-11, MOD_SCOPE.md #22) - Armory-only, Level
        // 2 only. Same programmatic-button pattern as Destroy Building above, positioned one row
        // higher so both can be visible at once (an Armory that's both Level 2 and destroyable).
        guardsButton = Controls.newTextButton("Manage Guards", this::promptManageGuards);
        placeModButton(guardsButton, 2);
        guardsButton.setVisible(false);
        ui.addActor(guardsButton);
        // Upgrade to Level 2 (mod feature, user spec 2026-08-11, Task #8/#13) - Armory-only,
        // Level 1 only (mutually exclusive with Manage Guards, same row/position - a shop is never
        // both at once). 2026-08-12 cost table: 300 stone.
        upgradeButton = Controls.newTextButton("[%80]Upgrade Armory (" + EconomyBuildings.costLabel(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0) + ")", this::promptUpgradeArmory);
        placeModButton(upgradeButton, 2);
        upgradeButton.setVisible(false);
        ui.addActor(upgradeButton);
        // Re-roll Inventory (mod feature, user spec 2026-08-11, round 7) - Armory-only, any level
        // (unlike guardsButton/upgradeButton, this isn't level-gated - even a Level 1 Armory has a
        // noRestock inventory that can be re-rolled). Own row, 3 above doneButton, since it can be
        // visible at the same time as EITHER guardsButton or upgradeButton (whichever the level
        // allows) - never with both at once, so 3 rows total is enough, no dynamic stacking needed.
        rerollButton = Controls.newTextButton("[%80]Re-roll Inventory (" + EconomyBuildings.scaledCost(EconomyBuildings.ARMORY_REROLL_SHARD_COST) + " [+Shards])", this::promptRerollArmory);
        placeModButton(rerollButton, 3);
        rerollButton.setVisible(false);
        ui.addActor(rerollButton);
        // Shop Type Re-Roll (mod feature, user spec 2026-08-11, round 8) - ordinary card shops
        // only. Reuses guardsButton/upgradeButton's row position: those are Armory-only, this is
        // Armory-exclusive (a shop resolves to exactly one ShopData at a time), so they never
        // need to show at the same time.
        // Renamed from "Re-roll Shop Type" and re-costed 2026-08-30 (user spec): it no longer
        // rolls a random type for a flat shard fee - it opens the same tier/category chooser the
        // rebuild menu uses, and you pay the chosen shop's tier price minus 50% of the current
        // shop's gold. The old flat SHOP_TYPE_REROLL_SHARD_COST no longer applies, so the button
        // carries no price label: the price depends on what you pick.
        shopTypeRerollButton = Controls.newTextButton("[%80]Re-assign Shop Type", this::promptRerollShopType);
        placeModButton(shopTypeRerollButton, 2);
        shopTypeRerollButton.setVisible(false);
        ui.addActor(shopTypeRerollButton);
        // Buy Blueprint (user spec 2026-08-30): learn the type of the shop you are STANDING IN.
        // Deliberately not a menu of unknown types - buying the shop in front of you makes AI-town
        // exploration the acquisition loop, is self-documenting, and cannot be farmed from one
        // spot.
        //
        // ROW 3, not row 4 (2026-08-31 fix). User report: "There was no Buy Blue-print button on
        // any of the AI shops, Neutral or 5 colors" - the button was being made visible correctly
        // all along, it was just positioned off the top of the screen. The layout is 480x270 and
        // doneButton sits at stage y=120 with height 30, so the rows land at y=160/200/240/280 -
        // and row 4's 280 is past the 270-unit ceiling entirely, minus its own height on top of
        // that. Row 3 (y=240) is the highest row that actually fits.
        //
        // Sharing row 3 with rerollButton is safe: that one is Armory-only (armoryFeatures) and
        // this one is explicitly !isArmory, so a shop resolves to at most one of them - the same
        // mutual exclusion guardsButton/upgradeButton/shopTypeRerollButton already rely on for
        // row 2.
        buyBlueprintButton = Controls.newTextButton("[%80]Buy Blueprint", this::promptBuyBlueprint);
        placeModButton(buyBlueprintButton, 3);
        buyBlueprintButton.setVisible(false);
        ui.addActor(buyBlueprintButton);
        // Armory storage (round 163, MOD_SCOPE #118, user: "add a storage to the armory"). One row
        // BELOW Done: rows 1-3 above it are taken (Destroy / Guards-or-Upgrade / Re-roll) and row 4
        // is off the top of the 270px stage, while the Armory never shows Restock (it is a noRestock
        // shop), so the spot under Done is free. Same size as the other programmatic buttons.
        storageButton = Controls.newTextButton("[%80]Storage", this::promptArmoryStorage);
        placeModButton(storageButton, 0);
        storageButton.setVisible(false);
        ui.addActor(storageButton);
        origDrawable = getBGDrawable(); // round 385 (09.30 merge): upstream keeps the page background for enter()
        // upstream #12922/#12879 (round 1049 merge): the card grid scrolls inside cardScroller; deck rewards
        cardGroup.setTouchable(Touchable.childrenOnly);
        cardScroller.setScrollingDisabled(true, false);
        cardScroller.setOverscroll(false, false);
        stage.addActor(cardScroller);
        stage.addActor(cardArrow);
        deckSlotLabel = Controls.newTypingLabel("");
        deckSlotLabel.setWrap(true);
        deckSlotLabel.setAlignment(Align.center);
        deckSlotLabel.setVisible(false);
        stage.addActor(deckSlotLabel);
        // TFR round 999: hover tips on the shop's buttons (TfrPlaceTips; tips.json)
        forge.adventure.util.TfrPlaceTips.shop(this, restockButton, rerollButton, buyBlueprintButton, shopTypeRerollButton,
                upgradeButton, guardsButton, storageButton, destroyButton, this::restockPriceNow,
                () -> EconomyBuildings.scaledCost(EconomyBuildings.ARMORY_REROLL_SHARD_COST));
    }

    /**
     * Buys the blueprint for the shop type the player is currently standing in (user spec
     * 2026-08-30). Priced in SHARDS by the shop's own tier - 20 common / 40 uncommon / 100 rare.
     * Shown at ANY shop whose type the player does not yet know, player-owned or AI: the point is
     * that crawling rival towns is how you find new types. Hidden entirely once known, so a shop
     * you have already learned looks exactly as it did before this feature.
     */
    private void promptBuyBlueprint() {
        if (shopActor == null || shopActor.getShopData() == null)
            return;
        final String shopName = shopActor.getShopData().name;
        if (EconomyBuildings.isShopTypeUnlocked(shopName)
                || EconomyBuildings.isBasicLandShop(shopActor.getShopData()))
            return; // already known, or a Cartographer - button should not have been visible
        final String tier = EconomyBuildings.shopTierOf(shopActor.getMapStage(), shopActor.getObjectId(), shopName);
        // Re-checked here, not just on the button: this framework's setDisabled() does NOT detach
        // click handlers (the negative-gold lesson, round 44 and twice since), so a greyed button
        // is still clickable and a gamepad can still focus it.
        final String block = EconomyBuildings.blueprintStandingBlock(tier);
        if (block != null) {
            showDialog(createGenericDialog("", block,
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
            return;
        }
        final int cost = EconomyBuildings.blueprintShardCostHere(tier);
        if (AdventurePlayer.current().getShards() < cost) {
            showDialog(createGenericDialog("", "A blueprint for " + EconomyBuildings.shopDisplayName(shopName)
                            + " costs " + cost + " [+Shards] - you have " + AdventurePlayer.current().getShards()
                            + " [+Shards].", // round 934 (P3-56): the amount's icon
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
            return;
        }
        showDialog(createGenericDialog("", "Buy the blueprint for "
                        + EconomyBuildings.shopDisplayName(shopName) + " for " + cost
                        + " [+Shards]?\nYou will be able to build this shop type in your own towns.",
                Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"), () -> {
                    removeDialog();
                    // Re-check inside the handler: this framework's setDisabled() does not detach
                    // click handlers (the negative-gold lesson), and shards can change between
                    // the dialog opening and the confirm.
                    if (AdventurePlayer.current().getShards() < cost
                            || EconomyBuildings.isShopTypeUnlocked(shopName)
                            || EconomyBuildings.blueprintStandingBlock(tier) != null)
                        return;
                    AdventurePlayer.current().takeShards(cost);
                    AdventurePlayer.current().unlockShopType(shopName, "blueprint bought at " + shopName
                            + " for " + cost + " shards (tier=" + tier + ")");
                    HapticEngine.vibrate(FPref.UI_VIBRATE_ON_SHOP_ACTION, 5);
                    SoundSystem.instance.play(SoundEffectType.Shuffle, false);
                    showBlueprintOwned(); // round 416: known now - the button says so instead of vanishing
                }, this::removeDialog));
    }

    /**
     * Round 416 (the user, at a shop whose type they knew: "Can we add a notice, where the buy shop button would be,
     * letting the player know they already own a blue-print"). The Buy Blueprint spot reads "Blueprint Owned", greyed and
     * disabled - promptBuyBlueprint() already returns at once for a known type, so a click (setDisabled() does not detach
     * the handler) does nothing.
     */
    private void showBlueprintOwned() {
        buyBlueprintButton.setText("[%80][GRAY]Blueprint Owned");
        buyBlueprintButton.setDisabled(true);
        buyBlueprintButton.setVisible(true);
    }

    /** Opens the tier/category chooser for an already-built card shop (2026-08-30 user spec,
     *  replacing the old flat random re-roll for 50 shards). The shop screen closes first:
     *  changing type replaces this shop's identity AND its whole inventory, so the page behind
     *  the dialog would be stale, and the chooser is a MapStage dialog rather than a RewardScene
     *  one. Price, the 50%-of-old-shop gold credit, the Capitol gate on Rare tiers and per-entry
     *  affordability all live inside the chooser itself - this method just routes to it. */
    private void promptRerollShopType() {
        if (shopActor == null || changes == null)
            return;
        // Defense-in-depth (2026-08-13, AI-town gate) - the button itself is already hidden at
        // AI towns via shopTypeRerollButton's own playerOwnedTown check in loadRewards(), this
        // guards against any other path (e.g. controller/gamepad focus) still invoking it.
        if (!TownRestoration.isCurrentTownPlayerOwned(changes))
            return;
        MapStage stage = shopActor.getMapStage();
        int objectId = shopActor.getObjectId();
        if (!stage.isShopTypeRerollable(objectId))
            return;
        String currentName = shopActor.getShopData() == null ? null : shopActor.getShopData().name;
        MapDialog dialog = EconomyBuildings.buildReassignShopTypeDialog(stage, objectId, currentName);
        if (dialog == null)
            return; // nothing this shop could become - no dialog shown, nothing charged
        Forge.switchToLast();
        if (dialog.activate())
            stage.showDialog();
    }

    private void promptManageGuards() {
        if (shopActor == null || changes == null)
            return;
        // Defense-in-depth (2026-08-13, AI-town gate) - guardsButton is already hidden at AI
        // towns (only reachable via armoryFeatures' playerOwnedTown check), this guards against
        // any other path still invoking it.
        if (!TownRestoration.isCurrentTownPlayerOwned(changes))
            return;
        forge.adventure.pointofintrest.PointOfInterest rootPoint = TileMapScene.instance().rootPoint;
        String poiName = rootPoint == null ? null : rootPoint.getData().name;
        EconomyBuildings.openManageGuardsDialog(this, changes, poiName, shopActor.getObjectId());
    }

    /**
     * Round 164 (Android pass): ONE placement rule for the seven programmatic shop-page buttons
     * (Destroy / Manage Guards / Upgrade / Re-roll / Re-assign / Blueprint / Storage), which used to
     * repeat the same landscape formula inline - and that formula was never right in portrait:
     * <ul>
     * <li>LANDSCAPE (480x270, Done is 48x30 at the right edge): 2.2x Done wide, right-aligned to it,
     *     rows stacked 40px apart ABOVE Done (row 1 = Destroy, 2 = Guards or Upgrade or Re-assign,
     *     3 = Re-roll or Blueprint); row 4 would be off the top, so Storage (row 0) sits just BELOW
     *     Done, where the Armory never shows Restock.</li>
     * <li>PORTRAIT (270x480, Done is 128x32 bottom-right): 2.2x Done is 281px - wider than the whole
     *     stage - so the buttons ran off the left edge and row 1 sat on top of the gold readout, and
     *     Storage's "below Done" put it off the bottom of the screen. They now take Done's own width
     *     and column (x 140-268), stacked upward from just above the Detail button, 8px apart, with
     *     Storage as row 4; the card grid keeps its left half and scrolls under them, exactly as it
     *     scrolls under the right-edge stack in landscape.</li>
     * </ul>
     */
    private void placeModButton(TextraButton button, int row) {
        float height = doneButton.getHeight() * 0.8f;
        if (Forge.isLandscapeMode()) {
            button.setSize(doneButton.getWidth() * 2.2f, height);
            float y = row == 0 ? doneButton.getY() - height - 6f
                    : doneButton.getY() + doneButton.getHeight() * row + 10f * row;
            button.setPosition(doneButton.getX() + doneButton.getWidth() - button.getWidth(), y);
            return;
        }
        button.setSize(doneButton.getWidth(), height);
        float base = detailButton.getY() + detailButton.getHeight() + 8f;
        int slot = row == 0 ? 4 : row; // Storage takes the fourth row in portrait; there is room above
        button.setPosition(doneButton.getX() + doneButton.getWidth() - button.getWidth(), base + (slot - 1) * (height + 8f));
    }

    /**
     * Round 285: in PORTRAIT, the mod buttons become a block at the BOTTOM instead of a column
     * stacked up the right-hand side.
     * <p>
     * User, testing 1.13 on the emulator: *"Armory still a little funky. The buttons are now just on
     * top of the equipment, can we possibly put those at the bottom, like arena for Android?"* They
     * were right about the cause as well as the cure - `placeModButton()`'s portrait branch anchors
     * to `detailButton` and stacks UPWARD, which on a 270x480 stage lands the buttons at y=138..264,
     * squarely over the middle of the card grid.
     * <p>
     * The shape is `ArenaScene`'s bottom row (round 263): a block sitting just above the Done button,
     * spanning the content width, wrapping rather than overflowing. Two per row, and an odd LAST
     * button takes the full width instead of leaving a hole beside it - at most four are ever visible
     * together (an Armory shows Storage + Re-roll + Guards-or-Upgrade + Destroy; a card shop shows
     * Destroy + Re-assign Type + Blueprint), so two rows always suffice.
     * <p>
     * Two things this deliberately does NOT do. It does not touch `ui/items_portrait.json`: that file
     * is shared by every plane, and Shandalar's shops - which show none of these buttons - would lose
     * grid height for nothing. And it does not run in landscape, where the existing right-hand column
     * has room and is what the desktop build has always looked like.
     *
     * @return the height the card grid must give up, or 0 when there is no block to make room for.
     *         Applied by the caller BEFORE the card-fitting loop, which then re-optimises the card
     *         size for the smaller area on its own - the cards scale, they are not clipped.
     */
    private float layoutPortraitModButtons() {
        if (Forge.isLandscapeMode())
            return 0f;
        // Reading order of the block, most-used first.
        TextraButton[] order = {storageButton, rerollButton, guardsButton, upgradeButton,
                shopTypeRerollButton, buyBlueprintButton, destroyButton};
        Array<TextraButton> shown = new Array<>();
        for (TextraButton b : order) {
            if (b != null && b.isVisible())
                shown.add(b);
        }
        if (shown.isEmpty())
            return 0f;
        Actor cards = ui.findActor("cards");
        if (cards == null)
            return 0f;
        float height = doneButton.getHeight() * 0.8f;
        float gap = 6f;
        // The content column, taken from the grid itself so the block lines up with the cards
        // rather than with a second guess at the margin.
        float margin = cards.getX();
        float usable = cards.getWidth();
        float half = (usable - gap) / 2f;
        int rows = (shown.size + 1) / 2;
        // Clear of whichever bottom furniture reaches highest: playerGold sits above playerShards on
        // the left, doneButton on the right, and they are not the same height off the floor.
        // Round 402 (a player on Discord, Android: "can the blueprint button be moved? So you can reroll without
        // buying it"): and the Refresh button, which sits right above Done on a card shop - the Armory never shows it,
        // so this block was only ever checked there, and on an AI town's card shop Buy Blueprint lay over Refresh.
        // Round 402 (found re-checking every Android shop page after that report): the gold readout is measured at the
        // layout's placeholder. playerGold is an AccountingLabel - it hides the placeholder and draws a stand-in at its
        // spot, but the AccountingLabel actor itself has no bounds, so this check had been measuring y 0: an Armory's
        // full-width Manage Guards button lay over the player's gold.
        Actor gold = goldSpot != null ? goldSpot : playerGold;
        float bottom = Math.max(gold.getY() + gold.getHeight(),
                doneButton.getY() + doneButton.getHeight());
        if (restockButton != null && restockButton.isVisible())
            bottom = Math.max(bottom, restockButton.getY() + restockButton.getHeight());
        bottom += 4f;
        System.out.println("[TFR-ShopLayout] portrait: " + shown.size + " shop button(s) laid out from y=" + bottom
                + (restockButton != null && restockButton.isVisible() ? " (clear of Refresh)" : ""));
        for (int i = 0; i < shown.size; i++) {
            TextraButton b = shown.get(i);
            int row = i / 2; // 0 is the UPPER row - the block is laid out from the bottom up
            boolean alone = i == shown.size - 1 && shown.size % 2 == 1;
            b.setSize(alone ? usable : half, height);
            b.setPosition(alone ? margin : margin + (i % 2) * (half + gap),
                    bottom + (rows - 1 - row) * (height + gap));
            b.layout();
        }
        float reserve = bottom + rows * height + (rows - 1) * gap + 4f - cards.getY();
        // Never starve the grid: on any stage where the block would eat most of it, leave the
        // layout alone rather than produce something worse than the overlap.
        return cards.getHeight() - reserve > 120f ? Math.max(0f, reserve) : 0f;
    }

    /** Round 163 (MOD_SCOPE #118): the Armory storage dialog. */
    private void promptArmoryStorage() {
        if (shopActor == null || changes == null)
            return;
        if (!TownRestoration.isCurrentTownPlayerOwned(changes))
            return;
        // Round 168: a real screen shaped like the inventory (user mock-up), not the round-163 dialogs.
        ArmoryScene.instance().open(null);
    }

    private void refreshStorageButton() {
        storageButton.setText("[%80]Storage (" + ArmoryStorage.items().size() + ")");
    }

    private void promptUpgradeArmory() {
        if (shopActor == null || changes == null)
            return;
        // Defense-in-depth (2026-08-13, AI-town gate: "only the player can build/upgrade stuff")
        // - upgradeButton is already hidden at AI towns (only reachable via armoryFeatures'
        // playerOwnedTown check), this guards against any other path still invoking it. This is
        // the exact button that was live and exploitable at the 5 AI capitals before today.
        if (!TownRestoration.isCurrentTownPlayerOwned(changes))
            return;
        // 2026-08-12 cost table: Armory upgrade is 300 stone.
        if (!EconomyBuildings.canAffordCost(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0))
            return;
        showDialog(createGenericDialog("", "Upgrade this Armory to Level 2 for "
                        + EconomyBuildings.costLabel(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0)
                        + "?\nUnlocks the ability to hire guards to defend this town.",
                Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"), () -> {
                    removeDialog();
                    // Resolve the L2-suffixed ShopData BEFORE charging anything (2026-08-13 fix,
                    // adversarial review finding: some armory-family shops - the 5 AI-capital
                    // colored Equipment/Items pairs, e.g. RedEquipment/RedItems - have no *L2
                    // shops.json sibling at all, a pre-existing data gap MapStage.loadMap()'s own
                    // L1->L2 redirect shares. Charging first and only conditionally refreshing
                    // would burn the player's stone AND set buildingLevel=2 with no visible
                    // effect, permanently - even leaving and re-entering doesn't self-heal it,
                    // since that redirect has the identical gap. No-charge-no-change on failure,
                    // same pattern promptRerollShopType() above already uses for "nothing this
                    // could become."
                    String l2Name = shopActor.getShopData().name + "L2";
                    ShopData l2Data = null;
                    for (ShopData candidate : new Array.ArrayIterator<>(WorldData.getShopList())) {
                        if (l2Name.equals(candidate.name)) {
                            l2Data = candidate;
                            break;
                        }
                    }
                    if (l2Data == null) {
                        GameHUD.getInstance().addNotification(
                                "[RED]This Armory has no Level 2 stock configured yet - upgrade unavailable.", true);
                        return;
                    }
                    EconomyBuildings.payCost(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0);
                    changes.setBuildingLevel(shopActor.getObjectId(), 2);
                    guardsButton.setVisible(true);
                    upgradeButton.setVisible(false);
                    // Refresh the ALREADY-OPEN screen to the L2 item pool immediately (2026-08-13
                    // fix - user report: upgrading flipped the buttons but the item grid stayed at
                    // 6 items until leaving and re-entering the town, since MapStage.loadMap()'s own
                    // L1->L2 shop-name redirect only runs on a full map rebuild, never on this
                    // dialog's own confirm). Mirrors promptRerollShopType()/promptRerollArmory()
                    // above - swap the already-resolved L2 ShopData onto the actor, regenerate
                    // rewards with the shop's own weekly-refreshing seed (Armory is noRestock -
                    // same seed selection MapStage.loadMap() itself uses), and redraw.
                    shopActor.setShopData(l2Data);
                    clearGenerated();
                    Array<Reward> ret = new Array<>();
                    long shopSeed = changes.getWeeklyShopSeed(shopActor.getObjectId(),
                            WorldSave.getCurrentSave().getWorld().getCurrentDay());
                    WorldSave.getCurrentSave().getWorld().getRandom().setSeed(shopSeed);
                    ret.addAll(RewardData.generateShopStock(EditionProgression.restrictShopRewardsForCurrentTown( // round 1129
                            new Array.ArrayIterator<>(l2Data.rewards), changes, l2Data.name, "armory-upgrade"), l2Data.name));
                    EconomyBuildings.injectGuaranteedTorchIfOwed(ret, l2Data, changes);
                    shopActor.setRewardData(ret);
                    loadRewards(ret, RewardScene.Type.Shop, shopActor);
                }, this::removeDialog));
    }

    /** Re-roll Inventory (2026-08-11, round 7; briefly an escalating-cost redesign on 2026-08-14,
     *  reverted 2026-08-15 back to a flat cost + hard once-per-7-days cooldown - see the cooldown
     *  check's own comment below) - deliberately does NOT go through shopActor.canRestock()/
     *  getRestockPrice() (the ordinary paid-restock path Armory is blocked from as a noRestock
     *  shop); PointOfInterestChanges.canManuallyRerollShop()/manuallyRerollShop() gate this
     *  instead, independent of the automatic weekly refresh. Rebuilds the displayed inventory the
     *  same way restockShop() does once the reroll is paid for. */
    private void promptRerollArmory() {
        if (shopActor == null || changes == null)
            return;
        // Defense-in-depth (2026-08-13, AI-town gate) - rerollButton is already hidden at AI
        // towns (only reachable via armoryFeatures' playerOwnedTown check). This was the one
        // action confirmed LIVE and fully functional (not merely visible) at the 5 AI capitals
        // before today - no level gate, no other restriction stopped it from actually working.
        if (!TownRestoration.isCurrentTownPlayerOwned(changes))
            return;
        int day = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        // Flat cost, hard once-per-7-days cooldown (2026-08-15 user correction, reverting the
        // 2026-08-14 escalating-surcharge/no-cooldown redesign back to the original #33 spec -
        // "The Armory can only have it's inventory re-set once a week... Back to what it was
        // before"). See PointOfInterestChanges.canManuallyRerollShop().
        if (!changes.canManuallyRerollShop(shopActor.getObjectId(), day))
            return;
        int cost = EconomyBuildings.scaledCost(EconomyBuildings.ARMORY_REROLL_SHARD_COST);
        if (AdventurePlayer.current().getShards() < cost)
            return;
        showDialog(createGenericDialog("", "Re-roll this Armory's inventory for [+Shards] " + cost // TFR round 992: icon first
                        + "?\nSeparate from the automatic weekly refresh.",
                Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"), () -> {
                    removeDialog();
                    AdventurePlayer.current().takeShards(cost);
                    changes.manuallyRerollShop(shopActor.getObjectId(), day);

                    HapticEngine.vibrate(FPref.UI_VIBRATE_ON_SHOP_ACTION, 5);
                    SoundSystem.instance.play(SoundEffectType.Shuffle, false);

                    clearGenerated();
                    ShopData data = shopActor.getShopData();
                    Array<Reward> ret = new Array<>();
                    long shopSeed = changes.getShopSeed(shopActor.getObjectId());
                    WorldSave.getCurrentSave().getWorld().getRandom().setSeed(shopSeed);
                    ret.addAll(RewardData.generateShopStock(EditionProgression.restrictShopRewardsForCurrentTown( // round 1129
                            new Array.ArrayIterator<>(data.rewards), changes, data.name, "armory-reroll"), data.name));
                    EconomyBuildings.injectGuaranteedTorchIfOwed(ret, data, changes);
                    shopActor.setRewardData(ret);
                    loadRewards(ret, RewardScene.Type.Shop, shopActor);
                    refreshRerollButton();
                }, this::removeDialog));
    }

    /** Refreshes rerollButton's text and disabled state - flat cost, gated on BOTH affordability
     *  AND the once-per-7-days cooldown (2026-08-15, reverted back from the brief 2026-08-14
     *  escalating-surcharge/no-cooldown redesign) - called after load and after a successful
     *  reroll. */
    private void refreshRerollButton() {
        if (shopActor == null || changes == null || !rerollButton.isVisible())
            return;
        int day = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        int cost = EconomyBuildings.scaledCost(EconomyBuildings.ARMORY_REROLL_SHARD_COST);
        boolean canAfford = AdventurePlayer.current().getShards() >= cost;
        boolean offCooldown = changes.canManuallyRerollShop(shopActor.getObjectId(), day);
        // TFR round 992: while it waits, the button says when it comes back ("in 3 days"); the price icon first.
        int daysLeft = changes.manualRerollDaysLeft(shopActor.getObjectId(), day);
        rerollButton.setText(forge.adventure.util.TfrLabels.armoryReroll(cost, daysLeft));
        rerollButton.setDisabled(!canAfford || !offCooldown);
    }

    private void promptDestroyShop() {
        if (shopActor == null || !shopActor.isDestroyable())
            return;
        showDialog(createGenericDialog("", "Destroy this building?\nYou will not get any resources back.",
                Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"), () -> {
                    removeDialog();
                    EconomyBuildings.destroyShopFromRewardScene(shopActor);
                    done(true);
                }, this::removeDialog));
    }

    // Armory shops (Capitol's ArmoryCommon/Uncommon/Rare/Mythic tiers, and the 5 AI capitals'
    // *Equipment/*Items shops) and the Capitol's 6 fixed land shops both restock via a weekly
    // reseed instead of the ordinary paid restock button (user request 2026-08-11: "add a note on
    // the Armory screen informing the player it will restock/new inventory weekly" - extended the
    // same day to land shops, which share the identical noRestock mechanism). Appended straight
    // into the shop header's gradient text rather than a new label, since that's the only
    // shop-name display RewardScene already has.
    private String armoryRestockNote() {
        if (shopActor == null)
            return "";
        // Keys off the actor's own weekly-refresh flag (2026-08-15, set by MapStage from the
        // tmx's noRestock property) - the earlier !canRestock() inference broke once the widened
        // ordinary card shops got their restock button back while KEEPING the weekly auto-reseed
        // (both facts true at once), and the original name-pattern check (isArmoryShop()||
        // isLandShop()) never covered the widened shops at all.
        if (!shopActor.isWeeklyRefresh())
            return "";
        return "\n[%50]Inventory will refresh weekly"; // user's exact wording, 2026-08-11
    }

    @Override
    public void connected(Controller controller) {
        super.connected(controller);
        updateDetailButton();
    }

    @Override
    public void disconnected(Controller controller) {
        super.disconnected(controller);
        updateDetailButton();
    }

    private void updateDetailButton() {
        detailButton.setVisible(Controllers.getCurrent() != null);
        detailButton.layout();
    }

    private void toggleToolTip() {
        Selectable selectable = getSelected();
        if (selectable == null)
            return;
        RewardActor actor;
        if (selectable.actor instanceof BuyButton buyButton) {
            actor = buyButton.rewardActor;
        } else if (selectable.actor instanceof RewardActor) {
            actor = (RewardActor) selectable.actor;
        } else {
            return;
        }
        if (!actor.isFlipped())
            performTouch(actor);

    }

    boolean doneClicked = false, shown = false;
    float flipCountDown = 1.0f;
    float exitCountDown = 0.0f; //Serves as additional check for when scene is exiting, so you can't double tap too fast.

    public void quitScene() {
        for (int i = 0; i < generated.size; i++) {
            Actor actor = generated.get(i);
            if (actor instanceof RewardActor rewardActor) {
                rewardActor.removeTooltip();
                actor.remove();
            }
        }
        //save RAM
        ImageCache.getInstance().unloadCardTextures(true);
        Forge.advFreezePlayerControls = false;
        if (this.collectionPool != null) {
            this.collectionPool.clear();
            this.collectionPool = null;
        }
        Forge.switchToLast();
    }

    /**
     * Round 582: the Armory's Collect Spoils. Closes this shop page as its Done does (back to the town), then opens the
     * cards as a booster opens (Type.EventReward). Loading the reveal into the open shop page instead would leave this
     * scene on the back stack, and closing the reveal would bring it back.
     */
    public void closeShopAndReveal(Array<Reward> rewards) {
        done(true);
        loadRewards(rewards, Type.EventReward, null);
        Forge.switchScene(this);
    }

    public void reactivateInputs() {
        Gdx.input.setInputProcessor(stage);
        doneButton.toFront();
    }

    public boolean done() {
        return done(false);
    }

    boolean done(boolean skipShowLoot) {
        GameHUD.getInstance().getTouchpad().setVisible(false);
        if (!skipShowLoot) {
            showLootOrDone();
            return true;
        }
        if (type != null) {
            switch (type) {
                case Shop:
                case QuestReward:
                case Loot:
                    break;
            }
        }
        shown = false;
        clearGenerated();
        quitOrRevealDeck();
        return true;
    }

    void clearGenerated() {
        for (int i = 0; i < generated.size; i++) {
            Actor actor = generated.get(i);
            if (!(actor instanceof RewardActor rewardActor)) {
                continue;
            }
            if (type == Type.Loot || type == Type.EventReward)
                claimReward(rewardActor.getReward());
            if (type == Type.QuestReward)
                claimReward(rewardActor.getReward()); // TODO Want to customize this soon to have selectable rewards which will be handled different here
            rewardActor.clearLabel();
            rewardActor.remove();
        }
        // Round 751: a research v2 game sells the auto-sell pile as this screen closes (a classic save: at the next shop).
        AdventurePlayer.current().sellAutoSellPile("reward screen");
    }

    /** The bobbing down-arrow from the item preview, shown while its pane has more below. */
    public static class MoreArrow extends Actor {
        private final ScrollPane pane;
        private float elapsed;

        public MoreArrow(ScrollPane pane) {
            this.pane = pane;
            setSize(7, 6);
        }

        @Override
        public void act(float delta) {
            elapsed += delta;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            if (pane.getScrollY() < pane.getMaxY() - 1)
                RewardActor.drawMoreArrow(batch, getX() + getWidth() / 2, getY(), 1, elapsed, parentAlpha, getColor());
        }
    }

    /** @return a style with a thin white scroll bar, for a scrolling list in a dialog */
    public static ScrollPane.ScrollPaneStyle thinScrollBarStyle() {
        return thinScrollBarStyle(Color.WHITE);
    }

    public static ScrollPane.ScrollPaneStyle thinScrollBarStyle(Color tint) {
        TextureRegionDrawable white = new TextureRegionDrawable(new TextureRegion(Forge.getAssets().getWhiteTexture()));
        ScrollPane.ScrollPaneStyle barStyle = new ScrollPane.ScrollPaneStyle();
        barStyle.vScroll = white.tint(new Color(tint.r, tint.g, tint.b, 0.15f));
        barStyle.vScroll.setMinWidth(2);
        barStyle.vScrollKnob = white.tint(new Color(tint.r, tint.g, tint.b, 0.7f));
        barStyle.vScrollKnob.setMinWidth(2);
        barStyle.vScrollKnob.setMinHeight(8);
        return barStyle;
    }

    private static boolean isDeckReward(Reward reward) {
        return reward.getDeck() != null && reward.getDeck().getTags().contains(Reward.DECK_TAG);
    }

    private void showDecklist(Deck deck) {
        List<DeckSection> sections = new ArrayList<>(List.of(DeckSection.values()));
        sections.remove(DeckSection.Commander);
        sections.add(0, DeckSection.Commander);
        StringBuilder list = new StringBuilder();
        for (DeckSection section : sections) {
            CardPool pool = deck.get(section);
            if (pool == null || pool.isEmpty())
                continue;
            list.append("[%?SHINY]").append(section.getLocalizedName()).append(" (").append(pool.countAll()).append(")[%]\n");
            List<Map.Entry<PaperCard, Integer>> entries = new ArrayList<>();
            pool.forEach(entries::add);
            entries.sort(Comparator.comparing(entry -> entry.getKey().getName()));
            for (Map.Entry<PaperCard, Integer> entry : entries)
                list.append(entry.getValue()).append(' ').append(entry.getKey().getName().replace("[", "[[")).append('\n');
            list.append('\n');
        }
        TextraLabel label = Controls.newTextraLabel(list.toString().stripTrailing());
        label.setWrap(true);
        ScrollPane pane = new ScrollPane(label, thinScrollBarStyle());
        pane.setScrollingDisabled(true, false);
        pane.setFadeScrollBars(false);
        Dialog dialog = createGenericDialog("", null, Forge.getLocalizer().getMessage("lblClose"), null, this::removeDialog, null);
        Table content = dialog.getContentTable();
        content.add(Controls.newTextraLabel("[%?SHINY]" + deck.getName().replace("[", "[[") + "[%]\n"
                + Forge.getLocalizer().getMessage("lblNCards", deck.getAllCardsInASinglePool(true, true).countAll()))).left().padTop(4).padBottom(4);
        content.row();
        content.add(pane).width(stage.getWidth() * (Forge.isLandscapeMode() ? 0.6f : 0.8f)).height(stage.getHeight() * 0.55f).padRight(4);
        content.row();
        content.add(new MoreArrow(pane)).padTop(4);
        showDialog(dialog);
    }

    private void claimReward(Reward reward) {
        if (isDeckReward(reward))
            pendingDecks.add(reward.getDeck());
        else
            AdventurePlayer.current().addReward(reward);
    }

    /** Reveals any decks claimed on this screen before leaving, then returns to the shop they were bought in. */
    private void quitOrRevealDeck() {
        if (pendingDecks.notEmpty()) {
            revealDeck(pendingDecks.removeIndex(0));
        } else if (deckShop != null) {
            ShopActor shop = deckShop;
            deckShop = null;
            loadRewards(shop.getRewardData(), Type.Shop, shop);
        } else {
            quitScene();
        }
    }

    private void revealDeck(Deck reward) {
        // The shop keeps the reward, and an unlimited shop sells it again, so the slot gets its own copy
        Deck deck = (Deck) reward.copyTo(reward.getName());
        deck.getTags().remove(Reward.DECK_TAG);
        int slot = AdventurePlayer.current().addDeckToEmptySlot(deck);
        // Textra reads square brackets as markup, and commander precon names carry set and year in brackets
        String name = deck.getName().replace("[", "[[");
        deckSlotMessage = slot >= 0
                ? Forge.getLocalizer().getMessage("lblDeckAddedToSlot", name, slot + 1)
                : Forge.getLocalizer().getMessage("lblDeckSlotsFull", name);
        loadRewards(deck, Type.EventReward, null, deck.getTags().contains("noSell"));
    }

    public List<RewardActor> getGeneratedRewards() {
        rewardList.clear();
        for (int i = 0; i < generated.size; i++) {
            Actor actor = generated.get(i);
            if (!(actor instanceof RewardActor rewardActor)) {
                continue;
            }
            if (!rewardActor.frontSideUp()) {
                continue;
            }
            rewardList.add(rewardActor);
        }
        return rewardList;
    }

    @Override
    public void act(float delta) {
        stage.act(delta);
        ImageCache.getInstance().allowSingleLoad();
        if (doneClicked) {
            if (type == Type.EventReward || type == Type.Loot || type == Type.QuestReward) {
                flipCountDown -= delta;
                exitCountDown += delta;
            }
            if (flipCountDown <= 0) {
                clearGenerated();
                quitScene();
            }
        }
    }

    private boolean pendingEmptyBoosterNote = false;

    @Override
    public void enter() {
        autoSell = false;
        updateDetailButton();
        if ((type == Type.Loot || type == Type.Lost) && Forge.lastPreview != null) {
            setUIBackground(getLastPreviewDrawable(new TextureRegion(Forge.lastPreview)));
        } else {
            setUIBackground(origDrawable);
        }
        super.enter();
        // Round 146: coming back from the roaming-guard Info screen, which is a real scene switch -
        // re-open the roster the player left rather than dropping them on the Armory page.
        if (forge.adventure.util.RoamingGuardUI.consumeReopenRoster(this))
            return;
        // Round 168: back from the Armory storage screen - the count on the button may have changed.
        if (storageButton != null && storageButton.isVisible())
            refreshStorageButton();
        if (pendingEmptyBoosterNote) {
            pendingEmptyBoosterNote = false;
            showDialog(createGenericDialog("", "No boosters available yet!\nResearch more expansions"
                    + " at the Research Lab to stock this shop.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
        }
        showExclusionNotice();
    }

    private void showExclusionNotice() {
        if (!exclusionNoticePending)
            return;
        exclusionNoticePending = false;
        showDialog(createGenericDialog(Forge.getLocalizer().getMessage("lblExcludedSets"),
                Forge.getLocalizer().getMessage("lblRewardsChangedByExclusions"), Forge.getLocalizer().getMessage("lblOK"),
                null, this::removeDialog, null, false, "", true));
    }

    private void showLootOrDone() {
        boolean exit = true;
        for (Actor actor : new Array.ArrayIterator<>(generated)) {
            if (!(actor instanceof RewardActor rewardActor)) {
                continue;
            }
            if (!rewardActor.isFlipped()) {
                exit = false;
                break;
            }
        }
        if (exit)
            done(true);
        else if ((type == Type.EventReward || type == Type.Loot || type == Type.QuestReward) && !shown) {
            shown = true;
            float delay = 0.09f;
            generated.shuffle();
            for (Actor actor : new Array.ArrayIterator<>(generated)) {
                if (!(actor instanceof RewardActor rewardActor)) {
                    continue;
                }
                if (!rewardActor.isFlipped()) {
                    Timer.schedule(new Timer.Task() {
                        @Override
                        public void run() {
                            rewardActor.flip();
                        }
                    }, delay);
                    delay += 0.12f;
                }
            }
        } else {
            done(true);
        }
    }

    /** Weekly-escalating surcharge added on top of a restock's flat rarity-tier price (2026-08-15
     *  user spec, moved here from the Card Shop Type/Armory reroll buttons - "the One below that,
     *  that re-rolls the cards available in the shop" is what should carry the +1/week cost, same
     *  schedule as Guard pay: day 7/14/21). 0 when changes is null (a shop with no persisted
     *  PointOfInterestChanges can't track a surcharge). */
    /** Round 106: Ring City shops restock at ringShopRestockMultiplier (3) x a normal shop's price, multiplied again by every restock this week. */
    private int restockPriceNow() {
        if (forge.adventure.util.TownSpecialties.marketRestockFree(changes))
            return 0; // round 760: a Market town's free restock of the week
        if (EconomyBuildings.isRingShop(shopActor.getShopData())) {
            float mult = Math.max(1f, forge.adventure.util.Config.instance().getTuningData().ringShopRestockMultiplier);
            double price = Math.max(2, shopActor.getRestockPrice()) * mult * Math.pow(mult, restockSurcharge());
            return (int) Math.min(Integer.MAX_VALUE / 2, Math.round(price));
        }
        return shopActor.getRestockPrice() + restockSurcharge();
    }
    private int restockSurcharge() {
        if (changes == null)
            return 0;
        int day = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        return changes.rerollSurcharge(shopActor.getObjectId(), day);
    }

    void updateRestockButton() {
        if (!shopActor.canRestock())
            return;
        int price = restockPriceNow();
        restockButton.setText("[+Refresh][+shards]" + price);
        restockButton.setDisabled(WorldSave.getCurrentSave().getPlayer().getShards() < price);
    }

    void restockShop() {
        if (!shopActor.canRestock())
            return;
        // A booster shop that can't stock anything (no booster-capable unlocked edition yet)
        // would charge the shards, reseed, and render an empty shelf with no explanation -
        // refuse BEFORE any money or seed state changes (2026-08-12 review finding + user
        // request for an explanatory note).
        if (EconomyBuildings.isBoosterShop(shopActor.getShopData())
                && !EditionProgression.playerHasBoosterCapableUnlockedEdition()) {
            showDialog(createGenericDialog("", "No boosters available yet!\nResearch more expansions"
                    + " at the Research Lab to stock this shop.",
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
            return;
        }
        int price = restockPriceNow();
        int day = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        boolean marketFree = forge.adventure.util.TownSpecialties.marketRestockFree(changes); // round 760
        if (changes != null) {
            changes.generateNewShopSeed(shopActor.getObjectId());
            if (marketFree)
                forge.adventure.util.TownSpecialties.useMarketRestock(changes, shopActor.getShopData().name);
            else
                changes.recordReroll(shopActor.getObjectId(), day); // the free one is no step on the week's surcharge
        }

        Current.player().takeShards(price);

        HapticEngine.vibrate(FPref.UI_VIBRATE_ON_SHOP_ACTION, 5);
        SoundSystem.instance.play(SoundEffectType.Shuffle, false);

        updateBuyButtons();
        if (changes == null)
            return;

        clearGenerated();

        ShopData data = shopActor.getShopData();
        Array<Reward> ret = new Array<>();

        long shopSeed = changes.getShopSeed(shopActor.getObjectId());
        WorldSave.getCurrentSave().getWorld().getRandom().setSeed(shopSeed);
        ret.addAll(RewardData.generateShopStock(EditionProgression.restrictShopRewardsForCurrentTown( // round 1129
                new Array.ArrayIterator<>(data.rewards), changes, data.name, "restock"), data.name));
        shopActor.setRewardData(ret);
        loadRewards(ret, RewardScene.Type.Shop, shopActor);
        shopActor.warnOfExcludedCards(this);
    }

    public void loadRewards(Deck deck, Type type, ShopActor shopActor, boolean noSell) {
        Array<Reward> rewards = new Array<>();
        List<PaperCard> cards = deck.getAllCardsInASinglePool(true, true).toFlatList();
        List<PaperCard> allowed;
        if (deck.getTags().contains(RewardData.IGNORES_EXCLUDED_SETS_TAG)) {
            allowed = CardDb.withExclusionsLifted(() -> CardUtil.withAllowedPrints(cards));
        } else {
            // a pack is rolled without regard to the player's exclusions, and may predate them, so even inside a
            // dungeon that lifts them it keeps the rules of wherever it came from
            allowed = Config.instance().liftsExclusionsLocally()
                    ? CardDb.withExclusionsApplied(() -> CardUtil.withAllowedPrints(cards))
                    : CardUtil.withAllowedPrints(cards);
            if (CardUtil.droppedOrMoved(cards, allowed))
                RewardData.noteRewardChanged();
        }
        for (PaperCard card : allowed) {
            rewards.add(new Reward(card, noSell));
        }
        loadRewards(rewards, type, shopActor);
    }

    /**
     * VeggieShark report (v1.13 thread: "got no additional card rewards despite being shown an empty reward screen").
     * MapStage.getReward() and WorldStage.setWinner() opened this scene for whatever a duel paid, so a payout with
     * nothing in it showed the bare chest and its OK button. Such a payout is still reachable: the six story NPCs
     * with {@code "rewards": []} (Adriana, Ashiok, Gwafa Hazid, Mysterious Mage, Vadmir, Zo-Zu the Punisher), an
     * exempt enemy whose own list rolled nothing, a payout PlaceRewards emptied (a +Life paid once per game, a lair's
     * return-visit cuts) - and, before round 203, any roamer whose deck had no card in its color's sets, which is
     * what the report's log shows. A pickup has skipped an empty screen since round 299; this is the duel side.
     * <p>
     * Always one [TFR-Payout] line, the line the report could not be answered without: [TFR-DeckLoot],
     * [TFR-CardBudget] and [TFR-ResourcePurse] each describe a step, and an exempt enemy prints none of them.
     *
     * @return true when there is something to show - the caller loads this scene and switches to it
     */
    public static boolean announceDuelPayout(Array<Reward> loot, String enemyName) {
        if (loot == null || loot.isEmpty()) {
            System.out.println("[TFR-Payout] " + enemyName + ": nothing to pay - no reward screen");
            GameHUD.getInstance().addNotification(enemyName + " had nothing of value.");
            return false;
        }
        int cards = 0, gold = 0, shards = 0, wood = 0, stone = 0, life = 0;
        List<String> other = new ArrayList<>();
        for (Reward reward : new Array.ArrayIterator<>(loot)) {
            if (reward == null)
                continue;
            switch (reward.getType()) {
                case Card -> cards++;
                case Gold -> gold += reward.getCount();
                case Shards -> shards += reward.getCount();
                case Wood -> wood += reward.getCount();
                case Stone -> stone += reward.getCount();
                case Life -> life += reward.getCount();
                case Item -> other.add(reward.getItem() != null ? reward.getItem().name : "item");
                default -> other.add(reward.getType().name());
            }
        }
        System.out.println("[TFR-Payout] " + enemyName + ": " + cards + " card(s)" + (gold > 0 ? ", " + gold + " gold" : "")
                + (shards > 0 ? ", " + shards + " shards" : "") + (wood > 0 ? ", " + wood + " wood" : "")
                + (stone > 0 ? ", " + stone + " stone" : "") + (life > 0 ? ", +" + life + " life" : "")
                + (other.isEmpty() ? "" : ", " + other));
        return true;
    }

    public void loadSelectableRewards(Array<Reward> choices, Type type, int countToSelect, float priceMultiplier) {
        if (type != Type.RewardChoice)
            return;
        this.remainingSelections = countToSelect;
        this.selectionPriceMultiplier = priceMultiplier;
        loadRewards(choices, type, null);
    }

    void updateCollectionPool() {
        if (Type.Shop != this.type)
            return;
        if (this.collectionPool == null)
            this.collectionPool = new ItemPool<>(PaperCard.class);
        else
            this.collectionPool.clear();

        this.collectionPool.addAllFlat(AdventurePlayer.current().getCollectionCards(true).toFlatList());
    }

    public void loadRewards(Array<Reward> newRewards, Type type, ShopActor shopActor) {
        // Booster shop with nothing to sell because no unlocked edition can make a booster yet
        // (fresh Insane save = Jumpstart only): explain instead of showing a bare empty shelf
        // (user request 2026-08-12). Deferred to enter() - this runs before the scene switch.
        if (type == Type.Shop && newRewards.isEmpty() && shopActor != null
                && EconomyBuildings.isBoosterShop(shopActor.getShopData())
                && !EditionProgression.playerHasBoosterCapableUnlockedEdition())
            pendingEmptyBoosterNote = true;
        // the header may still sit on the restock button, so it is put back before a UI Scaling change moves it
        headerLabel.setPosition(headerLabelOrigPos.x, headerLabelOrigPos.y);
        // called before enter(), and the cards are laid out from the layout's card area
        ui.fitToUICanvas();
        headerLabelOrigPos.set(headerLabel.getX(), headerLabel.getY());
        deckSlotLabel.setX(cachedCardsContainerActor.getX());
        deckSlotLabel.setWidth(cachedCardsContainerActor.getWidth());
        // a shop's own warning covers its stock
        exclusionNoticePending = type != Type.Shop && RewardData.takeRewardChangedByExclusions();
        if (Forge.getCurrentScene() == this)
            showExclusionNotice();  // loaded while already open, so enter() does not run
        // Merge Gold and Shards rewards into single entries
        int totalGold = 0;
        int totalShards = 0;
        Array<Reward> others = new Array<>();
        for (Reward r : new Array.ArrayIterator<>(newRewards)) {
            switch (r.getType()) {
                case Gold:
                    totalGold += r.getCount();
                    break;
                case Shards:
                    totalShards += r.getCount();
                    break;
                default:
                    others.add(r);
                    break;
            }
        }
        newRewards.clear();
        totalGold = Math.min(totalGold, AdventurePlayer.current().getGoldRoom());
        if (totalGold > 0) {
            newRewards.add(new Reward(Reward.Type.Gold, totalGold));
        }
        if (totalShards > 0) {
            newRewards.add(new Reward(Reward.Type.Shards, totalShards));
        }
        for (Reward r : others) {
            newRewards.add(r);
        }

        headerLabel.clearListeners();
        // Sort the rewards based on the rarity of the card inside the reward/ lets give items rarity
        newRewards.sort(Comparator.comparing(reward -> {
            if (reward.getCard() != null && reward.getCard().getRarity() != null) {
                return reward.getCard().getRarity().ordinal();
            }
            // Return a default value or handle the case where rarity is not present
            return Integer.MAX_VALUE; // Assuming higher values mean less priority in sorting
        }));
        clearSelectable();
        this.type = type;
        autoSell = false;
        doneClicked = false;
        playerGold.setVisible(type != Type.Lost);
        playerShards.setVisible(type != Type.Lost);
        updateCollectionPool();
        destroyButton.setVisible(false); // re-enabled by the Shop case below when applicable
        guardsButton.setVisible(false); // re-enabled by the Shop case below when applicable
        upgradeButton.setVisible(false); // re-enabled by the Shop case below when applicable
        rerollButton.setVisible(false); // re-enabled by the Shop case below when applicable
        storageButton.setVisible(false); // round 163 - same
        shopTypeRerollButton.setVisible(false); // re-enabled by the Shop case below when applicable
        buyBlueprintButton.setVisible(false);   // ditto
        if (type == Type.Shop) {
            this.shopActor = shopActor;
            this.changes = shopActor.getMapStage().getChanges();
            addToSelectable(restockButton);
        } else {
            doneButton.setText("[+OK]");
        }
        for (Actor actor : new Array.ArrayIterator<>(generated)) {
            actor.remove();
            if (actor instanceof RewardActor rewardActor) {
                rewardActor.dispose();
            }
        }
        addToSelectable(doneButton);
        generated.clear();

        Actor card = this.cachedCardsContainerActor;
        headerLabel.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (type == Type.EventReward || type == Type.Loot || type == Type.QuestReward) {
                    autoSell = !autoSell;
                    String cb = autoSell ? "\u2611 " : "\u2610 ";
                    headerLabel.setText("[%?SHINY][;]" + cb + Forge.getLocalizer().getMessage("lblAll"));
                    for (Actor actor : new Array.ArrayIterator<>(generated)) {
                        if (actor instanceof RewardActor rewardActor) {
                            rewardActor.setAutoSell(autoSell);
                        }
                    }
                }
            }
        });
        if (type == Type.Shop) {
            String shopName = shopActor.getDescription();
            if (shopName != null && !shopName.isEmpty()) {
                headerLabel.setVisible(true);
                headerLabel.setText("[%?SHINY]{GRADIENT}" + shopName + armoryRestockNote() + "{ENDGRADIENT}");
                headerLabel.skipToTheEnd();
            } else {
                headerLabel.setVisible(false);
            }

            if (this.marketBackgroundImg != null) {
                this.marketBackgroundImg.setVisible(true);
            }
        } else {
            headerLabel.setVisible(false);
            headerLabel.setText("");

            if (this.marketBackgroundImg != null) {
                this.marketBackgroundImg.setVisible(false);
            }
        }

        float targetWidth = card.getWidth();
        float targetHeight = card.getHeight();
        deckSlotLabel.setVisible(deckSlotMessage != null);
        if (deckSlotMessage != null) {
            deckSlotLabel.setText("[%?SHINY]" + deckSlotMessage);
            deckSlotLabel.layout();
            deckSlotLabel.setHeight(deckSlotLabel.getPrefHeight());
            deckSlotLabel.setY(headerLabelOrigPos.y + headerLabel.getHeight() - deckSlotLabel.getHeight());
            targetHeight = Math.min(targetHeight, deckSlotLabel.getY() - card.getY());
            deckSlotMessage = null;
        }
        float xOff;
        float yOff;
        float gridBottom = card.getY(); // round 1049 merge: round 285's portrait mod-button block raises it

        int numberOfRows = 0;
        float cardWidth = 0;
        float cardHeight = 0;
        float bestCardHeight = 0;
        int numberOfColumns = 0;
        float targetArea = targetHeight * targetWidth;
        float oldCardArea = 0;
        float newArea = 0;

        switch (type) {
            case Shop:
                String shopName = shopActor.getDescription();
                if ((shopName != null && !shopName.isEmpty())) {
                    headerLabel.setVisible(true);
                    headerLabel.setText("[%?SHINY]{GRADIENT}" + shopName + armoryRestockNote() + "{ENDGRADIENT}");
                    headerLabel.skipToTheEnd();
                }

                if (shopActor.canRestock()) {
                    restockButton.setVisible(true);
                } else {
                    restockButton.setVisible(false);
                    restockButton.setDisabled(true);
                }
                destroyButton.setVisible(shopActor.isDestroyable());
                if (destroyButton.isVisible())
                    addToSelectable(destroyButton);
                boolean isArmory = EconomyBuildings.isArmoryShop(shopActor.getShopData());
                // AI-town gate (2026-08-13, user spec: "only the player can build/upgrade
                // stuff... no AI towns/cities should be touched"). Every OTHER economy-building
                // action (Bank/Mines/Outlook/Teleporter/Archaeologist/guard hire/Destroy
                // Building) is already structurally unreachable at AI towns - they only open via
                // ShopActor's isDestroyed()/isWastelandTown() branch, which an AI town/capital
                // never satisfies (never wasteland). This Armory-family block below is the one
                // path that bypassed that gate entirely: the 5 AI capitals' colored
                // Equipment/Items shops match isArmoryShop() too, and nothing here checked WHO
                // owns the town - Re-roll Inventory/Re-roll Shop Type were live and paid-for-
                // real at any AI capital, and Upgrade Armory only failed harmlessly by the
                // unrelated coincidence that shops.json has no *L2 entry for those shop names.
                boolean playerOwnedTown = TownRestoration.isCurrentTownPlayerOwned(changes);
                // Stock planes (Shandalar) have shops named *Equipment/*Items that match
                // isArmoryShop, and multi-name shop lists that qualify for the type re-roll -
                // both are mod features and must stay plane-opt-in (CLAUDE.md ground rule;
                // 2026-08-12 review finding). isArmory alone still matters below for excluding
                // Armories from the type re-roll on ANY plane.
                boolean armoryFeatures = isArmory && Config.instance().getConfigData().armoryGuardsEnabled && playerOwnedTown;
                int armoryLevel = changes.getBuildingLevel(shopActor.getObjectId());
                // Round 163/166: the Capitol's Armory (the storage and the roaming guards are kept there).
                forge.adventure.pointofintrest.PointOfInterest storageRoot = TileMapScene.instance().rootPoint;
                boolean capitolArmory = storageRoot != null && storageRoot.getData() != null
                        && TownRestoration.CAPITOL_POI_NAME.equals(storageRoot.getData().name);
                guardsButton.setVisible(armoryFeatures && armoryLevel >= 2);
                if (guardsButton.isVisible()) {
                    // Round 582: the guards' Spoils of War wait here - Collect Spoils is in Manage Guards.
                    int spoils = capitolArmory ? forge.adventure.util.HeldCards.spoils().countAll() : 0;
                    guardsButton.setText(spoils > 0 ? "[%80]Manage Guards (" + spoils + (spoils == 1 ? " card)" : " cards)")
                            : "Manage Guards");
                    addToSelectable(guardsButton);
                }
                upgradeButton.setVisible(armoryFeatures && armoryLevel < 2);
                if (upgradeButton.isVisible()) {
                    // Text refreshed here too (round 4, difficulty price multiplier) - was
                    // previously baked in once from the raw constant at construction.
                    upgradeButton.setText("[%80]Upgrade Armory (" + EconomyBuildings.costLabel(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0) + ")");
                    // Greyed-out-when-unaffordable (2026-08-13 fix, user report) - this button
                    // was visible but never disabled when unaffordable, relying solely on
                    // promptUpgradeArmory()'s own click-handler check silently no-oping. Every
                    // other cost-gated button (restockButton/rerollButton/BuyButton/
                    // EconomyBuildings' addButtonRow/addHalfButton/buildTradeRow) already does
                    // this - matches that established pattern.
                    upgradeButton.setDisabled(!EconomyBuildings.canAffordCost(0, 0, EconomyBuildings.ARMORY_UPGRADE_STONE, 0));
                    addToSelectable(upgradeButton);
                }
                // Re-roll Inventory (round 7) - Armory-only again (2026-08-15 user correction:
                // the widened card shops get the small restock button with the weekly-escalating
                // surcharge instead, NOT this high-cost hard-cooldown button - it was briefly
                // extended to them earlier the same day and reverted within hours), any level,
                // independent of the guards/upgrade level gate above.
                rerollButton.setVisible(armoryFeatures);
                if (rerollButton.isVisible()) {
                    // Text and disabled-state both come from refreshRerollButton() now - flat cost,
                    // gated on affordability AND the once-per-7-days cooldown (no surcharge concept
                    // for Armory; that lives only on the ordinary-shop restock button instead).
                    refreshRerollButton();
                    addToSelectable(rerollButton);
                }
                // Round 163: the Armory storage. Round 166 (user: "We only need the Item Storage at the
                // Capitol, so let's do it only at Level 2 Armory"): the Capitol's Level 2 Armory only - the
                // guards it feeds are hired there, and Manage Guards carries the same gate.
                storageButton.setVisible(armoryFeatures && armoryLevel >= 2 && capitolArmory);
                if (storageButton.isVisible()) {
                    refreshStorageButton();
                    addToSelectable(storageButton);
                }
                // Shop Type Re-Roll (round 8) - ordinary card shops only, mutually exclusive with
                // Armory's own rerollButton above (a shop resolves to exactly one ShopData at a
                // time, so they share a row position safely).
                shopTypeRerollButton.setVisible(Config.instance().getConfigData().shopTypeRerollEnabled
                        && !isArmory && playerOwnedTown && shopActor.getMapStage().isShopTypeRerollable(shopActor.getObjectId()));
                if (shopTypeRerollButton.isVisible()) {
                    // No flat price on the button any more (2026-08-30): the chooser prices per
                    // tier and nets off the re-type credit, so a single number here would be
                    // wrong for most picks. Individual entries inside the chooser carry their own
                    // price and their own affordability greying, so the button itself is always
                    // enabled - the gate moved one level in.
                    shopTypeRerollButton.setText("[%80]Re-assign Shop Type");
                    shopTypeRerollButton.setDisabled(false);
                    addToSelectable(shopTypeRerollButton);
                }
                // Buy Blueprint (2026-08-30) - deliberately NOT gated on playerOwnedTown, unlike
                // every other button here: learning a type by visiting a RIVAL town is the whole
                // point. Only shown for an ordinary card shop whose type is still unknown, and
                // only when the slot is a real multi-type card-shop slot (isShopTypeRerollable
                // excludes the Armory and the fixed Capitol land shops).
                boolean blueprintShop = Config.instance().getConfigData().shopBlueprintsEnabled
                        && !isArmory
                        && shopActor.getShopData() != null
                        // The 5 Cartographer basic-land shops are outside the blueprint system
                        // (user spec 2026-08-31) - the player Capitol's copies unlock by visiting
                        // an AI capital, so a blueprint for one buys nothing.
                        && !EconomyBuildings.isBasicLandShop(shopActor.getShopData())
                        && shopActor.getMapStage().isShopTypeRerollable(shopActor.getObjectId());
                boolean blueprintOffered = blueprintShop && !EconomyBuildings.isShopTypeUnlocked(shopActor.getShopData().name);
                buyBlueprintButton.setVisible(blueprintShop);
                if (blueprintShop && !blueprintOffered)
                    showBlueprintOwned(); // round 416
                if (blueprintOffered) {
                    String tier = EconomyBuildings.shopTierOf(shopActor.getMapStage(),
                            shopActor.getObjectId(), shopActor.getShopData().name);
                    // Standing-scaled price (user spec 2026-08-31) - Partner 30% off, Happy 15%,
                    // reusing the same table card prices already use in a color's town.
                    int cost = EconomyBuildings.blueprintShardCostHere(tier);
                    // Shown-but-greyed when this color will not deal with you at this tier, so
                    // the reputation ladder is visible rather than a mysteriously absent button.
                    // The button stays ENABLED when merely unaffordable - promptBuyBlueprint()
                    // explains the shortfall, which is more use than a dead control.
                    String block = EconomyBuildings.blueprintStandingBlock(tier);
                    buyBlueprintButton.setText(block == null
                            ? "[%80]Buy Blueprint (" + cost + " [+Shards])"
                            : "[%80][GRAY]Buy Blueprint (standing too low)");
                    buyBlueprintButton.setDisabled(block != null);
                    addToSelectable(buyBlueprintButton);
                }
                break;
            case QuestReward:
            case EventReward:
            case Loot:
                headerLabel.setPosition(restockButton.getX(), restockButton.getY());
                headerLabel.setVisible(true);
                headerLabel.setText("[%?SHINY][;]\u2610 " + Forge.getLocalizer().getMessage("lblAll"));
                headerLabel.skipToTheEnd();
                restockButton.setVisible(false);
                break;
            case Lost:
                headerLabel.setPosition(restockButton.getX(), restockButton.getY());
                headerLabel.setVisible(true);
                headerLabel.setText("[%?SHINY]" + Forge.getLocalizer().getMessage("lblYouLost"));
                headerLabel.skipToTheEnd();
                restockButton.setVisible(false);
                break;
            case RewardChoice:
                restockButton.setVisible(false);
                headerLabel.setVisible(remainingSelections > 0);
                headerLabel.setText(Forge.getLocalizer().getMessage("lblSelectRewards", remainingSelections));
                // PRICED picks (Thief Merchant, selectionPriceMultiplier > 0) must leave Done
                // enabled from the start (2026-08-26 review finding, soft-lock): this screen has
                // no other exit, and every pick button is gold-gated - a player who couldn't
                // afford any of the 8 cards was permanently stuck (kill-the-process territory),
                // and one who could was forced to buy to leave. A merchant is something you can
                // walk away from. FREE picks (quest-authored grantRewardsChoice) keep the
                // original mandatory-pick contract unchanged.
                doneButton.setDisabled(remainingSelections > 0 && selectionPriceMultiplier <= 0f);
        }
        // Round 285: portrait moves the mod buttons to a bottom block, which needs grid height.
        // Done HERE, after the switch above has decided which buttons are visible and before the
        // fitting loop below reads targetHeight/targetArea - so the grid is sized for the space it
        // actually gets, in one pass, with no re-layout.
        float modReserve = layoutPortraitModButtons();
        if (modReserve > 0f) {
            gridBottom += modReserve;
            targetHeight -= modReserve;
            targetArea = targetHeight * targetWidth;
        }
        // The stage is stretched over the window, so compensate to keep the card's real ratio at any screen size.
        // Needed before the grid search so rows and columns are counted with the final card width.
        float correction = ScreenAspectCorrection.widthCorrection(Scene.getUIWidth(), Scene.getUIHeight(),
                Gdx.graphics.getWidth(), Gdx.graphics.getHeight());
        boolean sellsDeck = false;
        if (type == Type.Shop) {
            for (Reward reward : new Array.ArrayIterator<>(newRewards))
                sellsDeck |= isDeckReward(reward);
        }
        // A deck for sale gets a decklist button under its price, so every cell in that shop reserves two button rows
        float buttonHeight = type == Type.Shop || type == Type.RewardChoice ? doneButton.getHeight() * (sellsDeck ? 2 : 1) : 0;
        for (int h = 1; h < targetHeight; h++) {
            cardHeight = h + buttonHeight;
            //cardHeight=targetHeight/i;
            cardWidth = h / CARD_WIDTH_TO_HEIGHT * correction;
            newArea = newRewards.size * cardWidth * cardHeight;

            int rows = (int) (targetHeight / cardHeight);
            int cols = (int) Math.ceil(newRewards.size / (double) rows);
            if (newArea > oldCardArea && newArea <= targetArea && rows * cardHeight < targetHeight && cols * cardWidth < targetWidth) {
                oldCardArea = newArea;
                numberOfRows = rows;
                numberOfColumns = cols;
                bestCardHeight = h;
            }
        }
        boolean scrolls = bestCardHeight < MIN_CARD_HEIGHT;
        if (scrolls)
            bestCardHeight = MIN_CARD_HEIGHT;
        cardHeight = bestCardHeight * 0.90f;
        cardWidth = (cardHeight / CARD_WIDTH_TO_HEIGHT) * correction;

        // Round 253 (Android report: "When trying to research/do upgrades, you need to buy the items in the way
        // before you can access it on android"). The loop above chose rows/columns to FIT - its own test is
        // `cols * cardWidth < targetWidth` - but the device-aspect multiplier is applied here, AFTER that, and on
        // a tall portrait display it reaches 1.6x. A row wider than the region it is centered in makes the xOff
        // below negative, and the cards spill out of the card region over the shop's own button column (Upgrade
        // Armory, Expand Inventory, Storage, Re-roll), swallowing their taps. The reporter's workaround - the
        // rewardCardAdj size setting - works because it replaces `mul` outright. Shrink back into the region,
        // keeping the card aspect; where the row already fits this changes nothing.
        if (!scrolls) { // round 1049 merge: a scrolling grid fits its columns itself
            float rowWidth = cardWidth * numberOfColumns;
            if (rowWidth > targetWidth && rowWidth > 0f) {
                float shrink = targetWidth / rowWidth;
                cardWidth *= shrink;
                cardHeight *= shrink;
                System.out.println("[TFR-RewardGrid] " + numberOfColumns + " card column(s) overflowed the "
                        + String.format("%.0f", targetWidth) + "px card region by "
                        + String.format("%.0f", rowWidth - targetWidth) + "px - shrunk to fit (x"
                        + String.format("%.2f", shrink) + ") so the shop's buttons stay reachable");
            }
        }
        if (scrolls) {
            numberOfColumns = Math.max(1, (int) (targetWidth / cardWidth));
            numberOfRows = (int) Math.ceil(newRewards.size / (double) numberOfColumns);
            yOff = buttonHeight;
        } else {
            yOff = (targetHeight - (cardHeight * numberOfRows)) / 2f;
        }
        xOff = (targetWidth - (cardWidth * numberOfColumns)) / 2f;
        float viewBottom = gridBottom;
        if (scrolls) {
            Actor gold = ui.findActor("playerGold");
            // The portrait layout puts the gold counter inside the card area, which a full scrolling grid would cover
            if (gold.getX() < card.getX() + targetWidth)
                viewBottom = Math.max(viewBottom, gold.getY() + gold.getHeight());
            viewBottom += CHEVRON_SPACE;
        }
        // The card area overlaps buttons in portrait, so only the cards themselves take touches unless the grid scrolls
        cardScroller.setTouchable(scrolls ? Touchable.enabled : Touchable.childrenOnly);
        cardScroller.setBounds(card.getX(), viewBottom, targetWidth, gridBottom + targetHeight - viewBottom);
        cardArrow.setPosition(card.getX() + (targetWidth - cardArrow.getWidth()) / 2, viewBottom - CHEVRON_SPACE + 6);
        cardGroup.setSize(targetWidth, scrolls ? numberOfRows * (cardHeight + buttonHeight) : targetHeight);

        float spacing = 2;
        int i = 0;
        floorRaised = 0; // round 843
        floorExample = null;
        for (Reward reward : new Array.ArrayIterator<>(newRewards)) {
            boolean skipCard = false;
            if (type == Type.Shop) {
                // Round 752: a weekly shop's +Life sells once per game (PlaceRewards.isShopLifeSold).
                if (PlaceRewards.isShopLifeSold(shopActor, reward, i) || changes.wasCardBought(shopActor.getObjectId(), i)) {
                    skipCard = true;
                }
            }

            int currentRow = (i / numberOfColumns);
            float lastRowXAdjust = 0;
            if (currentRow == numberOfRows - 1) {
                int lastRowCount = newRewards.size % numberOfColumns;
                if (lastRowCount != 0)
                    lastRowXAdjust = ((numberOfColumns * cardWidth) - (lastRowCount * cardWidth)) / 2;
            }

            RewardActor actor = new RewardActor(reward, type == Type.EventReward || type == Type.Loot || type == Type.QuestReward, type, type == Type.Shop && (numberOfRows > 2 || numberOfColumns > 2));

            actor.setBounds(lastRowXAdjust + xOff + cardWidth * (i % numberOfColumns) + spacing, yOff + cardHeight * currentRow + spacing, cardWidth - spacing * 2, cardHeight - spacing * 2);

            if (type == Type.Shop) {
                if (currentRow != ((i + 1) / numberOfColumns))
                    yOff += buttonHeight;

                BuyButton buyCardButton = new BuyButton(shopActor.getObjectId(), i, actor, reward, doneButton, shopActor.getPriceModifier());
                generated.add(buyCardButton);
                if (!skipCard) {
                    cardGroup.addActor(buyCardButton);
                    addToSelectable(buyCardButton);
                }
                if (isDeckReward(reward)) {
                    TextraButton decklistButton = Controls.newTextButton(Forge.getLocalizer().getMessage("lblViewDecklist"),
                            () -> showDecklist(reward.getDeck()));
                    decklistButton.setBounds(buyCardButton.getX(), buyCardButton.getY() - doneButton.getHeight(),
                            buyCardButton.getWidth(), doneButton.getHeight());
                    generated.add(decklistButton);
                    if (!skipCard) {
                        cardGroup.addActor(decklistButton);
                        addToSelectable(decklistButton);
                    }
                }
            } else if (type == Type.RewardChoice) {
                if (currentRow != ((i + 1) / numberOfColumns))
                    yOff += doneButton.getHeight();
                ChooseRewardButton chooseRewardButton = new ChooseRewardButton(i, actor, reward, doneButton);
                generated.add(chooseRewardButton);
                cardGroup.addActor(chooseRewardButton);
                addToSelectable(chooseRewardButton);
            } else {
                if (type == Type.Lost)
                    actor.sold();
                addToSelectable(actor);
            }
            generated.add(actor);
            if (!skipCard) {
                cardGroup.addActor(actor);
            }
            i++;
        }
        cardScroller.layout();
        cardScroller.setScrollY(0);
        cardScroller.updateVisualScroll();
        stage.setScrollFocus(cardScroller);
        liftModButtonsAboveCards(); // round 253 (Android): see the method
        if (type == Type.Shop) {
            if (floorRaised > 0)
                System.out.println("[TFR-Shop] floor: " + floorRaised + " card(s) or pack(s) in " // round 932: packs too
                        + (shopActor.getShopData() == null ? "a shop" : shopActor.getShopData().name)
                        + " raised to their sell price + 1 (" + floorExample + ")");
            updateBuyButtons();
            updateRestockButton();
        } else if (type == Type.RewardChoice) {
            // Priced RewardChoice (Thief Merchant chest event) initial affordability state
            // (2026-08-29 user report): ChooseRewardButton.update() has the correct
            // setDisabled(gold < price) check, but nothing called it until AFTER the first
            // successful purchase (to refresh the OTHERS) - so on screen open every tile
            // defaulted to enabled regardless of price. The purchase itself was always safely
            // gated (the click handler re-checks gold before spending), but an unaffordable
            // tile looked clickable and silently did nothing when tapped. Mirrors the Shop
            // case's updateBuyButtons() call immediately above.
            updateChooseRewardButtons();
        }
    }

    /**
     * Round 253, Android report ("When trying to research/do upgrades, you need to buy the items in the way before
     * you can access it on android"). The card actors are added with stage.addActor() AFTER the ui group, so they
     * draw on top of everything in `ui` and swallow its touches - and in PORTRAIT the shop's own buttons are inside
     * the card area by layout: items_portrait.json gives the cards x 5..265 of 270 and puts `detail` at x 140..268
     * inside them, which is where placeModButton() stacks Upgrade Armory / Manage Guards / Re-roll / Storage /
     * Buy Blueprint / Destroy. Re-parenting the visible ones to the stage once the cards exist puts them last in
     * draw order, above the cards. Their positions do not change: UIActor is an unscaled group at the origin, so
     * its coordinate space and the stage's are the same one. In landscape nothing overlaps in the first place
     * (cards x 5..410 of 480, buttons at x 420), so this is a no-op there.
     */
    private void liftModButtonsAboveCards() {
        for (TextraButton button : new TextraButton[]{destroyButton, guardsButton, upgradeButton, rerollButton,
                shopTypeRerollButton, buyBlueprintButton, storageButton}) {
            if (button != null && button.isVisible())
                stage.addActor(button); // addActor re-parents: it removes the actor from `ui` first
        }
    }

    private void updateBuyButtons() {
        for (Actor actor : new Array.ArrayIterator<>(generated)) {
            if (actor instanceof BuyButton buyButton) {
                buyButton.update();
            }
        }
    }

    private void updateChooseRewardButtons() {
        for (Actor actor : new Array.ArrayIterator<>(generated)) {
            if (actor instanceof ChooseRewardButton chooseRewardButton) {
                chooseRewardButton.update();
            }
        }
    }

    /** Round 843: the shop cards the sell-price floor raised in the last layout, and the first one, for the log. */
    private int floorRaised;
    private String floorExample;

    private class BuyButton extends TextraButton {
        private final int objectID;
        private final int index;
        public RewardActor rewardActor;
        private Reward reward;
        int price;
        boolean isSold;

        void update() {
            boolean uniqueOwned = isUniqueItemOwned();
            setDisabled(isSold || uniqueOwned || WorldSave.getCurrentSave().getPlayer().getGold() < price);
            if (isSold)
                setText("SOLD");
            else if (uniqueOwned)
                setText(Forge.getLocalizer().getMessage("lblOwned"));
            else
                updateOwned();
        }

        boolean isUniqueItemOwned() {
            return Reward.Type.Item.equals(reward.getType())
                && reward.getItem() != null
                && !AdventurePlayer.current().canObtainItem(reward.getItem());
        }

        void updateOwned() {
            if (Type.Shop != type)
                return;
            if (collectionPool != null && Reward.Type.Card.equals(reward.getType()))
                setText("[%75][+GoldCoin] " + price + "\n" + Forge.getLocalizer().getMessage("lblOwned") + ": " + collectionPool.count(reward.getCard()));
            else if (Reward.Type.Item.equals(reward.getType()))
                setText("[%75][+GoldCoin] " + price + "\n" + Forge.getLocalizer().getMessage("lblOwned") + ": " + AdventurePlayer.current().countItem(reward.getItem().name));
        }

        public BuyButton(int id, int i, RewardActor actor, Reward reward, TextraButton style, float shopModifier) {
            super("", style.getStyle(), Controls.getTextraFont());
            this.objectID = id;
            this.index = i;
            rewardActor = actor;
            this.reward = reward;
            setHeight(style.getHeight());
            setWidth(actor.getWidth());
            setX(actor.getX());
            setY(actor.getY() - getHeight());
            price = CardUtil.getRewardPrice(actor.getReward());
            price *= Current.player().goldModifier();
            price *= shopModifier;
            price *= forge.adventure.util.Ascendance.shopPriceFactor(); // round 494: Haggler
            // Round 843 (Fable review P3-2, the user: "Yes, all as recommended"): a shop card never costs less than it
            // sells for + 1. Haggler, the Merchant Guild, reputation and a player town could take a card under its
            // (Appraiser-raised) sell price, so buying and selling it back made gold.
            if (Reward.Type.Card.equals(reward.getType()) && reward.getCard() != null) {
                int sell = Current.player().cardSellPrice(reward.getCard());
                if (sell > 0 && price < sell + 1) {
                    if (floorRaised++ == 0)
                        floorExample = reward.getCard().getName() + " " + price + " -> " + (sell + 1) + ", sells for " + sell;
                    price = sell + 1;
                }
            } else if (Reward.Type.CardPack.equals(reward.getType()) && reward.getDeck() != null) {
                // TFR round 932 (Fable P2-3): a pack too, at what its set's packs sell for on average (never its own
                // cards). A Fallen Empires pack (the price list's 200) and a discounted pack resold at a profit.
                int sell = Current.player().expectedPackSellPrice(reward.getDeck().getComment());
                if (sell > 0 && price < sell + 1) {
                    if (floorRaised++ == 0)
                        floorExample = reward.getDeck().getComment() + " pack " + price + " -> " + (sell + 1) + ", sells for about " + sell;
                    price = sell + 1;
                }
            }
            setText("[+GoldCoin] " + price);
            updateOwned();
            forge.adventure.util.TfrPlaceTips.price(RewardScene.this, this); // TFR round 999: what makes the price
            addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    if (isSold || isUniqueItemOwned())
                        return;
                    if (Current.player().getGold() >= price) {
                        if (!shopActor.isUnlimited())
                            changes.buyCard(objectID, index);
                        PlaceRewards.noteShopLifeBought(shopActor, rewardActor.getReward()); // round 752

                        Current.player().takeGold(price);
                        claimReward(rewardActor.getReward());

                        // Guaranteed-Torch fulfillment (2026-08-14 redesign - see EconomyBuildings.
                        // injectGuaranteedTorchIfOwed()'s own comment): the moment the player buys
                        // ANY Torch while the guarantee is still unfulfilled, it's done - whether
                        // this was literally the injected guaranteed slot or a separately-rolled
                        // one doesn't matter, they now own a Torch either way. Stops the injection
                        // from re-firing on every future stock regeneration.
                        if (Reward.Type.Item.equals(rewardActor.getReward().getType())
                                && "Torch".equals(rewardActor.getReward().getItem().name)
                                && !AdventurePlayer.current().checkCharacterFlag("firstArmoryTorchGranted")) {
                            AdventurePlayer.current().setCharacterFlag("firstArmoryTorchGranted", 1);
                            System.out.println("[TFR-FirstArmoryTorch] guarantee fulfilled - player bought a Torch");
                        }

                        HapticEngine.vibrate(FPref.UI_VIBRATE_ON_SHOP_ACTION, 5);
                        SoundSystem.instance.play(SoundEffectType.FlipCoin, false);

                        if (changes == null)
                            return;
                        isSold = true;
                        setDisabled(true);
                        rewardActor.sold();
                        getColor().a = 0.5f;
                        updateCollectionPool();
                        updateBuyButtons();
                        removeListener(this);
                        if (pendingDecks.notEmpty()) {
                            deckShop = shopActor;
                            revealDeck(pendingDecks.removeIndex(0));
                        }
                    }
                }
            });
        }
    }

    private class ChooseRewardButton extends TextraButton {
        private final int index;
        public RewardActor rewardActor;
        private Reward reward;
        int price;
        boolean isSold;

        void update() {
            boolean uniqueOwned = isUniqueItemOwned();
            setDisabled(isSold || uniqueOwned || remainingSelections <= 0 || Current.player().getGold() < price);
            if (isSold)
                setText("SELECTED");
            else if (uniqueOwned)
                setText(Forge.getLocalizer().getMessage("lblOwned"));
            else
                updateOwned();
        }

        boolean isUniqueItemOwned() {
            return Reward.Type.Item.equals(reward.getType())
                && reward.getItem() != null
                && !AdventurePlayer.current().canObtainItem(reward.getItem());
        }

        void updateOwned() {
            String label = price > 0 ? "[%75][+GoldCoin] " + price : "Pick Reward";
            if (Type.Shop != type) {
                setText(label);
                return;
            }
            if (collectionPool != null && Reward.Type.Card.equals(reward.getType()))
                setText(label + "\n" + Forge.getLocalizer().getMessage("lblOwned") + ": " + collectionPool.count(reward.getCard()));
            else if (Reward.Type.Item.equals(reward.getType()))
                setText(label + "\n" + Forge.getLocalizer().getMessage("lblOwned") + ": " + AdventurePlayer.current().countItem(reward.getItem().name));
        }

        public ChooseRewardButton(int i, RewardActor actor, Reward reward, TextraButton style) {
            super("", style.getStyle(), Controls.getTextraFont());
            this.index = i;
            rewardActor = actor;
            this.reward = reward;
            setHeight(style.getHeight());
            setWidth(actor.getWidth());
            setX(actor.getX());
            setY(actor.getY() - getHeight());

            // Priced RewardChoice (Chest's Thief Merchant) vs. the original free pick (quest
            // grantRewardsChoice) - see selectionPriceMultiplier's own comment.
            price = selectionPriceMultiplier > 0f
                    ? Math.round(CardUtil.getRewardPrice(reward) * selectionPriceMultiplier * forge.adventure.util.Ascendance.shopPriceFactor()) // round 494: Haggler
                    : 0;
            setText(price > 0 ? "[%75][+GoldCoin] " + price : "Pick Reward");
            updateOwned();
            addListener(new ClickListener() {
                @Override
                public void clicked(InputEvent event, float x, float y) {
                    if (isSold || isUniqueItemOwned())
                        return;
                    if (remainingSelections >= 1 && Current.player().getGold() >= price) {

                        remainingSelections--;
                        if (price > 0)
                            Current.player().takeGold(price);
                        claimReward(rewardActor.getReward());

                        headerLabel.setVisible(remainingSelections > 0);
                        headerLabel.setText("Select " + remainingSelections + " rewards");
                        // Same priced-picks-are-optional rule as the build-time check - see the
                        // RewardChoice case in loadRewards() (soft-lock fix).
                        doneButton.setDisabled(remainingSelections > 0 && selectionPriceMultiplier <= 0f);

                        HapticEngine.vibrate(FPref.UI_VIBRATE_ON_ADVENTURE_REWARD, 5);
                        //SoundSystem.instance.play(SoundEffectType.FlipCoin, false);

                        isSold = true;
                        setDisabled(true);
                        rewardActor.sold();
                        getColor().a = 0.5f;
                        updateCollectionPool();
                        updateChooseRewardButtons();
                        removeListener(this);
                    }
                }
            });
        }
    }
}
