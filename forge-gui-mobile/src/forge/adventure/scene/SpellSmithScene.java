package forge.adventure.scene;

import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import forge.Forge;
import forge.StaticData;
import forge.adventure.data.ConfigData;
import forge.adventure.data.RewardData;
import forge.adventure.util.*;
import forge.card.CardEdition;
import forge.card.ColorSet;
import forge.card.CardEdition.EditionEntry;
import forge.card.CardRarity;
import forge.item.PaperCard;
import forge.model.FModel;
import forge.util.MyRandom;
import forge.util.StreamUtil;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.stream.Collectors;


public class SpellSmithScene extends UIScene {

    private static SpellSmithScene object;

    public static SpellSmithScene instance() {
        if (object == null)
            object = new SpellSmithScene();
        return object;
    }

    private List<PaperCard> cardPool = new ArrayList<>();
    private TextraLabel playerGold, playerShards, poolSize;
    private final TextraButton pullUsingGold, pullUsingShards, acceptReward, declineReward, exitSmith, reset;
    private final ScrollPane rewardDummy;
    private RewardActor rewardActor;
    SelectBox<CardEdition> editionList;
    //Button containers.
    final private HashMap<String, TextraButton> rarityButtons = new HashMap<>();
    final private HashMap<String, TextraButton> costButtons = new HashMap<>();
    final private HashMap<String, TextraButton> colorButtons = new HashMap<>();

    //Filter variables.
    private String edition = "";
    private String rarity = "";
    private int cost_low = -1;
    private int cost_high = 9999;
    //Other
    private final float basePrice = 125f;
    // TFR round 999: the price multipliers named, so the hover tips say the numbers the price uses (were literals below)
    public static final float EDITION_MULT = 4.0f, COLOR_MULT = 2.5f, COLOR_MAX = 6.0f, COST_MULT = 2.5f, SHARD_SHARE = 0.2f;
    /** Common, Uncommon, Rare, Mythic. */
    public static final float[] RARITY_MULT = {1.5f, 2.5f, 4.0f, 5.5f};
    private int currentPrice = 0;
    private int lockedPrice = 0;

    private int currentShardPrice = 0;
    private int lockedShardPrice = 0;

    private List<CardEdition> editions = null;
    private Iterable<PaperCard> editionsPool = null;
    private Reward currentReward = null;
    private boolean paidInShards = false;

