package forge.adventure.util;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Json;
import com.badlogic.gdx.utils.JsonReader;
import com.badlogic.gdx.utils.JsonValue;
import com.badlogic.gdx.utils.Timer;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.*;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.scene.TileMapScene;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.world.WorldSave;
import forge.util.Aggregates;
import forge.util.Localizer;

import java.io.Serializable;
import java.time.LocalDate;
import java.util.*;
import java.util.stream.Collectors;

import static forge.adventure.util.AdventureQuestController.QuestStatus.*;

public class AdventureQuestController implements Serializable {
    // Save compatibility: pinned 2026-09-03 (round 90) at the value derived from the v1.04 class shape so save compatibility no longer depends on the class not changing.
    private static final long serialVersionUID = 8650489637624890168L;


    /** Tracks one quest, or none when null. The arrow then points to the quest's nearest objective. */
    public static void trackQuest(AdventureQuestData quest) {
        for (AdventureQuestData q: Current.player().getQuests()){
            q.isTracked = q.equals(quest);
        }
        Current.player().setNavigationTarget(null);
    }

    /** Round 358: one quest's share of a spawn roll - the quest's name (for the log) and the creature picked from it. */
    public static final class QuestSpawnPick {
        public final String quest;
        public final EnemyData enemy;
        public final int questCount;
        QuestSpawnPick(String quest, EnemyData enemy, int questCount) {
            this.quest = quest;
            this.enemy = enemy;
            this.questCount = questCount;
        }
    }

    /**
     * Round 358 (the user took round 357's recommendation): the QUEST first, then a creature from it. The flat list
     * below is the union of every active Defeat stage's tag matches, so a quest with a wide tag (15 Soldiers) crowded
     * out one with a narrow tag (5 Merfolk), and every extra quest slowed the others by its pool size. Now each quest
     * with anything to send gets an equal share of the rolls. Null when no active quest has a creature to send.
     */
    public QuestSpawnPick pickExtraQuestSpawn(float difficultyFactor, Random rand) {
        List<AdventureQuestData> quests = new ArrayList<>();
        List<List<EnemyData>> pools = new ArrayList<>();
        for (AdventureQuestData q : Current.player().getQuests()) {
            List<EnemyData> pool = getExtraQuestSpawns(q, difficultyFactor);
            if (!pool.isEmpty()) {
                quests.add(q);
                pools.add(pool);
            }
        }
        if (pools.isEmpty())
            return null;
        int pick = rand.nextInt(pools.size());
        List<EnemyData> pool = pools.get(pick);
        return new QuestSpawnPick(quests.get(pick).getName(), pool.get(rand.nextInt(pool.size())), pools.size());
    }

    public List<EnemyData> getExtraQuestSpawns(float difficultyFactor){
        List<EnemyData> extraSpawns = new ArrayList<>();
        for (AdventureQuestData q : Current.player().getQuests())
            extraSpawns.addAll(getExtraQuestSpawns(q, difficultyFactor));
        return extraSpawns;
    }

    /** One quest's creatures for the extra spawn - round 358 split this out of the all-quests loop above. */
    private List<EnemyData> getExtraQuestSpawns(AdventureQuestData q, float difficultyFactor) {
        List<EnemyData> extraSpawns = new ArrayList<>();
        {
            for (AdventureQuestStage c : q.stages) {
                if (c.getStatus().equals(ACTIVE) && c.objective.equals(ObjectiveTypes.Defeat)) {
                    if (isTfrPlane() && !worldMapSpawnCanCount(c)) {
                        logWorldMapSpawnSkipped(q, c);
                        continue;
                    }
                    if (c.getTargetEnemyData() != null) {
                        extraSpawns.add(c.getTargetEnemyData());
                        continue;
                    }
                    // Native color-filter stages (enemyColorLetter/territoryMageColor, see
                    // AdventureQuestStage) never reach the tag scan below: they set no enemyTags,
                    // and an empty enemyTags list matches EVERY catalog entry in that loop -
                    // exactly the "Syr Faren" bug class this method was already patched for once.
                    // These quests complete via ordinary encounters (color stages) or the
                    // territory-mage's own independent dispatch spawn (mage stages) - never via
                    // a forced extra spawn here.
                    if ((c.enemyColorLetter != null && !c.enemyColorLetter.isEmpty())
                            || (c.territoryMageColor != null && !c.territoryMageColor.isEmpty()))
                        continue;
                    List<EnemyData> tagMatches = new ArrayList<>();
                    for (EnemyData enemy : WorldData.getAllEnemies()) {
                        List<String> candidateTags = Arrays.stream(enemy.questTags).collect(Collectors.toList());
                        boolean match = true;
                        for (String targetTag : c.enemyTags) {
                            if (!candidateTags.contains(targetTag)) {
                                match = false;
                                break;
                            }
                        }
                        for (String targetTag : c.enemyExcludeTags) {
                            if (candidateTags.contains(targetTag)) {
                                match = false;
                                break;
                            }
                        }
                        if (match) {
                            tagMatches.add(enemy);
                        }
                    }
                    // Filtered since 2026-08-27 ("Syr Faren (Master)" caught the player on day
                    // 1): a mixedEnemies Defeat stage with empty enemyTags degenerated this scan
                    // into "uniform random over the whole 1520-entry catalog, every spawn tick" -
                    // 59% of which is spawnRate:0 legends. An empty filtered pool is fine:
                    // BiomeData's caller treats null/empty as "no extra spawn this tick" and the
                    // ordinary weighted roll proceeds alone.
                    extraSpawns.addAll(filterQuestSpawnPool(tagMatches, difficultyFactor));
                }
            }
        }
        return extraSpawns;
    }

