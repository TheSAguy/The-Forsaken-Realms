package forge.adventure.character;

import com.badlogic.gdx.ai.steer.Steerable;
import com.badlogic.gdx.ai.steer.SteeringAcceleration;
import com.badlogic.gdx.ai.steer.SteeringBehavior;
import com.badlogic.gdx.ai.steer.behaviors.*;
import com.badlogic.gdx.ai.steer.utils.paths.LinePath;
import com.badlogic.gdx.ai.utils.Location;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.Texture;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Array;
import forge.Forge;
import forge.StaticData;
import forge.adventure.data.ConfigData;
import forge.adventure.data.DialogData;
import forge.adventure.data.EffectData;
import forge.adventure.data.EnemyData;
import forge.adventure.data.ModifierData;
import forge.adventure.data.RewardData;
import forge.adventure.data.TuningData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.util.CardUtil;
import forge.adventure.util.Config;
import forge.adventure.stage.MapStage;
import forge.adventure.util.ColorReputation;
import forge.adventure.util.Current;
import forge.adventure.util.EditionProgression;
import forge.adventure.world.World;
import forge.adventure.util.MapDialog;
import forge.adventure.util.Reward;
import forge.adventure.util.pathfinding.MovementBehavior;
import forge.adventure.util.pathfinding.NavigationVertex;
import forge.adventure.util.pathfinding.ProgressableGraphPath;
import forge.card.CardRarity;
import forge.card.CardRulesPredicates;
import forge.deck.CardPool;
import forge.deck.Deck;
import forge.item.PaperCard;
import forge.item.PaperCardPredicates;
import forge.util.Aggregates;
import forge.util.MyRandom;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedList;
import java.util.List;

/**
 * EnemySprite
 * Character sprite that represents an Enemy
 */
public class EnemySprite extends CharacterSprite implements Steerable<Vector2> {

    private static final SteeringAcceleration<Vector2> steerOutput =
            new SteeringAcceleration<Vector2>(new Vector2());

    Vector2 position;
    float orientation;
    Vector2 linearVelocity = new Vector2(1, 0);
    float angularVelocity;
    float maxSpeed;
    boolean independentFacing;
    SteeringBehavior<Vector2> behavior;
    boolean tagged;

    EnemyData data;
    public MapDialog dialog; //Dialog to show on contact. Overrides standard battle (can be started as an action)
    public MapDialog defeatDialog; //Dialog to show on defeat. Overrides standard death (can be removed as an action)
    /** TFR round 1101 (follow-up 2): the map's optionalForClear - while still asleep it does not hold the clear (ClearRule). */
    public boolean optionalForClear = false;
    public EffectData effect; //Battle effect for this enemy. Similar to a player's blessing.
    public String nameOverride = ""; //Override name of this enemy in battles.
    public String winQuestFlag; // round 345: a quest flag the placement sets when the player beats it (the Demon's Bargain retires on it)
    public String battleBackground = ""; //Override the battle background folder for this encounter.
    public String bossInsult = ""; //Override the generated insult text when you are defeated.
    public RewardData[] rewards; //Additional rewards for this enemy.
    public DialogData.ConditionData spawnCondition; //Condition to spawn.
    public LinkedList<MovementBehavior> movementBehaviors = new LinkedList<>();

    public Vector2 targetVector;
    private final Vector2 _previousPosition = new Vector2();
    private final Vector2 _previousPosition2 = new Vector2();
    private final Vector2 _previousPosition3 = new Vector2();
    private final Vector2 _previousPosition4 = new Vector2();
    private final Vector2 _previousPosition5 = new Vector2();
    private final Vector2 _previousPosition6 = new Vector2();
    private final Float _movementTimeout = 150.0f;
    private boolean _freeze = false; //freeze movement after defeating player
    public float unfreezeRange = 30.0f;
    public float threatRange = 0.0f; //If range < threatRange, begin pursuit
    public float pursueRange = 0.0f; //If range > pursueRange, abandon pursuit
    public float fleeRange = 0.0f; //If range < fleeRange, attempt to move away to fleeRange
    public float speedModifier = 0.0f; // Increase or decrease default speed
    public boolean aggro = false;
    public boolean ignoreGlobalEffect = false;
    public boolean ignoreBiomeEffect = false;
    public boolean ignoreDungeonEffect = false;
    public boolean ignoreExcludedSets = false;
    public String questStageID;
    private ProgressableGraphPath<NavigationVertex> navPath;
    public Vector2 fleeTarget;

    // Round 279, user: "I'd like to make sure all boosters are protected ... This goes for all Booster Guards:
    // They should all have a small reaction radius and then go back to the booster once the player leaves the
    // radius."
    //
    // A guard that chases and then stands wherever the chase ended is not guarding anything, and neither is one
    // walking a patrol route away from its post - which is what the Blue Tower screenshot showed. The map puts a
    // Master Blue Wizard and two Djinn within a tile of their boosters, and FIVE of that map's seven enemies
    // carry `waypoints`, so by the time the player arrives the boosters are unattended. With guardPost set,
    // losing aggro sends the enemy back and it holds there instead of resuming its patrol.
    //
    // The post is the enemy's own AUTHORED spawn position, not the booster's tile: it already sits beside the
    // booster and it is known-walkable, which is the lesson rounds 269 and 275 paid for twice.
    public Vector2 guardPost;
    /** Round 279: how close to its post counts as being at it. Half a tile - close enough to read as standing on
     *  it, loose enough that the walker does not jitter trying to hit an exact pixel. */
    public static final float GUARD_POST_TOLERANCE = 8.0f;

    /** Round 280: the map object id of the booster or chest this enemy is guarding, or 0. Set at load by
     *  {@link forge.adventure.stage.MapStage#assignLootGuards}, consumed when that loot is taken. */
    public int guardedRewardId;

    /**
     * Round 280, user: *"If the Booster or Chest is taken, and the guard is still alive, to have the guard chase
     * the player?"*
     * <p>
     * Once the loot is gone the post is meaningless - standing on an empty pedestal is the one thing a guard
     * should NOT still be doing - so it abandons the post and hunts instead. `aggro` is set directly rather than
     * waiting for the player to wander back inside `threatRange`, because the theft IS the trigger: the player
     * may already be halfway to the door.
     * <p>
     * `huntRange` is passed in as the map's own diagonal, so pursuit never lapses inside that map -
     * `getTargetVector()` drops aggro only when the player is further away than `pursueRange`, and nowhere in
     * the map is. `fleeRange` is cleared too: the chase branch already wins over the flee branch, so leaving it
     * set would only be a contradiction waiting to confuse the next reader.
     */
    public void enrageOverStolenLoot(float huntRange, float targetSpeed) {
        guardPost = null;
        guardedRewardId = 0;
        aggro = true;
        fleeRange = 0f;
        threatRange = Math.max(threatRange, huntRange);
        pursueRange = Math.max(pursueRange, huntRange);
        // speedModifier is ADDITIVE (speed() returns data.speed + speedModifier), and this only ever raises:
        // a guard that was already faster than the target keeps its own speed.
        if (targetSpeed > 0 && data != null && data.speed + speedModifier < targetSpeed)
            speedModifier = targetSpeed - data.speed;
    }

