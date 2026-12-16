package forge.adventure.data;

import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.utils.Array;
import forge.Forge;
import forge.adventure.character.EnemySprite;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.TileMapScene;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.MapStage;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.AdventureQuestEvent;
import forge.adventure.util.Current;
import forge.util.Aggregates;

import java.io.Serializable;
import java.util.*;

import static forge.adventure.util.AdventureQuestController.QuestStatus.*;

public class AdventureQuestData implements Serializable {

    // 2026-08-29 save-compat fix: this class had NO explicit serialVersionUID (unlike every
    // sibling data class in this package - AdventureQuestStage/DialogData/RewardData all pin
    // one). Without it, adding ANY field silently changes javac's auto-generated UID, and this
    // engine's save loader (SaveFileData.DecompressibleInputStream) force-overrides UID
    // mismatches instead of rejecting them - which corrupts the byte stream rather than
    // rejecting cleanly, because the override only works when the class's actual field LAYOUT
    // still matches what the old save was written with. Adding offerProbability (see below)
    // broke every existing save's quest list this way. Pinning a UID here doesn't undo that by
    // itself (see the field's own transient fix), but stops the NEXT field addition from
    // repeating this failure silently.
    private static final long serialVersionUID = 1L;

    private int id;

    public int getID(){
        if (isTemplate && id < 1) {
            id = AdventureQuestController.instance().getNextQuestID();
        }
        return id;
    }
    public boolean isTemplate = false;
    public String name = "";
    public String description = "";
    public String synopsis =""; //Intended for Dev Mode only at most
    public transient boolean completed = false;
    public transient boolean failed = false;
    // NOT transient (2026-08-15 bug fix) - these two specifically must survive save/load. Being
    // transient meant every load reset them to false, so a still-active quest's prologue dialog
    // (here, quest 28's one-time "Skip tutorial" item grant - a teleport rune + starting
    // Challenge Coins) kept re-triggering on the next showQuestDialogs() call after every
    // save/reload, letting the player collect its one-time grant more than once (user report:
    // "received twice the starting coins / teleporter item"). completed/failed stay transient -
    // untouched here, that's a separate question not confirmed to have the same bug.
    // Round 403 (the 10.01 engine merge): upstream fixed the same bug its own way (#11719) - a `displayed` flag on
    // the DialogData itself, which getPrologue()/getEpilogue() now read. Kept beside it: every save written since
    // 2026-08-15 carries THESE, and a save's dialogs carry no upstream flag yet - alone, upstream's check would
    // replay each active quest's opening once after loading one. Either flag counts as shown.
    private boolean prologueDisplayed = false;
    private boolean epilogueDisplayed = false;

    public DialogData offerDialog;
    public DialogData prologue;
    public DialogData epilogue;
    public DialogData failureDialog;

    public DialogData declinedDialog;

    public RewardData reward;
    public String rewardDescription = "";

    public AdventureQuestStage[] stages = new AdventureQuestStage[0];
    public String[] questSourceTags = new String[0];
    // Round 107 (user spec 2026-09-04): template-only gates for the AI capitals' "capture an enemy town" quests -
    // offered only while the player's standing with giverColor equals requiredColorStatus ("Partner").
    public String giverColor;
    public String requiredColorStatus;
    public String[] questEnemyTags = new String[0];
    public String[] questPOITags = new String[0];
    private transient EnemySprite targetEnemySprite = null;
    private PointOfInterest targetPoI = null;
    Dictionary<String, PointOfInterest> poiTokens = new Hashtable<>();
    Dictionary<String, String> poiBiomeTokens = new Hashtable<>();
    Dictionary<String, EnemyData> enemyTokens = new Hashtable<>();
    Dictionary<String, String> otherTokens = new Hashtable<>();
    public boolean storyQuest = false;
    // NOTE (2026-08-29): low-probability quest offering ("offerProbability" in quests.json) is
    // deliberately NOT a field on this class - see AdventureQuestController.questOfferProbability
    // for why and how it's read instead. Adding it back here as a plain field reintroduces
    // exactly the bug that field caused twice in one day: transient hides it from libGDX's Json
    // loader too (not just java.io.Serializable), and non-transient corrupts every existing
    // save's quest list (this class has no explicit-UID field-count slack - see the
    // serialVersionUID comment above). Any future per-template-only quest metadata should
    // follow the same out-of-band pattern, not a field here.
    public boolean isTracked = false;
    public boolean autoTrack = false;
    public String sourceID = "";

    /** Dialog token for the quest giver's own POI - see {@link #replaceSourcePOIToken}. Valid in a
     *  POIReference only; it resolves to a raw POI id, which is not something to print in text. */
    public static final String SOURCE_POI_TOKEN = "$(poi_source)";

    public String getName() {
        return name;
    }
    public String getDescription() {
        return description;
    }
    public RewardData getReward() {
        return reward;
    }

