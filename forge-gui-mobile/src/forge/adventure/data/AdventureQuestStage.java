package forge.adventure.data;

import forge.adventure.character.EnemySprite;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.scene.TileMapScene;
import forge.adventure.stage.MapStage;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.AdventureQuestEvent;
import forge.adventure.util.AdventureQuestEventType;
import forge.adventure.util.Current;
import forge.adventure.util.DungeonRotation;
import forge.util.Aggregates;

import java.io.Serializable;
import java.util.*;
import java.util.stream.Collectors;

import static forge.adventure.util.AdventureQuestController.ObjectiveTypes.*;
import static forge.adventure.util.AdventureQuestController.QuestStatus.*;

public class AdventureQuestStage implements Serializable {

    private static final long serialVersionUID = 12042023L;

    public int id;
    private AdventureQuestController.QuestStatus status = INACTIVE;
    public String name = "";
    public String description = "";
    public boolean anyPOI = false; //false: Pick one PoI. True: Any PoI matching tags is usable
    public String mapFlag; //Map (or quest) flag to check
    public int mapFlagValue; //Minimum value for the flag
    public int count1; //use defined by objective type, this can be enemies to defeat, minimum PoI distance, etc
    public int count2; //use defined by objective type, this can be enemies to defeat, minimum PoI distance, etc
    public int count3; //use defined by objective type, this can be enemies to defeat, minimum PoI distance, etc
    public int count4; //use defined by objective type, this can be enemies to defeat, minimum PoI distance, etc
    private int progress1; //Progress toward count1
    private int progress2; //Progress toward count2
    private int progress3; //Progress toward count3
    private int progress4; //Progress toward count3
    public boolean mixedEnemies; //false: Pick one enemy type. True: Combine all potential types
    public boolean here; //Default PoI selection to current location
    private PointOfInterest targetPOI; //Destination. Expand to array to cover "anyPOI?"
    private transient EnemySprite targetSprite; //EnemySprite targeted by this quest stage.
    private EnemyData targetEnemyData; //Valid enemy type for this quest stage when mixedEnemies is false.
    public List<String> POITags = new ArrayList<>(); //Tags defining potential targets
    public boolean worldMapOK = false; //Accept progress toward this objective outside any POI
    public AdventureQuestController.ObjectiveTypes objective;
    public List<Integer> prerequisiteIDs = new ArrayList<>();
    public List<String> enemyTags = new ArrayList<>(); //Tags defining potential targets
    public List<String> enemyExcludeTags = new ArrayList<>(); //Tags denoting invalid targets
    // Native color-based Defeat filters (2026-08-29, faction-quest round). questTags-based color
    // matching (BiomeX/IdentityX) only reliably covers a small hand-curated slice of the enemy
    // catalog (verified: IdentityX tracks card-flavor color, not the enemy's own EnemyData.colors,
    // and BiomeX only tags ~22% of enemies) - these read the real, ~98%-populated colors field
    // directly instead. At most one of the two should be set per stage; deliberately excluded from
    // AdventureQuestController.getExtraQuestSpawns()'s tag-scan (see that method's comment) so a
    // stage using either of these never falls into "empty enemyTags matches the whole catalog."
    public String enemyColorLetter; // single MTG color letter (W/U/B/R/G) - matches ANY enemy whose EnemyData.colors contains it
    public String territoryMageColor; // lowercase color name (e.g. "black") - matches ONLY a live dispatched attack mage (EnemySprite.territoryColor) of that color, never an ordinary roamer
    public List<String> itemNames = new ArrayList<>(); //Tags defining items to use
    public List<String> equipNames = new ArrayList<>(); //Tags defining equipment to use
    public boolean prologueDisplayed = false;
    public boolean epilogueDisplayed = false;
    public DialogData prologue;
    public DialogData epilogue;
    public DialogData failureDialog;
    // Round 893: this stage's prologue is a where-to-look hint, kept on the quest log's card while the stage is active
    // (QuestLogScene). Read from the template (AdventureQuestController.stageHintOnCard), so a saved quest has it too.
    public boolean hintOnCard = false;
    public String deliveryItem = ""; //Imaginary item to get/fetch/deliver. Could be a general purpose field.
    public String POIToken; //If defined, ignore tags input and use the target POI from a different stage's objective instead.
    private transient List<Integer> _parsedPrerequisiteNames;
    private transient List<PointOfInterest> validPOIs;
    /** Round 702: this stage's place is where an Arena stage is fought - set by AdventureQuestData.initializeStage(). */
    transient boolean needsPlayableArena;
    /** Round 973: setTargetPOI() picked this stage's place itself (not a token or "here"), so
     *  DungeonRotation.onQuestTargetBound() is owed - AdventureQuestData.applyTargetEffects() pays it when the quest is
     *  issued, on accept for a job board's offer. Not saved. */
    transient boolean bindOwed;
    public boolean allowInactivePOI = false;
    // Navigation-only town filter for the world-map quest arrow ("ruinedTown"/"survivingTown",
    // 2026-08-27 user request) - see getNavPOIs() for why this exists separately from validPOIs.
    public String navPOIFilter = "";
    public boolean unseen; // status changed since the quest log last showed this quest

    public UUID stageID;

    public void initialize() {
        if (stageID == null) {
            stageID = UUID.randomUUID();
        }
        validPOIs = Current.world().getAllPointOfInterest();
    }

    public void checkPrerequisites(List<Integer> completedStages) {
        if (status != INACTIVE)
            return;
        for (Integer prereqID : prerequisiteIDs) {
            if (!completedStages.contains(prereqID)) {
                return;
            }
        }
        status = ACTIVE;
        unseen = true;
    }

    public AdventureQuestController.QuestStatus getStatus() {
        return status;
    }