    /** Round 1117 (logs-1201 P3-53): the world-map extra spawn places a stage's creature on the open land, and a kill
     *  there counts only when the stage takes world-map kills - AdventureQuestStage.checkIfTargetLocation() answers
     *  worldMapOK whenever the player is not inside a map. Quest 45's "Defeat the mine captain" (Captain-tagged, in the
     *  Cidryl Shard Mines only) sent about 1,700 Pirate Captains onto one player's land over 1,100 days, six beaten,
     *  none counted. This is broader than AdventureQuestStage.isPlaceBoundEnemyTarget() on purpose: any Defeat stage
     *  that cannot count a world-map kill gets no world-map spawn, whatever picks its enemy. */
    public static boolean worldMapSpawnCanCount(AdventureQuestStage stage) {
        return stage.worldMapOK;
    }

    /** Round 1117: the TFR plane only (Shandalar and the other stock planes keep their spawns as they were). */
    private static boolean isTfrPlane() {
        try {
            return "The Forsaken Realms".equalsIgnoreCase(Config.instance().getPlane());
        } catch (Exception e) {
            return false;
        }
    }

    /** Quest name + stage id already logged this run - the spawn roll fires about once an in-game day per quest. */
    private static final Set<String> loggedWorldMapSkips = new HashSet<>();

    private static void logWorldMapSpawnSkipped(AdventureQuestData q, AdventureQuestStage c) {
        if (loggedWorldMapSkips.add(q.getName() + "#" + c.id))
            System.out.println("[TFR-QuestSpawn] skip \"" + q.getName() + "\" stage \"" + c.name
                    + "\": its kill counts only inside a place (worldMapOK false), so no world-map spawn");
    }

    /** Shared sanity filter for quest-driven spawn pools (2026-08-27 playtest fix). Applies the
     *  gates every ordinary roaming-spawn path already honors: no bosses or spawnRate<=0
     *  "Legends" catalog entries (SpawnTierWeighting.isExempt), nothing above the player's
     *  current difficulty rank, content-filter-table exclusions, and the weekly spawn-tier
     *  bracket cap (same table TerritoryControl.clampDispatchTierToWeek uses; null owningColor
     *  = the all-zero NEUTRAL delta, i.e. the bracket base). Hand-authored quest targets
     *  (stage.targetEnemyData) deliberately do NOT come through here - quests may script any
     *  enemy they like; this only guards pools built by generic tag scans. */
    public static List<EnemyData> filterQuestSpawnPool(List<EnemyData> candidates, float difficultyFactor) {
        List<EnemyData> filtered = new ArrayList<>();
        forge.adventure.world.World world = WorldSave.getCurrentSave() == null ? null : WorldSave.getCurrentSave().getWorld();
        boolean weighting = SpawnTierWeighting.isEnabled() && world != null;
        int week = weighting ? SpawnTierWeighting.currentWeek(world) : 0;
        for (EnemyData enemy : candidates) {
            if (enemy == null || SpawnTierWeighting.isExempt(enemy))
                continue;
            if (enemy.difficulty > difficultyFactor)
                continue;
            if (!ContentFilterTables.isEnemyIncluded(enemy.getName()))
                continue;
            if (weighting && SpawnTierWeighting.targetTierWeight(enemy.tier, week, null) <= 0f)
                continue;
            filtered.add(enemy);
        }
        return filtered;
    }

    public Map<String, Float> getBoostedSpawns(List<EnemyData> localSpawns, float totalWeightToAssign) {
        Map<String,Float> boostedSpawns = new HashMap<>();
        for (AdventureQuestData q : Current.player().getQuests()){
            for (AdventureQuestStage c : q.stages){
                if (c.getStatus().equals(ACTIVE) && c.objective.equals(ObjectiveTypes.Defeat))
                {
                    List<String> toBoost = new ArrayList<>();
                    if (c.mixedEnemies){
                        for (EnemyData enemy : localSpawns){
                            List<String> candidateTags = Arrays.stream(enemy.questTags).collect(Collectors.toList());
                            boolean match = true;
                            for (String targetTag : c.enemyTags) {
                                if (!candidateTags.contains(targetTag)) {
                                    match = false;
                                    break;
                                }
                            }
                            for (String targetTag : c.enemyExcludeTags) {
                                if (candidateTags.contains(targetTag)) {
                                    match = false;
                                    break;
                                }
                            }
                            if (match) {
                                toBoost.add(enemy.getName());
                            }
                        }
                    }
                    else{
                        toBoost.add(c.getTargetEnemyData().getName());
                    }
                    if (!toBoost.isEmpty()) {
                        float value = totalWeightToAssign / toBoost.size();
                        for (String key : toBoost) {
                            boostedSpawns.merge(key, value, Float::sum);
                        }
                    }
                }
            }
        }
        return boostedSpawns;
    }

    /**
     * Round 322 (player report on v1.13: "I wasn't able to finish the 'Explore the Crystal Mines' quest ... FYI the
     * leader of the cave was not a pirate"). True when a quest stage sends the player to THIS place to beat an enemy it
     * names by tags, and the enemy the map authored here carries them - quest 45's "Defeat the mine captain" (enemyTags
     * Captain, POITags Quest_ShardMines) is the only one today, and anything shaped like it later is covered too.
     * <p>
     * MapStage keeps such a placement exactly as authored. The dungeon re-theme had exempted "boss and quest-tagged
     * encounters" since it was written (MOD_SCOPE #7); round 181 narrowed the exemption to Boss / Story / Legendary /
     * Challenger, and from then on a mine whose land had changed hands put a creature from the new owner's roster in the
     * captain's place - no roster holds a Captain-tagged enemy, so the stage's tag test could never pass.
     * <p>
     * Read from the quest TEMPLATES, not from the player's quests: the fixed roster (round 201) records a place's first
     * visit, and a visit made before the quest is taken must not record a stand-in either.
     */
    public boolean isQuestTargetPlacement(EnemyData authored, PointOfInterest poi) {
        if (authored == null || poi == null || poi.getData() == null || poi.getData().questTags == null)
            return false;
        List<String> placeTags = Arrays.asList(poi.getData().questTags);
        for (PlaceBoundTarget target : placeBoundTargets()) {
            if (placeTags.containsAll(target.placeTags) && target.stage.matchesTargetEnemyData(authored))
                return true;
        }
        return false;
    }