    public AdventureQuestData(AdventureQuestData data){
        id = data.id;
        isTemplate = false; //Anything being copied is by definition not a template
        name = data.name;
        description = data.description;
        synopsis = data.synopsis;
        offerDialog = new DialogData(data.offerDialog);
        prologue = new DialogData(data.prologue);
        epilogue = new DialogData(data.epilogue);
        failureDialog = new DialogData(data.failureDialog);
        declinedDialog = new DialogData(data.declinedDialog);
        reward = new RewardData(data.reward);
        rewardDescription = data.rewardDescription;
        completed = data.completed;
        stages = new AdventureQuestStage[data.stages.length];
        for (int i = 0; i < stages.length; i++){
            stages[i] = new AdventureQuestStage(data.stages[i]);
        }
        questSourceTags = data.questSourceTags.clone();
        questPOITags = data.questPOITags.clone();
        questEnemyTags = data.questEnemyTags.clone();
        targetPoI = data.targetPoI;
        targetEnemySprite = data.targetEnemySprite;
        storyQuest = data.storyQuest;
        sourceID = data.sourceID;
        poiTokens = data.poiTokens;
        // Round 889: each quest its own tokens, as its own actions (DialogData) - an invasion keeps its reward and its
        // toughest troop in them, and two open invasions of one template wrote over each other.
        enemyTokens = copyTokens(data.enemyTokens);
        otherTokens = copyTokens(data.otherTokens);
        isTracked = data.isTracked;
    }

    private static <V> Dictionary<String, V> copyTokens(Dictionary<String, V> tokens) {
        Dictionary<String, V> copy = new Hashtable<>();
        for (Enumeration<String> e = tokens.keys(); e.hasMoreElements(); ) {
            String key = e.nextElement();
            copy.put(key, tokens.get(key));
        }
        return copy;
    }

    public AdventureQuestData()
    {
        declinedDialog = new DialogData();
        declinedDialog.text = Forge.getLocalizer().getMessage("advDefaultDeclinedDialog");
        DialogData dismiss = new DialogData();
        dismiss.name = "(Catching the not so subtle hint, you leave.)";
        declinedDialog.options = new DialogData[1];
        declinedDialog.options[0] = dismiss;
    }

    public List<AdventureQuestStage> getActiveStages(){
        List<AdventureQuestStage> toReturn = new ArrayList<>();

        //Temporarily allow only one active stage until parallel stages and prerequisites are implemented
        for (AdventureQuestStage stage : stages) {
            if (stage.getStatus() == ACTIVE) {
                toReturn.add(stage);
            }
        }
        return toReturn;
    }

    public List<AdventureQuestStage> getCompletedStages(){
        List<AdventureQuestStage> toReturn = new ArrayList<>();

        for (AdventureQuestStage stage : stages) {
            if (stage.getStatus() == COMPLETE)
                toReturn.add(stage);
        }
        return toReturn;
    }

    public List<Integer> getCompletedStageIDs(){
        List<Integer> toReturn = new ArrayList<>();

        for (AdventureQuestStage stage : getCompletedStages()) {
            toReturn.add(stage.id);
        }
        return toReturn;
    }

    public PointOfInterest getTargetPOI() {

        for (AdventureQuestStage stage : getActiveStages()) {
            targetPoI = stage.getTargetPOI();
            if (targetPoI != null)
                break;
        }

        return targetPoI;
    }

    /**
     * Every stage target this quest still NEEDS - active stages AND not-yet-activated later
     * stages alike (2026-08-16 review finding: initialize() binds every stage's target up
     * front, but DungeonRotation's despawn protection consulted only getTargetPOI(), which
     * filters to ACTIVE stages - so a Clear stage sitting behind an unmet prerequisite had no
     * protection and its dungeon could rotate away before the player ever reached that stage).
     * Completed stages are excluded - their target is done with and free to despawn normally.
     */
    public List<PointOfInterest> getAllPendingTargetPOIs() {
        List<PointOfInterest> ret = new ArrayList<>();
        for (AdventureQuestStage stage : stages) {
            if (stage.getStatus() == COMPLETE)
                continue;
            if (stage.getTargetPOI() != null)
                ret.add(stage.getTargetPOI());
        }
        return ret;
    }

    public EnemySprite getTargetEnemySprite(){
        if (targetEnemySprite == null){
            for (AdventureQuestStage stage : getActiveStages()) {
                targetEnemySprite = stage.getTargetSprite();
                if (targetEnemySprite != null){
                    break;
                }
            }
        }
        return targetEnemySprite;
    }

    public void initialize(){
        poiTokens = new Hashtable<>();

        for (AdventureQuestStage stage : stages){
            initializeStage(stage);
        }
        // Round 461: an invasion (quests.json "tfrInvasion") sizes its minions, leader and reward to the player before
        // the text tokens are filled.
        if (forge.adventure.util.AdventureQuestController.instance().isInvasionTemplate(id))
            forge.adventure.util.InvasionQuests.apply(this);

        replaceTokens();
    }

    // Round 973 (Fable review P3-40): a job board's offer binds its places - the offer text names them - but the world
    // side of the bind (DungeonRotation.onQuestTargetBound's force-spawn or +30 days, a dungeon's reset of its beaten
    // enemies, looted chests and gates) waited for nothing: a declined Eviction Notice refilled a half-cleared dungeon
    // and shut its gates. Both transient: an offer lives only in the board's open dialog and is never saved, and a
    // quest taken before round 973 had its reset at offer, so a loaded quest owes nothing.
    private transient boolean offerPending;
    private transient List<AdventureQuestStage> deferredEffects;

