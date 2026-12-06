package forge.adventure.data;

import forge.card.CardRarity;
import forge.card.CardType;
import forge.card.ColorSet;
import forge.card.MagicColor;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * TFR round 1129 (gnomedoom's Discord screenshot, 2026-12-05: Gaea's Cradle from Garruk's boss win). A reward that names
 * a banned card pays a substitute in a payout; a shop sells it as named, and so does a dialog's pick-one choice; a card
 * that is not banned is paid as named; deck building keeps what its list names.
 */
public class BannedNamedRewardTest {
    private static final Set<String> BANNED = new HashSet<>(Arrays.asList("Gaea's Cradle", "Black Lotus", "Mox Jet"));

    @Test
    public void aBannedNamedCardInAPayoutIsSubstituted() {
        AssertJUnit.assertNull(RewardData.honorScope());
        AssertJUnit.assertEquals(RewardData.NamedBan.SUBSTITUTE, RewardData.namedBanVerdict("Gaea's Cradle", false, BANNED));
        AssertJUnit.assertEquals(RewardData.NamedBan.SUBSTITUTE, RewardData.namedBanVerdict("Black Lotus", false, BANNED));
    }

    @Test
    public void theSameCardInAShopIsSoldAsNamed() {
        RewardData.NamedBan inShop = RewardData.honoringBannedNamedCards("shop PowerNine",
                () -> RewardData.namedBanVerdict("Black Lotus", false, BANNED));
        AssertJUnit.assertEquals(RewardData.NamedBan.HONORED, inShop);
        // the scope ends with the shop: the next payout substitutes again
        AssertJUnit.assertNull(RewardData.honorScope());
        AssertJUnit.assertEquals(RewardData.NamedBan.SUBSTITUTE, RewardData.namedBanVerdict("Black Lotus", false, BANNED));
    }

    @Test
    public void aDialogChoiceOffersItAsNamedToo() {
        AssertJUnit.assertEquals(RewardData.NamedBan.HONORED, RewardData.honoringBannedNamedCards("dialog choice",
                () -> RewardData.namedBanVerdict("Mox Jet", false, BANNED)));
    }

    @Test
    public void aCardThatIsNotBannedIsUnchangedEverywhere() {
        AssertJUnit.assertEquals(RewardData.NamedBan.AS_NAMED, RewardData.namedBanVerdict("Llanowar Elves", false, BANNED));
        AssertJUnit.assertEquals(RewardData.NamedBan.AS_NAMED, RewardData.honoringBannedNamedCards("shop Green1",
                () -> RewardData.namedBanVerdict("Llanowar Elves", false, BANNED)));
        AssertJUnit.assertEquals(RewardData.NamedBan.AS_NAMED, RewardData.namedBanVerdict("Gaea's Cradle", false,
                Collections.emptySet()));
        AssertJUnit.assertEquals(RewardData.NamedBan.AS_NAMED, RewardData.namedBanVerdict(null, false, BANNED));
    }

    @Test
    public void deckBuildingKeepsABannedCardItsListNames() {
        // generateAllCards passes isForEnemy = true for every generated deck; round 387 keeps a boss's Sol Ring in it
        AssertJUnit.assertEquals(RewardData.NamedBan.AS_NAMED, RewardData.namedBanVerdict("Black Lotus", true, BANNED));
    }

    @Test
    public void scopesNestAndAThrowStillEndsThem() {
        RewardData.honoringBannedNamedCards("shop outer", () -> {
            RewardData.honoringBannedNamedCards("dialog choice", () -> {
                AssertJUnit.assertEquals("dialog choice", RewardData.honorScope());
                return null;
            });
            AssertJUnit.assertEquals("shop outer", RewardData.honorScope());
            return null;
        });
        AssertJUnit.assertNull(RewardData.honorScope());
        try {
            RewardData.honoringBannedNamedCards("shop thrown", () -> {
                throw new IllegalStateException("stock failed");
            });
            AssertJUnit.fail("the throw should come through");
        } catch (IllegalStateException expected) {
            // the scope must not leak into the next payout
        }
        AssertJUnit.assertNull(RewardData.honorScope());
        AssertJUnit.assertEquals(RewardData.NamedBan.SUBSTITUTE, RewardData.namedBanVerdict("Mox Jet", false, BANNED));
    }

    @Test
    public void theSubstituteIsAskedForTheSameRarityColorsAndTypes() {
        // Gaea's Cradle: a colorless rare land, so the substitute is a colorless rare land from the reward's sets
        RewardData cradle = RewardData.substituteSpec(CardRarity.Rare, ColorSet.fromMask(0),
                Collections.singletonList(CardType.CoreType.Land), null);
        AssertJUnit.assertEquals("card", cradle.type);
        AssertJUnit.assertEquals(1, cradle.count);
        AssertJUnit.assertEquals("Rare", cradle.rarity[0]);
        AssertJUnit.assertEquals("Colorless", cradle.colorType);
        AssertJUnit.assertNull(cradle.colors);
        AssertJUnit.assertEquals("Land", cradle.cardTypes[0]);
        AssertJUnit.assertNull(cradle.editions);
        // Demonic Tutor in a reward pinned to two sets: a black uncommon sorcery from those sets
        String[] sets = {"LEA", "LEB"};
        RewardData tutor = RewardData.substituteSpec(CardRarity.Uncommon, ColorSet.fromMask(MagicColor.BLACK),
                Collections.singletonList(CardType.CoreType.Sorcery), sets);
        AssertJUnit.assertEquals("Uncommon", tutor.rarity[0]);
        AssertJUnit.assertEquals(Arrays.asList("black"), Arrays.asList(tutor.colors)); // MagicColor.toLongString
        AssertJUnit.assertTrue(tutor.matchAllColors);
        AssertJUnit.assertEquals("Sorcery", tutor.cardTypes[0]);
        AssertJUnit.assertSame(sets, tutor.editions);
    }

    @Test
    public void aPromoPrintTakesItsCardsRegularRarity() {
        AssertJUnit.assertEquals(CardRarity.Rare, RewardData.substituteRarity(CardRarity.Rare, null));
        AssertJUnit.assertEquals(CardRarity.MythicRare, RewardData.substituteRarity(CardRarity.Special,
                Arrays.asList(CardRarity.Special, CardRarity.MythicRare, CardRarity.Rare)));
        AssertJUnit.assertEquals(CardRarity.Rare, RewardData.substituteRarity(CardRarity.Special,
                Collections.singletonList(CardRarity.Special)));
    }
}
