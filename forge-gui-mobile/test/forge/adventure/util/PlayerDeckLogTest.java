package forge.adventure.util;

import forge.card.CardRarity;
import forge.card.CardRules;
import forge.deck.Deck;
import forge.deck.DeckSection;
import forge.item.PaperCard;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * TFR round 1067: the [TFR-PlayerDeck] line and the deck= hash. Cards come from the shipped card scripts.
 */
public class PlayerDeckLogTest {
    private static final String CARDS = "../forge-gui/res/cardsfolder/";

    private static PaperCard card(String path, String set) throws Exception {
        File f = new File(CARDS + path);
        AssertJUnit.assertTrue("card script at " + f.getAbsolutePath(), f.exists());
        CardRules rules = CardRules.fromScript(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8));
        return new PaperCard(rules, set, CardRarity.Common);
    }

    private static Deck redDeck() throws Exception {
        Deck d = new Deck("test");
        d.getMain().add(card("m/mountain.txt", "TST"), 20);
        d.getMain().add(card("l/lightning_bolt.txt", "TST"), 4);
        d.getMain().add(card("g/grizzly_bears.txt", "TST"), 4);
        return d;
    }

    @Test
    public void format() throws Exception {
        Deck d = redDeck();
        d.getOrCreate(DeckSection.Sideboard).add(card("n/negate.txt", "TST"), 2);
        AssertJUnit.assertEquals("Main: 4 Grizzly Bears; 4 Lightning Bolt; 20 Mountain | Sideboard: 2 Negate",
                PlayerDeckLog.cardList(d));
        String line = PlayerDeckLog.line(d);
        AssertJUnit.assertEquals("[TFR-PlayerDeck] deck=" + PlayerDeckLog.hash(d) + " main=28 sideboard=2 | "
                + "Main: 4 Grizzly Bears; 4 Lightning Bolt; 20 Mountain | Sideboard: 2 Negate", line);
        AssertJUnit.assertTrue(PlayerDeckLog.hash(d).matches("[0-9a-f]{8}"));
    }

    @Test
    public void sameDeckSameHashOneCardChangedNewHash() throws Exception {
        Deck a = redDeck(), b = redDeck();
        AssertJUnit.assertEquals(PlayerDeckLog.hash(a), PlayerDeckLog.hash(b));
        // two printings of one card are one entry: the hash does not see sets
        Deck c = new Deck("other name");
        c.getMain().add(card("m/mountain.txt", "AAA"), 12);
        c.getMain().add(card("m/mountain.txt", "BBB"), 8);
        c.getMain().add(card("g/grizzly_bears.txt", "CCC"), 4);
        c.getMain().add(card("l/lightning_bolt.txt", "DDD"), 4);
        AssertJUnit.assertEquals(PlayerDeckLog.hash(a), PlayerDeckLog.hash(c));
        // one card changed
        b.getMain().remove(card("m/mountain.txt", "TST"), 1);
        b.getMain().add(card("n/negate.txt", "TST"), 1);
        AssertJUnit.assertFalse(PlayerDeckLog.hash(a).equals(PlayerDeckLog.hash(b)));
        // the same cards moved to the sideboard are a different deck
        Deck s = redDeck();
        s.getMain().remove(card("l/lightning_bolt.txt", "TST"), 1);
        s.getOrCreate(DeckSection.Sideboard).add(card("l/lightning_bolt.txt", "TST"), 1);
        AssertJUnit.assertFalse(PlayerDeckLog.hash(a).equals(PlayerDeckLog.hash(s)));
    }

    @Test
    public void printedOnlyWhenTheDeckChanges() throws Exception {
        PlayerDeckLog.resetForTest();
        String[] h = {null};
        Deck a = redDeck();
        AssertJUnit.assertNotNull(PlayerDeckLog.lineIfNew(a, h));
        AssertJUnit.assertEquals(PlayerDeckLog.hash(a), h[0]);
        AssertJUnit.assertNull("same deck again", PlayerDeckLog.lineIfNew(redDeck(), h));
        AssertJUnit.assertEquals(PlayerDeckLog.hash(a), h[0]);
        Deck b = redDeck();
        b.getMain().add(card("n/negate.txt", "TST"), 1);
        AssertJUnit.assertNotNull("changed deck", PlayerDeckLog.lineIfNew(b, h));
        AssertJUnit.assertNotNull("back to the first deck", PlayerDeckLog.lineIfNew(a, h));
        AssertJUnit.assertNull(PlayerDeckLog.lineIfNew(null, h));
        AssertJUnit.assertEquals("?", h[0]);
        AssertJUnit.assertNull(PlayerDeckLog.lineIfNew(new Deck("empty"), h));
        AssertJUnit.assertEquals("?", h[0]);
    }
}