    // Territory Control (MOD_SCOPE.md #7): set only on a "mage" sent by a colored castle to
    // capture a nearby neutral town - null for every ordinary enemy. When set, WorldStage.onActing
    // seeks this town instead of the player; reaching it (or being defeated first) is handled by
    // TerritoryControl, not by anything in this class. territoryColor (lowercase, e.g. "green")
    // records which color dispatched this mage - tracked explicitly rather than parsed back out
    // of the enemy's display name, so it can't break if that name ever changes.
    public PointOfInterest territoryTarget;
    /** Round 814: the Temple's Wrath hunter (util/WrathHunt) - not saved with the roamers; WrathHunt rebuilds it from the World. */
    public boolean wrathHunter;
    // Round 413: this sprite is a cave's champion (set by MapStage on the promoted placement) - its arena loot list pays
    // through CardBudget.applyChampion. War champions are told apart by name (WarChampions.isWarChampion).
    public boolean championLoot;
    public String territoryColor;
    // Round 422: one of the AI's opening-wave mages (TerritoryControl.sendOpeningWave) - it does not count toward its
    // color's in-flight cap. Saved with the roaming list.
    public boolean openingMage;
    // Territory Control (MOD_SCOPE.md #7): the in-game day (World.getCurrentDay()) this mage was
    // last fought and LOST to. A losing fight no longer removes an attack mage (it survives and
    // keeps traveling) - this just blocks re-engaging the same mage again the same day, checked in
    // WorldStage.onActing()'s collision loop. -1 = never engaged. Irrelevant for ordinary enemies.
    public int lastDuelDay = -1;
    // Round 350 (the user: "give legends a day-based lifetime"): the world day a sighted legend moves on - set at the
    // sighting (WorldStage.spawn), saved with the roaming list. -1 = the travel-time clock (getLifetime()).
    public int legendExpiryDay = -1;
    // Round 375: a sighted legend holds its ground until the player comes within legends.json chaseTiles; true while it
    // chases (WorldStage.legendGivesChase). Not saved - a loaded legend stands until the player comes near again.
    public boolean legendChasing = false;
    // Round 484: a raider of a pillaged town - that town's POI id (util/TownPillage). It never times out on the travel
    // clock and leaves when the town's pillage ends. Saved with the roaming list. null for every other enemy.
    public String pillageTown;

    private final Vector2 spriteToPlayerVec = new Vector2();
    private final Vector2 candidateToPlayerVec = new Vector2();
    private final Vector2 targetVec = new Vector2();
    private final Vector2 diffVec = new Vector2();
    private final Array<Reward> rewardCollectionPool = new Array<>(16);
    private static final HashSet<Object> uniqueRulesCollectorSet = new HashSet<>();
    private static final ArrayList<PaperCard> flatCardsFilterList = new ArrayList<>(256);
    private ArrayList<PaperCard> uncommonCards = new ArrayList<>();
    private ArrayList<PaperCard> commonCards = new ArrayList<>();
    private ArrayList<PaperCard> rareCards = new ArrayList<>();
    public EnemySprite(EnemyData enemyData) {
        this(0,enemyData);
    }

    public EnemySprite(int id, EnemyData enemyData) {
        super(id,enemyData.sprite);
        data = enemyData;
        //Map object properties override these after the sprite is created.
        effect = data.effect;
        ignoreGlobalEffect = data.ignoreGlobalEffect;
        ignoreBiomeEffect = data.ignoreBiomeEffect;
        ignoreDungeonEffect = data.ignoreDungeonEffect;
        ignoreExcludedSets = data.ignoreExcludedSets;
        float scale = data.scale;
        if (scale < 0)
            scale = 1f;
        // Round 183 (code review S11): the RANK cue belongs here too, not only in draw(). Without it the box the
        // spawn's collision test uses (and the first frames' bounding rect) was the art size alone, while the
        // sprite draws at art x scale x cue - an Archmage was placement-tested at two thirds of its drawn size.
        if (data.tier != null)
            scale *= Config.instance().getTuningData().tierSizeMultiplier(data.tier, getHeight() * scale,
                    data.boss || data.keepSize); // round 261: the box has to shrink with the art, or it lies
        setWidth(getWidth() * scale);
        setHeight(getHeight() * scale);
        if (hasFootprint()) // round 578: the creature's box, as CharacterSprite.draw() sizes it every frame
            sizeToFootprint(getHeight(), scale, data.tier);
        if (disguisedAsLoot()) { // round 452: a chest's size, whatever its rank (CharacterSprite.draw() holds it there)
            setWidth(LOOT_DISGUISE_PIXELS);
            setHeight(LOOT_DISGUISE_PIXELS);
        }
        updateBoundingRect();
        initializeBaseMovementBehavior();
    }

    /**
     * Give this enemy a battle effect - which also puts a crown on it (see draw()).
     * <p>
     * Round 186, user: "Enemies with 'Crowns' on them are usually special/ kinda bosses. I think we
     * should make them the size of a Master at minimum. This is visually." Hence the size floor
     * below. Use this rather than assigning the field: the effect is what the crown is drawn from,
     * and it is always set AFTER the constructor has already sized the sprite, so the floor has to
     * be applied at the moment the effect arrives.
     */
    public void setEffect(EffectData value) {
        effect = value;
        applyCrownSizeFloor();
    }

    /**
     * A crowned enemy is never drawn smaller than a Master.
     * <p>
     * The constructor sized this sprite as art x {@code EnemyData.scale} x {@code tierScale(tier)}.
     * An Apprentice sits at 0.8125 and an Adept at 1.0, both below Master's 1.25, so those two get
     * multiplied up to it; a Master is already there and an Archmage (1.5) stays bigger - the rule
     * is a floor, not an assignment. The Forsaken Realms has 98 crowned map placements across 46
     * maps (Rare 59, Mythic 15, Adept 22, Apprentice 2), so 24 of them grow and the other 74
     * already are Master or larger. Town defenders are crowned at runtime on top of that.
     * <p>
     * Applied at most once. MapDialog's "Replace current effects" action can call
     * {@link #setEffect} on an enemy that is already crowned, and without the guard each
     * replacement would multiply the sprite up again.
     */
    private void applyCrownSizeFloor() {
        if (effect == null || crownSizeFloorApplied || disguisedAsLoot()) // round 451: a Mimic wears no crown to grow for
            return;
        TuningData tuning = Config.instance().getTuningData();
        float current = tuning.tierScale(data.tier);
        float floor = tuning.enemyTierScaleRare;
        if (current <= 0f || current >= floor)
            return;
        // Round 196, user: "skip the boost if already at Master size." The tier check above is about
        // the RANK cue; this one is about what actually gets drawn, and they can disagree sharply.
        // Slimefoot is Adept (tierScale 1.0) but its art is roughly four times the usual, so the
        // 2026-09-13 log caught it being grown 67px -> 84px by a rule meant to stop crowned enemies
        // looking insignificant - next to a typical crowned Master at ~20px it was never at risk of
        // that. A floor should lift what is below it and leave everything else alone.
        //
        // The reference is derived rather than hard-coded so it tracks enemyTierScaleRare if Master
        // is ever retuned: a standard 16px sprite drawn at Master scale.
        float masterHeight = STANDARD_SPRITE_PIXELS * floor;
        if (getHeight() >= masterHeight) {
            crownSizeFloorApplied = true;   // decided; do not reconsider on a later setEffect()
            System.out.println("[TFR-Crown] " + data.name + " (" + EnemyData.tierDisplayName(data.tier)
                    + ") crowned but already " + getHeight() + "px, at or above a Master's "
                    + masterHeight + "px - left alone");
            return;
        }
        float bump = floor / current;
        crownSizeFloorApplied = true;
        setWidth(getWidth() * bump);
        setHeight(getHeight() * bump);
        updateBoundingRect();
        System.out.println("[TFR-Crown] " + data.name + " (" + EnemyData.tierDisplayName(data.tier)
                + ", tierScale " + current + ") crowned -> floored at Master " + floor
                + " (x" + bump + "), now " + getWidth() + "x" + getHeight());
    }

