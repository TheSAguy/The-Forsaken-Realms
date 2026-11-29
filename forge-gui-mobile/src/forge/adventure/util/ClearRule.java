package forge.adventure.util;

import forge.adventure.data.DialogData;

/**
 * TFR round 1101 (follow-up 2; the user: "Fix the first-visit clear bonus too", and their pick "General rule"): which
 * enemies on a level hold its clear - the one test behind MapStage.holdsTheClear(), so the walk-out rules, the
 * win-time clear (Clear quests, dungeon rotation), the HUD's enemies-left counter and the clear payouts
 * (DungeonSources, +Power "cleared ...") all agree.
 * <p>
 * Before: an enemy with a defeatDialog never held a clear, except in a Gauntlet or a ClearNeedsAll place (round 806).
 * Svyelunite Temple's fighters all carry one (it counts the win toward the quest, then removes them), so the temple
 * read "every enemy is down" on its first visit and paid its clear bonuses at the door. Now an enemy holds the clear
 * when beating it takes it off the map - no defeatDialog, or one that removes it (deleteMapObject -1) - everywhere. A
 * defeatDialog that leaves the enemy standing (a talker, an ally) still does not hold it.
 * <p>
 * One data opt-out: an enemy marked {@code optionalForClear} in its map does not hold the clear while it is still
 * asleep (inactive). Maze1's Minotaur Warcaller is a statue that wakes only if the player walks into its trigger; a
 * player who never wakes it has still cleared the maze. Once awake it holds the clear like any other.
 */
public final class ClearRule {
    private ClearRule() {
    }

    public static boolean holdsTheClear(boolean hasDefeatDialog, boolean defeatRemovesIt, boolean optionalForClear,
                                        boolean inactive) {
        if (optionalForClear && inactive)
            return false;
        return !hasDefeatDialog || defeatRemovesIt;
    }

    /** True when any branch of the dialog removes the enemy that owns it (a deleteMapObject -1). */
    public static boolean removesSelf(Iterable<DialogData> data) {
        if (data == null) return false;
        for (DialogData d : data)
            if (removesSelf(d)) return true;
        return false;
    }

    private static boolean removesSelf(DialogData d) {
        if (d == null) return false;
        if (d.action != null)
            for (DialogData.ActionData a : d.action)
                if (a != null && a.deleteMapObject == -1) return true;
        if (d.options != null)
            for (DialogData o : d.options)
                if (removesSelf(o)) return true;
        return false;
    }
}
