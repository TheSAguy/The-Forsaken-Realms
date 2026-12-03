package forge.adventure.util;

import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.util.Properties;

/**
 * TFR round 1124 (notes/logs-1202b.md P3-55, the user: "Yes, forgive it"): a mid-duel quit whose app was left in the
 * background and then killed by Android for memory (LOW_MEMORY) is not charged on the next load. Round 1125 ("Yes, add
 * crashes"): nor one ended by CRASH or CRASH_NATIVE, unless the app's teardown (a swipe, Exit) had started first. Android's exit list is
 * faked here as the arrays Main.ExitReasons hands {@link ReloadJab#onAndroidExits}; the store is a plain Properties.
 */
public class ReloadJabMemoryKillTest {
    private static final long SEED = 42L;
    private static final long LEFT = 1_764_510_240_000L; // the leave (onPause)
    private static final String W = String.valueOf(SEED);

    /** A live duel record (last change 2 s before the leave), left in the background when {@code background}. */
    private static Properties duelLeft(boolean background, boolean notoriety) {
        Properties p = new Properties();
        p.setProperty("duel.seed", W);
        p.setProperty("duel.enemy", "Nephilim Epochal");
        p.setProperty("duel.startedAt", String.valueOf(LEFT - 600_000));
        p.setProperty("duel.lastChangeAt", String.valueOf(LEFT - 2_000));
        p.setProperty("duel.aliveAt", String.valueOf(LEFT));
        p.setProperty("duel.notoriety", String.valueOf(notoriety));
        if (background)
            p.setProperty("duel.pausedAt", String.valueOf(LEFT));
        return p;
    }

    private static int prop(Properties p, String key) {
        return Integer.parseInt(p.getProperty(key, "0"));
    }

    @Test
    public void lowMemoryAfterABackgroundLeaveIsForgiven() {
        Properties p = duelLeft(true, true);
        // Android lists newest first: an earlier swipe, the memory kill 23 min 43 s after the leave, a later one
        String line = ReloadJab.stampExit(p, new String[]{"SIGNALED", "LOW_MEMORY", "USER_REQUESTED"},
                new long[]{LEFT + 4 * 3_600_000L, LEFT + 1_423_000L, LEFT - 3_600_000L});
        AssertJUnit.assertNotNull(line);
        AssertJUnit.assertTrue(line, line.contains("LOW_MEMORY, 23 min 43 s after the leave"));
        AssertJUnit.assertEquals("the first exit after the leave", "LOW_MEMORY", p.getProperty("duel.exitReason"));
        AssertJUnit.assertTrue(ReloadJab.quitVerdict(p).memoryKill);
        AssertJUnit.assertNull("no jab line", ReloadJab.judgeMidDuelQuit(p, SEED));
        AssertJUnit.assertEquals("no reload count", 0, prop(p, "count." + SEED));
        AssertJUnit.assertEquals("no Notoriety charge", 0, prop(p, "notorietyQuits." + SEED));
        AssertJUnit.assertNull("the record is settled", p.getProperty("duel.seed"));
        AssertJUnit.assertNull("and its exit keys go with it", p.getProperty("duel.exitReason"));
    }