    /** Whether {@link #applyCrownSizeFloor()} has already decided about this sprite - see its
     *  javadoc. Set whether or not the sprite was actually grown, so a later setEffect() does not
     *  reconsider a decision already made. */
    private boolean crownSizeFloorApplied = false;

    /** The art size a normal enemy sprite is drawn at, before any tier or EnemyData.scale cue.
     *  Measured from the 2026-09-13 log: crowned Adepts landed at 20.5px and 21.7px after the x1.25
     *  Master bump, i.e. 16-17px of base art. Used only as the reference height for the crown floor's
     *  "already big enough" test. */
    private static final float STANDARD_SPRITE_PIXELS = 16f;

    public void parseWaypoints(String waypoints){
        String[] wp = waypoints.replaceAll("\\s", "").split(",");
        for (String s : wp) {
            movementBehaviors.addLast(new MovementBehavior());
            if (!movementBehaviors.isEmpty()) {
                if (s.startsWith("wait")) {
                    movementBehaviors.peekLast().duration = Float.parseFloat(s.substring(4));
                } else {
                    movementBehaviors.peekLast().destination = s;
                }
            }
        }
    }

    @Override
    void updateBoundingRect() { //We want enemies to take the full tile.
        float scale = data == null ? 1f : data.scale;
        if (scale < 0)
            scale = 1f;
        boundingRect.set(getX(), getY(), getWidth(), getHeight());
        // Round 178: from the drawn size, not the raw scale - scale now normalizes art resolution (a 64px
        // sprite has ~0.2), so 30 x scale would let a beaten player's victor wake up almost on top of them.
        unfreezeRange = 30f * Math.max(1f, Math.max(getWidth(), getHeight()) / 16f);
    }

    public void moveTo(Actor other, float delta) {
        diffVec.set(other.getX(), other.getY()).sub(pos());
        diffVec.setLength(data.speed * fogSpeedFactor() * delta); // round 338
        moveBy(diffVec.x, diffVec.y, delta);
    }

    public void initializeBaseMovementBehavior() {
        Location<Vector2> seekTarget = new Location<Vector2>() {
            @Override
            public Vector2 getPosition() {
                return navPath.nodes.get(0).pos;
            }

            @Override
            public float getOrientation() {
                return 0;
            }

            @Override
            public void setOrientation(float orientation) {

            }

            @Override
            public float vectorToAngle(Vector2 vector) {
                return 0;
            }

            @Override
            public Vector2 angleToVector(Vector2 outVector, float angle) {
                return null;
            }

            @Override
            public Location<Vector2> newLocation() {
                return null;
            }
        };
        Seek<Vector2> seek = new Seek<>(this);
        seek.setTarget(seekTarget);

        Array<Vector2> wp = new Array<>();
        if (navPath != null && navPath.nodes != null) {
            for (NavigationVertex v : navPath.nodes)
                wp.add(v.pos);
        }
        LinePath<Vector2> linePath = null;
        FollowPath<Vector2, LinePath.LinePathParam> followWaypoints = null;
        if (wp.size == 1) {
            wp.insert(0, pos());
        }
        if (wp.size >= 2) {
            linePath = new LinePath<Vector2>(wp, false);
            followWaypoints = new FollowPath<>(this, linePath);
            followWaypoints.setPathOffset(0.5f);
        }

        Arrive<Vector2> moveDirectlyToDestination = new Arrive<>(this, new Location<Vector2>() {
            @Override
            public Vector2 getPosition() {
                if (navPath == null || navPath.nodes.size == 0)
                    return pos();
                return navPath.get(0).pos;
            }

            @Override
            public float getOrientation() {
                return 0;
            }

            @Override
            public void setOrientation(float orientation) {

            }

            @Override
            public float vectorToAngle(Vector2 vector) {
                return 0;
            }

            @Override
            public Vector2 angleToVector(Vector2 outVector, float angle) {
                return null;
            }

            @Override
            public Location<Vector2> newLocation() {
                return null;
            }
        })
                .setTimeToTarget(0.01f)
                .setArrivalTolerance(0f)
                .setDecelerationRadius(10);

        if (followWaypoints != null)
            setBehavior(followWaypoints);
        else
            setBehavior(moveDirectlyToDestination);
    }

    public void setBehavior(SteeringBehavior<Vector2> behavior) {
        this.behavior = behavior;
    }

    public SteeringBehavior<Vector2> getBehavior() {
        return behavior;
    }

    public void update(float delta) {
        if(behavior != null) {
            behavior.calculateSteering(steerOutput);
            while (steerOutput.isZero() && navPath != null && navPath.getCount() > 1) {
                navPath.remove(0);
                behavior.calculateSteering(steerOutput);
            }
            applySteering(delta);
        }
    }

    private void applySteering(float delta) {
        if(!steerOutput.linear.isZero()) {
            Vector2 force = steerOutput.linear.scl(delta);
            force.setLength(Math.min(speed() * delta, force.len()));
            // Round 301: WITH the frame's delta. The two-argument moveBy() passes 0, and that is what
            // CharacterSprite.moveBy() advances a waking ambusher's Wake animation by - so every hidden
            // placement whose art has Wake frames (69 of the plane's 95: the zombies, skeleton soldiers and
            // geonids) sprang, froze on the first frame of its rise and never took a step. Seen in the agent
            // game: a graveyard's Skeleton Soldier lay as a pile of bones 25 px from the player for good.
            moveBy(force.x, force.y, delta);
        }
    }

    /**
     * Round 301: a hidden placement (TMX {@code hidden=true}, a burrowed ambusher) springs the first time it
     * moves - CharacterSprite.moveBy() clears {@code hidden} and, when the art has Wake frames, plays them
     * before the first step. It moves once the player comes within its threat range (or when it hunts the
     * player over stolen loot), whatever creature the placement holds: the Wake test in moveBy() always
     * passes, because load() registers every animation type even when the atlas has no frames for it, so
     * art without Wake frames simply appears. One line per ambush sprung.
     */
    @Override
    public void moveBy(float x, float y, float delta) {
        boolean wasHidden = hidden;
        super.moveBy(x, y, delta);
        if (wasHidden && !hidden) {
            float rise = getActionAnimationDuration(AnimationTypes.Wake, 0f);
            String where = "";
            MapStage stage = MapStage.getInstance();
            if (stage.isInMap() && stage.getPlayerSprite() != null)
                where = ", " + Math.round(stage.getPlayerSprite().pos().dst(pos())) + " px from the player";
            System.out.println("[TFR-Ambush] " + getName() + " #" + getId() + " sprang its ambush" + where
                    + (rise > 0f ? " - it rises (Wake animation, " + String.format("%.1f", rise) + " s), then gives chase"
                            : " - no Wake frames in its art, it appears at once"));
        }
    }