    /** Round 973: the world side of binding a stage's place; a test swaps in a recorder. */
    interface WorldEffects {
        void apply(AdventureQuestData quest, AdventureQuestStage stage, boolean deferred);
    }
    static WorldEffects worldEffects = AdventureQuestData::applyTargetEffects;

    /** Round 973: initialize() for a job board's offer (AdventureQuestController.getQuestNPCResponse) - the places are
     *  bound and named, and their world side waits for {@link #applyDeferredWorldEffects()}. */
    public void initializeAsOffer() {
        beginOffer();
        initialize();
        if (deferredEffects != null) {
            List<String> places = new ArrayList<>();
            for (AdventureQuestStage stage : deferredEffects)
                places.add(stage.getTargetPOI().getDisplayName());
            System.out.println("[TFR-QuestOffer] " + name + ": offered by " + sourceID + " - bound to " + places
                    + "; the spawn, timer and dungeon reset wait for accept");
        }
    }

    void beginOffer() {
        offerPending = true;
    }

    /** Round 973: {@code stage}'s place is bound - pay its world side now, or keep it for accept on a pending offer. */
    void oweOrApplyTargetEffects(AdventureQuestStage stage) {
        if (!offerPending) {
            worldEffects.apply(this, stage, false);
            return;
        }
        if (stage.getTargetPOI() == null)
            return;
        if (deferredEffects == null)
            deferredEffects = new ArrayList<>();
        deferredEffects.add(stage);
    }

    /** Round 973: this offer was taken. AdventurePlayer.addQuest() reaches it through activateNextStages(), before any
     *  stage activates - round 694's "already cleared" check and round 322's beaten-target credit must see the fresh
     *  dungeon. Once; a no-op for any quest that is not a pending offer. */
    public void applyDeferredWorldEffects() {
        if (!offerPending)
            return;
        offerPending = false;
        List<AdventureQuestStage> owed = deferredEffects;
        deferredEffects = null;
        if (owed == null)
            return;
        for (AdventureQuestStage stage : owed)
            worldEffects.apply(this, stage, true);
    }

    /** The world side of binding {@code stage}'s place: the force-spawn or +30 days its own pick owes
     *  (AdventureQuestStage.bindOwed), and a dungeon's reset so the quest finds it full. */
    private void applyTargetEffects(AdventureQuestStage stage, boolean deferred) {
        PointOfInterest target = stage.getTargetPOI();
        boolean bind = stage.bindOwed;
        stage.bindOwed = false;
        if (target == null)
            return;
        if (bind)
            forge.adventure.util.DungeonRotation.onQuestTargetBound(target);
        boolean dungeon = target.getData().isDungeon();
        if (dungeon) {
            //todo: decide how to handle this in "anyPOI" scenarios
            // Reset root and all connected floors so previously cleared dungeons respawn for the quest
            PointOfInterestChanges.resetDeletedObjectsRecursive(target.getID(), target.getData().map);
            // Round 844: and its gates closed, or the map flags they open on (gauntlet ranks, the Fort's ward) let the
            // player walk past the enemies that just came back.
            forge.adventure.util.DungeonRotation.resetMapFlagsForQuest(target, this.name);
        }
        if (deferred && (bind || dungeon))
            System.out.println("[TFR-QuestOffer] " + name + ": accepted - stage " + stage.id + "'s "
                    + target.getDisplayName() + (bind ? " target bound at accept" : "")
                    + (bind && dungeon ? "," : "") + (dungeon ? " reset deferred from offer" : ""));
    }

    /** Round 461 (InvasionQuests): replace a stage's $(enemy_N) target before the tokens are filled. */
    public void putEnemyToken(String key, EnemyData target) {
        if (key != null && target != null)
            enemyTokens.put(key, target);
    }

    /** Round 461 (InvasionQuests): a text token of its own, such as $(invasion_gold). */
    public void putOtherToken(String key, String value) {
        if (key != null && value != null)
            otherTokens.put(key, value);
    }

    /** Round 481 (InvasionQuests): a token put earlier - saved with the quest, so it also carries invasion state. */
    public String getOtherToken(String key) {
        return key == null ? null : otherTokens.get(key);
    }

    /** Round 702: does an Arena stage of this quest take its place from this stage ("Heart of a Champion" travels to a
     *  Capital in stage 1 and fights its arena in stage 2 via $(poi_1))? */
    private boolean feedsArenaStage(AdventureQuestStage stage) {
        String token = "$(poi_" + stage.id + ")";
        for (AdventureQuestStage other : stages)
            if (other.objective == AdventureQuestController.ObjectiveTypes.Arena && token.equals(other.POIToken))
                return true;
        return false;
    }