    /** Round 322: one template stage isQuestTargetPlacement() consults, with the POI tags that pick its place. */
    private static final class PlaceBoundTarget {
        final List<String> placeTags;
        final AdventureQuestStage stage;

        PlaceBoundTarget(List<String> placeTags, AdventureQuestStage stage) {
            this.placeTags = placeTags;
            this.stage = stage;
        }
    }

    private transient List<PlaceBoundTarget> placeBoundTargets;

    /** Round 322: every template stage that names its enemy and counts only in the place its POITags pick (a POIToken
     *  stage borrows the tags of the stage it points at). Built once per controller - the templates never change. */
    private List<PlaceBoundTarget> placeBoundTargets() {
        if (placeBoundTargets != null)
            return placeBoundTargets;
        List<PlaceBoundTarget> found = new ArrayList<>();
        for (AdventureQuestData quest : allQuests) {
            for (AdventureQuestStage stage : quest.stages) {
                if (stage == null || !stage.isPlaceBoundEnemyTarget())
                    continue;
                List<String> tags = stage.POITags;
                if (stage.POIToken != null && !stage.POIToken.isEmpty()) {
                    for (AdventureQuestStage other : quest.stages) {
                        if (other != null && stage.POIToken.equals("$(poi_" + other.id + ")"))
                            tags = other.POITags;
                    }
                }
                if (tags == null || tags.isEmpty())
                    continue; // no place of its own - nothing on a map to keep
                found.add(new PlaceBoundTarget(tags, stage));
                System.out.println("[TFR-QuestTarget] \"" + quest.getName() + "\" / \"" + stage.name + "\": an enemy tagged "
                        + stage.enemyTags + " placed in a place tagged " + tags + " always loads as the map authored it");
            }
        }
        if (allQuests.size > 0)
            placeBoundTargets = found; // never cache the answer of a controller whose templates are not loaded yet
        return found;
    }

    public enum ObjectiveTypes{
        None,
        Arena,
        CharacterFlag,
        Clear,
        ClearDungeons, // round 240: clear count3 rotatable dungeons/caves (any of them) - counted by DUNGEONCLEARED
        CompleteQuest,
        Defeat,
        Delivery,
        Escort,
        EventFinish,
        EventWin,
        EventWinMatches,
        Fetch,
        Find,
        Gather,
        Give,
        HaveReputation,
        HaveReputationInCurrentLocation,
        Hunt,
        MapFlag,
        Leave,
        Patrol,
        QuestFlag,
        Rescue,
        Siege,
        Travel,
        Use
    }

    public enum QuestStatus{
        NONE,
        INACTIVE,
        ACTIVE,
        COMPLETE,
        FAILED
    }
    private Map<String, Long> nextQuestDate = new HashMap<>();
    private int maximumSideQuests = 5; //todo: move to configuration file
    /** Round 367: the side quests a player may hold at once (stock 5). */
    public static final int MAX_SIDE_QUESTS = 10;
    private transient MapDialog activeDialog = null;
    private transient Array<AdventureQuestData> allQuests = new Array<>();
    private final transient Array<AdventureQuestData> allSideQuests = new Array<>();
    private Queue<DialogData> dialogQueue = new LinkedList<>();
    private Map<String,Date> questAvailability = new HashMap<>();
    public PointOfInterest mostRecentPOI;
    private final List<EnemySprite> enemySpriteList= new ArrayList<>();
    private int nextQuestID = 0;
    public void showQuestDialogs(GameStage stage) {
        List<AdventureQuestData> finishedQuests = new ArrayList<>();
        for (AdventureQuestData quest : Current.player().getQuests()) {
            // Round 245 (user: "Since we removed the Inn's from Ruined towns, this should not show in ruined
            // towns"): the Inn tutorial quest talks about an Inn the player is standing next to the boarded-up
            // door of. Its dialogs - and its completion bookkeeping, which rides on them - simply wait for the
            // next call made anywhere else. Skipped BEFORE getPrologue(), which hands a prologue out only once.
            if (quest.getID() == forge.adventure.scene.EventScene.INN_TOURNAMENT_TUTORIAL_QUEST_ID
                    && TownRestoration.isCurrentTownRuined()) {
                TownRestoration.logInnQuestHeldInRuin();
                continue;
            }
            DialogData prologue = quest.getPrologue();
            if (prologue != null){
                dialogQueue.add(prologue);
            }
            for (AdventureQuestStage questStage : quest.stages)
            {
                if (questStage.getStatus() == INACTIVE)
                    continue;
                if (questStage.prologue != null && !questStage.prologueDisplayed){
                    questStage.prologueDisplayed = true;
                    dialogQueue.add(questStage.prologue);
                }

                if (questStage.getStatus() == FAILED && questStage.failureDialog != null){
                    dialogQueue.add(questStage.failureDialog);
                    continue;
                }

                if (questStage.getStatus() == COMPLETE && questStage.epilogue != null && !questStage.epilogueDisplayed){
                    questStage.epilogueDisplayed = true;
                    Ascendance.guildFavoriteRewards(quest, questStage.epilogue, "stage \"" + questStage.name + "\""); // TFR round 987
                    dialogQueue.add(questStage.epilogue);
                }
            }

            if (quest.failed){
                finishedQuests.add(quest);
                if (quest.failureDialog != null){
                    dialogQueue.add(quest.failureDialog);
                }
            }

            if (!quest.completed)
                continue;
            DialogData epilogue = quest.getEpilogue();
            if (epilogue != null){
                dialogQueue.add(epilogue);
            }
            finishedQuests.add(quest);
            updateQuestComplete(quest);
            // Round 493; round 505: a quest whose prologue was queued in this very pass (the intro: no stages, its
            // prologue is the tutorial-or-skip choice) pays when the dialogs are read - displayNextDialog's drain.
            Ascendance.onQuestCompleted(quest, prologue != null);
        }

        if (activeDialog == null && !dialogQueue.isEmpty()){
            displayNextDialog((MapStage) stage);
        }

        for (AdventureQuestData toRemove : finishedQuests) {
            if (!toRemove.failed && locationHasMoreQuests()){
                nextQuestDate.remove(toRemove.sourceID);
            }

            Current.player().removeQuest(toRemove);
            if (!toRemove.failed)
                Current.player().addUnseenFinishedQuest(toRemove); // TFR round 1049: capped (upstream: getUnseenFinishedQuests().add)
            //Todo: Add quest to a separate "completed / failed" log?
        }
    }

