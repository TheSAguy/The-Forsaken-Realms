package forge.adventure.util;

import forge.card.CardRarity;
import forge.card.CardRules;
import forge.card.MagicColor;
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
import java.util.Set;

/**
 * TFR round 1137 (logs-1216 P3-68: the Temple's weekly offering paid the commander-only Guild Artisan and Scion of
 * Halaster). A banned card in an unlocked set is never in the Temple's pool, which the weekly offering and the Wrath
 * Hunt's prize both draw from. Cards come from the shipped card scripts.
 */
public class TemplePoolBanTest {
    private static final String CARDS = "../forge-gui/res/cardsfolder/";
    private static final Set<String> BANNED = new HashSet<>(Arrays.asList("Demonic Tutor", "Mox Emerald"));

    private static PaperCard card(String path, CardRarity rarity) throws Exception {
        File f = new File(CARDS + path);
        AssertJUnit.assertTrue("card script at " + f.getAbsolutePath(), f.exists());
        CardRules rules = CardRules.fromScript(Files.readAllLines(f.toPath(), StandardCharsets.UTF_8));
        return new PaperCard(rules, "LEA", rarity);
    }

    @Test
    public void demonicTutorInAnUnlockedSetIsNeverOffered() throws Exception {
        PaperCard tutor = card("d/demonic_tutor.txt", CardRarity.Rare);
        PaperCard vampire = card("s/sengir_vampire.txt", CardRarity.Rare);
        List<PaperCard> inSets = Arrays.asList(tutor, vampire, tutor);
        List<PaperCard> pool = TempleOfferings.pool(inSets, MagicColor.BLACK, CardRarity.Rare, BANNED);
        AssertJUnit.assertEquals(1, pool.size());
        AssertJUnit.assertEquals("Sengir Vampire", pool.get(0).getName());
    }

    @Test
    public void aPoolOfOnlyBannedCardsIsEmpty() throws Exception {
        PaperCard tutor = card("d/demonic_tutor.txt", CardRarity.Rare);
        AssertJUnit.assertTrue(TempleOfferings.pool(Arrays.asList(tutor), MagicColor.BLACK, CardRarity.Rare, BANNED).isEmpty());
    }

    @Test
    public void withNoBanTheTutorIsOffered() throws Exception {
        PaperCard tutor = card("d/demonic_tutor.txt", CardRarity.Rare);
        PaperCard vampire = card("s/sengir_vampire.txt", CardRarity.Rare);
        Set<String> names = new HashSet<>();
        for (PaperCard c : TempleOfferings.pool(Arrays.asList(tutor, vampire), MagicColor.BLACK, CardRarity.Rare,
                Collections.emptySet()))
            names.add(c.getName());
        AssertJUnit.assertEquals(new HashSet<>(Arrays.asList("Demonic Tutor", "Sengir Vampire")), names);
    }
}
