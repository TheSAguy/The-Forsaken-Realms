package forge.adventure.util;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Json;
import forge.adventure.data.AdventureQuestData;
import forge.adventure.data.AdventureQuestStage;
import org.testng.AssertJUnit;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

/**
 * TFR round 1117 (logs-1201 P3-53): quest 45's "Defeat the mine captain" counts a kill only inside the Cidryl Shard
 * Mines, yet the world-map extra spawn sent about 1,700 Pirate Captains onto one player's land, six beaten, none
 * counted. AdventureQuestController.worldMapSpawnCanCount() now keeps such a stage out of the world-map spawn; this
 * test reads the plane's own quests.json and pins which Defeat stages that is.
 */
public class QuestWorldMapSpawnTest {

    @BeforeClass
    public void loadEnglish() {
        // new AdventureQuestData() reads its default declined text from the Localizer (precedent: QuestOfferEffectsTest).
        forge.util.Localizer.getInstance().initialize("en-US", "../forge-gui/res/languages/");
    }

    @SuppressWarnings("unchecked")
    private static Array<AdventureQuestData> tfrQuests() {
        Json json = new Json();
        json.setIgnoreUnknownFields(true);
        FileHandle handle = new FileHandle(new File("../forge-gui/res/adventure/The Forsaken Realms/world/quests.json"));
        AssertJUnit.assertTrue("quests.json not found at " + handle.file().getAbsolutePath(), handle.exists());
        return json.fromJson(Array.class, AdventureQuestData.class, handle);
    }

    @Test
    public void onlyTheMineCaptainLosesItsWorldMapSpawn() {
        int defeatStages = 0;
        List<String> skipped = new ArrayList<>();
        for (AdventureQuestData q : tfrQuests()) {
            for (AdventureQuestStage s : q.stages) {
                if (s.objective != AdventureQuestController.ObjectiveTypes.Defeat)
                    continue;
                defeatStages++;
                if (!AdventureQuestController.worldMapSpawnCanCount(s))
                    skipped.add(q.getName() + " / " + s.name);
            }
        }
        AssertJUnit.assertTrue("expected the plane's Defeat stages, found " + defeatStages, defeatStages >= 50);
        AssertJUnit.assertEquals("[Explore the Crystal Mines / Defeat the mine captain]", skipped.toString());
    }

    @Test
    public void worldMapOkDecidesIt() {
        AdventureQuestStage captain = new AdventureQuestStage();
        captain.objective = AdventureQuestController.ObjectiveTypes.Defeat;
        captain.enemyTags.add("Captain");
        captain.POITags.add("Quest_ShardMines");
        AssertJUnit.assertFalse(AdventureQuestController.worldMapSpawnCanCount(captain));
        AssertJUnit.assertTrue(captain.isPlaceBoundEnemyTarget()); // round 322's name for the same shape

        captain.worldMapOK = true;
        AssertJUnit.assertTrue(AdventureQuestController.worldMapSpawnCanCount(captain));
    }
}
