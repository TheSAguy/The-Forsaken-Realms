package forge.adventure.scene;

import forge.card.CardRarity;
import forge.card.CardRules;
import forge.item.PaperCard;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * TFR round 1137 (logs-1216 P3-68: 3ccfa9a6's Arena champion Recaller of Ancestry paid a Mox Emerald). The champion's
 * "one rare from its deck" skips a banned card and pays the next rarest one. Cards come from the shipped card scripts.
 */
public class BeatenChampionBanTest {
    private static final String CARDS = "../forge-gui/res/cardsfolder/";
    private static final Set<String> BANNED = new HashSet<>(Arrays.asList("Mox Emerald", "Demonic Tutor"));

    private static PaperCard card(String path, CardRarity rarity) throws Exception {
        File f = new File(CARDS + path);
        AssertJUnit.assertTrue("card script at " + f.getAbsolutePath(), f.exists());
        CardRules rules = CardRules.fromScript(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8));
        return new PaperCard(rules, "LEA", rarity);
    }

    @Test
    public void aDeckWhoseOnlyRareIsMoxEmeraldPaysTheNextCard() throws Exception {
        PaperCard mox = card("m/mox_emerald.txt", CardRarity.Rare);
        PaperCard angel = card("s/serra_angel.txt", CardRarity.Uncommon);
        PaperCard elves = card("l/llanowar_elves.txt", CardRarity.Common);
        List<PaperCard> deck = Arrays.asList(mox, mox, angel, elves, elves);
        for (long seed = 0; seed < 50; seed++) {
            PaperCard paid = ArenaScene.BeatenChampion.rarestAllowed("Recaller of Ancestry", deck, BANNED, new Random(seed));
            AssertJUnit.assertEquals("Serra Angel", paid.getName());
        }
    }

    @Test
    public void withNoBanTheMoxIsTheRarestCard() throws Exception {
        PaperCard mox = card("m/mox_emerald.txt", CardRarity.Rare);
        PaperCard angel = card("s/serra_angel.txt", CardRarity.Uncommon);
        PaperCard paid = ArenaScene.BeatenChampion.rarestAllowed("Recaller of Ancestry", Arrays.asList(mox, angel),
                Collections.emptySet(), new Random(1));
        AssertJUnit.assertEquals("Mox Emerald", paid.getName());
    }

    @Test
    public void aDeckOfOnlyBannedCardsPaysNothing() throws Exception {
        PaperCard mox = card("m/mox_emerald.txt", CardRarity.Rare);
        AssertJUnit.assertNull(ArenaScene.BeatenChampion.rarestAllowed("Recaller of Ancestry", Arrays.asList(mox, mox),
                BANNED, new Random(1)));
    }
}
