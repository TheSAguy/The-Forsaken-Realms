package forge.adventure.util;

import forge.game.player.GameLossReason;
import forge.game.player.PlayerOutcome;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * TFR round 1068 (logs-1120 P3-42): the [TFR-Duel] line's reason= word for every GameLossReason, and via= naming the
 * card behind an alternate win or a "loses the game" spell.
 */
public class DuelLossReasonTest {

    @Test
    public void everyLossReasonHasItsOwnWord() {
        // the four words from round 1047 stay as they are: review tally scripts read them
        AssertJUnit.assertEquals("life", SessionLog.lossReason(GameLossReason.LifeReachedZero));
        AssertJUnit.assertEquals("conceded", SessionLog.lossReason(GameLossReason.Conceded));
        AssertJUnit.assertEquals("decked", SessionLog.lossReason(GameLossReason.Milled));
        AssertJUnit.assertEquals("poison", SessionLog.lossReason(GameLossReason.Poisoned));
        // round 1068's split of the old "other"
        AssertJUnit.assertEquals("altwin", SessionLog.lossReason(GameLossReason.OpponentWon));
        AssertJUnit.assertEquals("spell", SessionLog.lossReason(GameLossReason.SpellEffect));
        AssertJUnit.assertEquals("commander", SessionLog.lossReason(GameLossReason.CommanderDamage));
        AssertJUnit.assertEquals("draw", SessionLog.lossReason(GameLossReason.IntentionalDraw));
        AssertJUnit.assertEquals("?", SessionLog.lossReason(null));
    }

    @Test
    public void noEnumValueFallsToOther() {
        // a value upstream adds later shows up here: give it its own word in SessionLog.lossReason
        for (GameLossReason r : GameLossReason.values())
            AssertJUnit.assertFalse(r + " maps to other", "other".equals(SessionLog.lossReason(r)));
    }

    @Test
    public void viaNamesTheCard() {
        // an alternate win: GameAction copies the winner's source into the loser's loseConditionSpell
        AssertJUnit.assertEquals(" via=\"Felidar Sovereign\"", SessionLog.viaField(
                PlayerOutcome.loss(GameLossReason.OpponentWon, "Felidar Sovereign"),
                PlayerOutcome.altWin("Felidar Sovereign")));
        // a "loses the game" spell
        AssertJUnit.assertEquals(" via=\"Phage the Untouchable\"", SessionLog.viaField(
                PlayerOutcome.loss(GameLossReason.SpellEffect, "Phage the Untouchable"), null));
        // the loser kept no card name: the winner's alternate-win source is the fallback
        AssertJUnit.assertEquals(" via=\"Laboratory Maniac\"", SessionLog.viaField(
                PlayerOutcome.loss(GameLossReason.OpponentWon, null), PlayerOutcome.altWin("Laboratory Maniac")));
        // no card behind it: no field at all
        AssertJUnit.assertEquals("", SessionLog.viaField(PlayerOutcome.loss(GameLossReason.LifeReachedZero, null), null));
        AssertJUnit.assertEquals("", SessionLog.viaField(PlayerOutcome.loss(GameLossReason.CommanderDamage, null),
                PlayerOutcome.win()));
        AssertJUnit.assertEquals("", SessionLog.viaField(PlayerOutcome.concede(), null));
        AssertJUnit.assertEquals("", SessionLog.viaField(null, null));
    }
}