    public void initializeStage(AdventureQuestStage stage){
        if (stage == null || stage.objective == null) return;

        stage.initialize();
        stage.needsPlayableArena = stage.objective == AdventureQuestController.ObjectiveTypes.Arena
                || feedsArenaStage(stage); // round 702

        switch  (stage.objective){
            case Arena:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case Clear:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case CompleteQuest:
                stage.setTargetPOI(poiTokens, this.name);
            case Defeat:
                stage.setTargetPOI(poiTokens, this.name);
                if (!stage.mixedEnemies)
                    stage.setTargetEnemyData(generateTargetEnemyData(stage));
                break;
            case Delivery:
                stage.setTargetPOI(poiTokens, this.name);
                //Set delivery item as a miscellaneous token
                break;
            case Escort:
                //add configuration of what is being escorted.
                stage.setTargetPOI(poiTokens, this.name);
                if (!stage.mixedEnemies)
                    stage.setTargetEnemyData(generateTargetEnemyData(stage));
                break;
            case Fetch:
                stage.setTargetPOI(poiTokens, this.name);
            case Hunt:
                stage.setTargetSprite(generateTargetEnemySprite(stage));
                break;
            case Leave:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case MapFlag:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case Patrol:
                //Need ability to set a series of target coordinates that can be reached, point nav arrow to them
                // This might get oddly complex.
                break;
            case QuestFlag:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case Rescue:
                stage.setTargetPOI(poiTokens, this.name);
                break;
            case Travel:
                stage.setTargetPOI(poiTokens, this.name);
        }

        // Round 749: a "here" stage binds AdventureQuestController.mostRecentPOI, the place last entered - always the
        // giving town when a town hands the quest out. A quest given on the world map before any place was entered (the
        // F9 console's "give quest" right after a load) bound nothing, so its "Return to $(poi_3)" stage could not be
        // finished and every text naming it kept the raw token. Only then: the giving town, else the nearest town.
        if (stage.here && !stage.anyPOI && !stage.worldMapOK && stage.getTargetPOI() == null)
            bindHereFallback(stage);

        // Round 973 (Fable review P3-40): the world side of the bind waits for accept on a job board's offer; a quest
        // issued any other way (a dialog, the main quest, the console) pays it here, in stage order as before.
        oweOrApplyTargetEffects(stage);

        PointOfInterest temp = stage.getTargetPOI();
        if (temp != null) {
            poiTokens.put("$(poi_" + stage.id + ")", temp);
            poiBiomeTokens.put("$(biome_" + stage.id + ")", GameScene.instance().getBiomeByPosition(temp.getPosition()));
        }

        EnemyData target = stage.getTargetEnemyData();
        if (target != null) {
            enemyTokens.put("$(enemy_" + stage.id + ")", target);
        }

        otherTokens.put("$(playername)", Current.player().getName());
        otherTokens.put("$(currentbiome)", GameScene.instance().getAdventurePlayerLocation(false,true));
        otherTokens.put("$(playerrace)", Current.player().raceName());
    }

    /** Round 749: see initializeStage() - the giving town (sourceID), else the town or capital nearest the player. */
    private void bindHereFallback(AdventureQuestStage stage) {
        if (Current.world() == null)
            return;
        PointOfInterest pick = null;
        String how = null;
        List<PointOfInterest> towns = new ArrayList<>();
        for (PointOfInterest poi : Current.world().getAllPointOfInterest()) {
            if (sourceID != null && !sourceID.isEmpty() && sourceID.equals(poi.getID())) {
                pick = poi;
                how = "the giving town";
                break;
            }
            String type = poi.getData() == null ? null : poi.getData().type;
            if ("town".equalsIgnoreCase(type) || "capital".equalsIgnoreCase(type))
                towns.add(poi);
        }
        if (pick == null && !towns.isEmpty()) {
            towns.sort(new AdventureQuestController.DistanceSort());
            pick = towns.get(0);
            how = "the nearest town";
        }
        System.out.println("[TFR-QuestText] " + name + ": stage " + stage.id + " (\"" + stage.name + "\") is a 'here' stage"
                + " given away from any place - " + (pick == null ? "no town to bind, $(poi_" + stage.id + ") stays unfilled"
                : "bound to " + how + ", " + pick.getDisplayName()));
        if (pick != null)
            stage.setTargetPOI(pick);
    }

    private static final java.util.regex.Pattern UNFILLED_TOKEN = java.util.regex.Pattern.compile("\\$\\([^)\\s]+\\)");
    private transient Set<String> unfilledLogged;

    /** Round 749: one [TFR-QuestText] line per quest and key for a $(...) token still in text the player is shown, so the
     *  next unfilled placeholder is in forge.log. {@code where} names the screen or the text. */
    public void logUnfilledTokens(String where, String text) {
        if (text == null || !text.contains("$("))
            return;
        java.util.regex.Matcher m = UNFILLED_TOKEN.matcher(text);
        while (m.find()) {
            if (unfilledLogged == null)
                unfilledLogged = new HashSet<>();
            if (unfilledLogged.add(m.group()))
                System.out.println("[TFR-QuestText] " + name + ": " + m.group() + " left unfilled in " + where + " - \""
                        + (text.length() > 120 ? text.substring(0, 117) + "..." : text).replace('\n', ' ') + "\"");
        }
    }

