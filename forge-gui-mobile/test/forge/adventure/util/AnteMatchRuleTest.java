package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * TFR round 1066 (notes/logs-1119c.md P3-41): a won best-of-3 with a lost game must not cost that game's ante card; a
 * lost match still does.
 */
public class AnteMatchRuleTest {
    private static List<String> cards(String... names) {
        return new ArrayList<>(Arrays.asList(names));
    }

    /** The report: lost game 1 (Squirrel Nest), won games 2 and 3. */
    @Test
    public void aWonMatchKeepsTheLostGamesCard() {
        List<String> lost = cards("Squirrel Nest");
        AssertJUnit.assertEquals(1, AnteMatchRule.keepLostCardsOnMatchWin(true, false, lost));
        AssertJUnit.assertTrue(lost.isEmpty());
    }

    @Test
    public void aLostMatchStillLosesEveryCard() {
        List<String> lost = cards("Squirrel Nest", "Llanowar Elves");
        AssertJUnit.assertEquals(0, AnteMatchRule.keepLostCardsOnMatchWin(false, false, lost));
        AssertJUnit.assertEquals(cards("Squirrel Nest", "Llanowar Elves"), lost);
    }

    @Test
    public void aDrawIsLeftAlone() {
        List<String> lost = cards("Squirrel Nest");
        AssertJUnit.assertEquals(0, AnteMatchRule.keepLostCardsOnMatchWin(true, true, lost));
        AssertJUnit.assertEquals(1, lost.size());
    }

    @Test
    public void aCleanWinChangesNothing() {
        List<String> lost = cards();
        AssertJUnit.assertEquals(0, AnteMatchRule.keepLostCardsOnMatchWin(true, false, lost));
        AssertJUnit.assertEquals(0, AnteMatchRule.keepLostCardsOnMatchWin(true, false, null));
    }
}