    @Test
    public void forgivenQuitSpendsNoCreditAndKeepsHonestLosses() {
        Properties p = duelLeft(true, true);
        p.setProperty("credits." + SEED, "2");
        p.setProperty("honest." + SEED, "2");
        ReloadJab.stampExit(p, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 6_000});
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(2, prop(p, "credits." + SEED));
        AssertJUnit.assertEquals(2, prop(p, "honest." + SEED));
    }

    @Test
    public void userRequestedIsCharged() {
        Properties p = duelLeft(true, true);
        ReloadJab.stampExit(p, new String[]{"USER_REQUESTED"}, new long[]{LEFT + 30_000});
        AssertJUnit.assertFalse(ReloadJab.quitVerdict(p).memoryKill);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(1, prop(p, "count." + SEED));
        AssertJUnit.assertEquals(1, prop(p, "notorietyQuits." + SEED));
    }

    @Test
    public void aLeaveWithNoExitReasonIsCharged() {
        // desktop and Android 8-10: never stamped
        Properties p = duelLeft(true, true);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(1, prop(p, "notorietyQuits." + SEED));
        // Android 11+, but nothing recorded after the leave: stamped "none", and a later process's kill can't match
        Properties q = duelLeft(true, true);
        ReloadJab.stampExit(q, new String[]{"LOW_MEMORY"}, new long[]{LEFT - 60_000});
        AssertJUnit.assertEquals(ReloadJab.NO_EXIT, q.getProperty("duel.exitReason"));
        AssertJUnit.assertNull("settled once", ReloadJab.stampExit(q, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 60_000}));
        ReloadJab.judgeMidDuelQuit(q, SEED);
        AssertJUnit.assertEquals(1, prop(q, "notorietyQuits." + SEED));
    }

    @Test
    public void aQuitWithTheGameInFrontIsCharged() {
        Properties p = duelLeft(false, true);
        AssertJUnit.assertNull("nothing stamped without a leave",
                ReloadJab.stampExit(p, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 6_000}));
        p.setProperty("duel.exitReason", "LOW_MEMORY"); // even if one were there
        p.setProperty("duel.exitAt", String.valueOf(LEFT + 6_000));
        AssertJUnit.assertFalse(ReloadJab.quitVerdict(p).memoryKill);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(1, prop(p, "notorietyQuits." + SEED));
    }

    @Test
    public void theX2CaseChargesOnlyTheOlderQuit() {
        // 4fb442f9: one earlier counted quit the save had not paid for, then the memory-killed one
        Properties p = duelLeft(true, true);
        p.setProperty("count." + SEED, "1");
        p.setProperty("notorietyQuits." + SEED, "1");
        ReloadJab.stampExit(p, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 1_423_000L});
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals("the older quit is still owed, the new one adds nothing", 1,
                prop(p, "notorietyQuits." + SEED));
        AssertJUnit.assertEquals(1, prop(p, "count." + SEED));
        // the same history with a swipe instead: both are owed
        Properties q = duelLeft(true, true);
        q.setProperty("count." + SEED, "1");
        q.setProperty("notorietyQuits." + SEED, "1");
        ReloadJab.stampExit(q, new String[]{"USER_REQUESTED"}, new long[]{LEFT + 1_423_000L});
        ReloadJab.judgeMidDuelQuit(q, SEED);
        AssertJUnit.assertEquals(2, prop(q, "notorietyQuits." + SEED));
    }

    @Test
    public void anErrorOrAStallStaysNotCounted() {
        Properties p = duelLeft(true, true);
        p.setProperty("duel.lastChangeAt", String.valueOf(LEFT - 60_000)); // stalled 60 s
        ReloadJab.stampExit(p, new String[]{"USER_REQUESTED"}, new long[]{LEFT + 1_000});
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(0, prop(p, "notorietyQuits." + SEED));
    }

    @Test
    public void ironmanForgivesAMemoryKillWithNoLostDuel() {
        Properties p = duelLeft(true, true);
        ReloadJab.stampExit(p, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 1_423_000L});
        AssertJUnit.assertNull("no lost duel to apply", ReloadJab.ironmanQuit(p, SEED, false));
        AssertJUnit.assertNull("the record is settled", p.getProperty("duel.seed"));
        AssertJUnit.assertEquals("no count in a run either", 0, prop(p, "count." + SEED));
    }

    @Test
    public void ironmanStillLosesTheDuelOnASwipeOrNoRecord() {
        Properties p = duelLeft(true, true);
        ReloadJab.stampExit(p, new String[]{"USER_REQUESTED"}, new long[]{LEFT + 30_000});
        String[] lost = ReloadJab.ironmanQuit(p, SEED, false);
        AssertJUnit.assertNotNull(lost);
        AssertJUnit.assertEquals("Nephilim Epochal", lost[0]);
        AssertJUnit.assertNotNull("no exit record: lost", ReloadJab.ironmanQuit(duelLeft(true, true), SEED, false));
        Properties front = duelLeft(false, true);
        front.setProperty("duel.exitReason", "LOW_MEMORY");
        front.setProperty("duel.exitAt", String.valueOf(LEFT + 6_000));
        AssertJUnit.assertNotNull("in front: lost", ReloadJab.ironmanQuit(front, SEED, false));
    }

    /**
     * The main thread's check: a forgiven run keeps nothing from the left duel. A run saves on the app's pause, but not
     * in a duel (Ironman.onAppPause returns before forcedSave unless the scene is the world map, a place or the menu), and
     * a world-map duel's start writes the run's slot first (WorldStage: autoSaveHere after the duel's transition, the auto
     * save redirected to the run's slot by Ironman.autoSaveSlot). Read from the source, so a change to either fails here.
     */
    @Test
    public void aRunSavesNothingOnAPauseInADuel() throws java.io.IOException {
        String iron = new String(java.nio.file.Files.readAllBytes(java.nio.file.Paths.get(
                "src/forge/adventure/util/Ironman.java")), java.nio.charset.StandardCharsets.UTF_8);
        int pause = iron.indexOf("public static void onAppPause()");
        int end = iron.indexOf("forcedSave(\"the app paused\")", pause);
        AssertJUnit.assertTrue(pause > 0 && end > pause);
        String body = iron.substring(pause, end);
        AssertJUnit.assertTrue("only the world map, a place or the menu save on a pause", body.contains(
                "if (!(scene instanceof forge.adventure.scene.GameScene) && !(scene instanceof forge.adventure.scene.TileMapScene)"));
        AssertJUnit.assertFalse("never in a duel", body.contains("DuelScene"));
        AssertJUnit.assertTrue("the auto save goes to the run's slot", iron.contains("return isRun() ? slot : autoSlot;"));
    }

    // ---- Round 1125 (the user: "Yes, add crashes"): CRASH and CRASH_NATIVE after a background leave ----

    @Test
    public void crashAfterABackgroundLeaveIsForgiven() {
        Properties p = duelLeft(true, true);
        String line = ReloadJab.stampExit(p, new String[]{"CRASH"}, new long[]{LEFT + 90_000});
        AssertJUnit.assertTrue(line, line.contains("CRASH, 1 min 30 s after the leave - a crash, forgiven"));
        ReloadJab.QuitVerdict v = ReloadJab.quitVerdict(p);
        AssertJUnit.assertTrue(v.crash);
        AssertJUnit.assertEquals("the game crashed (CRASH)", v.forgiven);
        p.setProperty("credits." + SEED, "1");
        AssertJUnit.assertNull(ReloadJab.judgeMidDuelQuit(p, SEED));
        AssertJUnit.assertEquals(0, prop(p, "count." + SEED));
        AssertJUnit.assertEquals(0, prop(p, "notorietyQuits." + SEED));
        AssertJUnit.assertEquals("no credit spent", 1, prop(p, "credits." + SEED));
    }

    @Test
    public void crashNativeIsForgiven() {
        Properties p = duelLeft(true, true);
        // the first exit after the leave only: a later swipe does not matter
        ReloadJab.stampExit(p, new String[]{"USER_REQUESTED", "CRASH_NATIVE"}, new long[]{LEFT + 600_000, LEFT + 5_000});
        AssertJUnit.assertEquals("the game crashed (CRASH_NATIVE)", ReloadJab.quitVerdict(p).forgiven);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(0, prop(p, "count." + SEED));
        AssertJUnit.assertEquals(0, prop(p, "notorietyQuits." + SEED));
    }

    @Test
    public void ironmanForgivesACrashWithNoLostDuel() {
        Properties p = duelLeft(true, true);
        ReloadJab.stampExit(p, new String[]{"CRASH_NATIVE"}, new long[]{LEFT + 5_000});
        AssertJUnit.assertNull("no lost duel to apply", ReloadJab.ironmanQuit(p, SEED, false));
        AssertJUnit.assertNull(p.getProperty("duel.seed"));
    }

    @Test
    public void signaledIsStillCharged() {
        Properties p = duelLeft(true, true);
        ReloadJab.stampExit(p, new String[]{"SIGNALED"}, new long[]{LEFT + 30_000});
        AssertJUnit.assertNull(ReloadJab.quitVerdict(p).forgiven);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(1, prop(p, "count." + SEED));
        AssertJUnit.assertEquals(1, prop(p, "notorietyQuits." + SEED));
        Properties q = duelLeft(true, true);
        ReloadJab.stampExit(q, new String[]{"SIGNALED"}, new long[]{LEFT + 30_000});
        AssertJUnit.assertNotNull("Iron-man: lost", ReloadJab.ironmanQuit(q, SEED, false));
    }

    @Test
    public void aCrashInTheTeardownIsCharged() {
        // a swipe (or Exit) runs Main.onDestroy, then the dispose crashes natively: a quit, not a crash to forgive
        Properties p = duelLeft(true, true);
        AssertJUnit.assertTrue(ReloadJab.stampTeardown(p, LEFT + 20_000));
        AssertJUnit.assertFalse("the first teardown stands", ReloadJab.stampTeardown(p, LEFT + 40_000));
        String line = ReloadJab.stampExit(p, new String[]{"CRASH_NATIVE"}, new long[]{LEFT + 23_000});
        AssertJUnit.assertTrue(line, line.contains("a crash in the app's teardown"));
        AssertJUnit.assertNull(ReloadJab.quitVerdict(p).forgiven);
        ReloadJab.judgeMidDuelQuit(p, SEED);
        AssertJUnit.assertEquals(1, prop(p, "notorietyQuits." + SEED));
        AssertJUnit.assertNull("cleared with the record", p.getProperty("duel.teardownAt"));
        // no teardown stamp without a leave, and a memory kill is forgiven whatever the teardown
        AssertJUnit.assertFalse(ReloadJab.stampTeardown(duelLeft(false, true), LEFT));
        Properties q = duelLeft(true, true);
        ReloadJab.stampTeardown(q, LEFT + 20_000);
        ReloadJab.stampExit(q, new String[]{"LOW_MEMORY"}, new long[]{LEFT + 23_000});
        AssertJUnit.assertNotNull(ReloadJab.quitVerdict(q).forgiven);
    }

    @Test
    public void spanReads() {
        AssertJUnit.assertEquals("6 s", ReloadJab.span(6_400));
        AssertJUnit.assertEquals("23 min 43 s", ReloadJab.span(1_423_000));
        AssertJUnit.assertEquals("2 h 5 min", ReloadJab.span(7_500_000));
    }
}