    private void logUnfilledTokens(String where, DialogData data) {
        if (data == null)
            return;
        logUnfilledTokens(where, data.text);
        logUnfilledTokens(where + " option", data.name);
        if (data.options != null)
            for (DialogData option : data.options)
                logUnfilledTokens(where, option);
    }

    /** Round 749: every text the quest can show, after the tokens are filled at issue. */
    private void logUnfilledTokens() {
        logUnfilledTokens("the quest name", name);
        logUnfilledTokens("the quest description", description);
        logUnfilledTokens("the reward description", rewardDescription);
        logUnfilledTokens("the offer", offerDialog);
        logUnfilledTokens("the prologue", prologue);
        logUnfilledTokens("the epilogue", epilogue);
        logUnfilledTokens("the failure text", failureDialog);
        logUnfilledTokens("the decline text", declinedDialog);
        for (AdventureQuestStage stage : stages) {
            logUnfilledTokens("stage " + stage.id + "'s name", stage.name);
            logUnfilledTokens("stage " + stage.id + "'s description", stage.description);
            logUnfilledTokens("stage " + stage.id + "'s prologue", stage.prologue);
            logUnfilledTokens("stage " + stage.id + "'s epilogue", stage.epilogue);
            logUnfilledTokens("stage " + stage.id + "'s failure text", stage.failureDialog);
        }
    }

    /** Respawns the quest's target dungeons. A dialog quest does this once until completed, so abandoning it cannot farm a dungeon.
     *  Engine merge 12.16: upstream #13251 calls this from AdventurePlayer.addQuest(); TFR does not - round 973's
     *  applyTargetEffects() already resets each bound dungeon at accept, with its gates (round 844). Kept for merges. */
    public void resetTargetDungeons() {
        if (sourceID.isEmpty() && !Current.player().claimDungeonReset(getID()))
            return;
        PointOfInterest here = MapStage.getInstance().isInMap() ? TileMapScene.instance().rootPoint : null;
        Set<String> resetIDs = new HashSet<>();
        for (AdventureQuestStage stage : stages) {
            PointOfInterest target = stage.getTargetPOI();
            if (target == null || !target.getData().isDungeon() || stage.hasRequiredFetchItems())
                continue;
            if (here != null && target.getID().equals(here.getID()) || !resetIDs.add(target.getID()))
                continue;
            PointOfInterestChanges.resetDeletedObjectsRecursive(target.getID(), target.getData().map);
        }
    }

    public void replaceTokens(){
        replaceTokens(offerDialog);
        replaceTokens(prologue);
        replaceTokens(epilogue);
        replaceTokens(failureDialog);
        replaceTokens(declinedDialog);

        name = replaceTokens(name);
        description = replaceTokens(description);
        rewardDescription = replaceTokens(rewardDescription);

        for (AdventureQuestStage stage: stages)
        {
            replaceTokens(stage);
        }
        logUnfilledTokens(); // round 749
    }

    private void replaceTokens(AdventureQuestStage stage){
        replaceTokens(stage.prologue);
        replaceTokens(stage.epilogue);
        replaceTokens(stage.failureDialog);
        stage.name = replaceTokens(stage.name);
        stage.description = replaceTokens(stage.description);
    }

    private String replaceTokens(String data){
        for (Enumeration<String> e = poiTokens.keys(); e.hasMoreElements();){
            String key = e.nextElement();
            data = data.replace(key, poiTokens.get(key).getDisplayName());
        }
        for (Enumeration<String> e = poiBiomeTokens.keys(); e.hasMoreElements();){
            String key = e.nextElement();
            data = data.replace(key, poiBiomeTokens.get(key));
        }
        for (Enumeration<String> enemy = enemyTokens.keys(); enemy.hasMoreElements();){
            String enemyKey = enemy.nextElement();
            data = data.replace(enemyKey, enemyTokens.get(enemyKey).getDisplayName());
        }
        for (Enumeration<String> other = otherTokens.keys(); other.hasMoreElements();){
            String key = other.nextElement();
            data = data.replace(key, otherTokens.get(key));
        }
        return data;
    }

    private void replaceTokens(DialogData data){
        for (DialogData option : data.options){
            replaceTokens(option);
        }
        for (Enumeration<String> e = poiTokens.keys(); e.hasMoreElements();){
            String key = e.nextElement();
            data.text = data.text.replace(key, poiTokens.get(key).getDisplayName());
            data.name = data.name.replace(key, poiTokens.get(key).getDisplayName());
        }

        for (Enumeration<String> e = poiBiomeTokens.keys(); e.hasMoreElements();){
            String key = e.nextElement();
            data.text = data.text.replace(key, poiBiomeTokens.get(key));
            data.name = data.name.replace(key, poiBiomeTokens.get(key));
        }

        for (Enumeration<String> e = enemyTokens.keys(); e.hasMoreElements();){
            String key = e.nextElement();
            data.text = data.text.replace(key, enemyTokens.get(key).getDisplayName());
            data.name = data.name.replace(key, enemyTokens.get(key).getDisplayName());
        }

        for (Enumeration<String> other = otherTokens.keys(); other.hasMoreElements();){
            String key = other.nextElement();
            data.text = data.text.replace(key, otherTokens.get(key));
            data.name = data.name.replace(key, otherTokens.get(key));
        }

        for (DialogData.ActionData ad: data.action) {
            if ( ad != null && ad.POIReference != null)
            {
                String reference = ad.POIReference;
                for (Enumeration<String> e = poiTokens.keys(); e.hasMoreElements(); ) {
                    String key = e.nextElement();
                    ad.POIReference = ad.POIReference.replace(key, poiTokens.get(key).getID());
                }
                replaceSourcePOIToken(ad);
                logReputationTown(reference, ad);
            }
        }
    }

