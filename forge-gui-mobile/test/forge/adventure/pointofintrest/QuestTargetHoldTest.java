package forge.adventure.pointofintrest;

import forge.adventure.data.AdventureQuestData;
import forge.adventure.data.AdventureQuestStage;
import forge.adventure.data.PointOfInterestData;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.DungeonRotation;
import org.testng.AssertJUnit;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * TFR round 1101 (Krozzork on Discord, 1.30: "I was on the tides give, the tides take quest. I exited the dungeon before
 * completing and the dungeon icon disappeared. The quest marker still points to the spot but I can't enter it").
 * Svyelunite Temple's 70 fighters all carry a defeatDialog, so none holds its clear: once its loot is taken, the walk-out
 * reads "nothing left" and DungeonRotation.onDungeonClear() hid it - it spared story quests only, though the side quest's
 * stage (a MapFlag, 18 wins) was far from done. A place an unfinished quest points at now stays; once that stage is done
 * it may go, as before.
 */
public class QuestTargetHoldTest {

    @BeforeClass
    public void loadEnglish() {
        // new AdventureQuestData() reads its default declined text from the Localizer (precedent: QuestOfferEffectsTest).
        forge.util.Localizer.getInstance().initialize("en-US", "../forge-gui/res/languages/");
    }

    private static PointOfInterest place(String name, float x) {
        PointOfInterestData data = new PointOfInterestData();
        data.name = name;
        data.type = "dungeon";
        data.map = "../The Forsaken Realms/maps/map/fallen_empires/svyelunite_temple.tmx";
        data.questTags = new String[]{name, "FallenEmpires", "BiomeBlue", "Hostile"};
        PointOfInterest poi = new PointOfInterest();
        poi.data = data;
        poi.position.set(x, 100f);
        return poi;
    }

    /** "The Tides Give, the Tides Take": one MapFlag stage, FE_Svyelunite_OpponentsDefeated >= 18, bound to the temple. */
    private static AdventureQuestData tides(PointOfInterest temple, boolean story) {
        AdventureQuestStage stage = new AdventureQuestStage();
        stage.id = 1;
        stage.objective = AdventureQuestController.ObjectiveTypes.MapFlag;
        stage.mapFlag = "FE_Svyelunite_OpponentsDefeated";
        stage.mapFlagValue = 18;
        stage.setTargetPOI(temple);
        AdventureQuestData quest = new AdventureQuestData();
        quest.name = "The Tides Give, the Tides Take";
        quest.storyQuest = story;
        quest.stages = new AdventureQuestStage[]{stage};
        stage.checkPrerequisites(Collections.emptyList()); // no prerequisites: the stage is active, as on accept
        return quest;
    }

    /** The 18th win completes the stage. Its MAPFLAG event needs a live map (checkIfTargetLocation reads MapStage), so the
     *  test sets the state that event leaves. */
    private static void finish(AdventureQuestStage stage) throws ReflectiveOperationException {
        java.lang.reflect.Field status = AdventureQuestStage.class.getDeclaredField("status");
        status.setAccessible(true);
        status.set(stage, AdventureQuestController.QuestStatus.COMPLETE);
    }

    @Test
    public void anUnfinishedSideQuestKeepsItsPlaceThroughAClear() {
        PointOfInterest temple = place("SvyeluniteTemple", 7389f);
        AdventureQuestData quest = tides(temple, false); // the stage is active, its 18 wins not reached
        List<AdventureQuestData> log = Collections.singletonList(quest);
        AssertJUnit.assertSame(quest, DungeonRotation.questHolding(log, temple.getID()));
        String keep = DungeonRotation.clearKeepsReason(log, temple.getID());
        AssertJUnit.assertNotNull("a walk-out with the loot taken hid the temple while its quest still pointed at it", keep);
        AssertJUnit.assertTrue(keep, keep.contains("The Tides Give, the Tides Take"));
    }

    @Test
    public void aFinishedStageLetsThePlaceGo() throws ReflectiveOperationException {
        PointOfInterest temple = place("SvyeluniteTemple", 7389f);
        AdventureQuestData quest = tides(temple, false);
        finish(quest.stages[0]);
        AssertJUnit.assertEquals(AdventureQuestController.QuestStatus.COMPLETE, quest.stages[0].getStatus());
        List<AdventureQuestData> log = Collections.singletonList(quest);
        AssertJUnit.assertNull(DungeonRotation.questHolding(log, temple.getID()));
        AssertJUnit.assertNull(DungeonRotation.clearKeepsReason(log, temple.getID()));
    }

    @Test
    public void onlyThePlaceTheQuestPointsAtIsHeld() {
        PointOfInterest temple = place("SvyeluniteTemple", 7389f);
        PointOfInterest reserveCopy = place("SvyeluniteTemple", 1200f); // a rotation reserve copy of the same place
        List<AdventureQuestData> log = Collections.singletonList(tides(temple, false));
        AssertJUnit.assertFalse(temple.getID().equals(reserveCopy.getID()));
        AssertJUnit.assertNull(DungeonRotation.clearKeepsReason(log, reserveCopy.getID()));
        AssertJUnit.assertNull(DungeonRotation.clearKeepsReason(Collections.emptyList(), temple.getID()));
        AssertJUnit.assertNull(DungeonRotation.clearKeepsReason(null, temple.getID()));
    }

    @Test
    public void aStoryQuestIsTheStrongerHold() {
        PointOfInterest temple = place("SvyeluniteTemple", 7389f);
        AdventureQuestData side = tides(temple, false);
        AdventureQuestData story = tides(temple, true);
        AssertJUnit.assertSame(story, DungeonRotation.questHolding(Arrays.asList(side, story), temple.getID()));
        AssertJUnit.assertNotNull(DungeonRotation.clearKeepsReason(Arrays.asList(side, story), temple.getID()));
    }

    /** Round 1101 (follow-up; the user's pick): the third loss loses the place and fails the side quest that needs it. */
    @Test
    public void theThirdLossFailsTheSideQuestThatNeedsThePlace() {
        PointOfInterest temple = place("SvyeluniteTemple", 7389f);
        PointOfInterest elsewhere = place("SvyeluniteTemple", 1200f);
        AdventureQuestData lost = tides(temple, false);
        AdventureQuestData other = tides(elsewhere, false);
        List<AdventureQuestData> failed = DungeonRotation.failQuestsLostWith(Arrays.asList(lost, other), temple.getID());
        AssertJUnit.assertEquals("the quest kept pointing at a place that was gone", Collections.singletonList(lost), failed);
        AssertJUnit.assertTrue(lost.failed);
        AssertJUnit.assertFalse("a quest aimed at another copy of the place is untouched", other.failed);
        AssertJUnit.assertTrue(DungeonRotation.failQuestsLostWith(null, temple.getID()).isEmpty());
    }
}