    @Override
    public float vectorToAngle (Vector2 vector) {
        return (float)Math.atan2(-vector.x, vector.y);
    }

    @Override
    public Vector2 angleToVector (Vector2 outVector, float angle) {
        outVector.x = -(float)Math.sin(angle);
        outVector.y = (float)Math.cos(angle);
        return outVector;
    }

    @Override
    public Vector2 getLinearVelocity() {
        return linearVelocity;
    }

    @Override
    public float getAngularVelocity() {
        return angularVelocity;
    }
    @Override
    public float getBoundingRadius() {
        return getWidth()/2;
    }

    @Override
    public boolean isTagged() {
        return tagged;
    }

    @Override
    public Vector2 getPosition() {
        return pos();
    }

    @Override
    public float getOrientation() {
        return orientation;
    }

    @Override
    public void setOrientation(float value) {
        orientation = value;
    }

    @Override
    public Location<Vector2> newLocation() {
        return null;
    }

    @Override
    public void setTagged(boolean value) {
        tagged = value;
    }

    public void freezeMovement(){
        _freeze = true;
        setPosition(_previousPosition6.x, _previousPosition6.y);
        // This will move the enemy back a few frames of movement.
        // Combined with player doing the same, should no longer be colliding to immediately re-enter battle if mob still present
    }

    public Vector2 getTargetVector(PlayerSprite player, ArrayList<NavigationVertex> sortedGraphNodes, float delta) {
        //todo - this can be integrated into overworld movement as well, giving flee behaviors or moving to generated waypoints
        Vector2 target = pos();

        spriteToPlayerVec.set(player.pos()).sub(target);

        if (_freeze){
            //Mob has defeated player in battle, hold still until player has a chance to move away.
            //Without this moving enemies can immediately restart battle.
            float distance = spriteToPlayerVec.len();
            if (distance < unfreezeRange) {
                timer += delta;
                return Vector2.Zero;
            }
            else{
                _freeze = false; // resume normal behavior
            }
        }

        NavigationVertex targetPoint = null;
        if (threatRange > 0 || fleeRange > 0){
            float spriteToPlayerLenSq = spriteToPlayerVec.len2();

            if (spriteToPlayerVec.len() <= threatRange || (aggro && spriteToPlayerVec.len() <= pursueRange))
            {
                if (sortedGraphNodes != null) {
                    int nodeCount = sortedGraphNodes.size();
                    for (int i = 0; i < nodeCount; i++) {
                        NavigationVertex candidate = sortedGraphNodes.get(i);
                        if (candidate == null) continue;

                        candidateToPlayerVec.set(candidate.pos).sub(player.pos());
                        if (candidateToPlayerVec.len2() < spriteToPlayerLenSq) {
                            targetPoint = candidate;
                            break;
                        }
                    }
                }
                aggro = true;
                if (targetPoint != null) {
                    return targetPoint.pos;
                }
                targetVec.set(player.pos());
                return targetVec;
            }
            if (spriteToPlayerVec.len() <= fleeRange)
            {
                //todo: replace with inverse A* variant, seeking max total distance from player in X generations
                // of movement, valuing each node by distance from player divided by closest distance(s) in path
                // in order to make close passes to escape less appealing than maintaining moderate distance
                float fleeDistance = fleeRange - spriteToPlayerVec.len();
                targetVec.set(pos()).sub(player.pos()).setLength(fleeDistance).add(pos());
                return targetVec;
            }
            if (aggro && spriteToPlayerVec.len() > pursueRange) {
                aggro = false;
                if (navPath != null)
                    navPath.clear();
                initializeBaseMovementBehavior();
            }
        }

        // Round 279: a booster guard goes back to its post and stays on it. Placed AFTER the pursuit and flee
        // blocks so chasing and fleeing both still win, and BEFORE movementBehaviors so a patrol route cannot
        // walk a guard off its booster - which is the whole complaint. Once it is home it answers with its own
        // position, because "stand on the booster" is the behavior being asked for; without that the deque
        // would take over again on the next frame and stroll it away.
        //
        // Round 290 (code review): what this method returns is a POSITION to walk to, and the at-post answer
        // used to be Vector2.Zero - world (0,0), the map's bottom-left corner. MapStage pathed the guard toward
        // it, the guard stepped off its post, came back past the tolerance and set off again: a guard pacing
        // beside its booster instead of standing on it. `target` is still this frame's pos(), which MapStage's
        // `destination.epsilonEquals(mob.pos())` reads as "stand still" and idles.
        // The walk home returns the guardPost object itself, NOT the pooled targetVec: since the 09.22 merge
        // MapStage keeps a mob's path while `destination.equals(mob.targetVector)`, and the pooled vector is
        // the SAME object every frame, so it would always compare equal and a guard could keep following its
        // stale chase path home. The post never moves, so one stable object is exactly what that cache wants.
        if (guardPost != null && !aggro) {
            if (guardPost.dst(target) > GUARD_POST_TOLERANCE)
                return guardPost;
            return target;
        }

        if (movementBehaviors.peek() != null){
            MovementBehavior peek = movementBehaviors.peek();
            //TODO - This first block needs to be redone, doesn't work as intended and can also possibly skip behaviors in rare situations
//            if (peek.getDuration() == 0 && target.equals(_previousPosition6) && timer >= _movementTimeout)
//            {
//                //stationary in an untimed behavior, move on to next behavior attempt to get unstuck
//                if (movementBehaviors.size() > 1) {
//                    MovementBehavior current =  movementBehaviors.pop();
//                    current.currentTargetVector = null;
//                    movementBehaviors.addLast(current);
//                }
//            }
            //else
            if (peek.getDuration() == 0 && peek.getNextTargetVector(objectId, pos()).dst(pos()) < 2){
                // this is a location based behavior that has been completed. Move on to the next behavior
                MovementBehavior current = movementBehaviors.pop();
                current.currentTargetVector = null;
                movementBehaviors.addLast(current);
            }
            else if (peek.getDuration() > 0)
            {
                if (timer >= peek.getDuration() + delta)
                {
                    // this is a timed behavior that has been completed. Move to the next behavior and restart the timer
                    MovementBehavior current = movementBehaviors.pop();
                    current.currentTargetVector = null;
                    movementBehaviors.addLast(current);
                }
                else{
                    timer += delta;
                    targetVec.set(pos());
                    return targetVec;
                }
            }
            if (peek.getNextTargetVector(objectId, pos()).dst(pos()) > 0.3) {
                targetVec.set(peek.getNextTargetVector(objectId, pos()));
                target = targetVec;
            }
            else {
                targetVec.set(pos());
                target = targetVec;
            }
        }
        else {
            targetVec.set(pos());
            target = targetVec;
        }
        return target;
    }
    public void updatePositon()
    {
        _previousPosition6.set(_previousPosition5);
        _previousPosition5.set(_previousPosition4);
        _previousPosition4.set(_previousPosition3);
        _previousPosition3.set(_previousPosition2);
        _previousPosition2.set(_previousPosition);
        _previousPosition.set(pos());
    }


    public EnemyData getData() {
        return data;
    }

