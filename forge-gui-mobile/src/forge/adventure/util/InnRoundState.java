package forge.adventure.util;

import forge.adventure.data.AdventureEventData.AdventureEventHuman;
import forge.adventure.data.AdventureEventData.AdventureEventMatch;
import forge.adventure.data.AdventureEventData.AdventureEventParticipant;

import java.util.List;
import java.util.Map;

/**
 * TFR round 1057 (notes/logs-1119b.md P2-6): an Inn tournament's round state, read from the event itself rather than
 * from the EventScene on screen.
 * <p>
 * EventScene.instance() builds a new scene on every entry, and the player's match for the round was an instance field of
 * the scene that started the round. A player who walked out to the Inn and back in while the round's AI-vs-AI
 * simulation ran came back to a scene with no match queued; when the simulation finished, that scene took the "no human
 * match" branch and moved the event on to the next round with the player's match unplayed. The next press of the
 * button then asked a Bracket event for a round it cannot pair (a match in the round before has no winner), got null,
 * and EventScene.startRound() crashed iterating it.
 * <p>
 * These pieces hold no game state, so InnRoundStateTest runs them without the card database or the GL screen.
 */
public final class InnRoundState {
    private InnRoundState() {
    }

    /**
     * The player's unplayed match in this round's list - a match with the human in it and no winner - with the human
     * moved to p1, the way EventScene.startRound() orders it. Null when the list is null or the player has no open match.
     */
    public static AdventureEventMatch openHumanMatch(List<AdventureEventMatch> round) {
        if (round == null)
            return null;
        for (AdventureEventMatch match : round) {
            if (match == null || match.winner != null)
                continue;
            if (match.p1 instanceof AdventureEventHuman)
                return match;
            if (match.p2 instanceof AdventureEventHuman) {
                AdventureEventParticipant opponent = match.p1;
                match.p1 = match.p2;
                match.p2 = opponent;
                return match;
            }
        }
        return null;
    }

    /**
     * The round an event stuck past an unplayed match should go back to, or -1 when it is not stuck. An event is stuck
     * when its current round has no pairings yet and the round before still has a match with no winner: a Bracket event
     * cannot pair that round (AdventureEventData.getMatches returns null), so the round before has to be finished first.
     */
    public static int stuckBehindRound(Map<Integer, List<AdventureEventMatch>> matches, int currentRound) {
        if (matches == null || currentRound <= 1 || matches.containsKey(currentRound))
            return -1;
        List<AdventureEventMatch> previous = matches.get(currentRound - 1);
        if (previous == null)
            return -1;
        for (AdventureEventMatch match : previous) {
            if (match != null && match.winner == null)
                return currentRound - 1;
        }
        return -1;
    }
}
