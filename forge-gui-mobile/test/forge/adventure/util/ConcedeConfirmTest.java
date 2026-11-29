package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Collections;
import java.util.List;

/**
 * TFR round 1103: the week-1 Concede confirm. Week 1 (days 1-7) with the plane's switch rewords stock's one confirm;
 * week 2 on, New Game+ and a plane without the switch keep stock's words. The switch is read from the plane's own
 * config.json, since a misspelled key there fails silently at runtime.
 */
public class ConcedeConfirmTest {
    @Test
    public void weekGate() {
        AssertJUnit.assertTrue(ConcedeConfirm.due(true, 1, false));
        AssertJUnit.assertFalse("week 2", ConcedeConfirm.due(true, 2, false));
        AssertJUnit.assertFalse("week 9", ConcedeConfirm.due(true, 9, false));
        AssertJUnit.assertFalse("no world", ConcedeConfirm.due(true, 0, false));
        AssertJUnit.assertFalse("New Game+", ConcedeConfirm.due(true, 1, true));
        AssertJUnit.assertFalse("stock plane", ConcedeConfirm.due(false, 1, false));
    }

    @Test
    public void weekBoundaryIsDay8() {
        // the [TFR-EarlyLife] week: SpawnTierWeighting.currentWeek is 1 + (day - 1) / 7
        for (int day = 1; day <= 7; day++)
            AssertJUnit.assertEquals("day " + day, 1, 1 + (day - 1) / 7);
        AssertJUnit.assertEquals(2, 1 + (8 - 1) / 7);
    }

    @Test
    public void words() {
        String plain = ConcedeConfirm.message(Collections.emptyList());
        AssertJUnit.assertTrue(plain, plain.contains("counts as a loss"));
        AssertJUnit.assertFalse(plain, plain.contains("ante"));
        String ante = ConcedeConfirm.message(List.of("Llanowar Elves"));
        AssertJUnit.assertTrue(ante, ante.contains("Your ante card goes to the enemy: Llanowar Elves."));
    }

    @Test
    public void tfrPlaneTurnsItOn() throws Exception {
        File f = new File("../forge-gui/res/adventure/The Forsaken Realms/config.json");
        AssertJUnit.assertTrue(f.getAbsolutePath(), f.exists());
        String json = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
        AssertJUnit.assertTrue("\"weekOneConcedeConfirm\": true in config.json", json.contains("\"weekOneConcedeConfirm\": true"));
        File common = new File("../forge-gui/res/adventure/common/config.json");
        if (common.exists())
            AssertJUnit.assertFalse("common stays stock",
                    new String(Files.readAllBytes(common.toPath()), StandardCharsets.UTF_8).contains("weekOneConcedeConfirm"));
    }
}
