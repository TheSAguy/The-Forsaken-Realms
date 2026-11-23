package forge.adventure.util;

/**
 * TFR round 1095 (logs-1123 P3-43; the user: "Yes, build it"): the automatic save inside a town or dungeon map.
 *
 * Stock Forge never saves inside a map (SaveLoadScene: "until we can capture and load exact map state"), so an app
 * killed or swiped away before the player walked out lost every win since the entrance. MapStage now asks for the
 * normal auto save after a won duel and after a pickup that opened the reward screen; the save is written once the map
 * is back on screen and idle. Nothing about the place is reset: its dead enemies and taken pickups
 * (PointOfInterestChanges) are in the same snapshot as the player, so a reload lands at the entrance on the world map
 * with that place exactly as it was - no re-farm. The Save menu, F5 and Restart keep stock's in-map block.
 *
 * This class holds the one pending request and the rule for when it may be written; MapStage does the save.
 */
public final class InMapAutoSave {
    public enum Action { NONE, WAIT, SAVE, DROP }

    /** What earned the pending save ("the win over X"), or null when none is pending. */
    private static String pending;

    private InMapAutoSave() {
    }

    /** A win or a pickup inside a map: save once the map is idle again. A second request before then is one save. */
    public static void request(String what) {
        pending = pending == null ? what : pending + " and " + what;
    }

    public static boolean isPending() {
        return pending != null;
    }

    /** The pending request, which the caller is about to write (or drop); clears it. */
    public static String take() {
        String what = pending;
        pending = null;
        return what;
    }

    /** A load, a new game or a walk-out forgets the request: it belonged to a map that is gone. */
    public static void cancel(String why) {
        if (pending == null)
            return;
        System.out.println("[TFR-Save] in-map auto save after " + pending + " not written: " + why);
        pending = null;
    }

    /**
     * When the pending save may be written. It waits while anything is still in flight on the map - a pause or its
     * callback (a duel result's animation, a reward screen about to open), a dialog (a defeat dialog, quest dialogs, the
     * duel primer), frozen controls (a duel starting), a duel result or match loading, a walk-out under way - or while
     * another scene (the reward screen, a duel) is in front. It is dropped when the player is no longer in a map or the
     * game's saves are blocked (round 183: the in-memory game is two saves mixed; only a load or a new game unblocks
     * that, and both leave the map).
     */
    public static Action decide(boolean pending, boolean inMap, boolean mapOnScreen, boolean paused, boolean dialogOpen,
                                boolean controlsFrozen, boolean resultPending, boolean matchLoading, boolean leaving,
                                boolean saveBlocked) {
        if (!pending)
            return Action.NONE;
        if (!inMap || saveBlocked)
            return Action.DROP;
        if (!mapOnScreen || paused || dialogOpen || controlsFrozen || resultPending || matchLoading || leaving)
            return Action.WAIT;
        return Action.SAVE;
    }
}
