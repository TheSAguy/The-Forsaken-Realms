package forge.ai;

import java.util.HashSet;
import java.util.Set;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import forge.StaticData;
import forge.game.Game;
import forge.game.card.Card;
import forge.game.player.Player;
import forge.game.spellability.SpellAbility;
import forge.game.undo.UndoManager;
import forge.game.zone.ZoneType;
import forge.item.PaperToken;
import forge.token.TokenDb;
import forge.util.MyRandom;

/**
 * Round 1112 (logs-1130 P3-52; the user: "Yes, token art only"): which printing a token wears is cosmetic, so picking
 * it must not count as the duel's randomness. Before this round TokenDb drew that pick from the game's MyRandom stream,
 * and any token maker (or the AI merely evaluating one) cleared Undo with "randomness used". Every other draw stays a
 * barrier.
 */
public class TfrTokenArtUndoTest extends AITest {

    private static final String SOLDIER = "w_1_1_soldier";

    private static int count(final Game game, final ZoneType zone, final String name) {
        int n = 0;
        for (final Card c : game.getCardsIn(zone)) {
            if (c.getName().equals(name)) {
                n++;
            }
        }
        return n;
    }

    /** Every TokenDb pick path (an edition's own printings, the fallback over all editions) leaves MyRandom alone. */
    @Test
    public void tokenArtPicksDrawNothingFromTheGameStream() {
        initAndCreateGame();
        final TokenDb db = (TokenDb) StaticData.instance().getAllTokens();
        final long before = MyRandom.callCount();
        final Set<String> printings = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            final PaperToken inSet = db.getToken(SOLDIER, "THS");   // Theros prints two soldier tokens: the L186 pick
            AssertJUnit.assertNotNull(inSet);
            printings.add(inSet.getCollectorNumber() + "/" + inSet.getArtist());
            AssertJUnit.assertNotNull(db.getToken(SOLDIER));      // no edition: the fallback over every edition
        }
        final long draws = MyRandom.callCount() - before;
        System.out.println("[token-art] MyRandom draws for 400 token lookups: " + draws + "; THS printings seen: " + printings);
        AssertJUnit.assertEquals("token art picks draw nothing from the game's stream", 0, draws);
        AssertJUnit.assertTrue("the art is still picked at random: " + printings, printings.size() >= 2);
    }

    /** A real token maker (Raise the Alarm, two Soldiers) resolves and Undo is still offered, and takes it all back. */
    @Test
    public void aTokenMakerKeepsUndo() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        final Card p1 = addCard("Plains", you);
        final Card p2 = addCard("Plains", you);
        final Card alarm = addCardToZone("Raise the Alarm", you, ZoneType.Hand);
        game.getAction().checkStateEffects(true);

        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.SINGLE_STEP);
        um.checkpoint(game, you);                       // the prompt before the cast
        final long before = MyRandom.callCount();
        final SpellAbility sa = alarm.getSpellAbilities().get(0);
        sa.setActivatingPlayer(you);
        ComputerUtil.playStack(sa, you, game);
        game.getStack().resolveStack();                 // resolved here, with no AI priority pass in between
        game.getAction().checkStateEffects(true);
        final long draws = MyRandom.callCount() - before;
        final int soldiers = count(game, ZoneType.Battlefield, "Soldier Token");
        System.out.println("[token-art] Raise the Alarm: soldiers=" + soldiers + " MyRandom draws=" + draws);
        AssertJUnit.assertEquals("two Soldier tokens", 2, soldiers);
        AssertJUnit.assertEquals("making the tokens drew nothing from the game's stream", 0, draws);

        um.checkpoint(game, you);                       // the prompt after it resolved
        System.out.println("[token-art] after the tokens: canUndo=" + um.canUndo(you) + " whyNot=" + um.whyNot());
        AssertJUnit.assertTrue("undo is offered after a token maker: " + um.whyNot(), um.canUndo(you));
        AssertJUnit.assertTrue(um.undo(game));
        AssertJUnit.assertEquals("the Soldiers are gone", 0, count(game, ZoneType.Battlefield, "Soldier Token"));
        AssertJUnit.assertEquals("Raise the Alarm is back in hand", 1, count(game, ZoneType.Hand, "Raise the Alarm"));
        AssertJUnit.assertFalse("the Plains untapped", p1.isTapped() || p2.isTapped());
    }

    /** Control: any other draw on the game's stream is still a barrier. */
    @Test
    public void anyOtherDrawStillBlocksUndo() {
        final Game game = initAndCreateGame();
        final Player you = game.getPlayers().get(1);
        addCard("Plains", you);
        final UndoManager um = game.getUndoManager();
        um.setMode(UndoManager.Mode.FREE);
        um.checkpoint(game, you);
        um.checkpoint(game, you);
        AssertJUnit.assertTrue("a step to undo with no draw: " + um.whyNot(), um.canUndo(you));

        um.checkpoint(game, you);
        StaticData.instance().getAllTokens().getToken(SOLDIER, "THS");   // cosmetic: no barrier
        MyRandom.getRandom().nextInt(6);                                // a die roll: a barrier
        um.checkpoint(game, you);
        System.out.println("[token-art] after a die roll: canUndo=" + um.canUndo(you) + " whyNot=" + um.whyNot());
        AssertJUnit.assertFalse("a random draw still blocks undo", um.canUndo(you));
        AssertJUnit.assertTrue(um.whyNot(), um.whyNot().startsWith("randomness used (1 draws"));
    }
}