    /** TFR round 932 (Fable P2-7): this sprite's own copy of its data, made once, for a map's per-placement overrides.
     *  The data is the shared catalog entry (or a cached tier variant), so a deckOverride, speed or flying written to it
     *  changed every enemy of that name for the rest of the session. */
    public EnemyData ownData() {
        if (!ownsData) {
            EnemyData copy = new EnemyData(data);
            copy.fixedDeck = data.fixedDeck; // transient, left out by the copy constructor
            data = copy;
            ownsData = true;
        }
        return data;
    }

    private boolean ownsData;

    public void overrideDeck(String deckPath) {
        ownData().deck = new String[]{deckPath}; // round 932: was written into the shared data
    }

    @Override
    public String getName() {
        if (nameOverride == null || nameOverride.isEmpty())
            return data.getName();
        return nameOverride;
    }
    public String getDisplayName() {
        if (nameOverride == null || nameOverride.isEmpty())
            return data.getDisplayName();
        return nameOverride;
    }

    /** Display-only tiered name, e.g. "Red Wizard (Adept)" - see EnemyData.getTieredDisplayName()
     *  for the convention/gating. Uses this sprite's own getDisplayName() so a map-authored nameOverride
     *  still shows, with the tier suffix applied on top of it (round 701: upstream's translated name). */
    public String getTieredDisplayName() {
        String base = getDisplayName();
        ConfigData config = Config.instance().getConfigData();
        if (config == null || !config.showEnemyTierInName)
            return base;
        String tierLabel = EnemyData.tierDisplayName(data.tier);
        if (base.startsWith(tierLabel + " ") && base.length() > tierLabel.length() + 1)
            base = base.substring(tierLabel.length() + 1);
        return EnemyData.withRankLabel(base, tierLabel, data.boss); // round 707: "(Adept Boss)" for a boss
    }
    public String getBossInsult(){
        return data.getBossInsult();
    }
    public String getBossIntro(){
        return data.getBossIntro();
    }
    // Round 775 (the Sol Ring leak: Vr01 on Discord and the user's own 2 copies): the ban list (restrictedCards - the
    // Power 9, Sol Ring, Signets...) guarded the reward pool, sourceDeck pools and boosters, but not loot drawn from the
    // beaten enemy's own deck - deckCard entries, CardBudget's top-ups, champion loot and map-placed rewards. Round 387
    // keeps a boss's Sol Ring in its deck on purpose, so the enemy still plays it; only the payout skips it. By name, so
    // every printing is caught. One line when something is removed.
    private static CardPool withoutBannedCards(CardPool pool, String enemyName, String what) {
        java.util.Set<String> banned = forge.adventure.util.CommanderCards.restricted();
        if (pool == null || banned.isEmpty())
            return pool;
        java.util.TreeSet<String> found = new java.util.TreeSet<>();
        for (java.util.Map.Entry<PaperCard, Integer> e : pool)
            if (banned.contains(e.getKey().getName()))
                found.add(e.getKey().getName());
        if (found.isEmpty())
            return pool;
        System.out.println("[TFR-RestrictedCards] " + enemyName + ": kept " + found.size() + " banned card(s) out of its "
                + what + " (" + String.join(", ", found) + ") - the enemy still plays them");
        return pool.getFilteredPool(pc -> !banned.contains(pc.getName()));
    }

    public Array<Reward> getRewards() {
        return ignoreExcludedSets ? Config.instance().withExclusionsLifted(this::collectRewards) : collectRewards();
    }