    /** Round 889: which town this quest's reputation action landed on, one [TFR-QuestRep] line per action. The grant
     *  itself logs [TFR-Notices] reputation when it fires. */
    private void logReputationTown(String reference, DialogData.ActionData ad) {
        if (ad.addMapReputation == 0 || !reference.contains("$("))
            return;
        System.out.println("[TFR-QuestRep] " + name + " from " + forge.adventure.util.DungeonSources.displayNameOf(sourceID)
                + ": " + ad.addMapReputation + " reputation, " + reference + " = " + (ad.POIReference.contains("$(")
                ? "unbound, the place the player stands in" : forge.adventure.util.DungeonSources.displayNameOf(ad.POIReference)));
    }

    /**
     * The town that ISSUED this quest, which no {@code $(poi_N)} token can name - those are
     * per-STAGE targets and the giver is not a stage.
     * <p>
     * Round 186, user: "for quests that send you to deliver a message across the map, currently you
     * get the reputation boost from the arriving town. Let's make it that you get rep boost from
     * both sending and receiving destinations." The arrival town is reached with an empty
     * POIReference ("wherever the player is standing"); this is how the dialog names the other end.
     * <p>
     * {@link AdventureQuestController#getQuestNPCResponse} sets {@code sourceID} immediately before
     * {@code initialize()} runs the token pass, so it is populated for any quest a town NPC hands
     * out. If it somehow is not, the grant is CANCELLED rather than left unresolved: MapDialog
     * treats a POIReference it cannot resolve as "grant at the POI the player is standing in",
     * which on a delivery quest is the destination - it would quietly pay the arrival town twice.
     */
    private void replaceSourcePOIToken(DialogData.ActionData ad) {
        if (!ad.POIReference.contains(SOURCE_POI_TOKEN))
            return;
        if (sourceID != null && !sourceID.isEmpty()) {
            ad.POIReference = ad.POIReference.replace(SOURCE_POI_TOKEN, sourceID);
            return;
        }
        System.out.println("[TFR-QuestRep] " + name + ": " + SOURCE_POI_TOKEN + " used but the quest"
                + " carries no sourceID - the origin-town reputation grant is skipped rather than"
                + " misapplied to the destination.");
        ad.addMapReputation = 0;
        ad.POIReference = "";
    }

    private EnemySprite generateTargetEnemySprite(AdventureQuestStage stage){
        return generateTargetEnemySprite(stage, true);
    }

    private EnemySprite generateTargetEnemySprite(AdventureQuestStage stage, boolean genNewData){
        if (stage.objective == AdventureQuestController.ObjectiveTypes.Hunt){
            EnemyData toUse = null;
            if (genNewData) {
                toUse = generateTargetEnemyData(stage);
            } else {
                toUse = enemyTokens.get("$(enemy_" + stage.id +")");
            }

            toUse.lifetime = stage.count3;
            EnemySprite toReturn =  new EnemySprite(toUse);
            toReturn.questStageID = stage.stageID.toString();
            return toReturn;
        }
        return null;
    }

    private EnemyData generateTargetEnemyData(AdventureQuestStage stage)
    {
        ArrayList<EnemyData> matchesTags = new ArrayList<>();
        for(EnemyData data: new Array.ArrayIterator<>(WorldData.getAllEnemies())) {
            ArrayList<String> candidateTags = new ArrayList<>(Arrays.asList(data.questTags));
            int tagCount = candidateTags.size();

            candidateTags.removeAll(stage.enemyExcludeTags);
            if (candidateTags.size() != tagCount) {
                continue;
            }

            candidateTags.removeAll(stage.enemyTags);
            if (candidateTags.size() == tagCount - stage.enemyTags.size()) {
                matchesTags.add(data);
            }
        }
        // Sanity-filter the pool (2026-08-27, same bug class as getExtraQuestSpawns): the raw
        // tag scan is full of spawnRate:0 legends and above-rank entries. Unlike the extra-spawn
        // path, a Hunt/Defeat stage MUST get a target, so an over-filtered pool falls back to
        // the unfiltered one rather than returning nothing.
        java.util.List<EnemyData> pool;
        if (matchesTags.isEmpty()) {
            pool = new ArrayList<>();
            for (EnemyData data : new Array.ArrayIterator<>(WorldData.getAllEnemies()))
                pool.add(data);
        } else {
            pool = matchesTags;
        }
        java.util.List<EnemyData> filtered = forge.adventure.util.AdventureQuestController
                .filterQuestSpawnPool(pool, forge.adventure.util.Current.player().getStatistic().rank());
        if (!filtered.isEmpty())
            pool = filtered;
        else
            System.out.println("[TFR-Spawn] quest-target pool for stage \"" + stage.name
                    + "\" empty after sanity filter - using unfiltered pool (" + pool.size() + " candidates)");
        return new EnemyData(Aggregates.random(pool));
    }



