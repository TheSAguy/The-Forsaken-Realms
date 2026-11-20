package forge.adventure.util;

import forge.card.CardRarity;
import forge.card.CardRules;
import forge.deck.CardPool;
import forge.item.PaperCard;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * TFR round 1061: the [TFR-Duel] line's counters= / counterKinds= count. The cards are read from the shipped card
 * scripts, so a script change that moves a counterspell's API or TargetType shows up here.
 */
public class DuelDeckCountersTest {
    private static final String CARDS = "../forge-gui/res/cardsfolder/";

    private static PaperCard card(String path) throws Exception {
        File f = new File(CARDS + path);
        AssertJUnit.assertTrue("card script at " + f.getAbsolutePath(), f.exists());
        CardRules rules = CardRules.fromScript(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8));
        return new PaperCard(rules, "TST", CardRarity.Common);
    }

    @Test
    public void spellTargetingCountersCount() throws Exception {
        for (String c : new String[]{"c/counterspell.txt", "m/mana_leak.txt", "n/negate.txt", "f/force_spike.txt",
                "m/mystic_snake.txt"})
            AssertJUnit.assertTrue(c, DuelDeckCounters.isCounterspell(card(c).getRules()));
    }

    @Test
    public void abilityOnlyCountersAndOtherCardsDoNot() throws Exception {
        AssertJUnit.assertFalse("Stifle counters abilities only",
                DuelDeckCounters.isCounterspell(card("s/stifle.txt").getRules()));
        for (String c : new String[]{"l/lightning_bolt.txt", "g/grizzly_bears.txt", "i/island.txt"})
            AssertJUnit.assertFalse(c, DuelDeckCounters.isCounterspell(card(c).getRules()));
    }

    @Test
    public void lineRule() {
        AssertJUnit.assertTrue(DuelDeckCounters.countersSpell("SP$ Counter | TargetType$ Spell | ValidTgts$ Card"));
        AssertJUnit.assertTrue(DuelDeckCounters.countersSpell("DB$ Counter | TargetType$ Activated,Spell | ValidTgts$ Card"));
        AssertJUnit.assertFalse(DuelDeckCounters.countersSpell("SP$ Counter | TargetType$ Activated,Triggered"));
        AssertJUnit.assertFalse("PutCounter is not Counter",
                DuelDeckCounters.countersSpell("AB$ PutCounter | CounterType$ P1P1 | TargetType$ Spell"));
        AssertJUnit.assertFalse(DuelDeckCounters.countersSpell("SP$ DealDamage | NumDmg$ 3"));
        AssertJUnit.assertFalse(DuelDeckCounters.countersSpell(null));
    }

    @Test
    public void countsCopiesAndKindsInTheMainDeck() throws Exception {
        CardPool main = new CardPool();
        main.add(card("c/counterspell.txt"), 4);
        main.add(card("m/mana_leak.txt"), 2);
        main.add(card("s/stifle.txt"), 1);
        main.add(card("i/island.txt"), 20);
        int[] c = DuelDeckCounters.count(main);
        AssertJUnit.assertEquals("copies", 6, c[0]);
        AssertJUnit.assertEquals("kinds", 2, c[1]);
        AssertJUnit.assertEquals(0, DuelDeckCounters.count(new CardPool())[0]);
        AssertJUnit.assertEquals(0, DuelDeckCounters.count(null)[1]);
    }
}