    /** Round 481 (InvasionQuests): the count toward count3, so a caller can tell an event counted. */
    public int getProgress3() {
        return progress3;
    }

    public PointOfInterest getTargetPOI() {
        return targetPOI;
    }

    public void setTargetPOI(PointOfInterest target) {
        if (!anyPOI)
            targetPOI = target;
    }

    public void setTargetPOI(Dictionary<String, PointOfInterest> poiTokens, String questName) {
        if (worldMapOK)
            return;
        if (POIToken != null && !POIToken.isEmpty()) {
            PointOfInterest tokenTarget = poiTokens.get(POIToken);
            if (tokenTarget != null) {
                setTargetPOI(tokenTarget);
                return;
            } else {
                System.out.println("Quest '" + questName + "' -  Stage '" + this.name + "' failed to generate POI from token reference: '" + POIToken + "'");
            }
        }
        if (here) {
            setTargetPOI(AdventureQuestController.instance().mostRecentPOI);
            return;
        }
        // Tag-filter FIRST, then the active-filter (2026-08-16 reorder - see below): both filters
        // still apply on the normal path, but the tag-matched-yet-inactive pool must survive as a
        // fallback rather than being discarded before tags are even checked.
        for (String tag : POITags) {
            validPOIs.removeIf(q -> Arrays.stream(q.getData().questTags).noneMatch(tag::equals));
        }
        // TFR round 347: a place retired for good (DungeonRotation.isRetired - its once-per-game prize is paid) is never a
        // target; the inactive fallback below would bind it and DungeonRotation.onQuestTargetBound() force-spawn it.
        validPOIs.removeIf(DungeonRotation::isRetired);
        validPOIs.removeIf(DungeonRotation::isNotYet); // round 513: nor a place whose first day is still ahead
        if (!allowInactivePOI) {
            List<PointOfInterest> activeMatched = new ArrayList<>(validPOIs);
            activeMatched.removeIf(q -> !q.getActive()); //inactive POIs do not appear on map until conditions are met to activate them
            if (!activeMatched.isEmpty() || anyPOI) {
                validPOIs = activeMatched;
            }
            // else: every tag-matching POI is currently an inactive dungeon-rotation reserve slot
            // (only DungeonRotation ever deactivates a POI). Keep the inactive pool - the pick
            // below will bind one and DungeonRotation.onQuestTargetBound() force-spawns it, so
            // the quest ALWAYS points at a real, enterable location (2026-08-16 user spec:
            // "confirm the dungeon actually exists... if not, we need to spawn that into
            // existence"). The old behavior silently left targetPOI null here - the stage could
            // never complete and the offer text showed a raw "$(poi_1)" token.
        }
        if (needsPlayableArena) {
            // Round 702: an arena quest names only a place whose arena can be fought in today (TownRestoration.
            // hasPlayableArena) - not Naktamun, which has none, nor a Capitol whose arena is still rubble.
            List<PointOfInterest> withArena = new ArrayList<>(validPOIs);
            withArena.removeIf(q -> !forge.adventure.util.TownRestoration.hasPlayableArena(q));
            System.out.println("[TFR-QuestArena] " + questName + ": " + withArena.size() + " of " + validPOIs.size()
                    + " places have a playable arena" + (withArena.isEmpty() ? " - keeping the unfiltered list" : ""));
            if (!withArena.isEmpty())
                validPOIs = withArena;
        }
        if (!anyPOI) {
            if (validPOIs.isEmpty()) {
                //no POI matched, fall back to anyPOI valid for the objective that doesn't match all tags
                validPOIs = Current.world().getAllPointOfInterest();
                return;
            }
            int targetIndex = (count1 * validPOIs.size() / 100);
            int variance = (count2 * validPOIs.size()) / 100;
            // Round 461 (Eviction Notice "always the same dungeon"): the pick is uniform over the window around count1
            // that fits the list. It used to clamp a window running below index 0 to 0 - count1 0 with count2 25
            // sent half of all rolls to the single nearest place. And the place this quest named last time is skipped
            // when the window holds another.
            int lo = Math.max(0, targetIndex - variance);
            int hi = Math.min(validPOIs.size() - 1, targetIndex + variance);
            targetIndex = lo > hi ? targetIndex : lo + new Random().nextInt(hi - lo + 1);

            if (targetIndex < validPOIs.size() && targetIndex >= 0) {
                validPOIs.sort(new AdventureQuestController.DistanceSort());
                String last = AdventureQuestController.instance().lastQuestTarget(questName);
                if (last != null && hi > lo && last.equals(validPOIs.get(targetIndex).getID()))
                    targetIndex = targetIndex == hi ? lo + new Random().nextInt(hi - lo) : targetIndex + 1;
                setTargetPOI(validPOIs.get(targetIndex));
                AdventureQuestController.instance().setLastQuestTarget(questName, validPOIs.get(targetIndex).getID());
                System.out.println("[TFR-QuestTarget] " + questName + " -> " + validPOIs.get(targetIndex).getDisplayName()
                        + " (#" + targetIndex + " by distance of " + validPOIs.size() + ", window " + lo + "-" + hi + ")");
            } else {
                if (count1 != 0 || count2 != 0) {
                    System.out.println("Quest '" + questName + "' -  Stage '" + this.name + "' has invalid count1 ('" + count1 + "') and/or count2 ('" + count2 + "') value");
                }
                setTargetPOI(Aggregates.random(validPOIs));
            }
            // Existence guarantee + timer runway (2026-08-16 user spec): force-spawn the target
            // if it was picked from the inactive reserve, and either way push a rotatable
            // target's despawn day out 30 days so a freshly-given quest can't have its dungeon
            // rotate away mid-quest. No-op for towns/story dungeons/non-rotation planes.
            // Round 973 (Fable review P3-40): owed here, paid by AdventureQuestData.applyTargetEffects() - on accept for
            // a job board's offer, so a declined offer spawns and extends nothing.
            if (targetPOI != null)
                bindOwed = true;
        }
        //"else" any POI matching all the POITags is valid, evaluate as needed
    }