    class questUpdate {

    }

    public void updateStages(AdventureQuestEvent event){
        boolean done = true;
        if (event.poi == null && MapStage.getInstance().isInMap())
            event.poi = TileMapScene.instance().rootPoint;
        for (AdventureQuestStage stage: stages) {
            switch (stage.getStatus()) {
                case ACTIVE:
                    int before = stage.getProgress3();
                    done = stage.handleEvent(event) == COMPLETE && done;
                    if (stage.getProgress3() > before) // round 481: an invasion notes the troops it lost
                        forge.adventure.util.InvasionQuests.noteTroopBeaten(this, stage, event);
                    break;
                case COMPLETE:
                    continue;
                default:
                    done = false;
                    break;
            }
            failed |= stage.getStatus() == FAILED;
        }
        completed = done;
    }

    /** Round 486: a place reached at its shut gate - see AdventureQuestStage.arriveAtGate(). True when a stage advanced. */
    public boolean arriveAtGate(PointOfInterest place) {
        boolean advanced = false;
        for (AdventureQuestStage stage : stages)
            advanced |= stage.arriveAtGate(place);
        if (advanced) {
            boolean done = true;
            for (AdventureQuestStage stage : stages)
                done &= stage.getStatus() == COMPLETE;
            completed = done;
        }
        return advanced;
    }

    public DialogData getPrologue() {
        if (prologue != null && !prologue.isDisplayed() && !prologueDisplayed) {
            prologue.markDisplayed();
            prologueDisplayed = true;
            return prologue;
        }
        return null;
    }

    public DialogData getEpilogue() {
        if (epilogue != null && !epilogue.isDisplayed() && !epilogueDisplayed) {
            epilogue.markDisplayed();
            epilogueDisplayed = true;
            // TFR round 987: Guild Favorite raises a side quest's own epilogue copy (never a story quest's), once - this
            // branch runs once per quest.
            forge.adventure.util.Ascendance.guildFavoriteRewards(this, epilogue, "epilogue");
            return epilogue;
        }
        return null;
    }

    public void fail(){
        failed = true;
        isTracked = false;
        //todo: handle any necessary cleanup or reputation loss
    }

    /**
     * Round 235: repair a loaded quest whose flag stages were ticked by the unset-flag bug (see
     * AdventureQuestStage.reopenIfCompletedByUnsetFlag()). Reopens those stages, then walks ACTIVE stages
     * back to INACTIVE while any of them stands on a reopened prerequisite - for story quest 52 that is
     * "Get Some Answers", which a player who had found all five castles would otherwise keep as an open
     * objective with five unfinished rescues behind it. Called from AdventurePlayer.load().
     *
     * @return how many stages were reopened
     */
    /** Round 244: see AdventureQuestStage.adoptDungeonKillsForColorHunt() - called once per quest on load. */
    public void adoptDungeonKillsForColorHunt() {
        for (AdventureQuestStage stage : stages) {
            if (stage.adoptDungeonKillsForColorHunt())
                System.out.println("[TFR-Quest] \"" + name + "\": stage \"" + stage.name
                        + "\" now counts kills inside dungeons too (issued before round 244)");
        }
    }

    public int reopenStagesCompletedByUnsetFlag(forge.adventure.player.AdventurePlayer player) {
        int reopened = 0;
        for (AdventureQuestStage stage : stages) {
            if (stage.reopenIfCompletedByUnsetFlag(player)) {
                reopened++;
                System.out.println("[TFR-MainQuest] \"" + name + "\": stage \"" + stage.name + "\" REOPENED - it had been"
                        + " ticked by the unset-flag bug (flag " + stage.mapFlag + " has never been set)");
            }
        }
        if (reopened == 0)
            return 0;
        boolean changed = true;
        while (changed) {
            changed = false;
            for (AdventureQuestStage stage : stages) {
                if (stage.deactivateIfPrerequisiteOpen(getCompletedStageIDs())) {
                    changed = true;
                    System.out.println("[TFR-MainQuest] \"" + name + "\": stage \"" + stage.name
                            + "\" set back to waiting - a stage it depends on was reopened");
                }
            }
        }
        return reopened;
    }

