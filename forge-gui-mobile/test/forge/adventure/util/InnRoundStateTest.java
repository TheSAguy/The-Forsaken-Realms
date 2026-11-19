package forge.adventure.util;

import forge.adventure.data.AdventureEventData.AdventureEventHuman;
import forge.adventure.data.AdventureEventData.AdventureEventMatch;
import forge.adventure.data.AdventureEventData.AdventureEventParticipant;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

import java.lang.reflect.Constructor;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * TFR round 1057 (notes/logs-1119b.md P2-6): a player who walked out of the Inn and back in during round 2's AI
 * simulation came back to a new EventScene with no match queued. When the simulation finished, that scene moved the
 * event to round 3 with the player's round-2 match unplayed, and the next tap crashed in startRound() on getMatches(3)
 * returning null. AdventureEventData itself cannot load without the card database, so this runs the pieces EventScene
 * now calls: the player's match is read back from the event, and an event saved past an open match goes back to it.
 */
public class InnRoundStateTest {
    private static AdventureEventParticipant ai() throws Exception {
        Constructor<AdventureEventParticipant> c = AdventureEventParticipant.class.getDeclaredConstructor();
        c.setAccessible(true);
        return c.newInstance();
    }

    private static AdventureEventMatch match(AdventureEventParticipant p1, AdventureEventParticipant p2) {
        AdventureEventMatch m = new AdventureEventMatch();
        m.p1 = p1;
        m.p2 = p2;
        return m;
    }

    /** The crash's round 2: the player's match still open, the one AI-vs-AI match just simulated. */
    @Test
    public void thePlayersOpenMatchIsRecoveredFromTheEvent() throws Exception {
        AdventureEventHuman human = new AdventureEventHuman();
        AdventureEventParticipant foe = ai();
        AdventureEventParticipant a = ai(), b = ai();
        AdventureEventMatch aiMatch = match(a, b);
        aiMatch.winner = a; // the simulation's result
        AdventureEventMatch players = match(foe, human); // the human drawn as p2
        List<AdventureEventMatch> round2 = Arrays.asList(aiMatch, players);

        AdventureEventMatch open = InnRoundState.openHumanMatch(round2);
        AssertJUnit.assertSame(players, open);
        AssertJUnit.assertSame("the human is moved to p1, as startRound orders it", human, open.p1);
        AssertJUnit.assertSame(foe, open.p2);
    }

    @Test
    public void noOpenMatchMeansNone() throws Exception {
        AdventureEventHuman human = new AdventureEventHuman();
        AdventureEventMatch played = match(human, ai());
        played.winner = human;
        AssertJUnit.assertNull("a played match is not reopened", InnRoundState.openHumanMatch(List.of(played)));
        AssertJUnit.assertNull("an eliminated player has no match",
                InnRoundState.openHumanMatch(List.of(match(ai(), ai()))));
        AssertJUnit.assertNull(InnRoundState.openHumanMatch(null));
    }

    /** The state the crash left: round 3 current, never paired, round 2's player match with no winner. */
    @Test
    public void anEventStuckPastAnOpenMatchGoesBack() throws Exception {
        AdventureEventHuman human = new AdventureEventHuman();
        AdventureEventMatch aiMatch = match(ai(), ai());
        aiMatch.winner = aiMatch.p1;
        Map<Integer, List<AdventureEventMatch>> matches = new HashMap<>();
        matches.put(1, new ArrayList<>());
        matches.put(2, Arrays.asList(aiMatch, match(human, ai())));

        AssertJUnit.assertEquals(2, InnRoundState.stuckBehindRound(matches, 3));
    }

    @Test
    public void aHealthyEventIsNotStuck() throws Exception {
        AdventureEventHuman human = new AdventureEventHuman();
        AdventureEventMatch done = match(human, ai());
        done.winner = human;
        Map<Integer, List<AdventureEventMatch>> matches = new HashMap<>();
        matches.put(2, List.of(done));
        AssertJUnit.assertEquals("round 2 finished: round 3 can be paired", -1, InnRoundState.stuckBehindRound(matches, 3));
        matches.put(3, new ArrayList<>());
        AssertJUnit.assertEquals("round 3 already paired", -1, InnRoundState.stuckBehindRound(matches, 3));
        AssertJUnit.assertEquals("round 1 has nothing before it", -1, InnRoundState.stuckBehindRound(matches, 1));
        AssertJUnit.assertEquals(-1, InnRoundState.stuckBehindRound(null, 3));
    }
}