    public EnemySprite getTargetSprite() {
        return targetSprite;
    }

    public void setTargetEnemyData(EnemyData target) {
        targetEnemyData = target;
    }

    public EnemyData getTargetEnemyData() {
        if (targetEnemyData == null && targetSprite != null)
            return targetSprite.getData();
        return targetEnemyData;
    }

    public void setTargetSprite(EnemySprite target) {
        targetSprite = target;
    }

    public boolean checkIfTargetLocation() {
        return checkIfTargetLocation(TileMapScene.instance().rootPoint);
    }

    /**
     * Round 486: a Travel stage reached at a place's shut gate (WorldStage, the five Chapter-1 castles) counts as found -
     * the user chose that the story quest's "Find the X Castle" still completes there. On the world map
     * checkIfTargetLocation() answers worldMapOK, so the place is matched here directly. True when this stage advanced.
     */
    public boolean arriveAtGate(PointOfInterest place) {
        if (status != ACTIVE || objective != Travel || place == null || place.getData() == null)
            return false;
        boolean matches;
        List<String> placeTags = place.getData().questTags == null ? java.util.Collections.emptyList()
                : Arrays.asList(place.getData().questTags);
        if (targetPOI != null) {
            matches = targetPOI.getPosition().equals(place.getPosition());
        } else if (anyPOI) {
            // Round 516 (code review): "any place" still means any place WITH the stage's tags, as checkIfTargetLocation
            // reads it - "Find a Dungeon/Cave", "Go to a town" or "Wait for The Tinker" completed at a shut castle gate.
            matches = placeTags.containsAll(POITags);
        } else {
            matches = !POITags.isEmpty() && placeTags.containsAll(POITags);
        }
        if (!matches)
            return false;
        status = ++progress3 >= count3 ? COMPLETE : status;
        return true;
    }

    public boolean checkIfTargetLocation(PointOfInterest locationToCheck) {
        if (!MapStage.getInstance().isInMap())
        {
            return worldMapOK;
        }
        if (targetPOI == null) {
            List<String> enteredTags = Arrays.stream(locationToCheck.getData().questTags).collect(Collectors.toList());
            for (String tag : POITags) {
                if (!enteredTags.contains(tag)) {
                    return false;
                }
            }
        }
        if (targetPOI != null) {
            return targetPOI.getPosition().equals(locationToCheck.getPosition());
        }
        return anyPOI;
    }

    public boolean checkIfTargetEnemy(EnemySprite enemy) {
        // Native color filters (see field comments) take priority and are mutually exclusive
        // with the questTags path below - both new faction-quest stage kinds set neither
        // targetEnemyData nor enemyTags, so falling through would otherwise degenerate into
        // "any enemy at all" (empty enemyTags matches everything in the loop below).
        if (territoryMageColor != null && !territoryMageColor.isEmpty()) {
            return territoryMageColor.equalsIgnoreCase(enemy.territoryColor);
        }
        if (enemyColorLetter != null && !enemyColorLetter.isEmpty()) {
            String colors = enemy.getData().colors;
            return colors != null && colors.contains(enemyColorLetter);
        }
        if (targetEnemyData != null || targetSprite == null)
            return matchesTargetEnemyData(enemy.getData());
        return targetSprite.equals(enemy);
    }

    /**
     * Round 322: the identity half of checkIfTargetEnemy() for a bare EnemyData - the enemy a MAP authored at a
     * placement, which is all that is left of it once it has been beaten. The fixed-target test and the tag test,
     * moved here from checkIfTargetEnemy() unchanged; the color and attack-mage filters never bind a stage to a
     * place, so they are not asked. Also what AdventureQuestController.isQuestTargetPlacement() asks of a template.
     */
    public boolean matchesTargetEnemyData(EnemyData data) {
        if (data == null)
            return false;
        if (targetEnemyData != null)
            return data.match(targetEnemyData);
        ArrayList<String> candidateTags = new ArrayList<>(Arrays.asList(data.questTags));
        int tagCount = candidateTags.size();

        candidateTags.removeAll(enemyExcludeTags);
        if (candidateTags.size() != tagCount) {
            return false;
        }

        candidateTags.removeAll(enemyTags);
        return candidateTags.size() == tagCount - enemyTags.size();
    }

    /** Round 322: true when this stage sends the player to one place to beat an enemy it names by tags or by a fixed
     *  target - the shape of quest 45's "Defeat the mine captain". A worldMapOK stage also takes world-map kills and
     *  the color / attack-mage stages match on something else, so no single map placement is ever their only way. */
    public boolean isPlaceBoundEnemyTarget() {
        if (objective != Defeat || worldMapOK)
            return false;
        if (enemyColorLetter != null && !enemyColorLetter.isEmpty())
            return false;
        if (territoryMageColor != null && !territoryMageColor.isEmpty())
            return false;
        return targetEnemyData != null || (enemyTags != null && !enemyTags.isEmpty());
    }

    public AdventureQuestStage() {

    }

