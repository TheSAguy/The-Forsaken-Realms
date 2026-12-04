package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * TFR round 1128 (logs-1204 P3-61): the load notice asks once per no-game Settings switch, only for a save that keeps
 * its own rule, differs from the choice and was last saved before the switch; never again after Keep; never for the
 * reload promise in an Iron-man run; one notice listing every differing rule.
 */
public class RuleNoticeTest {
    private static final long SWITCH = 1_000_000L;
    private static final Long SAVED_BEFORE = SWITCH - 5_000L;

    private static RuleNotice.Rule notoriety(Boolean save, boolean choice, long changedAt, long keptFor) {
        return new RuleNotice.Rule("notorietyDisabled", save, choice, changedAt, keptFor);
    }

    private static List<String> due(boolean ironman, Long saved, RuleNotice.Rule... rules) {
        return RuleNotice.due(Arrays.asList(rules), saved, ironman);
    }

    @Test
    public void thePlayersCase() {
        // P3-61: Notoriety on in the save, Disable Notoriety ticked with no game, the save last played before that
        AssertJUnit.assertEquals(Collections.singletonList("notorietyDisabled"),
                due(false, SAVED_BEFORE, notoriety(false, true, SWITCH, 0)));
    }

    @Test
    public void neverForASaveThatNeverDiffered() {
        AssertJUnit.assertTrue("save matches the choice", due(false, SAVED_BEFORE, notoriety(true, true, SWITCH, 0)).isEmpty());
        AssertJUnit.assertTrue("no switch with no game, ever", due(false, SAVED_BEFORE, notoriety(false, true, 0, 0)).isEmpty());
        AssertJUnit.assertTrue("an older save reads the profile itself",
                due(false, SAVED_BEFORE, notoriety(null, true, SWITCH, 0)).isEmpty());
    }

    @Test
    public void neverWhenTheSaveWasPlayedAfterTheSwitch() {
        AssertJUnit.assertTrue("saved after the switch: its value is the player's own pick",
                due(false, SWITCH + 1, notoriety(false, true, SWITCH, 0)).isEmpty());
        AssertJUnit.assertTrue("saved at the same millisecond", due(false, SWITCH, notoriety(false, true, SWITCH, 0)).isEmpty());
        AssertJUnit.assertEquals("no save date: asks", 1, due(false, null, notoriety(false, true, SWITCH, 0)).size());
    }

    @Test
    public void showsOncePerChange() {
        AssertJUnit.assertTrue("Keep answered this switch: the same unsaved file loads quietly",
                due(false, SAVED_BEFORE, notoriety(false, true, SWITCH, SWITCH)).isEmpty());
        AssertJUnit.assertEquals("a newer switch after Keep asks again", 1,
                due(false, SAVED_BEFORE, notoriety(false, true, SWITCH + 10, SWITCH)).size());
        AssertJUnit.assertTrue("Apply: the save matches now",
                due(false, SAVED_BEFORE, notoriety(true, true, SWITCH, 0)).isEmpty());
    }

    @Test
    public void oneNoticeListsEveryDifferingRuleInRowOrder() {
        List<String> out = due(false, SAVED_BEFORE,
                new RuleNotice.Rule("ascendanceDisabled", false, true, SWITCH, 0),
                notoriety(false, false, SWITCH, 0),
                new RuleNotice.Rule("reloadJabOptOut", false, true, SWITCH, 0));
        AssertJUnit.assertEquals(Arrays.asList("ascendanceDisabled", "reloadJabOptOut"), out);
    }

    @Test
    public void ironManNeverOffersTheReloadPromise() {
        RuleNotice.Rule reload = new RuleNotice.Rule("reloadJabOptOut", false, true, SWITCH, 0);
        AssertJUnit.assertTrue("a run is always watched", due(true, SAVED_BEFORE, reload).isEmpty());
        AssertJUnit.assertEquals("Notoriety still asks in a run", Collections.singletonList("notorietyDisabled"),
                due(true, SAVED_BEFORE, reload, notoriety(false, true, SWITCH, 0)));
        AssertJUnit.assertEquals("outside a run the promise asks", 1, due(false, SAVED_BEFORE, reload).size());
    }

    @Test
    public void linesReadAsTheRowsCheckBoxes() {
        AssertJUnit.assertEquals("[GOLD]Disable Notoriety[]\nThis save: off. Your new choice: on.",
                RuleNotice.line("Disable Notoriety", "notorietyDisabled", false, true));
        // leveling and the promise rows are checked when the field is false
        AssertJUnit.assertEquals("[GOLD]Leveling[]\nThis save: on. Your new choice: off.",
                RuleNotice.line("Leveling", "ascendanceDisabled", false, true));
        AssertJUnit.assertEquals("[GOLD]I won't cheat[]\nThis save: off. Your new choice: on.",
                RuleNotice.line("I won't cheat", "reloadJabOptOut", true, false));
        String one = RuleNotice.text(Collections.singletonList("L"));
        AssertJUnit.assertTrue(one.startsWith("You changed this rule in Settings with no game running"));
        AssertJUnit.assertTrue(one.endsWith("Apply your new choice to this save? You can change it later in Settings."));
        AssertJUnit.assertTrue(RuleNotice.text(Arrays.asList("A", "B")).startsWith("You changed these rules"));
    }
}
