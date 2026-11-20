package forge.ai.tfr;

import java.util.List;

import org.testng.annotations.AfterMethod;
import org.testng.annotations.Test;

import com.google.common.collect.Lists;

import forge.ai.AITest;
import forge.ai.LobbyPlayerAi;
import forge.deck.Deck;
import forge.game.Game;
import forge.game.GameRules;
import forge.game.GameStage;
import forge.game.GameType;
import forge.game.Match;
import forge.game.ability.ApiType;
import forge.game.card.Card;
import forge.game.phase.PhaseType;
import forge.game.player.Player;
import forge.game.player.RegisteredPlayer;
import forge.game.spellability.SpellAbility;
import forge.game.zone.ZoneType;
import forge.localinstance.properties.ForgeConstants;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertNotNull;
import static org.testng.Assert.assertNull;
import static org.testng.Assert.assertTrue;

/**
 * TFR round 1055: rule fetch-life-guard costs the AI's hand spells to decide whether the fetched land is needed now.
 * A card that changed zones (a draw) is a new copy whose spells have no activating player until the AI's main loop
 * lists them, and the loop drops some spells before it does. Costing one of those threw in {@code CostAdjustment}
 * ({@code "activator" is null}; the 1.30 RC log, an Insane Badger duel with Prismatic Vista), and the rule's catch let
 * Forge's play stand. A fresh hand card here has the same null activator.
 *
 * <p>Run: {@code mvn -pl forge-gui-desktop -am test -Dtest=FetchLifeGuardTest -Dsurefire.failIfNoSpecifiedTests=false}</p>
 */
public class FetchLifeGuardTest extends AITest {
    private Boolean forcedBefore;

    @AfterMethod
    public void restoreRules() {
        TfrAiRules.force(forcedBefore);
    }

    /** P20's board with Beast Within in hand: AI at 6, Prismatic Vista (pay 1) into a 5/5, its main phase. */
    private Game board(final int forests) {
        forcedBefore = TfrAiRules.forced();
        final List<RegisteredPlayer> players = Lists.newArrayList();
        final Deck d = new Deck();
        players.add(new RegisteredPlayer(d).setPlayer(new LobbyPlayerAi("Opponent", null)));
        players.add(new RegisteredPlayer(d).setPlayer(TfrAiRules.newLobbyPlayer("Badger", null, ForgeConstants.AI_PROFILE_DIR)));
        final GameRules rules = new GameRules(GameType.Constructed);
        final Match match = new Match(rules, players, "FetchLifeGuardTest");
        final Game game = new Game(players, rules, match);
        final Player ai = game.getPlayers().get(1);
        game.setAge(GameStage.Play);
        game.getPhaseHandler().devModeSet(PhaseType.MAIN1, ai);
        game.getPhaseHandler().onStackResolved();
        TfrAiRules.force(true);

        final Player opp = game.getPlayers().get(0);
        ai.setLife(6, null);
        addCard("Gurmag Angler", opp);
        addCard("Prismatic Vista", ai);
        addCards("Forest", forests, ai);
        addCardToZone("Beast Within", ai, ZoneType.Hand);
        return game;
    }

    private static SpellAbility fetch(final Card vista, final Player ai) {
        for (final SpellAbility sa : vista.getSpellAbilities()) {
            if (sa.getApi() == ApiType.ChangeZone) {
                sa.setActivatingPlayer(ai); // the fetch itself is listed by the main loop, so it has its activator
                return sa;
            }
        }
        throw new AssertionError("Prismatic Vista has no ChangeZone ability");
    }

    private static SpellAbility handSpell(final Game game, final Player ai) {
        return ai.getCardsIn(ZoneType.Hand).getFirst().getSpells().getFirst();
    }

    @Test
    public void handSpellWithNoActivatorIsCostedAndTheLandKept() {
        final Game game = board(3);
        final Player ai = game.getPlayers().get(1);
        assertTrue(TfrAiRules.isOn(FetchLifeGuard.ID, ai), "the AI seat is a TFR seat with the rule on");
        final SpellAbility beastWithin = handSpell(game, ai);
        assertNull(beastWithin.getActivatingPlayer(), "precondition: a fresh hand card has no activating player");
        final Card vista = ai.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.getName().equals("Prismatic Vista"))
                .findFirst().orElse(null);
        assertNotNull(vista);
        final SpellAbility sa = fetch(vista, ai);

        // 6 - 1 = 5 life against a 5/5, and Beast Within can be cast with the three Forests: the land is not needed
        // now, so the rule keeps it. Before round 1055 this threw a NullPointerException in CostAdjustment.adjust.
        assertFalse(FetchLifeGuard.allow(ai, sa.getPayCosts(), vista, sa), "the rule keeps the Vista");
        assertEquals(beastWithin.getActivatingPlayer(), ai, "the hand spell was costed as the AI's");
    }

    @Test
    public void handSpellOneManaShortStillCracksTheLand() {
        final Game game = board(2);
        final Player ai = game.getPlayers().get(1);
        assertNull(handSpell(game, ai).getActivatingPlayer(), "precondition: a fresh hand card has no activating player");
        final Card vista = ai.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.getName().equals("Prismatic Vista"))
                .findFirst().orElse(null);
        assertNotNull(vista);
        final SpellAbility sa = fetch(vista, ai);

        // two Forests and a three-mana spell: the fetched land is the third mana, so the rule lets the AI crack it
        assertTrue(FetchLifeGuard.allow(ai, sa.getPayCosts(), vista, sa), "the land is needed now");
    }

    @Test
    public void alreadyUnderTheThreatCracksTheLand() {
        final Game game = board(3);
        final Player ai = game.getPlayers().get(1);
        ai.setLife(5, null);
        final Card vista = ai.getCardsIn(ZoneType.Battlefield).stream().filter(c -> c.getName().equals("Prismatic Vista"))
                .findFirst().orElse(null);
        assertNotNull(vista);
        final SpellAbility sa = fetch(vista, ai);

        // Round 1060: 5 life against a 5/5 before paying, so the 1 life changes nothing (round 1058's hunt, Tocasia's
        // Verdant Catacombs kept six turns): the rule lets the AI crack the land, though Beast Within is castable now.
        assertTrue(FetchLifeGuard.allow(ai, sa.getPayCosts(), vista, sa), "the payment crosses no threat");
    }
}