    private Array<Reward> collectRewards() {
        rewardCollectionPool.clear();
        // Collect custom rewards for chaos battles

        if (data.copyPlayerDeck && Current.latestDeck() != null) {
            flatCardsFilterList.clear();

            CardPool mainDeckPool = Current.latestDeck().getMain();
            List<PaperCard> sourceFlatList = mainDeckPool.toFlatList();
            int cardCount = sourceFlatList.size();

            for (int i = 0; i < cardCount; i++) {
                PaperCard paperCard = sourceFlatList.get(i);
                if (paperCard != null && !paperCard.isVeryBasicLand() && CardUtil.isAllowedPrint(paperCard)) {
                    flatCardsFilterList.add(paperCard);
                }
            }

            uniqueRulesCollectorSet.clear();
            for (int i = 0; i < flatCardsFilterList.size(); i++) {
                uniqueRulesCollectorSet.add(flatCardsFilterList.get(i).getRules());
                if (uniqueRulesCollectorSet.size() >= 4) { // max limit
                    break;
                }
            }
            int uniqueRules = uniqueRulesCollectorSet.size();

            if (uniqueRules < 4 || flatCardsFilterList.size() < 10) {
                rewardCollectionPool.add(new Reward(199));
                rewardCollectionPool.add(new Reward(Reward.Type.Shards, 9));

                PaperCard cheese = StaticData.instance().fetchCard("The Cheese Stands Alone");
                if (cheese != null && CardUtil.isAllowedPrint(cheese)) {
                    rewardCollectionPool.add(new Reward(cheese));
                }
                return rewardCollectionPool;
            }

            if (AdventurePlayer.current().isFantasyMode()) {
                uncommonCards.clear();
                commonCards.clear();
                rareCards.clear();

                List<PaperCard> deckCards = isBlockedByModifiers("deckCard") ? Collections.emptyList() : flatCardsFilterList;
                for (int i = 0; i < deckCards.size(); i++) {
                    PaperCard card = deckCards.get(i);
                    if (card.getRarity() == CardRarity.Uncommon || card.getRarity() == CardRarity.Special) {
                        uncommonCards.add(card);
                    } else if (card.getRarity() == CardRarity.Common) {
                        commonCards.add(card);
                    } else if (card.getRarity() == CardRarity.Rare || card.getRarity() == CardRarity.MythicRare) {
                        rareCards.add(card);
                    }
                }
                // random uncommons from deck
                if (!uncommonCards.isEmpty()) {
                    rewardCollectionPool.add(new Reward(Aggregates.random(uncommonCards)));
                    rewardCollectionPool.add(new Reward(Aggregates.random(uncommonCards)));
                }
                // random commons from deck
                if (!commonCards.isEmpty()) {
                    rewardCollectionPool.add(new Reward(Aggregates.random(commonCards)));
                    rewardCollectionPool.add(new Reward(Aggregates.random(commonCards)));
                    rewardCollectionPool.add(new Reward(Aggregates.random(commonCards)));
                }
                // random rare from deck
                if (!rareCards.isEmpty()) {
                    rewardCollectionPool.add(new Reward(Aggregates.random(rareCards)));
                    rewardCollectionPool.add(new Reward(Aggregates.random(rareCards)));
                }

                int val = ((MyRandom.getRandom().nextInt(2) + 1) * 100) + (MyRandom.getRandom().nextInt(101));
                rewardCollectionPool.add(new Reward(val));
                rewardCollectionPool.add(new Reward(Reward.Type.Life, 1));

                return rewardCollectionPool;
            }
        }

        // Round 192: ONE dedup scope across every entry of this payout. Each rdata.generate() used to
        // start its own, so an enemy with four "deckCard" entries could pay the same card four times
        // over - six times with the +1 reward items, which is what the user reported. See
        // CardUtil.beginRewardPayout(). finally, so a throw cannot leak the scope into later draws.
        // ROUND 206: the scope now spans BOTH reward loops rather than one each. A map-placed enemy
        // (MapStage's `mob.rewards`) carries instance rewards ON TOP of its type's standard ones, and
        // two scopes meant two of everything scope-wide - the dedup restarted halfway through the duel,
        // and the once-per-payout card bonus would have been granted twice. One duel, one payout.
        // Round 289: the collection this payout is built into. Upstream's 09.22 refactor replaced the
        // method's old `Array<Reward> rewards = new Array<>()` with a reused per-enemy pool, and the merge
        // took that rewrite for the chaos-battle section above (stock code we never touched) - which left
        // the TFR pipeline below with nothing to add to. A fresh Array is deliberate here rather than the
        // pool: getReward() hands this straight to appendCoinRansomReward(), which APPENDS to it, and the
        // RewardScene holds it while it draws. The pool is cleared at the top of every getRewards() call, so
        // sharing it would let a second call empty an array the scene is still showing. One allocation per
        // duel win is not what upstream's pooling was aimed at - that was the per-frame paths.
        Array<Reward> rewards = new Array<>();
        CardUtil.beginRewardPayout(getName() != null ? getName() : data.getName()); // round 1129: named in the log
        try {
            if(data.rewards != null) { //Collect standard rewards.
                Deck enemyDeck = Current.latestDeck();
                // By popular demand, remove basic lands from the reward pool.
                CardPool deckNoRestrictedEditions = enemyDeck.getMain().getFilteredPool(PaperCardPredicates.onlyPrintedInEditions(Config.instance().getConfigData().restrictedEditions).negate());
                CardPool deckNoBasicLands = withoutBannedCards(deckNoRestrictedEditions.getFilteredPool(PaperCardPredicates.fromRules(CardRulesPredicates.NOT_BASIC_LAND)),
                        getName() != null ? getName() : data.getName(), "deck loot");

                // Progressive Set Unlocks (MOD_SCOPE.md #4): ordinary roaming-monster loot is
                // restricted to that monster's color's shard - this is the actual discovery
                // mechanism the whole feature runs on (find cards from a color's assigned sets by
                // fighting that color, well before those sets are formally researched/unlocked).
                // Deliberately excludes bosses and quest-tagged enemies ("dedicated rewards/quest
                // rewards" per user spec) - only data.rewards (the generic template pool) gets
                // restricted, never this.rewards (per-instance overrides a few lines below, reserved
                // for genuinely special-cased encounters like the Deck Tester's AI shell).
                // Round 180 (user: "update/fix this same as round 59"): the exemption is bosses and
                // spawnRate<=0 entries (arena champions, legends, event-only fighters - the dedicated
                // rewards) - SpawnTierWeighting.isExempt(), the round-59 rule. It was "any quest tag",
                // and this plane tags nearly every enemy as metadata ("Undead", "BiomeBlack"...), so
                // 949 of 1,071 roamers (88.6%) dropped cards from any set; only untagged legend
                // entries were restricted. Quest rewards themselves come from the quest, not from here.
                Iterable<RewardData> standardRewardSource = java.util.Arrays.asList(data.rewards);
                List<String> budgetEditions = null; // round 237: the same restriction, for CardBudget's own draws
                if (Current.world().isEditionProgressionEnabled()) {
                    if (!forge.adventure.util.SpawnTierWeighting.isExempt(data)) {
                        String color = ColorReputation.singleColorOfEnemy(data.colors);
                        String colorLabel = color != null ? color : EditionProgression.NEUTRAL;
                        List<String> editionRestriction = EditionProgression.getEditionsForColor(Current.world(), colorLabel);
                        // Diagnostic-only logging - greppable in forge.log as "[TFR-LootEditions]".
                        System.out.println("[TFR-LootEditions] enemy=" + data.name + " colors=" + data.colors
                                + " -> " + colorLabel + " restriction(" + editionRestriction.size() + ")=" + editionRestriction);
                        standardRewardSource = EditionProgression.restrictToEditions(standardRewardSource, editionRestriction);
                        budgetEditions = editionRestriction;
                    } else {
                        // Diagnostic logging (2026-08-13) - this exemption (dedicated boss/quest
                        // rewards deliberately skip edition restriction, per user spec) previously
                        // fired completely silently, making "exempted by design" indistinguishable
                        // from "this code path never ran" when grepping forge.log for a specific
                        // enemy.
                        System.out.println("[TFR-LootEditions] enemy=" + data.name + " colors=" + data.colors
                                + " -> EXEMPT boss=" + data.boss + " spawnRate=" + data.spawnRate);
                    }
                }
                // Round 237: the list decides WHAT can drop; CardBudget then decides how many of those cards
                // are kept, by rank and by whether this is the first win. Only this enemy TYPE's list goes
                // through it - what a map places on one specific enemy (this.rewards, below) is dedicated
                // loot and is added untouched. Still inside the payout scope, so the budget's own draws obey
                // the same copy cap as everything else in this duel.
                // Round 241: the RESOURCE PURSE pays this enemy's gold / shards / wood / stone by rank and by
                // color (forge.adventure.util.ResourcePurse), so the list's own entries of those types are
                // skipped before they roll. Skipped here rather than filtered out afterwards: a deck card that
                // cannot be paid becomes GOLD too (deckCardFallbackGold), and that is compensation for a card.
                // Round 413 (the user, of a cave spider: "The rewards seem a little extreme"): a cave champion or a war
                // champion pays its arena list through the card budget x championLootFactor, its signature card on top,
                // and the resource purse x the same factor instead of the list's own gold and shards.
                forge.adventure.data.TuningData tuning = Config.instance().getTuningData();
                int championFactor = tuning == null ? 0 : tuning.championLootFactor;
                boolean champion = championFactor > 0 && (championLoot || forge.adventure.util.WarChampions.isWarChampion(data.getName()));
                boolean purse = champion ? forge.adventure.util.ResourcePurse.appliesToChampion(data)
                        : forge.adventure.util.ResourcePurse.appliesTo(data);
                int replacedResourceEntries = 0;
                Array<Reward> standard = new Array<>();
                Array<Reward> signature = new Array<>();
                for (RewardData rdata : standardRewardSource) {
                    if (isBlockedByModifiers(ModifierData.enemyRewardType(rdata)))
                        continue; // upstream #12963: a run modifier that blocks this reward type (none on TFR's plane)
                    if (purse && forge.adventure.util.ResourcePurse.isResourceEntry(rdata)) {
                        replacedResourceEntries++;
                        continue;
                    }
                    Array<Reward> got = rdata.generate(false,  enemyDeck == null ? null : deckNoBasicLands.toFlatList(),true );
                    // the champion's first named card ("Skrelv, Defector Mite") is its signature - always paid
                    if (champion && signature.isEmpty() && "card".equalsIgnoreCase(rdata.type)
                            && rdata.cardName != null && !rdata.cardName.isEmpty() && got.notEmpty()) {
                        signature.addAll(got);
                        continue;
                    }
                    standard.addAll(got);
                }
                String payoutName = getName() != null ? getName() : data.getName();
                if (champion) {
                    rewards.addAll(signature);
                    rewards.addAll(forge.adventure.util.CardBudget.applyChampion(standard, payoutName,
                            data, enemyDeck == null ? null : deckNoBasicLands.toFlatList(), budgetEditions));
                    System.out.println("[TFR-ChampionLoot] " + payoutName + " (" + (championLoot ? "cave champion" : "war champion")
                            + ", " + EnemyData.tierDisplayName(data.tier) + "): signature "
                            + (signature.isEmpty() ? "none" : signature.get(0).getCard() != null ? signature.get(0).getCard().getName() : "?")
                            + ", cards through the budget x" + championFactor + ", purse x" + championFactor
                            + (purse ? "" : " (purse off - the list's own resources)"));
                } else {
                    rewards.addAll(forge.adventure.util.CardBudget.apply(standard, payoutName,
                            data, enemyDeck == null ? null : deckNoBasicLands.toFlatList(), budgetEditions));
                }
                if (purse)
                    rewards.addAll(forge.adventure.util.ResourcePurse.generate(payoutName, data, replacedResourceEntries,
                            champion ? championFactor : 1));
            }
            if(this.rewards != null) { //Collect additional rewards.
                for(RewardData rdata : this.rewards) {
                    if (isBlockedByModifiers(ModifierData.enemyRewardType(rdata)))
                        continue; // upstream #12963
                    //Do not filter in case we want to FORCE basic lands. If it ever becomes a problem just repeat the same as above.
                    // Round 775: basic lands stay, but the ban list still applies.
                    rewards.addAll(rdata.generate(false,(Current.latestDeck() != null ? withoutBannedCards(Current.latestDeck().getMain(),
                            getName() != null ? getName() : data.getName(), "map loot").toFlatList() : null), true));
                }
            }
        } finally {
            CardUtil.endRewardPayout();
        }
        // Round 781: a uniqueDropItems item (Witch-Maw Slippers) the player owns already is not paid again; logs each roll.
        forge.adventure.util.UniqueDrops.apply(rewards, getName() != null ? getName() : data.getName(), data, this.rewards);
        // Round 241: while the resource purse is on, wood and stone come from it - the 25% gold swap below
        // (15 wood for 30 gold is about 240 gold at the Exchange) no longer runs for ANY payout, a boss's or a
        // map's own extras included. A plane that leaves the purse off keeps the swap exactly as it was.
        if (!forge.adventure.util.ResourcePurse.isEnabled())
            applyGoldVariance(rewards);
        return rewards;
    }