    public AdventureQuestStage(AdventureQuestStage other) {
        this.status = other.status;
        this.unseen = other.unseen;
        this.prologueDisplayed = other.prologueDisplayed;
        this.prologue = new DialogData(other.prologue);
        this.epilogueDisplayed = other.epilogueDisplayed;
        this.epilogue = new DialogData(other.epilogue);
        this.failureDialog = new DialogData(other.failureDialog);
        this.hintOnCard = other.hintOnCard;
        this.name = other.name;
        this.description = other.description;
        this.progress1 = other.progress1;
        this.progress2 = other.progress2;
        this.progress3 = other.progress3;
        this.count1 = other.count1;
        this.count2 = other.count2;
        this.count3 = other.count3;
        this.count4 = other.count4;
        this.enemyTags = other.enemyTags;
        this.enemyExcludeTags = other.enemyExcludeTags;
        this.anyPOI = other.anyPOI;
        this.here = other.here;
        this.targetPOI = other.targetPOI;
        this.objective = other.objective;
        this.mapFlagValue = other.mapFlagValue;
        this.mapFlag = other.mapFlag;
        this.equipNames = other.equipNames;
        this.mixedEnemies = other.mixedEnemies;
        this.itemNames = other.itemNames;
        this.prerequisiteIDs = other.prerequisiteIDs;
        this.POIToken = other.POIToken;
        this.id = other.id;
        this.POITags = other.POITags;
        this.targetEnemyData = other.targetEnemyData;
        this.deliveryItem = other.deliveryItem;
        this.worldMapOK = other.worldMapOK;
        this.allowInactivePOI = other.allowInactivePOI;
        this.navPOIFilter = other.navPOIFilter;
        this.enemyColorLetter = other.enemyColorLetter;
        this.territoryMageColor = other.territoryMageColor;
    }

    /** Compares by ID, because a loaded save holds its own copies of the quest's POIs. */
    public boolean hasValidPOI(PointOfInterest poi) {
        return poi != null && getValidPOIs().stream().anyMatch(valid -> valid.getID().equals(poi.getID()));
    }

    public List<PointOfInterest> getValidPOIs() {
        if (worldMapOK)
            return new ArrayList<>();
        if (objective == Hunt)
            return new ArrayList<>();
        if (validPOIs == null)
            validPOIs = new ArrayList<>();
        if (validPOIs.size() != 1 && targetPOI != null) {
            validPOIs.clear();
            validPOIs.add(targetPOI);
        }
        if (validPOIs.isEmpty() && targetPOI == null && !POITags.isEmpty())
        {
            validPOIs = Current.world().getAllPointOfInterest();
            if (!allowInactivePOI) {
                validPOIs.removeIf(q -> !q.getActive()); //inactive POIs do not appear on map until conditions are met to activate them
            }
            for (String tag : POITags) {
                validPOIs.removeIf(q -> Arrays.stream(q.getData().questTags).noneMatch(tag::equals));
            }
        }
        return validPOIs;
    }

    /** Navigation-only POI pool for the world-map quest arrow (2026-08-27 user request: the
     *  "Find a ruined town"/"Find a surviving town" tutorial stages should guide the player the
     *  way "find a dungeon" does). Those stages are worldMapOK character-flag stages, which
     *  getValidPOIs() correctly hides from the arrow - and worldMapOK is load-bearing for their
     *  completion (the CHARACTERFLAG event carries no POI), so it cannot be dropped. Instead
     *  quests.json sets navPOIFilter on such a stage and the arrow calls this accessor; nothing
     *  in completion logic (handleEvent/checkIfTargetLocation) reads this pool, by construction.
     *  Recomputed per call: ruined-vs-surviving status changes at runtime (towns get restored),
     *  and the peek lookups are plain hashmap gets - cheap enough per frame. */
    public List<PointOfInterest> getNavPOIs() {
        if (navPOIFilter == null || navPOIFilter.isEmpty())
            return getValidPOIs();
        List<PointOfInterest> pool = Current.world().getAllPointOfInterest();
        pool.removeIf(q -> !q.getActive());
        for (String tag : POITags) {
            pool.removeIf(q -> Arrays.stream(q.getData().questTags).noneMatch(tag::equals));
        }
        pool.removeIf(q -> !matchesNavFilter(q));
        return pool;
    }

    private boolean matchesNavFilter(PointOfInterest poi) {
        try {
            // peek, never get: getPointOfInterestChanges() is get-or-create and would grow the
            // save with an empty entry for every town the arrow ever considered.
            forge.adventure.pointofintrest.PointOfInterestChanges changes =
                    forge.adventure.world.WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
            switch (navPOIFilter) {
                case "ruinedTown":
                    return forge.adventure.util.TownRestoration.isWastelandTown(poi.getData())
                            && !forge.adventure.util.TownRestoration.isNeutralSeededTown(changes)
                            && !forge.adventure.util.TownRestoration.isTownRestored(changes)
                            && !forge.adventure.util.TerritoryControl.isRingTown(poi); // round 115: never a Ring City
                case "survivingTown":
                    return forge.adventure.util.TownRestoration.isNeutralSeededTown(changes)
                            && !forge.adventure.util.TerritoryControl.isRingTown(poi); // round 115: an independent town, not one of the five Ring Cities
                case "restoredTown":
                    return forge.adventure.util.TownRestoration.isTownRestored(changes);
                case "tagged": // round 102: any POI that carries the stage's POITags (the Ring City stages of quest 75)
                    return true;
                default:
                    return false;
            }
        } catch (Exception e) {
            return false;
        }
    }

    public AdventureQuestController.QuestStatus handleEvent(AdventureQuestEvent event) {
        boolean wasComplete = status == COMPLETE;
        updateStatus(event);
        if (!wasComplete && status == COMPLETE)
            unseen = true;
        return status;
    }