    public void activateNextStages() {
        applyDeferredWorldEffects(); // round 973: AdventurePlayer.addQuest() calls this as it takes a board's offer
        boolean showNotification = false;
        // Stabilization loop (2026-08-26 user request: "add safeguards if the player does
        // something before a quest. Like builds a capitol, before the quest fires"): a
        // newly-activated flag stage whose flag is ALREADY satisfied retro-completes on the spot
        // (AdventureQuestStage.retroCompleteIfFlagSatisfied(), same activation-time pattern as
        // Fetch's inventory poll below) - and its completion may unlock the NEXT stage's
        // prerequisites within this same call, so the pass repeats until nothing else activates
        // or retro-completes. Bounded by the stage count; a player who already built their
        // Capitol, hired a guard, and built a mine before "Raise the Banner" is issued sails
        // straight through those stages the moment the quest activates.
        // Engine merge 12.16: upstream #13251's completeIfConditionHolds() (Fetch held, a quest or character flag
        // reached, a map flag or reputation at the target) runs on a stage as it activates, in place of the old
        // Fetch poll, and on every active stage after each quest event; a stage it completes repeats the pass.
        boolean changedThisPass = true;
        while (changedThisPass) {
            changedThisPass = false;
            for (AdventureQuestStage s : stages) {
                if (s.getStatus() == INACTIVE){
                    s.checkPrerequisites(getCompletedStageIDs());
                    if (s.getStatus() == ACTIVE) {
                        changedThisPass = true;
                        // Round 481: an invasion's leader, one rank above the toughest troop beaten - before its sprite.
                        forge.adventure.util.InvasionQuests.onStageActivated(this, s);
                        s.completeIfConditionHolds();
                        if (s.getStatus() == COMPLETE)
                            continue;
                        if (s.retroCompleteIfFlagSatisfied())
                            continue; // completed instantly - no sprites/notification for it
                        // Round 208: same safeguard for "go there" objectives. A castle the player
                        // already walked into before the quest was issued cannot re-fire its arrival
                        // event, so the stage would sit unchecked forever without this.
                        if (s.retroCompleteIfPoiAlreadyVisited())
                            continue;
                        // Round 213: and the same for "play an Inn tournament". A tournament sat
                        // through before the quest was offered cannot re-fire its EVENTCOMPLETE,
                        // so the stage would ask the player to repeat what they had just done.
                        if (s.retroCompleteIfEventAlreadyFinished())
                            continue;
                        // Round 694: and for "clear the place" when the player stands in it already emptied.
                        if (s.retroCompleteIfTargetAlreadyCleared())
                            continue;
                        AdventureQuestController.instance().addQuestSprites(s);
                        showNotification = true;
                    }
                } else if (s.getStatus() == ACTIVE) {
                    s.completeIfConditionHolds();
                    if (s.getStatus() == COMPLETE)
                        changedThisPass = true;
                }
            }
        }
        // Round 694: a stage completed outside updateStages() - a retro-completion here or on entering a place - can be
        // the quest's last one. updateStages() is the only other writer of `completed`, which showQuestDialogs() reads to
        // pay the quest, so a quest whose every stage is done is done now, not on the next unrelated event.
        if (!completed && stages.length > 0) {
            boolean allDone = true;
            for (AdventureQuestStage s : stages)
                allDone &= s.getStatus() == COMPLETE;
            completed = allDone;
        }
        if (showNotification) {
            StringBuilder description = new StringBuilder();
            // "Quest Updated:" header (mod, 2026-08-08): this notification fires whenever a stage
            // newly activates - on accept, and again mid-quest each time an objective unlocks.
            // Without the header the mid-quest firings read as unexplained quest popups
            // (user report: "I received a few messages that I did not understand").
            description.append("Quest Updated: [!]").append(name).append("[]");
            for (AdventureQuestStage stage : getActiveStages()) {
                logUnfilledTokens("the Quest Updated notice", stage.description); // round 749
                description.append("\n")
                        .append(stage.name).append("\n[/]")
                        //.append(stage.description.length()<=50?stage.description:stage.description.substring(0,49) + "...")
                        .append(stage.description)
                        .append("[]");
            }
            GameHUD.getInstance().addNotification(description.toString());
        }
    }

    public PointOfInterest getClosestValidPOI(Vector2 pos) {
        List<PointOfInterest> validPOIs = new ArrayList<>();
        for (AdventureQuestStage stage : getActiveStages()) {
            // getNavPOIs, not getValidPOIs: identical for every stage except the navPOIFilter
            // world-map flag stages, whose arrow target is navigation-only (see its comment).
            validPOIs.addAll(stage.getNavPOIs());
        }
        if (validPOIs.isEmpty())
            return null;
        validPOIs.sort(Comparator.comparingInt(a -> (int) a.getPosition().dst(pos)));
        return validPOIs.get(0);
    }

    /* Check if the player created an On the Hunt quest, left the city,
     * saved, and then reloaded, such that the sprite for the enemy was never generated or failed to
     * be added to save data properly
     * @param AdventureQuestStage stage The specific step to check if it meets the criteria that defines this use case
     * @param boolean Whether the quest meets the detach criteria
     */
    public boolean qualifiesForDetachedQuest(AdventureQuestStage stage) {
        return (stage.objective == AdventureQuestController.ObjectiveTypes.Hunt
        && enemyTokens.size() > 0
        && targetEnemySprite == null);
    }

    /* If the player is in fact detached, fix that specific case
     * @param AdventureQuestStage stage The stage whose state should be fixed
     */
    public void fixOrphanedHuntQuest(AdventureQuestStage stage) {
        EnemySprite toSet = generateTargetEnemySprite(stage, false);
        stage.setTargetSprite(toSet);
    }
}