    // Combat reward variance (2026-08-09, user spec): 25% of the time a Gold reward is swapped
    // for Wood or Stone instead (50/50 between the two), at 50% of the gold amount it would have
    // been.
    //
    // Originally this REMOVED the gold reward from the array and granted the resource directly,
    // because at the time Wood/Stone had no Reward.Type and no art in items.atlas, so they could
    // not be shown as loot tiles. Both of those constraints are long gone - Reward.Type.Stone/Wood
    // were added 2026-08-10/11 (see RewardData's "stone"/"wood" cases) and RewardActor grew the
    // matching icon case 2026-08-27 - but this method was never revisited, so a quarter of all
    // duel gold silently turned into resources the player was never shown (user report
    // 2026-08-29: "we kinda jimmy rigged how you got wood and stone from wining duels... it was
    // just added, without showing you any icons"). The old floating status message it used was
    // effectively invisible anyway: it passed a null icon AND attached itself to the world/map
    // stage that the caller switches away from a few statements later to show RewardScene.
    //
    // Now substituted IN PLACE, so the resource rides the ordinary loot-tile path: RewardScene
    // gives it its own tile, RewardActor draws the items.atlas glyph, and the grant happens on
    // dismiss via clearGenerated() -> AdventurePlayer.addReward(). Same substitution shape
    // RewardData.shardsSubstituteType() already uses for shards->Stone/Wood.
    private static final float GOLD_VARIANCE_CHANCE = 0.25f;

    private void applyGoldVariance(Array<Reward> rewards) {
        for (int i = rewards.size - 1; i >= 0; i--) {
            Reward reward = rewards.get(i);
            if (reward.getType() != Reward.Type.Gold)
                continue;
            if (MyRandom.getRandom().nextFloat() >= GOLD_VARIANCE_CHANCE)
                continue;
            boolean wood = MyRandom.getRandom().nextBoolean();
            int amount = Math.max(1, reward.getCount() / 2);
            rewards.set(i, new Reward(wood ? Reward.Type.Wood : Reward.Type.Stone, amount));
        }
    }

    /**
     * Round 450 (the user: "The Manasight Store should not work on the Mimic (The guy that looks like a chest)"): an
     * enemy drawn as a treasure chest - the Mimic and the Fog Trap share {@code aberration/mimic.atlas} - wears no marks
     * that only an enemy wears: no Manasight color hints, no dungeon-effect pip, and (round 451, the user: "Hide the crown
     * on the mimic") no crown and no crown size floor - its battle effect still applies. Round 452 ("Mimic should always
     * appear as regular size chest"): drawn at {@link #LOOT_DISGUISE_PIXELS} whatever its rank or scale. Read from the
     * sprite the enemy is drawn with (a re-theme or a dungeon upgrade swaps {@code data}), plus the Mimic quest tag for a
     * future art swap.
     */
    boolean disguisedAsLoot() {
        if (data == null)
            return false;
        if (data.sprite != null && data.sprite.contains("mimic"))
            return true;
        if (data.questTags != null)
            for (String tag : data.questTags)
                if ("Mimic".equals(tag))
                    return true;
        return false;
    }

    /** Round 452: the size a treasure chest is drawn at - treasure.atlas's 16 px frame, scale 1, no rank cue. */
    static final float LOOT_DISGUISE_PIXELS = 16f;

    /** Round 452 (the user: "Remove the Manasight dot from the Warden"): the guide the player first meets, who waits in
     *  Orazca and the Capitol - an Adept Black Wizard renamed by the maps' displayNameOverride. Not an adversary. */
    static final String WARDEN_NAME = "The Warden";

    private static boolean isBlockedByModifiers(String rewardType) {
        return Current.player().getActiveModifiers().stream().anyMatch(modifier -> modifier.blocksEnemyReward(rewardType));
    }