    public boolean locationHasMoreQuests(){
        //intent: eventually stop providing quests for the day in a given town to encourage exploration
        //todo: make values configurable
        return new Random().nextFloat() <= 0.85f;
    }
    public void displayNextDialog(MapStage stage){
        if (dialogQueue.peek() == null) {
            activeDialog = null;
            Ascendance.payDeferred(); // round 505: the Power a quest's dialog was holding, now that it is read
            return;
        }

        DialogData data = dialogQueue.remove();
        activeDialog = new MapDialog(data, stage, -1, null);
        if (data.options == null || data.options.length == 0) {
            activeDialog.setEffects(data.action);
            displayNextDialog(stage);
            return;
        }

        ChangeListener listen = new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                activeDialog = null;

                displayNextDialog(stage);
            }
        };

        activeDialog.addDialogCompleteListener(listen);

        Timer.schedule(new Timer.Task() {
            @Override
            public void run() {
                stage.showDialog();
                activeDialog.activate();
                // Seems weird that data would be null here, but not null up there. Are we changing these values inside activate?
                if (data.options == null || data.options.length == 0) {
                    displayNextDialog(stage);
                }
            }
        }, 0.25f);
    }

    public static class DistanceSort implements Comparator<PointOfInterest>
    {
        //ToDo: Make this more generic, compare PoI, mobs, random points, and player position
        // In process, perhaps adjust nav indicator based on distance to target
        //Sorts POI by distance from the player
        public int compare(PointOfInterest a, PointOfInterest b)
        {
            float distToA = new Vector2(a.getPosition()).sub(Current.player().getWorldPosX(), Current.player().getWorldPosY()).len();
            float distToB = new Vector2(b.getPosition()).sub(Current.player().getWorldPosX(), Current.player().getWorldPosY()).len();
            if (distToA - distToB < 0.0f)
                return -1;
            else if (distToA - distToB > 0.0f)
                return 1;
            return 0;
        }
    }
    private static AdventureQuestController object;

    public static AdventureQuestController instance() {
        if (object == null) {
            object = new AdventureQuestController();
            object.loadData();
        }
        return object;
    }

    public static void clear(){
        object = null;
    }

    public boolean hasClearQuestActive() {
        if (!MapStage.getInstance().isInMap() || TileMapScene.instance().rootPoint == null) {
            return false;
        }
        for (AdventureQuestData quest : Current.player().getQuests()) {
            for (AdventureQuestStage stage : quest.stages) {
                if (stage.getStatus() == ACTIVE
                        && stage.objective == ObjectiveTypes.Clear
                        && stage.checkIfTargetLocation(TileMapScene.instance().rootPoint)) {
                    return true;
                }
            }
        }
        return false;
    }

    private AdventureQuestController(){

    }

    public AdventureQuestController(AdventureQuestController other){
        if (object == null) {
            maximumSideQuests = other.maximumSideQuests;
            mostRecentPOI = other.mostRecentPOI;
            dialogQueue = other.dialogQueue;
            questAvailability = other.questAvailability;

            object = this;
            loadData();
        }
        else{
            System.out.println("Could not initialize AdventureQuestController. An instance already exists and cannot be merged.");
        }
    }

    // Low-probability quest offering (2026-08-29, faction-quest round), keyed by quest id -
    // deliberately kept OUT of AdventureQuestData as a real field (see that class's own note):
    // populated by a second, untyped pass over the same quests.json below, so it never touches
    // AdventureQuestData's java.io.Serializable shape (old-save compat) or requires libGDX's
    // typed Json.fromJson reflection to know about it (which - unrelated to Serializable -
    // independently refuses to populate transient fields too, the second bug this same day).
    // 0/absent = always eligible, matching every quest that predates this feature.
    private final Map<Integer, Float> questOfferProbability = new HashMap<>();

    // Round 132: "requiresCharacterFlagUnset" in quests.json - a template-only gate that hides a
    // quest from the offer pool once the named character flag is non-zero. Built for the five
    // "Find the <Color> Capital" quests, which must stop being offered once the player has walked
    // into that capital (the same flag is the quest's own completion objective, so an accepted one
    // still completes normally - this only controls whether a NEW one is handed out). Read
    // out-of-band from the same untyped pass as offerProbability above, for exactly the reasons
    // that field documents: a real field on AdventureQuestData would either be hidden from libGDX's
    // Json loader (transient) or corrupt every existing save's quest list (non-transient).
    private final Map<Integer, String> questRequiresFlagUnset = new HashMap<>();

    // Round 461: quests.json "tfrInvasion" - the templates InvasionQuests sizes to the player - read out-of-band for the
    // same reasons as offerProbability. Plus the variety memory (this session only): the invasion offered last, which
    // the next offer skips when it has another, and the leader each invasion sent last.
    private final Set<Integer> invasionTemplates = new HashSet<>();
    private int lastInvasionOffered = -1;
    private final Map<Integer, String> lastInvasionLeaders = new HashMap<>();
    // Round 461: the place each POI-picking quest last sent the player to (by template name), which the next pick of
    // the same quest skips when it has another - Eviction Notice kept naming the same nearest dungeon.
    private final Map<String, String> lastQuestTargets = new HashMap<>();

    public boolean isInvasionTemplate(int id) {
        return invasionTemplates.contains(id);
    }

    public String lastInvasionLeader(int questId) {
        return lastInvasionLeaders.get(questId);
    }

    public void setLastInvasionLeader(int questId, String leaderName) {
        lastInvasionLeaders.put(questId, leaderName);
    }

    public String lastQuestTarget(String questName) {
        return lastQuestTargets.get(questName);
    }

    public void setLastQuestTarget(String questName, String poiId) {
        if (questName != null && poiId != null)
            lastQuestTargets.put(questName, poiId);
    }

    /** True when this quest is currently blocked by its requiresCharacterFlagUnset gate. */
    private boolean flagGateBlocks(AdventureQuestData quest) {
        String flag = questRequiresFlagUnset.get(quest.getID());
        return flag != null && Current.player().getCharacterFlag(flag) != 0;
    }

    private void loadData(){
        Json json = new Json();
        json.setIgnoreUnknownFields(true); // "offerProbability" in quests.json is read separately below, not as a class field
        FileHandle handle = Config.instance().getFile(Paths.QUESTS);
        if (handle.exists())
        {
            allQuests =json.fromJson(Array.class, AdventureQuestData.class, handle);
            JsonValue root = new JsonReader().parse(handle);
            for (JsonValue q = root.child; q != null; q = q.next) {
                float probability = q.getFloat("offerProbability", 0f);
                if (probability > 0f)
                    questOfferProbability.put(q.getInt("id"), probability);
                String requiresUnset = q.getString("requiresCharacterFlagUnset", null); // round 132
                if (requiresUnset != null && !requiresUnset.isEmpty())
                    questRequiresFlagUnset.put(q.getInt("id"), requiresUnset);
                if (q.getBoolean("tfrInvasion", false)) // round 461
                    invasionTemplates.add(q.getInt("id"));
            }
        }

        for (AdventureQuestData q : allQuests){
            if (q.storyQuest) continue; // engine merge 12.16: TFR's boards also offer untagged side quests (round 462)
            allSideQuests.add(q);
        }
    }

    public int getNextQuestID(){
        if (nextQuestID == 0 && allQuests.size > 0) {
            for (int i = 0; i < allQuests.size; i++) {
                if (allQuests.get(i).getID() >= nextQuestID){
                    nextQuestID = allQuests.get(i).getID() + 1;
                }
            }
        }
        return nextQuestID++;
    }

    public void activateNextStages() {
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.activateNextStages();
        }
    }

    /** Round 486: the player stands at a place's shut gate (WorldStage, the Chapter-1 castles) - its "find it" stages
     *  count, though the player never gets in. */
    public void updateArrivedAtGate(PointOfInterest place) {
        boolean advanced = false;
        for (AdventureQuestData quest : Current.player().getQuests())
            advanced |= quest.arriveAtGate(place);
        if (advanced) {
            System.out.println("[TFR-Quest] arrived at the shut gate of " + place.getDisplayName() + " - its \"find\" stage counts");
            activateNextStages();
        }
    }

    public void updateEnteredPOI(PointOfInterest arrivedAt)
    {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.ENTERPOI;
        event.poi = arrivedAt;
        event.count3 = WorldSave.getCurrentSave().getPointOfInterestChanges(arrivedAt.getID()).getMapReputation();
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
            // Round 694: an open "clear this place" stage whose place the player already emptied completes on entry -
            // the repair for a save stuck on it (AdventureQuestStage.retroCompleteIfTargetAlreadyCleared).
            for (AdventureQuestStage stage : currentQuest.stages)
                if (stage != null && stage.retroCompleteIfTargetAlreadyCleared())
                    System.out.println("[TFR-QuestTarget] \"" + currentQuest.getName() + "\": stage \"" + stage.name
                            + "\" completed on entering " + arrivedAt.getDisplayName());
        }
        activateNextStages();
    }

    public void updateQuestsMapFlag(String updatedMapFlag, int updatedFlagValue)
    {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.MAPFLAG;
        event.flagName = updatedMapFlag;
        event.flagValue = updatedFlagValue;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateQuestsCharacterFlag(String updatedCharacterFlag, int updatedCharacterFlagValue)
    {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.CHARACTERFLAG;
        event.flagName = updatedCharacterFlag;
        event.flagValue = updatedCharacterFlagValue;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateQuestsQuestFlag(String updatedQuestFlag, int updatedQuestFlagValue)
    {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.QUESTFLAG;
        event.flagName = updatedQuestFlag;
        event.flagValue = updatedQuestFlagValue;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateQuestsLeave(){
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.LEAVEPOI;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateQuestsWin(EnemySprite defeated, ArrayList<EnemySprite> enemies){
        enemySpriteList.remove(defeated);
        boolean allEnemiesCleared = true;
        if (enemies != null) {
            //battle was won in a dungeon, check for "clear" objectives
            int ambushersNeverSprung = 0;
            for (EnemySprite enemy : enemies) {
                if (enemy.getStage() != null && !enemy.equals(defeated)) {
                    //actor is an enemy that is present on the map. Check to see if there's a valid reason.
                    if (!MapStage.holdsTheClear(enemy)) {
                        //This enemy cannot be removed from the map by defeating it, ignore it for "cleared" purposes
                        //(round 806: unless its defeatDialog removes it, in a place that counts those - a gauntlet)
                        continue;
                    }
                    // Round 301: nor an ambusher that never sprang - the player cannot see it. MapStage.
                    // countsAsEnemyLeft() is the one rule every clear test shares: a Clear quest completes, and a
                    // dungeon clears, on the last enemy in sight.
                    if (!MapStage.countsAsEnemyLeft(enemy)) {
                        ambushersNeverSprung++;
                        continue;
                    }
                    allEnemiesCleared = false;
                    break;
                }
            }
            if (allEnemiesCleared && ambushersNeverSprung > 0) {
                PointOfInterest here = TileMapScene.instance().rootPoint;
                System.out.println("[TFR-Ambush] " + (here == null ? "this map" : here.getDisplayName())
                        + ": the last enemy in sight is down - " + ambushersNeverSprung
                        + " ambusher(s) that never sprang do not hold the clear");
            }
            // Dungeon-clear despawn (2026-08-18 user request: "Silly to have an empty dungeon
            // on the map... we should have it de-spawn, to make room for new dungeons").
            // Mirrors the existing DungeonRotation.onDungeonDefeat() call on the loss side -
            // no-op for non-rotatable POIs (story dungeons, bosses, towns) and on planes
            // without rotation, see that method's own gating. Nested inside this
            // enemies != null branch specifically (not a bare allEnemiesCleared check) since
            // that's this method's own "this really was a dungeon-context battle" signal -
            // the single-enemy overworld-duel overload below passes enemies=null and would
            // otherwise trip allEnemiesCleared's true-by-default value for every ordinary win.
            // Round 443 (the user: "it was not even cleared. It was a multi level dungeon that was not done"): this level
            // being clear is not the place being clear. Every other level counts, through its ledger (PlaceLevels): one
            // still holding enemies, or never visited, means no bonus, no despawn and no Clear objective - the user: a
            // side quest's "Clear" needs every level too. With every enemy down but loot left anywhere, the place pays
            // and its timer is cut (onDungeonCleared), and it stays until the player walks out with nothing left -
            // round 257's "Don't de-spawn till all loot is cleared"; this path used to despawn it with the loot inside.
            if (allEnemiesCleared) {
                PointOfInterest root = TileMapScene.instance().rootPoint;
                PlaceLevels.Status place = MapStage.getInstance().placeStatus(defeated);
                boolean worthALine = root != null && (place.levels > 1 || DungeonRotation.isRotatableData(root.getData()));
                if (place.enemiesLeft()) {
                    allEnemiesCleared = false;
                    if (worthALine)
                        System.out.println("[TFR-PlaceClear] " + root.getDisplayName() + ": this level is clear, the place"
                                + " is not (" + place.levels + " levels) - " + place.others());
                } else if (place.lootLeft()) {
                    if (worthALine)
                        System.out.println("[TFR-PlaceClear] " + root.getDisplayName() + ": every enemy is down ("
                                + place.levels + " level(s)), " + place.loot + " loot left - it stays until the player"
                                + " walks out with nothing left");
                    DungeonRotation.onDungeonCleared(root);
                } else
                    DungeonRotation.onDungeonClear(root);
            }
        }
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.MATCHCOMPLETE;
        event.winner = true;
        event.enemy = defeated;
        event.clear = allEnemiesCleared;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }
    public void updateQuestsWin(EnemySprite defeated){
        updateQuestsWin(defeated, null);
    }

    public void updateQuestsLose(EnemySprite defeatedBy){
        enemySpriteList.remove(defeatedBy);
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.MATCHCOMPLETE;
        event.winner = false;
        event.enemy = defeatedBy;
        event.clear = false;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    /**
     * Round 240 (user: "Add a quest: Clear out 3 dungeons. So the player has to kill all enemies + loot, so they
     * dissipear"). Called by DungeonRotation.onDungeonClear() at the moment a rotatable dungeon or cave really
     * despawns because the player emptied it - the last enemy killed, or the player walking out of a place with
     * no enemies and no loot left. The event carries the cleared POI: checkIfTargetLocation() reads its tags.
     */
    public void updateDungeonCleared(PointOfInterest cleared){
        if (cleared == null)
            return;
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.DUNGEONCLEARED;
        event.poi = cleared;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    /**
     * Round 322: the save repair for a player already stuck on "Defeat the mine captain". MapStage.loadMap() hands over
     * what the MAP authored at every enemy placement already beaten on the level just loaded; an active stage that
     * those satisfy (AdventureQuestStage.retroCompleteIfTargetAlreadyBeaten()) completes on this visit. For the stuck
     * v1.10-v1.14 saves that is the captain's placement - beaten while another creature stood in it, gone for good,
     * with the stage still open. Runs before TileMapScene's ENTERPOI event, so the next stage ("Exit the mines") and
     * its dialog follow on the same entry.
     */
    public void creditBeatenQuestTargets(PointOfInterest poi, List<EnemyData> beatenAsAuthored) {
        if (poi == null || beatenAsAuthored == null || beatenAsAuthored.isEmpty())
            return;
        boolean credited = false;
        for (AdventureQuestData quest : Current.player().getQuests()) {
            for (AdventureQuestStage stage : quest.stages) {
                if (stage != null && stage.retroCompleteIfTargetAlreadyBeaten(poi, beatenAsAuthored)) {
                    credited = true;
                    System.out.println("[TFR-QuestTarget] \"" + quest.getName() + "\": stage \"" + stage.name
                            + "\" completed on entering " + poi.getDisplayName() + " - the placement the map gives its"
                            + " target was beaten on an earlier visit");
                }
            }
        }
        if (credited)
            activateNextStages();
    }

    public void updateDespawn(EnemySprite despawned){
        enemySpriteList.remove(despawned);
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.DESPAWN;
        event.enemy = despawned;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateArenaComplete(boolean winner){
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.ARENACOMPLETE;
        event.winner = winner;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateEventComplete(AdventureEventData completedEvent) {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.EVENTCOMPLETE;
        event.winner = completedEvent.playerWon;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateQuestComplete(AdventureQuestData completedQuest) {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.QUESTCOMPLETE;
        event.otherQuest = completedQuest;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateItemUsed(ItemData data) {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.USEITEM;
        event.item = data;
        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public void updateItemReceived(ItemData data) {
        AdventureQuestEvent event = new AdventureQuestEvent();
        event.type = AdventureQuestEventType.RECEIVEITEM;
        event.item = data;

        for(AdventureQuestData currentQuest : Current.player().getQuests()) {
            currentQuest.updateStages(event);
        }
        activateNextStages();
    }

    public AdventureQuestData generateQuest(int id){
        AdventureQuestData generated = null;
        for (AdventureQuestData template: allQuests) {
            if (template.isTemplate && template.getID() == id){
                generated = new AdventureQuestData(template);
                generated.initialize();
                break;
            }
        }
        return generated;
    }

    /** Round 893: does this quest's template mark the stage's prologue as a hint for the card (quests.json "hintOnCard")?
     *  The template, not the saved stage, so a quest issued before the flag has it too. False when either is gone. */
    public boolean stageHintOnCard(int questId, int stageId) {
        for (AdventureQuestData template : allQuests) {
            if (!template.isTemplate || template.getID() != questId)
                continue;
            for (AdventureQuestStage stage : template.stages) {
                if (stage != null && stage.id == stageId)
                    return stage.hintOnCard;
            }
            return false;
        }
        return false;
    }

    public void addQuestSprites(AdventureQuestStage stage){
        if (stage.getTargetSprite() != null){
            enemySpriteList.add(stage.getTargetSprite());
        }
    }
    public List<EnemySprite> getQuestSprites(){
        return enemySpriteList;
    }

    public void rematchQuestSprite(EnemySprite sprite){
        for (AdventureQuestData q : Current.player().getQuests()){
            for (AdventureQuestStage s : q.stages){
                if (sprite.questStageID != null && s.stageID != null && sprite.questStageID.equals(s.stageID.toString())) {
                    s.setTargetSprite(sprite);
                }
            }
        }
    }

    String randomItemName()
    {  //todo: expand and include in fetch/delivery quests
        Localizer localizer = Forge.getLocalizer();
        String[] options = {
                localizer.getMessage("advRewardItem1"),
                localizer.getMessage("advRewardItem2"),
                localizer.getMessage("advRewardItem3"),
                localizer.getMessage("advRewardItem4"),
                localizer.getMessage("advRewardItem5"),
                localizer.getMessage("advRewardItem6"),
                localizer.getMessage("advRewardItem7"),
                localizer.getMessage("advRewardItem8"),
                localizer.getMessage("advRewardItem9"),
                localizer.getMessage("advRewardItem10")};

        return Aggregates.random(options);
    }

    public void abandon(AdventureQuestData quest){
        quest.fail();
    }

    public AdventureQuestData getQuestNPCResponse(String pointID, PointOfInterestChanges changes, String questOrigin) {
        Localizer localizer = Forge.getLocalizer();
        AdventureQuestData ret;

        for (AdventureQuestData q : Current.player().getQuests()) {
            if (q.completed || q.storyQuest)
                continue;
            if (q.sourceID.equals(pointID)) {
                //remind player about current active side quest
                DialogData response = new DialogData();
                response.text = localizer.getMessage("advQuestNotFinished", q.name);
                DialogData dismiss = new DialogData();
                dismiss.name = localizer.getMessage("advQuestGoTakeCareOfThat");
                response.options = new DialogData[]{dismiss};
                ret = new AdventureQuestData();
                ret.offerDialog = response;
                return ret;
            }
        }
        // Engine merge 12.16: upstream #13251 offers only quests whose questSourceTags name this board, and a quest with no
        // tags only from a dialog. Not taken: TFR's boards pick below (round 432's comma pools, round 462's untagged
        // town-board quests - Eviction Notice, Find the Caravan, Wanderlust - with no tags in TFR's own quests.json).
        if (nextQuestDate.containsKey(pointID) && nextQuestDate.get(pointID) >= LocalDate.now().toEpochDay()){
            //No more side quests available here today due to previous activity
            DialogData response = new DialogData();
            response.text = localizer.getMessage("advQuestComeBackTomorrow");
            DialogData dismiss = new DialogData();
            dismiss.name = localizer.getMessage("advOkayLeave");
            response.options = new DialogData[]{dismiss};
            ret = new AdventureQuestData();
            ret.offerDialog = response;
            return ret;
        }

        if (tooManyQuests(Current.player().getQuests())) {
            //No more side quests available here today, too many active
            DialogData response = new DialogData();
            response.text = localizer.getMessage("advQuestNeedAssistance");
            DialogData dismiss = new DialogData();
            dismiss.name = localizer.getMessage("advQuestLogFull");
            response.options = new DialogData[]{dismiss};
            ret = new AdventureQuestData();
            ret.offerDialog = response;
            return ret;
        }
        nextQuestDate.put(pointID, LocalDate.now().toEpochDay());

        // Availability is uniform random among tag-matching candidates (Aggregates.random below),
        // EXCEPT low-probability quests (offerProbability > 0, 2026-08-29 faction-quest round)
        // get an extra Bernoulli gate before they're even added to that pool - so they show up
        // rarely without permanently disappearing, and every ordinary quest (offerProbability
        // still 0) keeps its exact prior behavior.
        // Round 432 (the user: "All quests should go through the Job board"): a questtype may name several pools,
        // comma-separated - the Player Capitol's board offers the wasteland towns' pool and its own Capitol pool.
        java.util.Set<String> origins = new java.util.HashSet<>();
        for (String origin : questOrigin == null ? new String[0] : questOrigin.split(","))
            if (!origin.trim().isEmpty())
                origins.add(origin.trim());
        // Round 462: a quest with no source tags (Eviction Notice, Find the Caravan, Wanderlust) belongs to the town job
        // boards only. A special quest-giver - Svyelunite Temple's heralds ("SvyeluniteTempleEntry") - offered one of
        // them three times in four instead of its own quest.
        boolean townBoard = origins.isEmpty();
        for (String origin : origins)
            if (origin.contains("_town_") || origin.endsWith("_capital"))
                townBoard = true;
        Array<AdventureQuestData> validSideQuests = new Array<>();
        for (AdventureQuestData option : allSideQuests){
            boolean tagMatch = option.questSourceTags.length == 0 && townBoard;
            if (!tagMatch) {
                for (int i = 0; i < option.questSourceTags.length; i++){
                    if (option.questSourceTags[i] != null && origins.contains(option.questSourceTags[i])){
                        tagMatch = true;
                        break;
                    }
                }
            }
            if (!tagMatch)
                continue;
            if (option.requiredColorStatus != null && !option.requiredColorStatus.isEmpty() && option.giverColor != null) { // round 107
                ColorReputation.Status status = ColorReputation.isEnabled() ? ColorReputation.getStatus(option.giverColor) : null;
                if (status == null || !option.requiredColorStatus.equalsIgnoreCase(status.name()))
                    continue;
            }
            if (flagGateBlocks(option)) // round 132
                continue;
            float offerProbability = questOfferProbability.getOrDefault(option.getID(), 0f);
            if (offerProbability > 0f && new Random().nextFloat() > offerProbability)
                continue;
            validSideQuests.add(option);
        }
        if (origins.size() > 1) // round 432: a board with several pools says what it drew from
            System.out.println("[TFR-QuestBoard] " + String.join(" + ", origins) + ": " + validSideQuests.size
                    + " quest(s) to offer");
        // Round 461: not the same invasion twice in a row, when the board has anything else to offer.
        if (validSideQuests.size > 1) {
            for (int i = validSideQuests.size - 1; i >= 0; i--)
                if (validSideQuests.get(i).getID() == lastInvasionOffered && validSideQuests.size > 1)
                    validSideQuests.removeIndex(i);
        }
        // Round 695 (Vr01: "the Xira quest comes back too often"; the user: "a 10 in-game-day cooldown per quest after it's
        // offered"): a quest any board offered within the last questOfferCooldownDays rests - unless every candidate here
        // is resting, then the full list stands (a board never comes up empty).
        java.util.Map<Integer, Integer> offeredOn = Current.player().questOfferDays();
        int today = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
        int cooldown = tuning == null ? 10 : tuning.questOfferCooldownDays;
        if (cooldown > 0 && validSideQuests.size > 1) {
            Array<AdventureQuestData> fresh = new Array<>();
            List<String> resting = new ArrayList<>();
            for (AdventureQuestData option : validSideQuests) {
                Integer day = offeredOn.get(option.getID());
                if (day != null && today - day < cooldown)
                    resting.add(option.name + " (day " + day + ")");
                else
                    fresh.add(option);
            }
            if (!resting.isEmpty())
                System.out.println("[TFR-QuestBoard] day " + today + ": " + resting.size() + " of " + validSideQuests.size
                        + " quest(s) resting for " + cooldown + " days" + (fresh.size > 0 ? "" : " - all of them, so the full list stands")
                        + ": " + resting);
            if (fresh.size > 0)
                validSideQuests = fresh;
        }
        if (validSideQuests.size > 0)
            ret = new AdventureQuestData(Aggregates.random(validSideQuests));
        else {
            // The no-tag-match fallback hands out ANY side quest rather than none. Round 132: it
            // still has to honour the flag gate, or a "Find the White Capital" quest could be
            // handed out by a town with no quests of its own long after that capital was visited.
            // The gate is applied as a filter, never as a hard failure - if it would empty the
            // pool, the original all-quests behaviour stands.
            Array<AdventureQuestData> ungated = new Array<>();
            for (AdventureQuestData option : allSideQuests) {
                if (!flagGateBlocks(option))
                    ungated.add(option);
            }
            ret = new AdventureQuestData(Aggregates.random(ungated.size > 0 ? ungated : allSideQuests));
        }
        ret.sourceID = pointID;
        if (isInvasionTemplate(ret.getID()))
            lastInvasionOffered = ret.getID(); // round 461
        // Round 695: the offer starts its cooldown; entries older than the cooldown are dropped so the save stays small.
        final int keepDays = Math.max(cooldown, 1);
        offeredOn.values().removeIf(day -> today - day >= keepDays);
        offeredOn.put(ret.getID(), today);
        ret.initializeAsOffer(); // round 973 (P3-40): the places are bound, their spawn and dungeon reset wait for accept
        return ret;
    }

    private boolean tooManyQuests(List<AdventureQuestData> existing){
        int sideQuests = 0;

        for (AdventureQuestData quest : existing){
            // engine merge 12.16: upstream #13251 counts only board quests (sourceID); TFR keeps counting every side quest
            if (quest.storyQuest || quest.completed || quest.failed)
                continue;
            sideQuests++;
        }
        // Round 367 (the user: "change it to 10 quests"): a fixed 10 - the saved maximumSideQuests field (5, copied
        // back from every save by the copy constructor) stays for save compatibility but no longer decides.
        return (sideQuests >= MAX_SIDE_QUESTS);
    }
}