    private AdventureQuestController.QuestStatus updateStatus(AdventureQuestEvent event) {
        if (objective == Fetch && hasRequiredFetchItems()) {
            status = COMPLETE;
            return status;
        }

        if (!checkIfTargetLocation(event.poi))
            return status;

        if (event.enemy != null && !checkIfTargetEnemy(event.enemy))
            return status;

        switch (objective) {
            case CharacterFlag:
                if (event.type == AdventureQuestEventType.CHARACTERFLAG)
                    status = event.flagName != null && event.flagName.equals(this.mapFlag) && event.flagValue >= this.mapFlagValue ? COMPLETE : status;
                break;
            case CompleteQuest:
                status = event.type == AdventureQuestEventType.QUESTCOMPLETE
                        && (anyPOI || event.otherQuest != null && event.otherQuest.sourceID.equals(targetPOI.getID()))
                        && ++progress3 >= count3 ? COMPLETE : status;
                break;
            case Clear:
                if (event.clear && event.winner) {
                    status = COMPLETE;
                }
                break;
            case ClearDungeons:
                // Round 240: one DUNGEONCLEARED per dungeon the player really emptied - see
                // AdventureQuestController.updateDungeonCleared(). Counted from the moment the quest is
                // taken, like Defeat: dungeons cleared before it was offered do not count.
                if (event.type != AdventureQuestEventType.DUNGEONCLEARED)
                    break;
                status = ++progress3 >= count3 ? COMPLETE : status;
                announceProgress();
                break;
            case Defeat:
                if (event.type != AdventureQuestEventType.MATCHCOMPLETE)
                    break;
                if (event.winner) {
                    status = ++progress3 >= count3 ? COMPLETE : status;
                    announceProgress(); // round 240: "2 of 5" - the color quests now ask for five
                } else {
                    status = ++progress4 >= count4 && count4 > 0 ? FAILED : status;
                }
                break;
            case Arena:
                status = event.type == AdventureQuestEventType.ARENACOMPLETE
                        && event.winner //if event won & not conceded
                        && ++progress3 >= count3 ? COMPLETE : status;
                break;
            case EventFinish:
                if (event.type != AdventureQuestEventType.EVENTCOMPLETE)
                    break;
                status = ++progress3 >= count3 ? COMPLETE : status;
                break;
            case EventWin:
                if (event.type != AdventureQuestEventType.EVENTCOMPLETE)
                    break;
                if (event.winner) {
                    status = ++progress3 >= count3 ? COMPLETE : status;
                } else {
                    status = ++progress4 >= count4 && count4 > 0 ? FAILED : status;
                }
                break;
            case EventWinMatches:
                if (event.type != AdventureQuestEventType.EVENTMATCHCOMPLETE)
                    break;
                if (event.winner) {
                    status = ++progress3 >= count3 ? COMPLETE : status;
                } else {
                    status = ++progress4 >= count4 && count4 > 0 ? FAILED : status;
                }
                break;
            case Fetch:
                if (event.type == AdventureQuestEventType.RECEIVEITEM) {
                    if ((itemNames.isEmpty()) || (event.item != null && itemNames.contains(event.item.name)))
                        status = ++progress1 >= count1 ? COMPLETE : status;
                }
                else if (event.type == AdventureQuestEventType.USEITEM) {
                    if ((itemNames.isEmpty()) || (event.item != null && itemNames.contains(event.item.name)))
                        status = ++progress3 >= count3 ? COMPLETE : status;
                }
                break;
            case Hunt:
                if (event.type == AdventureQuestEventType.DESPAWN) {
                    status = event.enemy.equals(targetSprite) ? FAILED : status;
                } else if (event.type == AdventureQuestEventType.MATCHCOMPLETE) {
                    if (event.winner) {
                        status = event.enemy.equals(targetSprite) ? COMPLETE : status;
                    } else {
                        status = ++progress4 >= count4 && count4 > 0 ? FAILED : status;
                    }
                }
                break;
            case Leave:
                if (event.type == AdventureQuestEventType.LEAVEPOI)
                    status = ++progress3 >= count3 ? COMPLETE : status;
                break;
            case MapFlag:
                if (event.type == AdventureQuestEventType.MAPFLAG)
                    status = event.flagName != null &&  event.flagName.equals(this.mapFlag) && event.flagValue >= this.mapFlagValue ? COMPLETE : status;
                break;
            case QuestFlag:
                if (event.type == AdventureQuestEventType.QUESTFLAG)
                    status = event.flagName != null &&  event.flagName.equals(this.mapFlag) && event.flagValue >= this.mapFlagValue ? COMPLETE : status;
                break;
            case HaveReputation:
                //presumed that WorldMapOK will be set on this type, as reputation will occasionally be updated remotely by quests
                if (event.type == AdventureQuestEventType.REPUTATION)
                    status = checkIfTargetLocation(event.poi) && event.count3 >= count3 ? COMPLETE : status;
                break;
            case HaveReputationInCurrentLocation:
                if (event.type == AdventureQuestEventType.ENTERPOI || event.type == AdventureQuestEventType.REPUTATION)
                    status = event.count3 >= count3 ? COMPLETE : status;
                break;
            case Delivery:
                //will eventually differentiate from Travel
            case Travel:
                status = ++progress3 >= count3 ? COMPLETE : status;
                break;
            case Use:
                status = event.type == AdventureQuestEventType.USEITEM
                        && (itemNames.isEmpty()) || itemNames.contains(event.item.name)
                        && ++progress3 >= count3 ? COMPLETE : status;
                break;
        }
        return status;
    }