    private void drawColorHints(Batch batch){
        int size = Math.min(data.colors.length(), 6);
        float DX = getX() - 2f;
        float DY = getY();

        for(int i = 0; i < size; i++){
            char C = data.colors.toUpperCase().charAt(i);
            switch (C) {
                default: break;
                case 'C': {
                    batch.setColor(Color.DARK_GRAY);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
                case 'B': {
                    batch.setColor(Color.PURPLE);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
                case 'G': {
                    batch.setColor(Color.GREEN);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
                case 'R': {
                    batch.setColor(Color.RED);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
                case 'U': {
                    batch.setColor(Color.BLUE);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
                case 'W': {
                    batch.setColor(Color.WHITE);
                    batch.draw(Forge.getAssets().getWhiteTexture(), DX, DY, 2, 2);
                    DY += 2; break;
                }
            }
        }
        batch.setColor(Color.WHITE);
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        if (inactive || hidden)
            return;
        // Fog of war (MOD_SCOPE.md #3): on the overworld, a "known" tile only means you remember
        // the terrain - it doesn't mean you can see what's moving around on it right now. Monsters
        // only render within the live vision radius. Town/dungeon (MapStage) enemies are unaffected
        // - fog only applies to the overworld, and their coordinates aren't overworld tile
        // coordinates in the first place.
        if (!MapStage.getInstance().isInMap()) {
            World world = Current.world();
            int tileSize = world.getTileSize();
            int tileX = (int) (getX() / tileSize);
            int tileY = (int) (getY() / tileSize);
            // isCurrentlyVisible() also covers persistently-revealed owned territory (World.java's
            // isPersistentlyRevealed()), which paints ownership without ever marking explored[][] -
            // so a tile can pass isCurrentlyVisible() while the terrain under it still renders as
            // unexplored black. Require both, or a monster floats fully lit over solid black ground.
            if (!world.isExploredWorld(tileX, tileY) || !world.isCurrentlyVisible(tileX, tileY))
                return;
        }
        super.draw(batch, parentAlpha);
        if(Current.player().hasColorView() && !data.colors.isEmpty() && !disguisedAsLoot() && !WARDEN_NAME.equals(nameOverride)) {
            drawColorHints(batch);
        }
        if(dialog != null && dialog.canShow()){ //Draw a talk icon on top.
            Texture T = Current.world().getGlobalTexture();
            TextureRegion TR = new TextureRegion(T, 0, 0, 16, 16);
            batch.draw(TR, getX(), getY() + 16, 16, 16);
        }
        if(effect != null && !disguisedAsLoot()){ //Draw a crown icon on top. (Round 451: not on a Mimic - the effect stays.)
            Texture T = Current.world().getGlobalTexture();
            TextureRegion TR = new TextureRegion(T, 16, 0, 16, 16);
            batch.draw(TR, getX(), getY() + 16, 16*getScaleX(), 16*getScaleY());
        }
        drawDungeonEffectPip(batch);
        // Round 719: its info plate while Alt is held (TfrPlates) - over the head, the crown and the talk icon. Not on a
        // Mimic (it would give the chest away) nor The Warden.
        if (wrathHunter) { // round 814: the Wrath's own plate, Alt or not (WrathHunt), instead of the info plate
            float[] art = forge.adventure.util.TfrPlates.artBox(this);
            forge.adventure.util.WrathHunt.queuePlate(this, wrathPlate, art[0], art[1] + 1f);
        } else if (forge.adventure.util.TfrPlates.shown() && !disguisedAsLoot() && !WARDEN_NAME.equals(nameOverride)) {
            // centered on the visible art and a pixel above its top (TfrPlates.artBox), not on the actor's box
            float[] art = forge.adventure.util.TfrPlates.artBox(this);
            float top = art[1];
            if (effect != null || (dialog != null && dialog.canShow()))
                top = Math.max(top, getY() + 16 + 16 * getScaleY());
            forge.adventure.util.TfrPlates.queue(this, infoPlate, art[0], top + 1f);
        }
    }

    /** Round 719: this enemy's info plate (TfrPlates). */
    private final forge.adventure.util.TfrPlates.Plate infoPlate = new forge.adventure.util.TfrPlates.Plate();
    /** Round 814: the Wrath hunter's plate. */
    private final forge.adventure.util.TfrPlates.WrathPlate wrathPlate = new forge.adventure.util.TfrPlates.WrathPlate();

    /**
     * A small cyan pip on every enemy in a map that carries a DUNGEON effect.
     * <p>
     * Round 200, user: "Why did this guy not get a crown, he seems special. Started with an
     * additional card in play." He was not - the CAVE was. A dungeon effect ("Strange magical
     * energies flow within this place...") buffs every opponent in the map and is announced once on
     * entry, after which nothing on screen says it is still in force.
     * <p>
     * Deliberately NOT the crown. The crown means "this one enemy is special"; if a map-wide buff
     * used it, every enemy in the cave would wear one and the signal would be worth nothing - which
     * is exactly the reading that prompted the question. A separate, smaller mark says "everything
     * here is buffed" without competing.
     * <p>
     * Drawn from the white texture rather than an icon because ui/sprite_markers.png is exactly two
     * 16px cells wide (talk, crown) with no spare slot, and inventing art for this is not worth a
     * new asset. Cyan matches the entry dialog's own heading colour. Placed on the RIGHT edge, clear
     * of the crown/talk icon above and the colour hints on the left.
     */
    private void drawDungeonEffectPip(Batch batch) {
        if (!MapStage.getInstance().isInMap() || !MapStage.getInstance().hasDungeonEffect() || disguisedAsLoot())
            return;
        batch.setColor(Color.CYAN);
        batch.draw(Forge.getAssets().getWhiteTexture(), getX() + getWidth(), getY() + getHeight() - 3f, 3, 3);
        batch.setColor(Color.WHITE);   // same reset drawColorHints() does - a leaked tint stains everything after
    }

    public float speed() {
        return Float.max(data.speed + speedModifier, 0) * fogSpeedFactor();
    }

    // Round 338 (user spec 2026-09-25): an enemy standing in the dark - its tile out of view on the world map with fog
    // on - moves fogDarkEnemySpeed x as fast; one inside the light (the player's own torch-light included) moves at its
    // own speed. Only on the world map: inside a place the tiles are the map's, not the world's.
    private float fogSpeedFactor() {
        if (!(getStage() instanceof forge.adventure.stage.WorldStage))
            return 1f;
        World world = Current.world();
        if (world == null || !world.isFogOfWarEnabled())
            return 1f;
        TuningData tuning = Config.instance().getTuningData();
        if (tuning == null || tuning.fogDarkEnemySpeed <= 0f)
            return 1f;
        int tileSize = world.getTileSize();
        int tx = (int) ((getX() + getWidth() / 2f) / tileSize);
        int ty = (int) ((getY() + getHeight() / 2f) / tileSize);
        return world.isCurrentlyVisible(tx, ty) ? 1f : tuning.fogDarkEnemySpeed;
    }

    public float getLifetime() {
        //default and minimum value for time to remain on overworld map
        float lifetime = 20f;
        float base = Math.max(data.lifetime, lifetime);
        // Round 239 (user: "double or possibly triple how long a legend is active before it fades out"). A
        // sighting is only worth announcing if the player can still get there: the legends of the frontier
        // pool stay legendLifetimeFactor times as long as an ordinary roamer.
        if (forge.adventure.util.RoamingChampions.isLegend(data)) { // round 311: the roaming champions too
            float factor = Config.instance().getTuningData().legendLifetimeFactor;
            if (factor > 1f)
                return base * factor;
        }
        return base;
    }

    //Pathfinding integration below this line

    public void setNavPath(ProgressableGraphPath<NavigationVertex> navPath) {
        this.navPath = navPath;
    }

    public ProgressableGraphPath<NavigationVertex> getNavPath() {
        return navPath;
    }

    @Override
    public float getZeroLinearSpeedThreshold() {
        return 0;
    }

    @Override
    public void setZeroLinearSpeedThreshold(float value) {

    }

    @Override
    public float getMaxLinearSpeed() {
        return 500;
    }

    @Override
    public void setMaxLinearSpeed(float maxLinearSpeed) {

    }

    @Override
    public float getMaxLinearAcceleration() {
        return 5000;
    }

    @Override
    public void setMaxLinearAcceleration(float maxLinearAcceleration) {

    }

    @Override
    public float getMaxAngularSpeed() {
        return 0;
    }

    @Override
    public void setMaxAngularSpeed(float maxAngularSpeed) {

    }

    @Override
    public float getMaxAngularAcceleration() {
        return 0;
    }

    @Override
    public void setMaxAngularAcceleration(float maxAngularAcceleration) {

    }

    public void steer(Vector2 currentVector) {

    }

    public boolean isFrozen() {
        return _freeze;
    }
}
