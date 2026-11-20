package forge.ai.simulation;

import org.testng.AssertJUnit;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import forge.ai.ComputerUtilCost;
import forge.game.card.Card;
import forge.game.spellability.SpellAbility;
import forge.game.trigger.Trigger;
import forge.game.zone.ZoneType;

/**
 * Kogla and Yidaro (an enters trigger that is a Charm with a targeted fight mode, and a {@code Discard<1/CARDNAME>}
 * ability from the hand): rendering its text must not throw when the modes have no activating player yet.
 * {@code ComputerUtilCost.checkDiscardCost} read the whole card's text to look for "Bloodrush", which reached
 * {@code CharmEffect.makePossibleOptions}, which counted the fight mode's candidates through a null activating player
 * (NPE in {@code TargetRestrictions.getAllCandidates}). The AI's eval thread died and it lost that priority (TFR round
 * 1058's bench: 45 throws in one game, after Etali, Primal Storm cast a fresh copy from exile).
 */
public class CharmTextWithoutActivatorTest extends FlatMcTestBase {

    @BeforeMethod
    public void setUp() {
        setUpGame();
    }

    /** A Kogla in hand whose trigger's modes have lost their activating player, as the fresh copy in the bench had. */
    private Card koglaWithoutActivator() {
        put("Grizzly Bears", opp, ZoneType.Battlefield); // a creature the fight mode could target
        final Card kogla = put("Kogla and Yidaro", ai, ZoneType.Hand);
        for (final Trigger t : kogla.getTriggers()) {
            final SpellAbility charm = t.ensureAbility();
            if (charm != null) {
                charm.setActivatingPlayer(null); // trickles down to the Charm's Choices
            }
        }
        return kogla;
    }

    @Test
    public void aCharmTriggerWithNoActivatorStillRendersItsText() {
        final Card kogla = koglaWithoutActivator();
        final String text = kogla.getAbilityText();
        AssertJUnit.assertTrue(text, text.contains("fights target creature you don't control"));
    }

    @Test
    public void theDiscardCostCheckDoesNotRenderTheCardText() {
        final Card kogla = koglaWithoutActivator();
        SpellAbility discard = null;
        for (final SpellAbility sa : kogla.getSpellAbilities()) {
            if (sa.isActivatedAbility()) {
                discard = sa;
            }
        }
        AssertJUnit.assertNotNull(discard);
        discard.setActivatingPlayer(ai);
        // Kogla is not a bloodrush card: costing its own discard is a real question, and it must be answered, not thrown
        ComputerUtilCost.checkDiscardCost(ai, discard.getPayCosts(), kogla, discard);
    }

    @Test
    public void aBloodrushCardStillPaysWithItself() {
        final Card rampager = put("Ghor-Clan Rampager", ai, ZoneType.Hand);
        SpellAbility bloodrush = null;
        for (final SpellAbility sa : rampager.getSpellAbilities()) {
            if (sa.isActivatedAbility()) {
                bloodrush = sa;
            }
        }
        AssertJUnit.assertNotNull(bloodrush);
        bloodrush.setActivatingPlayer(ai);
        AssertJUnit.assertTrue(ComputerUtilCost.checkDiscardCost(ai, bloodrush.getPayCosts(), rampager, bloodrush));
    }
}