    /** Retroactive flag-objective completion (2026-08-26 user request: "add safeguards if the
     *  player does something before a quest. Like builds a capitol, before the quest fires").
     *  Flag objectives normally complete only on the live flag EVENT - a flag set BEFORE the
     *  stage activated would otherwise never complete it (the event already fired, and the
     *  stateless crossing can't recur unless the player repeats the action). Called from
     *  AdventureQuestData.activateNextStages() the moment a stage turns ACTIVE - the same
     *  activation-time retro-check pattern Fetch already uses via hasRequiredFetchItems().
     *  Deliberately bypasses the location gate: this is a check of persisted STATE, not a live
     *  event, so where the player happens to be standing is irrelevant. Returns true if the
     *  stage was completed retroactively. */
    public boolean retroCompleteIfFlagSatisfied() {
        if (status != ACTIVE || mapFlag == null || mapFlag.isEmpty())
            return false;
        // Round 235 (user, with the quest log open: "What does 'rescue the white captive' mean. I just found
        // the white castle and it's already checked off. I did not do anything"). A stage that names NO
        // mapFlagValue means "once this flag is set at all" - the live path in handleEvent() completes it on
        // any event for that flag, since every event value is >= 0. But this check reads STATE, and an unset
        // flag reads 0, so against the raw value it was 0 >= 0: true for a flag nobody had ever touched. The
        // five "Rescue the <Color> Captive" stages of story quest 52 are written that way, and each ticked
        // itself the instant its "Find the Castle" prerequisite completed. "Set at all" is >= 1.
        final int required = retroFlagThreshold();
        boolean satisfied = false;
        try {
            if (objective == CharacterFlag) {
                satisfied = Current.player().getCharacterFlag(mapFlag) >= required;
            } else if (objective == QuestFlag) {
                satisfied = Current.player().getQuestFlag(mapFlag) >= required;
            } else if (objective == MapFlag) {
                // Per-POI flags: check the bound target if there is one, otherwise (anyPOI
                // stages like "restore a town" / "build a Trader") scan every recorded POI's
                // flags - bounded by POIs the player has actually interacted with, and this
                // only runs once per stage activation.
                if (targetPOI != null) {
                    forge.adventure.pointofintrest.PointOfInterestChanges targetChanges =
                            forge.adventure.world.WorldSave.getCurrentSave().peekPointOfInterestChanges(targetPOI.getID());
                    satisfied = targetChanges != null
                            && targetChanges.getMapFlags().getOrDefault(mapFlag, (byte) 0) >= required;
                } else if (anyPOI) {
                    for (forge.adventure.pointofintrest.PointOfInterestChanges anyChanges
                            : forge.adventure.world.WorldSave.getCurrentSave().getAllPointOfInterestChanges()) {
                        if (anyChanges.getMapFlags().getOrDefault(mapFlag, (byte) 0) >= required) {
                            satisfied = true;
                            break;
                        }
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace(); // a safeguard must never break quest activation
        }
        if (satisfied) {
            status = COMPLETE;
            System.out.println("[TFR-MainQuest] stage \"" + name + "\" retro-completed on activation (flag "
                    + mapFlag + " already >= " + required + ")");
        }
        return satisfied;
    }

    /** Round 244 (user: "Color quests don't count kills inside dungeons. - Make them count."). quests.json now
     *  gives the ten color-hunt stages anyPOI, which is what lets checkIfTargetLocation() accept a kill inside a
     *  map; a quest ALREADY in a save carries its stage as it was issued, so the same flag is adopted on load.
     *  The shape tested is exactly that family: a Defeat stage that picks its prey by color letter and counts
     *  on the world map. Nothing else in quests.json has it.
     *  @return true when this stage was changed */
    public boolean adoptDungeonKillsForColorHunt() {
        if (objective != Defeat || anyPOI || !worldMapOK || enemyColorLetter == null || enemyColorLetter.isEmpty())
            return false;
        anyPOI = true;
        return true;
    }

    /** Round 240: " (2/5)" for a stage that counts toward more than one, else "". The quest log appends it
     *  to the stage name - a "kill five" or "clear three" quest cannot be played blind. */
    public String getProgressText() {
        if (count3 <= 1)
            return "";
        if (objective != Defeat && objective != ClearDungeons && objective != CompleteQuest
                && objective != Arena && objective != EventFinish)
            return "";
        return " (" + Math.min(progress3, count3) + "/" + count3 + ")";
    }

    /** Round 240: a HUD line each time a counted stage moves, short of the last step (which the quest's
     *  own "Quest Updated" notice announces). */
    private void announceProgress() {
        if (count3 > 1 && progress3 < count3)
            forge.adventure.stage.GameHUD.getInstance().addNotification(name + ": " + progress3 + " of " + count3);
    }

    /** Round 235: what a flag must have reached for a STATE check to call it satisfied - never below 1,
     *  because 0 is what an unset flag reads. See retroCompleteIfFlagSatisfied(). */
    private int retroFlagThreshold() {
        return Math.max(1, mapFlagValue);
    }

    /**
     * Round 235: undo the bug above in a save that already carries it. Reopens this stage when it is
     * COMPLETE, names no flag value, and its player-level flag has never been set - a combination only the
     * 0 >= 0 retro-check could produce, because a live completion needs an event for the flag, and the maps
     * only ever set these flags to 1. Deliberately narrow: a stage WITH a value is left alone even if its
     * flag has since dropped below it (a town count can fall after "restore five towns" was honestly done),
     * and MapFlag stages are per-POI and not part of this bug.
     *
     * @return true when the stage was reopened
     */
    public boolean reopenIfCompletedByUnsetFlag(forge.adventure.player.AdventurePlayer player) {
        if (status != COMPLETE || mapFlag == null || mapFlag.isEmpty() || mapFlagValue > 0 || player == null)
            return false;
        int current;
        if (objective == QuestFlag)
            current = player.getQuestFlag(mapFlag);
        else if (objective == CharacterFlag)
            current = player.getCharacterFlag(mapFlag);
        else
            return false;
        if (current > 0)
            return false;
        status = ACTIVE;
        return true;
    }

    /** Round 235: an ACTIVE stage goes back to INACTIVE when one of its prerequisites has been reopened -
     *  activateNextStages() brings it back the normal way once they are honestly complete. */
    public boolean deactivateIfPrerequisiteOpen(List<Integer> completedStages) {
        if (status != ACTIVE)
            return false;
        for (Integer prereqID : prerequisiteIDs) {
            if (!completedStages.contains(prereqID)) {
                status = INACTIVE;
                return true;
            }
        }
        return false;
    }

    /** Retroactive Travel-objective completion (2026-09-15 user request, with a screenshot of the
     *  main quest listing five unchecked castles: "I already found them in my game before the quest.
     *  I'd like it to remember that, so when this quest comes up and one or more of the AI capitols
     *  have already been found, it should know that and mark it as done").
     *
     *  A Travel stage completes only through handleEvent(), gated by checkIfTargetLocation(), which
     *  with worldMapOK false requires the player to be INSIDE the target's map. An arrival that has
     *  already happened cannot fire again, so a castle entered BEFORE the stage activated would stay
     *  unchecked for the rest of the run. Same gap retroCompleteIfFlagSatisfied() closes for flags,
     *  same fix: read persisted STATE at activation instead of waiting for an event that cannot recur.
     *
     *  isVisited() is the exact signal rather than a looser "seen it on the map" one - WorldStage
     *  sets it the moment loadPOI() runs, which is precisely the act a Travel stage is waiting for.
     *  So this can never mark a stage done on a weaker condition than playing it would have needed.
     *
     *  Travel ONLY, deliberately: Delivery shares Travel's case in handleEvent() but means "carry
     *  something there", and having once visited the destination delivers nothing. */
    public boolean retroCompleteIfPoiAlreadyVisited() {
        if (status != ACTIVE || objective != Travel)
            return false;
        // Round 220 (post-v1.10 review): a Travel stage asking for MORE than one arrival is a wait,
        // not a destination - handleEvent() advances it one arrival at a time (++progress3 >= count3).
        // Quest 49's "Wait for The Tinker" wants three separate visits to a QuestSource town, and
        // the giver's own town is one of those, so this would have completed the whole wait on the
        // spot. One past visit cannot stand in for several; those stages keep the live path.
        if (count3 > 1)
            return false;
        // Round 367 (the user: "it says go back to town to get your rewards ... then moments later it just resolves").
        // A "here" stage is bound to the town that GAVE the quest - the 54 "Return to town / collect the bounty" stages
        // of the board quests - and the player has always visited that town, so this paid the bounty wherever the
        // previous stage ended. A past visit proves nothing for a return trip; those stages wait for the real arrival,
        // as upstream's do. The first-visit stages this was written for (quest 52's castles etc.) never set "here".
        if (here)
            return false;
        // Round 367, the same reasoning: "go to any Town" (quest 86 "Word to the Courier", stage 2) is a trip, not a
        // discovery - every character has been in a town, so it completed the moment it was issued.
        if (anyPOI && POITags != null && POITags.size() == 1 && "Town".equals(POITags.get(0)))
            return false;
        boolean satisfied = false;
        try {
            if (targetPOI != null) {
                forge.adventure.pointofintrest.PointOfInterestChanges changes =
                        forge.adventure.world.WorldSave.getCurrentSave().peekPointOfInterestChanges(targetPOI.getID());
                satisfied = changes != null && changes.isVisited();
            } else if (anyPOI) {
                // Unbound stage: any POI carrying every one of this stage's tags counts, which is the
                // same test checkIfTargetLocation() applies to a live arrival. Deliberately does NOT
                // filter on getActive() - these stages set allowInactivePOI, and a castle the player
                // cleared and despawned is still a castle they found.
                for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
                    if (poi == null || poi.getData() == null || poi.getData().questTags == null)
                        continue;
                    if (!Arrays.asList(poi.getData().questTags).containsAll(POITags))
                        continue;
                    forge.adventure.pointofintrest.PointOfInterestChanges changes =
                            forge.adventure.world.WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
                    if (changes != null && changes.isVisited()) {
                        satisfied = true;
                        break;
                    }
                }
            }
        } catch (Exception e) {
            e.printStackTrace(); // a safeguard must never break quest activation
        }
        if (satisfied) {
            status = COMPLETE;
            System.out.println("[TFR-MainQuest] stage \"" + name + "\" retro-completed on activation ("
                    + (targetPOI != null ? targetPOI.getDisplayName() : "a matching location")
                    + " was already visited before this stage was issued)");
        }
        return satisfied;
    }

    /**
     * Round 694 (The One Demon on Discord, v1.22: "I got a quest to find the caravan but unknowingly cleared the dungeon
     * before the quest actually got to that part. Now I can't advance the quest."). A Clear stage completes only on the
     * live kill that empties its place (handleEvent, event.clear). Quest 44 binds the Bandit Cave when it is accepted
     * and restocks it then (AdventureQuestData.initializeStage empties the target's deleted objects); the player
     * emptied it while "Find the caravan" was still the open stage, so "Search the bandit cave" opened on a cave with
     * nobody left to beat - a Quest_ map, which never restocks. Same gap the retro-completions above close, same fix:
     * read STATE. Here that state is the place itself, so this needs the player inside the stage's target: called when
     * the stage activates (the player may be standing in it) and every time a place is entered
     * (AdventureQuestController.updateEnteredPOI). The whole place counts, every level (PlaceLevels): no enemy left on
     * the live level, none in any level's ledger, no level unvisited. A place emptied BEFORE the quest was issued was
     * restocked when it was issued, so this cannot pay for a clear the quest never asked for.
     */
    public boolean retroCompleteIfTargetAlreadyCleared() {
        if (status != ACTIVE || objective != Clear)
            return false;
        PointOfInterest here;
        try {
            here = TileMapScene.instance().rootPoint;
            if (here == null || !MapStage.getInstance().isInMap() || !checkIfTargetLocation(here))
                return false;
            forge.adventure.util.PlaceLevels.Status place = MapStage.getInstance().placeStatus(null);
            if (place.enemiesLeft())
                return false;
        } catch (Exception e) {
            e.printStackTrace(); // a safeguard must never break quest activation
            return false;
        }
        status = COMPLETE;
        System.out.println("[TFR-MainQuest] stage \"" + name + "\" retro-completed (" + here.getDisplayName()
                + " has no enemy left - it was cleared before this stage was issued)");
        return true;
    }

    /** Retroactive EventFinish completion (2026-09-16 user request: "if someone does an Inn
     *  tournament before we give the quest, let's trigger the quest").
     *  <p>
     *  An EventFinish stage only advances inside handleEvent(), on a live EVENTCOMPLETE. A
     *  tournament the player already sat through before "Participate in an Inn Tournament" was
     *  offered can never fire that event again, so the stage would sit unchecked until they played
     *  another one - asking the player to repeat something they had just done. Same gap that
     *  retroCompleteIfFlagSatisfied() closes for flags and retroCompleteIfPoiAlreadyVisited() for
     *  travel, and the same fix: read persisted STATE at activation.
     *  <p>
     *  PlayerStatistic.completedEvents is exactly that state - the per-character list of finished
     *  tournaments, saved and loaded with the rest of the statistics and cleared on a new game - so
     *  no new flag is introduced. Tournaments already finished count as progress, so a stage asking
     *  for several is credited rather than reset.
     *  <p>
     *  Requires at least one genuinely completed event before it will do anything, which also keeps
     *  a stage with count3 == 0 from completing itself out of thin air. */
    public boolean retroCompleteIfEventAlreadyFinished() {
        if (status != ACTIVE || objective != EventFinish)
            return false;
        boolean satisfied = false;
        try {
            int alreadyFinished = Current.player().getStatistic().completedEventCount();
            if (alreadyFinished <= 0)
                return false;
            if (alreadyFinished >= count3) {
                satisfied = true;
            } else if (alreadyFinished > progress3) {
                // Partial credit: a later live EVENTCOMPLETE increments on top of this.
                progress3 = alreadyFinished;
                System.out.println("[TFR-MainQuest] stage \"" + name + "\" credited " + alreadyFinished
                        + " of " + count3 + " tournament(s) already finished before it was issued");
            }
        } catch (Exception e) {
            e.printStackTrace(); // a safeguard must never break quest activation
        }
        if (satisfied) {
            status = COMPLETE;
            progress3 = count3;
            System.out.println("[TFR-MainQuest] stage \"" + name
                    + "\" retro-completed on activation (an Inn tournament was already played through"
                    + " before this stage was issued)");
        }
        return satisfied;
    }

    /**
     * Round 322 (player report on v1.13: "I've defeated the leader of the cave/dungeon, as well as all other monsters
     * just in case. The quest just doesn't progress"). The save repair behind
     * AdventureQuestController.creditBeatenQuestTargets(): this Defeat stage completes when {@code poi} is its place and
     * at least count3 placements already beaten there were, AS THE MAP AUTHORED THEM, its target.
     * <p>
     * From v1.10 (round 181) the dungeon re-theme could stand another creature in the target's placement. Beating it
     * removed the placement for good - the Cidryl Shard Mines are a Quest_ map, which never rotates or restocks - while
     * the stage, whose tag test the stand-in could not pass, stayed open with nothing left to fight. Only placements
     * beaten since the quest was issued can be in that list for a dungeon or cave target, because
     * AdventureQuestData.initializeStage() empties the target's deleted objects when the quest is issued.
     * <p>
     * A check of STATE, like the other retro-completions above: it asks for count3 beaten at once and never adds to
     * progress, so running it on every visit cannot count one placement twice.
     */
    public boolean retroCompleteIfTargetAlreadyBeaten(PointOfInterest poi, Iterable<EnemyData> beatenAsAuthored) {
        if (status != ACTIVE || poi == null || beatenAsAuthored == null || targetSprite != null || !isPlaceBoundEnemyTarget())
            return false;
        if (!checkIfTargetLocation(poi))
            return false;
        int needed = Math.max(1, count3);
        int beaten = 0;
        for (EnemyData data : beatenAsAuthored) {
            if (matchesTargetEnemyData(data))
                beaten++;
        }
        if (beaten < needed)
            return false;
        progress3 = Math.max(progress3, needed);
        status = COMPLETE;
        return true;
    }

    /** Completes an active stage whose condition holds, such as an item won somewhere other than the stage's target. */
    public void completeIfConditionHolds() {
        if (status == ACTIVE && conditionHolds()) {
            status = COMPLETE;
            unseen = true;
        }
    }

    private boolean conditionHolds() {
        AdventurePlayer player = Current.player();
        boolean atTarget = MapStage.getInstance().isInMap() && checkIfTargetLocation();
        switch (objective) {
            case Fetch:
                return hasRequiredFetchItems();
            case QuestFlag:
                return player.checkQuestFlag(mapFlag) && player.getQuestFlag(mapFlag) >= mapFlagValue;
            case CharacterFlag:
                return player.checkCharacterFlag(mapFlag) && player.getCharacterFlag(mapFlag) >= mapFlagValue;
            case MapFlag:
                return atTarget && MapStage.getInstance().checkQuestFlag(mapFlag) && MapStage.getInstance().getQuestFlag(mapFlag) >= mapFlagValue;
            case HaveReputation:
            case HaveReputationInCurrentLocation:
                return atTarget && TileMapScene.instance().getPointOfInterestChanges().getMapReputation() >= count3;
            default:
                return false;
        }
    }

    public boolean hasRequiredFetchItems() {
        if (objective != Fetch || itemNames == null || itemNames.isEmpty()) {
            return false;
        }

        // An unset count1 means one item, as it does when the stage counts items received
        int required = Math.max(count1, 1);
        int owned = 0;
        for (String itemName : itemNames) {
            if (itemName == null || itemName.isEmpty()) {
                continue;
            }
            owned += Current.player().countItem(itemName);
            if (owned >= required) {
                return true;
            }
        }
        return false;
    }
}
