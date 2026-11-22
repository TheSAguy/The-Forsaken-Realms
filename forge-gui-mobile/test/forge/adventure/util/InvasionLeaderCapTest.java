package forge.adventure.util;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Json;
import forge.adventure.data.EnemyData;
import forge.adventure.data.SpawnTierWeightData;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * TFR round 1080 (logs-1122 P3-44; the user: "Yes, cap at Adept"): round 481 re-picks an invasion's leader one rank
 * above the toughest troop beaten; in week 1 that re-pick is now held to the highest rank the week's spawn row opens
 * (Adept with the shipped table), so a day-1 player no longer meets a Master leader. Weeks 2+ keep round 481's rule
 * exactly. The week rows are read from the plane's own spawn_tier_weighting.json.
 */
public class InvasionLeaderCapTest {
    private static final String PLANE = "../forge-gui/res/adventure/The Forsaken Realms/";
    private static final int APPRENTICE = 0, ADEPT = 1, MASTER = 2, ARCHMAGE = 3;

    private static SpawnTierWeightData shipped() {
        File f = new File(PLANE + "config tables/spawn_tier_weighting.json");
        AssertJUnit.assertTrue("spawn_tier_weighting.json at " + f.getAbsolutePath(), f.exists());
        Json json = new Json();
        json.setIgnoreUnknownFields(true);
        return json.fromJson(SpawnTierWeightData.class, new FileHandle(f));
    }

    /** The highest open rank of the shipped bracket for a week (the bracket alone: the other layers only multiply). */
    private static int shippedCap(int week) {
        for (SpawnTierWeightData.WeekBracket b : shipped().weekBrackets)
            if (week >= b.weekMin && (b.weekMax == -1 || week <= b.weekMax))
                return InvasionQuests.highestOpenRank(new float[]{b.common, b.uncommon, b.rare, b.mythic});
        throw new AssertionError("no bracket for week " + week);
    }

    private static EnemyData enemy(String name, String tier) {
        EnemyData e = new EnemyData();
        e.name = name;
        e.tier = tier;
        e.questTags = new String[0];
        return e;
    }

    @Test
    public void shippedWeekRowsOpenAdeptInWeekOneAndMasterFromWeekTwo() {
        AssertJUnit.assertEquals("week 1 grows no Masters", ADEPT, shippedCap(1));
        AssertJUnit.assertEquals("weeks 2-3 open Masters, no Archmages", MASTER, shippedCap(2));
        AssertJUnit.assertEquals(MASTER, shippedCap(3));
        AssertJUnit.assertEquals("week 4 opens Archmages", ARCHMAGE, shippedCap(4));
        AssertJUnit.assertEquals("an empty row caps nothing", ARCHMAGE, InvasionQuests.highestOpenRank(new float[4]));
        AssertJUnit.assertEquals(ARCHMAGE, InvasionQuests.highestOpenRank(null));
    }

    @Test
    public void weekOneAdeptTroopsGiveAnAdeptLeader() {
        int cap = shippedCap(1);
        AssertJUnit.assertEquals("logs-1122: Furnace Goblin (Adept) beaten on day 1", ADEPT,
                InvasionQuests.leaderRank(ADEPT, 1, cap));
        AssertJUnit.assertEquals("below the cap: one rank above, as before", ADEPT,
                InvasionQuests.leaderRank(APPRENTICE, 1, cap));
        AssertJUnit.assertEquals("a poor record that closes Adept caps at Apprentice", APPRENTICE,
                InvasionQuests.leaderRank(APPRENTICE, 1, APPRENTICE));
    }

    @Test
    public void weekTwoOnKeepsRoundFourEightyOne() {
        for (int week : new int[]{2, 3, 4, 10, 30}) {
            int cap = shippedCap(week);
            AssertJUnit.assertEquals("week " + week + " Adept troops", MASTER, InvasionQuests.leaderRank(ADEPT, week, cap));
            AssertJUnit.assertEquals("week " + week + " Master troops: Archmage, uncapped", ARCHMAGE,
                    InvasionQuests.leaderRank(MASTER, week, cap));
            AssertJUnit.assertEquals(ADEPT, InvasionQuests.leaderRank(APPRENTICE, week, cap));
            AssertJUnit.assertEquals(ARCHMAGE, InvasionQuests.leaderRank(ARCHMAGE, week, cap));
        }
    }

    @Test
    public void cappedPickNeverGoesAboveTheCap() {
        List<EnemyData> leaders = Arrays.asList(enemy("Goblin Chief", "Rare"), enemy("Goblin Warlord", "Mythic"));
        List<EnemyData> members = Arrays.asList(enemy("Goblin Rager", "Common"), enemy("Furnace Goblin", "Uncommon"),
                enemy("Goblin Chief", "Rare"));
        for (int i = 0; i < 20; i++) {
            // No Adept leader: the family's Adept member, never the Master leader.
            EnemyData p = InvasionQuests.pickAtRank(leaders, members, ADEPT, ADEPT, null);
            AssertJUnit.assertEquals("Furnace Goblin", p.getName());
        }
        // Nobody at the capped rank at all: the nearest rank below it, never above.
        List<EnemyData> noAdept = Arrays.asList(enemy("Goblin Rager", "Common"), enemy("Goblin Chief", "Rare"));
        for (int i = 0; i < 20; i++)
            AssertJUnit.assertEquals("Goblin Rager",
                    InvasionQuests.pickAtRank(Collections.emptyList(), noAdept, ADEPT, ADEPT, null).getName());
        // Uncapped (weeks 2+): round 481's fallback still takes the tougher side.
        for (int i = 0; i < 20; i++)
            AssertJUnit.assertEquals("Goblin Chief",
                    InvasionQuests.pickAtRank(Collections.emptyList(), noAdept, ADEPT, ARCHMAGE, null).getName());
        // Nobody at or below the cap: null - the caller keeps the leader the quest has, never nulls it.
        AssertJUnit.assertNull(InvasionQuests.pickAtRank(new ArrayList<>(),
                Collections.singletonList(enemy("Goblin Chief", "Rare")), ADEPT, ADEPT, null));
    }

    @Test
    public void exactRankLeaderStillPreferredUnderTheCap() {
        List<EnemyData> leaders = Arrays.asList(enemy("Goblin Boss", "Uncommon"), enemy("Goblin Chief", "Rare"));
        List<EnemyData> members = Collections.singletonList(enemy("Furnace Goblin", "Uncommon"));
        for (int i = 0; i < 20; i++)
            AssertJUnit.assertEquals("Goblin Boss", InvasionQuests.pickAtRank(leaders, members, ADEPT, ADEPT, null).getName());
    }
}