    private SpellSmithScene() {
        super(Forge.isLandscapeMode() ? "ui/spellsmith.json" : "ui/spellsmith_portrait.json");

        editionList = ui.findActor("BSelectPlane");
        reset = ui.findActor("BReset");
        rewardDummy = ui.findActor("RewardDummy");
        rewardDummy.setVisible(false);

        pullUsingGold = ui.findActor("pullUsingGold");
        pullUsingGold.setDisabled(true);
        pullUsingShards = ui.findActor("pullUsingShards");
        pullUsingShards.setDisabled(true);

        exitSmith = ui.findActor("done");

        acceptReward = ui.findActor("accept");
        acceptReward.setVisible(false);
        declineReward = ui.findActor("decline");
        declineReward.setVisible(false);

        playerGold = Controls.newAccountingLabel(ui.findActor("playerGold"), false);
        playerShards = Controls.newAccountingLabel(ui.findActor("playerShards"), true);
        poolSize = ui.findActor("poolSize");
        for (String i : new String[]{"BBlack", "BBlue", "BGreen", "BRed", "BWhite", "BColorless"}) {
            TextraButton button = ui.findActor(i);
            if (button != null) {
                colorButtons.put(i, button);
                button.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        if (button.isDisabled()) { return; }
                        selectColor(i);
                        filterResults();
                    }
                });
            }
        }
        for (String i : new String[]{"BCommon", "BUncommon", "BRare", "BMythic"}) {
            TextraButton button = ui.findActor(i);
            if (button != null) {
                rarityButtons.put(i, button);
                button.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        if (button.isDisabled()) { return; }

                        if (selectRarity(i)) button.setColor(Color.RED);
                        filterResults();
                    }
                });
            }
        }
        for (String i : new String[]{"B02", "B35", "B68", "B9X"}) {
            TextraButton button = ui.findActor(i);
            if (button != null) {
                costButtons.put(i, button);
                button.addListener(new ClickListener() {
                    @Override
                    public void clicked(InputEvent event, float x, float y) {
                        if (button.isDisabled()) { return; }

                        if (selectCost(i)) button.setColor(Color.RED);
                        filterResults();
                    }
                });
            }
        }

        ui.onButtonPress("accept", SpellSmithScene.this::acceptSmithing);
        ui.onButtonPress("decline", SpellSmithScene.this::declineSmithing);
        ui.onButtonPress("done", SpellSmithScene.this::done);
        ui.onButtonPress("pullUsingGold", () -> SpellSmithScene.this.pullCard(false));
        ui.onButtonPress("pullUsingShards", () -> SpellSmithScene.this.pullCard(true));
        ui.onButtonPress("BReset", () -> {
            if (reset.isDisabled()) { return; }
            reset();
            filterResults();
        });
        // TFR round 999: hover tips on the filters (each with its price multiplier) and the pulls (TfrPlaceTips; tips.json)
        forge.adventure.util.TfrPlaceTips.spellsmith(this, editionList, colorButtons.values(), rarityButtons.values(),
                costButtons.values(), pullUsingGold, pullUsingShards, EDITION_MULT, COLOR_MULT, COLOR_MAX, RARITY_MULT,
                COST_MULT, SHARD_SHARE);
    }

    private void reset() {
        edition = "";
        cost_low = -1;
        cost_high = 9999;
        rarity = "";
        currentPrice = (int) basePrice;
        lockedPrice = currentPrice;
        lockedShardPrice = currentShardPrice;
        for (Map.Entry<String, TextraButton> B : colorButtons.entrySet()) B.getValue().setColor(Color.WHITE);
        for (Map.Entry<String, TextraButton> B : costButtons.entrySet()) B.getValue().setColor(Color.WHITE);
        for (Map.Entry<String, TextraButton> B : rarityButtons.entrySet()) B.getValue().setColor(Color.WHITE);
        editionList.setColor(Color.WHITE);
        editionList.setUserObject(edition);
    }

    public void loadEditions() {
        // the editions follow the card pool, which is rebuilt when the settings change
        if (editions != null && editionsPool == RewardData.getAllCards())
            return;
        editionsPool = RewardData.getAllCards();
        editions = StaticData.instance().getSortedEditions().stream().filter(input -> {
            if (input == null)
                return false;
            if (CardEdition.Type.REPRINT_SET_TYPES.contains(input.getType()))
                return false;
            if (input.getDate() != null) {
                Instant now = Instant.now(); //this should filter upcoming sets from release date + 1 day..
                if (input.getDate().after(Date.from(now.minus(1, ChronoUnit.DAYS))))
                    return false;
            }
            String code = input.getCode();
            // Round 372: a set is listed when it PRINTED a card the pool can hand out (PrintingIndex) - was: when some
            // card's one pool printing was this set, which hid most of a set's cards and some whole sets.
            if (forge.adventure.util.PrintingIndex.total(code) <= 0)
                return false;
            ConfigData configData = Config.instance().getConfigData();
            if (configData.allowedEditions != null)
                return Arrays.asList(configData.allowedEditions).contains(code);
            return (!Arrays.asList(configData.restrictedEditions).contains(code));
        }).sorted(Comparator.comparing(CardEdition::getName)).collect(Collectors.toList());
    }

    // Which edition-restriction set applies to the CURRENT town (2026-08-14, adversarial-review
    // finding: this was previously inlined separately inside filterResults() and visibleEditions()
    // never got the same branch when the AI-color-town fix was added, so the dropdown kept showing
    // the player's own unlockedEditions everywhere while the underlying card pool was already
    // correctly restricted - a real bug, confirmed via playtest report). Single source of truth
    // now - both callers below use this, so they can't drift apart again the same way. Player-
    // owned towns/Capitol use the player's own unlockedEditions; everywhere else uses the current
    // town's color's own shard (falling back to neutral if no color match). Returns null when
    // Progressive Set Unlocks is off entirely (no restriction).
    private Collection<String> currentEditionRestriction() {
        if (!Current.world().isEditionProgressionEnabled())
            return null;
        forge.adventure.pointofintrest.PointOfInterest rootPoint = TileMapScene.instance().rootPoint;
        forge.adventure.pointofintrest.PointOfInterestChanges townChanges = rootPoint != null
                ? forge.adventure.world.WorldSave.getCurrentSave().peekPointOfInterestChanges(rootPoint.getID()) : null;
        if (TownRestoration.isCurrentTownCapitol() || TownRestoration.isTownRestored(townChanges))
            return Current.player().getUnlockedEditions();
        String townColor = rootPoint != null ? ColorReputation.colorOfTown(rootPoint.getData()) : null;
        return EditionProgression.getEditionsForColor(Current.world(),
                townColor != null ? townColor : EditionProgression.NEUTRAL);
    }

    // Progressive Set Unlocks QC (user request 2026-08-12): hide locked editions from the dropdown
    // entirely, so an edition showing up here at all is itself a quick visual confirmation the
    // player has legitimate access to it - independent of the shop-restriction code path this is
    // meant to cross-check. Re-filters the cached `editions` list fresh on every enter() (not
    // itself cached) so newly-researched editions appear immediately, without needing to rebuild
    // the base list.
    private List<CardEdition> visibleEditions() {
        Collection<String> restriction = currentEditionRestriction();
        if (restriction == null)
            return editions;
        Set<String> restrictionSet = new HashSet<>(restriction);
        return editions.stream().filter(ed -> restrictionSet.contains(ed.getCode()))
                .collect(Collectors.toList());
    }

    public boolean done() {
        if (currentReward != null) {
            acceptSmithing();
        }

        removeRewardActor();
        cardPool.clear(); //Get rid of cardPool, filtering is fast enough to justify keeping it cached.
        Forge.switchToLast();
        return true;
    }

    private boolean selectRarity(String what) {
        for (Map.Entry<String, TextraButton> B : rarityButtons.entrySet())
            B.getValue().setColor(Color.WHITE);
        switch (what) {
            case "BCommon":
                if (rarity.equals("C")) {
                    rarity = "";
                    return false;
                }
                rarity = "C";
                break;
            case "BUncommon":
                if (rarity.equals("U")) {
                    rarity = "";
                    return false;
                }
                rarity = "U";
                break;
            case "BRare":
                if (rarity.equals("R")) {
                    rarity = "";
                    return false;
                }
                rarity = "R";
                break;
            case "BMythic":
                if (rarity.equals("M")) {
                    rarity = "";
                    return false;
                }
                rarity = "M";
                break;
            default:
                rarity = "";
                break;
        }
        return true;
    }

    private void selectColor(String what) {
        TextraButton B = colorButtons.get(what);
        switch (what) {
            case "BColorless":
                if (B.getColor().equals(Color.RED)) B.setColor(Color.WHITE);
                else {
                    for (Map.Entry<String, TextraButton> BT : colorButtons.entrySet())
                        BT.getValue().setColor(Color.WHITE);
                    B.setColor(Color.RED);
                }
                break;
            case "BBlack":
            case "BBlue":
            case "BGreen":
            case "BRed":
            case "BWhite":
                if (B.getColor().equals(Color.RED)) B.setColor(Color.WHITE);
                else B.setColor(Color.RED);
                break;

        }
    }

    private boolean selectCost(String what) {
        for (Map.Entry<String, TextraButton> B : costButtons.entrySet())
            B.getValue().setColor(Color.WHITE);
        switch (what) {
            case "B02":
                if (cost_low == 0 && cost_high == 2) {
                    cost_low = -1;
                    cost_high = 9999;
                    return false;
                }
                cost_low = 0;
                cost_high = 2;
                break;
            case "B35":
                if (cost_low == 3 && cost_high == 5) {
                    cost_low = -1;
                    cost_high = 9999;
                    return false;
                }
                cost_low = 3;
                cost_high = 5;
                break;
            case "B68":
                if (cost_low == 6 && cost_high == 8) {
                    cost_low = -1;
                    cost_high = 9999;
                    return false;
                }
                cost_low = 6;
                cost_high = 8;
                break;
            case "B9X":
                if (cost_low == 9 && cost_high == 9999) {
                    cost_low = -1;
                    cost_high = 9999;
                    return false;
                }
                cost_low = 9;
                cost_high = 9999;
                break;
            default:
                cost_low = -1;
                break;
        }
        return true;
    }

    @Override
    public void enter() {
        reset();
        loadEditions(); //just to be safe since it's preloaded, if somehow edition is null, then reload it
        editionList.clearListeners();
        editionList.clearItems();
        editionList.setItems(visibleEditions().toArray(new CardEdition[0]));
        editionList.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                CardEdition E = editionList.getSelected();
                edition = E.getCode();
                editionList.setColor(Color.RED);
                filterResults();
            }
        });
        editionList.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (editionList.isDisabled()) {
                    return;
                }

                editionList.showScrollPane();
            }
        });
        editionList.setColor(Color.WHITE);
        filterResults();
        super.enter();
    }


    public void filterResults() {
        Iterable<PaperCard> P = RewardData.getAllCards();
        float totalCost = basePrice * Current.player().goldModifier();
        final List<String> colorFilter = new ArrayList<>();
        for (Map.Entry<String, TextraButton> B : colorButtons.entrySet())
            switch (B.getKey()) {
                case "BColorless":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("Colorless");
                    continue;
                case "BBlack":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("Black");
                    break;
                case "BBlue":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("Blue");
                    break;
                case "BGreen":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("Green");
                    break;
                case "BRed":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("Red");
                    break;
                case "BWhite":
                    if (B.getValue().getColor().equals(Color.RED)) colorFilter.add("White");
                    break;
            }
        // Progressive Set Unlocks (2026-08-12 review finding): visibleEditions() only filters
        // what the DROPDOWN offers - with the dropdown untouched (edition == "", the default)
        // nothing below constrained the pool at all, so the smith was a full bypass of the
        // progression lock (and dodged the 4x edition surcharge). The pool itself must honor
        // unlockedEditions whenever the feature is on, independent of the dropdown state.
        //
        // Which edition list, fixed 2026-08-14 (user report: an AI-colored capital's Spellsmith
        // was showing the PLAYER's own unlocked editions, not that color's own dealt 1/5 shard -
        // every other edition-restricted system already branches on this exact same check, see
        // EditionProgression.restrictShopRewardsForCurrentTown()). Player-owned towns/Capitol
        // keep the player's own unlockedEditions (unchanged); everywhere else uses the current
        // town's color's own shard, falling back to the neutral shard if no color match.
        // MapStage's own "spellsmith" collision case already bars entry entirely below Happy
        // reputation with that color, so reaching this point at all implies access is allowed.
        Collection<String> restriction = currentEditionRestriction();
        final Set<String> unlockedOnly = restriction != null ? new HashSet<>(restriction) : null;
        P = StreamUtil.stream(P).filter(input -> {
            //L|Basic Land, C|Common, U|Uncommon, R|Rare, M|Mythic Rare, S|Special, N|None
            if (input == null) return false;
            // Round 372 (the user: "the entire Print count ... needs to be part of each set"): a card qualifies when it
            // has a PRINTING in a set open here (or in the picked set) - was: when its one pool printing was, which
            // showed Amonkhet as 29 of its 254 cards.
            if (!edition.isEmpty()) {
                if (unlockedOnly != null && !unlockedOnly.contains(edition)) return false;
                if (!forge.adventure.util.PrintingIndex.namesIn(edition).contains(input.getName())) return false;
            } else if (unlockedOnly != null && !forge.adventure.util.PrintingIndex.printedInAny(input.getName(), unlockedOnly)) {
                return false;
            }
            final CardEdition cardEdition = FModel.getMagicDb().getEditions().get(edition);

            // Use the rarity of the card from the filtered set.
            CardRarity inputRarity = input.getRarity();
            if (cardEdition != null)  {
                List<EditionEntry> cardsInSet = cardEdition.getCardInSet(input.getName());
            	if (cardsInSet.size() == 0) return false;
            	inputRarity = cardsInSet.get(0).rarity();
            }
            if (!rarity.isEmpty()) if (!inputRarity.toString().equals(rarity)) return false;
            if (colorFilter.size() > 0)
                if (input.getRules().getColor() != ColorSet.fromNames(colorFilter)) return false;
            if (cost_low > -1) {
                if (!(input.getRules().getManaCost().getCMC() >= cost_low && input.getRules().getManaCost().getCMC() <= cost_high))
                    return false;
            }
            return true;
        }).collect(Collectors.toList());
        //Stream method is very fast, might not be necessary to precache anything.
        if (!edition.isEmpty())
            totalCost *= EDITION_MULT; //Edition select cost multiplier. This is a huge factor, so it's most expensive.
        if (colorFilter.size() > 0)
            totalCost *= Math.min(colorFilter.size() * COLOR_MULT, COLOR_MAX); //Color filter cost multiplier.
        if (!rarity.isEmpty()) { //Rarity cost multiplier.
            switch (rarity) {
                case "C":
                    totalCost *= RARITY_MULT[0];
                    break;
                case "U":
                    totalCost *= RARITY_MULT[1];
                    break;
                case "R":
                    totalCost *= RARITY_MULT[2];
                    break;
                case "M":
                    totalCost *= RARITY_MULT[3];
                    break;
                default:
                    break;
            }
        }
        if (cost_low > -1) totalCost *= COST_MULT; //And CMC cost multiplier.

        cardPool = StreamUtil.stream(P).collect(Collectors.toList());
        poolSize.setText(((cardPool.size() > 0 ? "[/][FOREST]" : "[/][RED]")) + cardPool.size() + " possible card" + (cardPool.size() > 1 ? "s" : ""));
        currentPrice = (int) totalCost;
        currentShardPrice = (int) (totalCost * SHARD_SHARE); //Intentionally rounding up via the cast to int
        pullUsingGold.setText("[+Pull][+goldcoin] "+ currentPrice);
        pullUsingShards.setText("[+Pull][+shards]" + currentShardPrice);
        pullUsingGold.setDisabled(!(cardPool.size() > 0) || Current.player().getGold() < totalCost);
        pullUsingShards.setDisabled(!(cardPool.size() > 0) || Current.player().getShards() < currentShardPrice);
        editionList.setUserObject(edition);
    }

    public void pullCard(boolean usingShards) {
        paidInShards = usingShards;
        lockedShardPrice = currentShardPrice;
        lockedPrice = currentPrice;
        PaperCard P = cardPool.get(MyRandom.getRandom().nextInt(cardPool.size())); //Don't use the standard RNG.
        currentReward = null;
        // Printing restriction (2026-08-15, printing-leak audit): the variant re-rolls below can
        // return a printing from ANY edition (getCardByName() ignores this scene's own edition
        // restriction entirely), silently undoing the pool restriction for the DISPLAYED/granted
        // card. Snap the final pick back to a restricted-list printing whenever one exists - a
        // no-op when no restriction applies (null/empty list) or the pick is already in-list.
        java.util.Collection<String> restriction = currentEditionRestriction();
        String[] restrictionArray = restriction == null ? null : restriction.toArray(new String[0]);
        // Round 372: a picked set is paid for (the 4x surcharge), so the card is ALWAYS that set's printing - with
        // variants off this used to keep any printing inside the restriction.
        PaperCard inSet = edition.isEmpty() ? null : FModel.getMagicDb().getCommonCards().getCard(P.getCardName(), edition);
        if (inSet != null) {
            currentReward = new Reward(inSet);
        } else if (Config.instance().getSettingData().useAllCardVariants) {
            PaperCard variant;
            if (!edition.isEmpty()) {
                variant = CardUtil.getCardByNameAndEdition(P.getCardName(), edition);
            } else {
                variant = CardUtil.getCardByName(P.getCardName()); // grab any random variant if no set preference is specified
            }
            if (variant == null)
                variant = P;
            currentReward = new Reward(CardUtil.remapToEditionList(variant, restrictionArray, MyRandom.getRandom()));
        } else {
            currentReward = new Reward(CardUtil.remapToEditionList(P, restrictionArray, MyRandom.getRandom()));
        }
        removeRewardActor();
        rewardActor = new RewardActor(currentReward, true, null, true);
        stage.addActor(rewardActor);
        rewardActor.setBounds(rewardDummy.getX(), rewardDummy.getY(), rewardDummy.getWidth(), rewardDummy.getHeight());
        rewardActor.flip(); //Make it flip so it draws visual attention, why not.

        // TFR round 932 (Fable P2-4, the user's pick; spellsmithPaysFirst): the pull is paid before the card shows, and the
        // card is kept - no Decline. Shown first, a pull was a lottery: decline what sold for less, for 10%, keep the rest.
        paidAtPull = Config.instance().getConfigData().spellsmithPaysFirst;
        if (paidAtPull) {
            payPull();
            System.out.println("[TFR-Spellsmith] pulled " + currentReward.getCard().getName() + " for " + (paidInShards
                    ? lockedShardPrice + " shards" : lockedPrice + " gold") + ", paid before the reveal");
        }
        acceptReward.setVisible(true);
        declineReward.setVisible(!paidAtPull);

        disableFilterAndPullButtons();
    }

    /** Round 932: true while the shown card was paid for at the pull (spellsmithPaysFirst). */
    private boolean paidAtPull;

    private void payPull() {
        if (paidInShards) {
            Current.player().takeShards(lockedShardPrice);
        } else {
            Current.player().takeGold(lockedPrice);
        }
    }

    private void acceptSmithing() {
        if (!paidAtPull) // round 932: else paid at the pull
            payPull();
        paidAtPull = false;

        Current.player().addReward(currentReward);

        clearReward();
        updateFilterAndPullButtons();
    }

    private void declineSmithing() {
        // Decline the smith reward for 10% of original price
        float priceAdjustment = .10f;
        if (paidInShards) {
            Current.player().takeShards((int)(lockedShardPrice * priceAdjustment));
        } else {
            Current.player().takeGold((int)(lockedPrice * priceAdjustment));
        }

        clearReward();
        updateFilterAndPullButtons();
    }

    /** Round 923: a pulled card with no art or a back face draws into a frame buffer its actor owns, so the actor is
     *  disposed as it leaves. removeTooltip hides its tooltip first; nothing else draws the actor. */
    private void removeRewardActor() {
        if (rewardActor == null)
            return;
        rewardActor.removeTooltip();
        rewardActor.remove();
        rewardActor = null;
    }

    private void clearReward() {
        removeRewardActor();
        currentReward = null;
    }


    private void updateFilterAndPullButtons() {
        pullUsingGold.setDisabled(Current.player().getGold() < currentPrice);
        pullUsingShards.setDisabled(Current.player().getShards() < currentShardPrice);

        acceptReward.setVisible(false);
        declineReward.setVisible(false);

        exitSmith.setDisabled(false);
        reset.setDisabled(false);
        editionList.setDisabled(false);

        for(TextraButton button : rarityButtons.values()) {
            button.setDisabled(false);
        }

        for(TextraButton button : colorButtons.values()) {
            button.setDisabled(false);
        }

        for(TextraButton button : costButtons.values()) {
            button.setDisabled(false);
        }
    }

    private void disableFilterAndPullButtons() {
        pullUsingGold.setDisabled(true);
        pullUsingShards.setDisabled(true);

        exitSmith.setDisabled(true);
        reset.setDisabled(true);
        editionList.setDisabled(true);

        for(TextraButton button : rarityButtons.values()) {
            button.setDisabled(true);
        }

        for(TextraButton button : colorButtons.values()) {
            button.setDisabled(true);
        }

        for(TextraButton button : costButtons.values()) {
            button.setDisabled(true);
        }
    }
}
