package forge.adventure.stage;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.Input;
import com.badlogic.gdx.graphics.Color;
import com.badlogic.gdx.graphics.g2d.Animation;
import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.math.GridPoint2;
import com.badlogic.gdx.math.MathUtils;
import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.math.Vector2;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.badlogic.gdx.utils.viewport.Viewport;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.OverlayText;
import forge.adventure.character.CharacterSprite;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.*;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.scene.DuelScene;
import forge.adventure.scene.InfoTextScene;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.RewardScene;
import forge.adventure.scene.StartScene;
import forge.adventure.scene.TileMapScene;
import forge.adventure.util.*;
import forge.adventure.world.World;
import forge.adventure.world.WorldSave;
import forge.gui.FThreads;
import forge.haptic.HapticEngine;
import forge.localinstance.properties.ForgePreferences.FPref;
import forge.screens.TransitionScreen;
import forge.sound.SoundEffectType;
import forge.sound.SoundSystem;
import forge.util.MyRandom;
import forge.util.ScreenUtil;
import org.apache.commons.lang3.tuple.Pair;

import java.util.*;


/**
 * Stage for the over world. Will handle monster spawns
 */
public class WorldStage extends GameStage implements SaveFileContent {
    private static WorldStage instance = null;
    protected EnemySprite currentMob;
    /** Round 145: true while the duel in flight is a roaming guard's, not the player's. */
    private boolean currentMobIsGuardDuel = false;
    // Capitol defense (MOD_SCOPE.md #7 forced duel, 2026-08-10): true while currentMob is the
    // one-shot mage duel triggered by TerritoryControl.checkPendingCapitolDefense() - losing it
    // ends the run (triggerCapitolDefeat()) instead of the ordinary life/gold-penalty loss path.
    private boolean currentMobIsCapitolDefense = false;
    // Town assault (MOD_SCOPE #87, 2026-09-03): set by startTownAssault(), read once by setWinner()
    // for the [TFR-TownAssault] outcome line. Consequences beyond the ordinary duel win/loss
    // (capture, tiers) are deliberately not built yet - user: "for now, just choose a random enemy".
    private boolean currentMobIsTownAssault = false;

    /** Round 390: the duel being set up is a town / Ring City / capital assault or the Capitol defense - the fights
     *  that keep their own start-of-duel rules (DuelScene: no Archmage start cards). */
    public boolean isTownOrCapitolFight() {
        return currentMobIsTownAssault || currentMobIsCapitolDefense;
    }
    /** Round 493: a treasure guardian's duel in progress - Ascendance pays it as one (read before setWinner clears it). */
    public boolean isTreasureGuardianFight() {
        return currentMobTreasureRegion >= 0;
    }

    /** Round 493: mark a place entered; the first time ever pays Ascendance's first-visit Power. */
    private void visitPoi(PointOfInterest poi) {
        forge.adventure.pointofintrest.PointOfInterestChanges changes = WorldSave.getCurrentSave().getPointOfInterestChanges(poi.getID());
        boolean first = !changes.isVisited();
        changes.visit();
        if (first)
            forge.adventure.util.Ascendance.onFirstVisit(poi);
    }
    private String townAssaultTownName = null;
    private PointOfInterest townAssaultPoi = null;
    // Round 105 (user request 2026-09-04): full-screen back-splash behind the win/lose dialog - the user's
    // Victory.jpg / Lose_Image.jpg shipped as ui/victory_splash.jpg + ui/defeat_splash.jpg (1344x768).
    private com.badlogic.gdx.scenes.scene2d.ui.Image endSplash;
    private String pendingVictoryMessage;
    // Round 209: the loss path's equivalent. See triggerGameLost().
    private String pendingDefeatMessage;
    // Round 210: the one-away-from-losing warning, deferred the same way. See showStarTownWarning().
    private String pendingStarWarningMessage;
    private void showEndSplash(String file) {
        hideEndSplash();
        try {
            if (dialogStage == null)
                setDialogStage(GameHUD.getInstance());
            com.badlogic.gdx.graphics.Texture tex = Forge.getAssets().getTexture(Config.instance().getFile(file));
            if (tex == null)
                return;
            endSplash = new com.badlogic.gdx.scenes.scene2d.ui.Image(new com.badlogic.gdx.scenes.scene2d.utils.TextureRegionDrawable(
                    new com.badlogic.gdx.graphics.g2d.TextureRegion(tex)));
            endSplash.setScaling(com.badlogic.gdx.utils.Scaling.fill);
            // Round 209: decoration only - never let it take a click. A full-screen Image defaults to
            // Touchable.enabled, so this one covered the entire dialog stage AND was eligible to
            // swallow the press meant for the "Return to Main Menu" button underneath the cursor.
            endSplash.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
            endSplash.setSize(dialogStage.getWidth(), dialogStage.getHeight());
            endSplash.setPosition(0, 0);
            dialogStage.addActor(endSplash); // the dialog is shown afterwards, so it lands on top
        } catch (Exception e) {
            System.err.println("[TFR-Splash] could not show " + file + ": " + e);
        }
    }
    private void hideEndSplash() {
        if (endSplash != null) {
            endSplash.remove();
            endSplash = null;
        }
    }
    private String townAssaultColor = null;
    protected Random rand = MyRandom.getRandom();
    WorldBackground background;
    private float spawnDelay = 0;
    private static final float spawnInterval = 4;//todo config
    // Base per-spawn-roll chance of a nearby foreign color's biome overriding this roll (before
    // ColorReputation.getSpawnIntrusionMultiplier() scales it by relationship) - user request
    // 2026-08-10, MOD_SCOPE.md #7 follow-up.
    private static final float SPAWN_INTRUSION_BASE_CHANCE = 0.25f;
    // Colorless/Wasteland mix-in for player territory (user request 2026-08-14): player.json's own
    // roster is a fraction of the size of any color biome's (72 vs 440+, MOD_SCOPE.md #19's own
    // "player territory feels dead" gap only partially closed), so a small, unconditional chance
    // pulls from the Wasteland roster instead - deliberately independent of the foreign-color
    // intrusion mechanism above (no proximity/reputation gating, no diplomatic meaning, just more
    // spawn variety on the player's own land) and much smaller than that mechanism's 25% base, per
    // the user's own framing. Tune here if it feels off in either direction.
    private static final float PLAYER_COLORLESS_MIX_CHANCE = 0.08f;
    private PointOfInterestMapSprite collidingPoint;
    protected ArrayList<Pair<Float, EnemySprite>> enemies = new ArrayList<>();
    private final static Float dieTimer = 20f;//todo config
    private static final float TERRITORY_ARRIVAL_EPSILON = 8f; // MOD_SCOPE.md #7
    private Float globalTimer = 0f;
    private transient boolean enterSpawnPOI = false;
    private boolean showGlobalEffectDialog = false;
    private EffectData shownBiomeEffect; //Last biome effect shown, so walking back and forth does not repeat it.
    private EffectData nextBiomeEffect;
    private float nextBiomeEffectTimer = 0;
    private static final float biomeEffectDelay = 1.5f; //Seconds of walking inside a biome before its effect is shown.

    NavArrowActor navArrow;
    final Rectangle tempBoundingRect = new Rectangle();
    final Vector2 enemyMoveVector = new Vector2();
    final Vector2 chaseStepVector = new Vector2(); // round 705: ChasePath's step this frame
    boolean collided = false;
    // "Wait" toggle (see GameHUD's wait checkbox): lets time advance while the player stands
    // still, same idea as resting. Cleared automatically the moment the player moves again.
    private boolean waitingForTime = false;
    /** Round 626: days the console's "days skip" still owes - one a frame, through the normal day tick (testing). */
    public static int debugSkipDays;
    // Debug "100x Speed" toggle (see GameHUD's speed checkbox) - fast-forwards the day/night
    // clock for testing. Multiplies only the delta passed to advanceTime(), nothing else runs
    // faster (spawns, movement, etc. are unaffected). Was raised from 50x to speed up Territory
    // Control playtesting (MOD_SCOPE.md #7); moved to the new tuning.json 2026-08-14 (user
    // request) and its default put back to 50 there - see TuningData.java. HUD checkbox label
    // renamed the same round from "100x Speed" to "Speed-Up" (en-US.properties lblFastTimeToggle)
    // since the actual multiplier is no longer a fixed, nameable number.
    private boolean fastTimeEnabled = false;
    private static float fastTimeMultiplier() {
        return Config.instance().getTuningData().speedUpMultiplier;
    }
    private final Vector2 navDirectionVec = new Vector2();
    // Round 290: upstream's 09.22 cachedSave* lists are deliberately NOT here. They belonged to its save(),
    // which this plane does not use - ours also writes the territory-mage fields (territoryColors,
    // lastDuelDays, territoryTargetIds) that upstream's version drops. Round 289 took the five fields
    // anyway and nothing read them; do not re-add them on the next merge.
    private final Vector2 biomePosition = new Vector2();

    public WorldStage() {
        super();
        background = new WorldBackground(this);
        addActor(background);
        background.setZIndex(0);
        navArrow = new NavArrowActor();
        addActor(navArrow);
        navArrow.toFront();
    }

    public static WorldStage getInstance() {
        return instance == null ? instance = new WorldStage() : instance;
    }

    public boolean isWaitingForTime() {
        return waitingForTime;
    }

    public void setWaitingForTime(boolean waitingForTime) {
        this.waitingForTime = waitingForTime;
    }

    public boolean isFastTimeEnabled() {
        return fastTimeEnabled;
    }

    // Territory Control (MOD_SCOPE.md #7): the capture mages currently in flight, for map marker
    // overlays. GameHUD's corner minimap reads the protected `enemies` list directly (same
    // package); MapViewScene's zoomed map view lives in the scene package and can't, so this
    // exposes the same territory-mage subset behind a public accessor instead of widening the
    // whole list's visibility.
    public List<EnemySprite> getTerritoryMages() {
        List<EnemySprite> mages = new ArrayList<>();
        for (Pair<Float, EnemySprite> pair : enemies)
            if (pair.getValue().territoryTarget != null)
                mages.add(pair.getValue());
        return mages;
    }

    // Real sparkle animation for resource pickups (Gold: user request 2026-08-09, confirmed
    // against templeofchandra.tmx's stock "Gold" reward object; extended to all 5 types
    // 2026-08-13 with the user's own custom resource_drop.png sheet, replacing the alpha-twinkle
    // fallback below entirely for these types): real frame-by-frame art from each type's own
    // atlas's 4 "Idle" regions via a plain Animation, not a coded fade. Cached per type since
    // Config's own atlas cache isn't guaranteed to exist yet at class-init time; ResourceSpawns.
    // TYPE_* constants index this map directly.
    private static final java.util.Map<Integer, Animation<TextureRegion>> sparkleAnimations = new java.util.HashMap<>();

    private static final java.util.Map<Integer, String> SPARKLE_ATLASES = new java.util.HashMap<>();
    static {
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_GOLD, Paths.GOLD_ATLAS);
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_SHARDS, Paths.SHARDS_ATLAS);
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_WOOD, Paths.WOOD_ATLAS);
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_STONE, Paths.STONE_ATLAS);
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_MYSTERY, Paths.MYSTERY_ATLAS);
        SPARKLE_ATLASES.put(ResourceSpawns.TYPE_CHEST, Paths.CHEST_ATLAS);
    }

    // Defensive, not expected in practice: every type above has a real atlas now, so this only
    // ever returns null if an atlas file is somehow missing/unreadable - ResourceSpawnActor
    // falls back to the alpha-twinkle in that case rather than drawing nothing.
    private static Animation<TextureRegion> getSparkleAnimation(int type) {
        if (sparkleAnimations.containsKey(type))
            return sparkleAnimations.get(type);
        Animation<TextureRegion> animation = null;
        String atlasPath = SPARKLE_ATLASES.get(type);
        if (atlasPath != null) {
            com.badlogic.gdx.utils.Array<com.badlogic.gdx.graphics.g2d.TextureAtlas.AtlasRegion> frames =
                    Config.instance().getAtlas(atlasPath).findRegions("Idle");
            if (frames != null && frames.size > 0)
                animation = new Animation<>(0.15f, frames, Animation.PlayMode.LOOP);
        }
        sparkleAnimations.put(type, animation);
        return animation;
    }

    // Random resource spawns (see ResourceSpawns): one lightweight actor per active pickup,
    // rendered inside foregroundSprites so it y-sorts with everything else on the map.
    private static class ResourceSpawnActor extends Actor {
        private final Sprite sprite;
        private final Animation<TextureRegion> sparkleAnimation; // null only if a type's atlas failed to load (see getSparkleAnimation())
        // Per-actor random phase so pickups don't all twinkle in lockstep.
        private final float twinklePhase = MathUtils.random(MathUtils.PI2);
        private float twinkleTime;
        private final String label; // round 376: for the [TFR-PickupFog] line
        private boolean shown;      // round 376: logged when it flips
        // Round 1110: the first visibility check only records the state. shown starts false, and
        // refreshResourceSpawnActors() rebuilds every actor whenever the spawn list changes, so logging
        // the first check printed "shown" for every lit pickup on each rebuild (57% of one 1.31 log).
        private boolean fogChecked;
        ResourceSpawnActor(Sprite sprite, Animation<TextureRegion> sparkleAnimation, String label) {
            this.sprite = sprite;
            this.sparkleAnimation = sparkleAnimation;
            this.label = label;
        }
        @Override
        public void act(float delta) {
            super.act(delta);
            twinkleTime += delta;
        }
        @Override
        public void draw(Batch batch, float parentAlpha) {
            // Fog of war (MOD_SCOPE.md #3): pickups are static ground objects, not something that
            // moves - gate on isExploredWorld like MapSprite's POI icons (visible once known/dimmed),
            // not the narrower live-vision-only rule EnemySprite uses. Previously ungated entirely,
            // so pickups rendered fully lit even on solid-black unexplored tiles. Tile coords come
            // from world.getTileSize() like every other fog gate - the first version divided by the
            // actor's own size, which only worked because setSize() happens to use tileSize today.
            // Round 376 (the user: "spawned resources on the Overworld are visible in FoW state 2"): only where the
            // player sees right now - their own light, their land and towns, a bonfire, a flash - as enemies already
            // are (EnemySprite.draw). Pickups come and go daily on ground the player only remembers, so the dimmed
            // tier gave away new ones there. Not isLitTile(): its zone 3 counts owned ground never explored, which
            // still draws black.
            World world = Current.world();
            int tileSize = world.getTileSize();
            if (tileSize > 0) {
                int tx = (int) (getX() / tileSize);
                int ty = (int) (getY() / tileSize);
                boolean visible = world.isExploredWorld(tx, ty) && world.isCurrentlyVisible(tx, ty);
                if (!fogChecked) {
                    fogChecked = true;
                    shown = visible;
                } else if (visible != shown) {
                    shown = visible;
                    System.out.println("[TFR-PickupFog] " + label + " at (" + tx + "," + ty + ") " + (visible ? "shown" : "hidden")
                            + " (zone " + world.fogZone(tx, ty) + ")");
                }
                if (!visible)
                    return;
            }
            if (sparkleAnimation != null) {
                // Real drawn animation, no alpha trickery needed - matches templeofchandra.tmx's
                // Gold pickup exactly (same atlas/frames/timing).
                batch.draw(sparkleAnimation.getKeyFrame(twinkleTime, true), getX(), getY(), getWidth(), getHeight());
                return;
            }
            // Gentle alpha twinkle to catch the eye on the overworld - the shared, cached Sprite
            // (Config.getAtlasSprite) is never mutated; only the batch's transient draw color is,
            // and it's restored immediately after so other actors sharing that Sprite are unaffected.
            float alpha = parentAlpha * (0.55f + 0.45f * MathUtils.sin(twinkleTime * 3f + twinklePhase));
            // batch.getColor() returns the batch's *internal* Color by reference, not a copy -
            // snapshot the primitive components before calling setColor, or "restoring" below
            // would just be re-applying the already-mutated object to itself.
            Color prevRef = batch.getColor();
            float pr = prevRef.r, pg = prevRef.g, pb = prevRef.b, pa = prevRef.a;
            batch.setColor(pr, pg, pb, alpha);
            batch.draw(sprite, getX(), getY(), getWidth(), getHeight());
            batch.setColor(pr, pg, pb, pa);
        }
    }

    // Round 336: the Bonfire item's fires. One actor per fire still burning, rebuilt from the world's list whenever it
    // changes (World.getBonfireStamp). Drawn with the campfire icon, dimmer as the fire's light shrinks day by day.
    private static class BonfireActor extends Actor {
        private final Sprite sprite;
        private final int[] fire;
        private float time = MathUtils.random(10f);

        BonfireActor(Sprite sprite, int[] fire) {
            this.sprite = sprite;
            this.fire = fire;
        }

        @Override
        public void act(float delta) {
            super.act(delta);
            time += delta;
        }

        @Override
        public void draw(Batch batch, float parentAlpha) {
            World world = Current.world();
            int radius = world.bonfireRadius(fire);
            if (radius <= 0)
                return;
            float strength = radius / (float) World.BONFIRE_RADIUS;
            // Round 349 (the user: "is there a way to speed up the animation on it?"): the fire's only motion was an 8%
            // brightness wave at under 2 Hz. Now two faster waves beat against each other - an uneven flicker - and the
            // flame leaps, the sprite stretching up to 7% taller from its base on a rhythm of its own.
            float flicker = 0.84f + 0.10f * MathUtils.sin(time * 19f) + 0.06f * MathUtils.sin(time * 31f + 1.3f);
            float leap = 1f + 0.07f * Math.max(0f, 0.6f * MathUtils.sin(time * 23f) + 0.4f * MathUtils.sin(time * 37f + 0.7f));
            float alpha = parentAlpha * (0.3f + 0.7f * strength) * flicker;
            Color prev = batch.getColor();
            float pr = prev.r, pg = prev.g, pb = prev.b, pa = prev.a;
            batch.setColor(pr, pg, pb, alpha);
            batch.draw(sprite, getX(), getY(), getWidth(), getHeight() * leap);
            batch.setColor(pr, pg, pb, pa);
        }
    }

    private final List<Actor> bonfireActors = new ArrayList<>();
    private int bonfireActorsStamp = -1;

    private void syncBonfireActors(World world) {
        if (world.getBonfireStamp() != bonfireActorsStamp)
            refreshBonfireActors(world);
    }

    private void refreshBonfireActors(World world) {
        for (Actor actor : bonfireActors)
            foregroundSprites.removeActor(actor);
        bonfireActors.clear();
        bonfireActorsStamp = world.getBonfireStamp();
        Sprite sprite = Config.instance().getItemSprite("Bonfire");
        if (sprite == null) {
            System.out.println("[TFR-Bonfire] no Bonfire region in the items atlas - fires are not drawn");
            return;
        }
        int tileSize = world.getTileSize();
        for (int[] fire : world.getBonfires()) {
            if (world.bonfireRadius(fire) <= 0)
                continue;
            BonfireActor actor = new BonfireActor(sprite, fire);
            actor.setSize(tileSize, tileSize);
            actor.setPosition(fire[0] * tileSize, fire[1] * tileSize);
            foregroundSprites.addActor(actor);
            bonfireActors.add(actor);
        }
    }

    public int playerTileX() {
        return (int) ((player.getX() + player.getWidth() / 2f) / Current.world().getTileSize());
    }

    public int playerTileY() {
        return (int) (player.getY() / Current.world().getTileSize());
    }

    /** Round 336: builds a fire on the player's tile - the fog lifts BONFIRE_RADIUS tiles around it at once. */
    public int[] placeBonfire() {
        World world = Current.world();
        int tx = playerTileX(), ty = playerTileY();
        int[] fire = world.addBonfire(tx, ty);
        world.revealArea(tx, ty, World.BONFIRE_RADIUS, null);
        rebakeArea(tx, ty, World.BONFIRE_RADIUS + 1);
        refreshBonfireActors(world);
        return fire;
    }

    /** Re-bakes every background tile within `radius` tiles of a tile - a fog lift that came or went (round 336). */
    public void rebakeArea(int centerTileX, int centerTileY, int radius) {
        if (background == null)
            return;
        for (int tx = centerTileX - radius; tx <= centerTileX + radius; tx++)
            for (int ty = centerTileY - radius; ty <= centerTileY + radius; ty++)
                background.onTileRevealed(tx, ty);
    }

    /** Round 336: the day tick - every fire's light shrinks by a tile, a burnt-out fire goes. */
    private void tickBonfires(World world, int day) {
        if (world.getBonfires().isEmpty())
            return;
        StringBuilder burning = new StringBuilder();
        for (int[] fire : world.getBonfires()) {
            rebakeArea(fire[0], fire[1], World.BONFIRE_RADIUS + 1);
            int r = world.bonfireRadius(fire);
            if (r > 0)
                burning.append(burning.length() == 0 ? "" : ", ").append("(").append(fire[0]).append(",")
                        .append(fire[1]).append(") r=").append(r);
        }
        for (int[] dead : world.removeDeadBonfires())
            System.out.println("[TFR-Bonfire] day " + day + ": the fire at (" + dead[0] + "," + dead[1]
                    + ") built on day " + dead[2] + " has burnt out");
        refreshBonfireActors(world);
        if (burning.length() > 0)
            System.out.println("[TFR-Bonfire] day " + day + ": burning " + burning);
    }

    /** Round 336: a spent Bonfire kit offers its rebuild - `repairShards` for a fresh set of fires. */
    public void showBonfireRepairDialog(forge.adventure.data.ItemData kit) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        final int cost = kit.repairShards;
        TypingLabel label = Controls.newTypingLabel("The bonfire kit is spent - every fire it held has been built. Rebuild it for "
                + cost + " [+Shards]? You have " + Current.player().getShards() + " [+Shards]."); // round 934 (P3-56)
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        dialog.getButtonTable().add(TfrButtonIcons.decorate("the bonfire kit", Controls.newTextButton("Rebuild", () -> { // TFR round 1007: the button icon
            hideDialog();
            if (Current.player().getShards() < cost) {
                GameHUD.getInstance().addNotification("[BLACK]Not enough shards to rebuild the bonfire kit (" + cost + " [WHITE][+Shards][BLACK]).", true); // round 367: the icon in its own colors
                return;
            }
            Current.player().addShards(-cost);
            Current.player().repairItem(kit);
            GameHUD.getInstance().addNotification("The bonfire kit is rebuilt - " + kit.uses + " fires again.", true);
            System.out.println("[TFR-Bonfire] kit rebuilt for " + cost + " shards");
        }), "Rebuild")).width(120f);
        dialog.getButtonTable().add(Controls.newTextButton("Not now", this::hideDialog)).width(120f).row();
        dialog.setKeepWithinStage(true);
        showDialog();
        dialog.toFront();
    }

    // Round 340: the Yin-Yang rune's other half on the ground - one actor while an anchor is set (World.getYinYangStamp).
    private Actor yinYangActor;
    private int yinYangActorStamp = -1;

    private void syncYinYangActor(World world) {
        if (world.getYinYangStamp() == yinYangActorStamp)
            return;
        yinYangActorStamp = world.getYinYangStamp();
        // Round 349: the rune's ability button shows only its dark half while the light half is out (ItemData.
        // displayIconName) - rebuild the buttons whenever the half goes down or comes back, a frame later, since the
        // change can come from one of those very buttons.
        Gdx.app.postRunnable(() -> GameHUD.getInstance().updateAbility());
        if (yinYangActor != null) {
            foregroundSprites.removeActor(yinYangActor);
            yinYangActor = null;
        }
        int[] anchor = world.getYinYangAnchor();
        Sprite sprite = anchor == null ? null : Config.instance().getItemSprite("YinYangHalf");
        if (sprite == null) {
            if (anchor != null)
                System.out.println("[TFR-YinYang] no YinYangHalf region in the items atlas - the half is not drawn");
            return;
        }
        System.out.println("[TFR-YinYang] half drawn at (" + anchor[0] + "," + anchor[1] + "), region " + sprite.getRegionWidth()
                + "x" + sprite.getRegionHeight());
        int tileSize = world.getTileSize();
        yinYangActor = new Actor() {
            @Override
            public void draw(Batch batch, float parentAlpha) {
                World w = Current.world();
                if (!w.isExploredWorld((int) (getX() / w.getTileSize()), (int) (getY() / w.getTileSize())))
                    return;
                // Round 349: the half on the ground is the rune's WHITE half, cut along its swirl - on snow it would all
                // but vanish, so a dark outline goes round it first: the sprite four times, tinted black, one art pixel out.
                float px = getWidth() / sprite.getRegionWidth();
                Color prev = batch.getColor();
                float pr = prev.r, pg = prev.g, pb = prev.b, pa = prev.a;
                batch.setColor(0.08f, 0.08f, 0.1f, pa * parentAlpha);
                batch.draw(sprite, getX() - px, getY(), getWidth(), getHeight());
                batch.draw(sprite, getX() + px, getY(), getWidth(), getHeight());
                batch.draw(sprite, getX(), getY() - px, getWidth(), getHeight());
                batch.draw(sprite, getX(), getY() + px, getWidth(), getHeight());
                batch.setColor(pr, pg, pb, pa);
                batch.draw(sprite, getX(), getY(), getWidth(), getHeight());
            }
        };
        yinYangActor.setSize(tileSize, tileSize);
        yinYangActor.setPosition(anchor[0] * tileSize, anchor[1] * tileSize);
        foregroundSprites.addActor(yinYangActor);
    }

    /** Round 340: the Yin-Yang rune's first use - the light half goes down on the player's tile (round 349: the white
     *  half, cut along the swirl; the player keeps the dark one). */
    public int[] setYinYangHalf() {
        int[] tile = {playerTileX(), playerTileY()};
        Current.world().setYinYangAnchor(tile);
        syncYinYangActor(Current.world());
        return tile;
    }

    /** The second use - the player lands at (or beside) the half and takes it up again. Null when nothing is walkable there. */
    public int[] returnToYinYangHalf() {
        World world = Current.world();
        int[] landing = world.yinYangLanding();
        if (landing == null)
            return null;
        int ts = world.getTileSize();
        setPosition(new Vector2(landing[0] * ts, landing[1] * ts));
        world.setYinYangAnchor(null);
        syncYinYangActor(world);
        return landing;
    }

    // Round 478: the treasure hunts (util/TreasureHunt) - each region's obelisk, and an X on every whole map's treasure.
    // Rebuilt whenever World.getTreasureStamp moves; a guardian duel remembers its region for setWinner().
    private int currentMobTreasureRegion = -1;
    private final List<Actor> treasureActors = new ArrayList<>();
    private int treasureActorsStamp = -1;

    private void syncTreasureActors(World world) {
        if (world.getTreasureStamp() == treasureActorsStamp)
            return;
        treasureActorsStamp = world.getTreasureStamp();
        for (Actor actor : treasureActors)
            foregroundSprites.removeActor(actor);
        treasureActors.clear();
        if (!forge.adventure.util.TreasureHunt.isEnabled())
            return;
        int tileSize = world.getTileSize();
        for (int[] h : world.getTreasureHunts()) {
            if (h[forge.adventure.util.TreasureHunt.H_OBACTIVE] == 0 || h[forge.adventure.util.TreasureHunt.H_FOUND] != 0
                    || h[forge.adventure.util.TreasureHunt.H_FRAGS] >= forge.adventure.util.TreasureHunt.FRAGMENTS)
                continue;
            String region = forge.adventure.util.TreasureHunt.OBELISK_REGIONS[h[forge.adventure.util.TreasureHunt.H_REGION]];
            Sprite sprite = Config.instance().getAtlasSprite(forge.adventure.util.TreasureHunt.OBELISK_ATLAS, region);
            if (sprite == null) {
                System.out.println("[TFR-Treasure] no " + region + " region in " + forge.adventure.util.TreasureHunt.OBELISK_ATLAS);
                continue;
            }
            // Like the resource pickups (round 376): seen only where the player sees right now - an obelisk moves on weekly.
            Actor obelisk = new Actor() {
                @Override
                public void draw(Batch batch, float parentAlpha) {
                    World w = Current.world();
                    int tx = (int) (getX() / w.getTileSize()), ty = (int) (getY() / w.getTileSize());
                    if (!w.isExploredWorld(tx, ty) || !w.isCurrentlyVisible(tx, ty))
                        return;
                    batch.draw(sprite, getX(), getY(), getWidth(), getHeight());
                }
            };
            obelisk.setSize(tileSize, tileSize * 2f);
            obelisk.setPosition(h[forge.adventure.util.TreasureHunt.H_OBX] * tileSize, h[forge.adventure.util.TreasureHunt.H_OBY] * tileSize);
            foregroundSprites.addActor(obelisk);
            treasureActors.add(obelisk);
        }
        for (int[] hole : world.getTreasureHoles()) {
            String region = forge.adventure.util.TreasureHunt.HOLE_REGIONS[Math.min(5, Math.max(0, hole[3]))];
            Sprite holeSprite = Config.instance().getAtlasSprite(forge.adventure.util.TreasureHunt.OBELISK_ATLAS, region);
            if (holeSprite == null)
                continue;
            // A hole in the ground: seen wherever the player has explored, like a place's icon.
            Actor actor = new Actor() {
                @Override
                public void draw(Batch batch, float parentAlpha) {
                    World w = Current.world();
                    if (!w.isExploredWorld((int) (getX() / w.getTileSize()), (int) ((getY() + 1) / w.getTileSize())))
                        return;
                    batch.draw(holeSprite, getX(), getY(), getWidth(), getHeight());
                }
            };
            float width = tileSize * 1.5f;
            float height = width * holeSprite.getRegionHeight() / holeSprite.getRegionWidth();
            actor.setSize(width, height);
            actor.setPosition(hole[0] * tileSize + tileSize / 2f - width / 2f, hole[1] * tileSize);
            foregroundSprites.addActor(actor);
            treasureActors.add(actor);
            actor.toBack(); // under the player and everything else standing there
        }
        Sprite mark = Config.instance().getItemSprite("Exit"); // the red X of the items sheet
        if (mark == null)
            return;
        for (int[] x : forge.adventure.util.TreasureHunt.xMarks(world)) {
            // A map mark, not a thing on the ground - drawn whatever the fog, with a slow pulse to catch the eye.
            Actor actor = new Actor() {
                private float time;

                @Override
                public void act(float delta) {
                    super.act(delta);
                    time += delta;
                }

                @Override
                public void draw(Batch batch, float parentAlpha) {
                    float alpha = parentAlpha * (0.75f + 0.25f * MathUtils.sin(time * 3f));
                    Color prev = batch.getColor();
                    float pr = prev.r, pg = prev.g, pb = prev.b, pa = prev.a;
                    batch.setColor(pr, pg, pb, alpha);
                    batch.draw(mark, getX(), getY(), getWidth(), getHeight());
                    batch.setColor(pr, pg, pb, pa);
                }
            };
            actor.setSize(tileSize, tileSize);
            actor.setPosition(x[0] * tileSize, x[1] * tileSize);
            foregroundSprites.addActor(actor);
            treasureActors.add(actor);
        }
    }

    private final List<Actor> resourceSpawnActors = new ArrayList<>();

    // Clear-and-rebuild sync from World's persisted spawn list (<= ResourceSpawns.MAX_SPAWNS
    // entries, so this is cheap) - called by ResourceSpawns.tick() only when the list actually
    // changed (pickup, expiry, reseed, load), not per frame.
    public void refreshResourceSpawnActors() {
        for (Actor actor : resourceSpawnActors)
            foregroundSprites.removeActor(actor);
        resourceSpawnActors.clear();
        World world = WorldSave.getCurrentSave().getWorld();
        int tileSize = world.getTileSize();
        for (int[] spawn : world.getResourceSpawns()) {
            Sprite sprite = ResourceSpawns.spriteFor(spawn[2]);
            if (sprite == null)
                continue;
            ResourceSpawnActor actor = new ResourceSpawnActor(sprite, getSparkleAnimation(spawn[2]), ResourceSpawns.typeName(spawn[2]));
            actor.setSize(tileSize, tileSize);
            actor.setPosition(spawn[0] * tileSize, spawn[1] * tileSize);
            foregroundSprites.addActor(actor);
            resourceSpawnActors.add(actor);
        }
    }

    // Bridge for World.repaintBiomeAroundTown()'s onTileRepainted callback - World lives in a
    // different package and shouldn't depend on WorldBackground directly (same reasoning as
    // revealArea's callback), but WorldStage and WorldBackground are the same package so this
    // can reach the package-private patch method directly.
    public void refreshBackgroundTile(int worldTileX, int worldTileY) {
        if (background == null)
            return;
        background.onTileRevealed(worldTileX, worldTileY);
        // Round 331: a tile's structure border (World.outlineStructures()) also lies on the four tiles beside it, where
        // the shape reaches the edge - so a repaint that changes this tile's structure redraws them too, or a stale
        // black edge would stay along the claim's boundary until its chunk is rebuilt. The fog reveals that come
        // through here too (revealArea callbacks) pay a spare redraw of four tiles each; they fire only for tiles
        // newly explored, and a tile outside the loaded chunks costs nothing (onTileRevealed evicts its chunk).
        background.onTileRevealed(worldTileX - 1, worldTileY);
        background.onTileRevealed(worldTileX + 1, worldTileY);
        background.onTileRevealed(worldTileX, worldTileY - 1);
        background.onTileRevealed(worldTileX, worldTileY + 1);
    }

    // Bridge for WorldSave's post-load sweep (see its own comment) - forces a chunk's cached
    // ground texture to rebuild from the freshly-loaded biomeMap/terrainMap, same reasoning as
    // reloadBackgroundChunkObjects below but for the separate ground-texture cache.
    public void invalidateBackgroundChunkTexture(int chunkX, int chunkY) {
        if (background != null)
            background.invalidateChunkTexture(chunkX, chunkY);
    }

    // Bridge for World.repaintBiomeAroundTown()'s onChunkNeedsReload callback - same reasoning
    // as refreshBackgroundTile above.
    public void reloadBackgroundChunkObjects(int chunkX, int chunkY) {
        if (background != null)
            background.reloadChunkObjects(chunkX, chunkY);
    }

    public void setFastTimeEnabled(boolean fastTimeEnabled) {
        this.fastTimeEnabled = fastTimeEnabled;
    }

    // Hold-Z run (user spec 2026-08-23): "Hold Z to run at 1.5x speed on the map. This should
    // also affect the time." - a held-key check (Gdx.input.isKeyPressed(), the same per-frame
    // polling API Forge.java/Console.java already use for modifier keys), not an edge-triggered
    // KeyBinding like ordinary movement input - checked live wherever it's needed rather than
    // cached, since "held" is inherently a per-frame question. Z is confirmed unbound elsewhere
    // in adventure mode. Stacks multiplicatively with every other speed source (sprint, road,
    // territory) and with Fast-Time, matching how every other modifier in this method already
    // composes - deliberately not a flat replacement for either.
    public static final float RUN_KEY_SPEED_MULTIPLIER = 1.5f;
    private static boolean isRunKeyHeld() {
        return Gdx.input.isKeyPressed(Input.Keys.Z);
    }

    @Override
    protected void onActing(float delta) {
        { // round 340: the fires and the rune's half follow the world's lists every frame, whatever else the frame does
            World synced = Current.world();
            if (synced != null) {
                syncBonfireActors(synced);
                syncYinYangActor(synced);
                syncTreasureActors(synced); // round 478
            }
        }
        // Round 356: this stage's OWN dialogs stop the world too. Upstream checked only MapStage's flag (which the HUD's
        // dialogs also set): its world map has no popups of its own, and its clock only runs while the player walks.
        // Ours has both - the Quest Failed, Ring warning, toll and barred-entry popups, and the Wait toggle - so with
        // Wait on the clock ran under a "blocking" popup. The user's log: a Quest Failed popup on day 24 stayed up
        // while they waited to day 304, towns fell under it, and the Capitol duel a Mythic mage earned on day 255 (it
        // waits for dialogs to close) never came, overwritten on day 304 by an Apprentice's.
        if (isPaused() || isDialogOnlyInput() || MapStage.getInstance().isDialogOnlyInput() || Forge.advFreezePlayerControls)
            return;
        forge.adventure.util.Ironman.tickWorldMap(currentMob == null); // round 1114: an Iron-man run's post-duel save
        forge.adventure.util.WrathHunt.keep(this); // round 814: the Wrath's sprite follows the World's state
        // Round 422: a new world's AI opening wave, the first time the world map runs (one saved flag read per frame).
        World openingWorld = WorldSave.getCurrentSave().getWorld();
        if (openingWorld != null && !openingWorld.isOpeningWaveSent())
            TerritoryControl.sendOpeningWave(openingWorld);
        // Round 1005: "The War Begins", once - the first mage at a player town, or an old save that holds one. Past the
        // pause/dialog guard above, so it never lands on another dialog, and only ever on the world map.
        forge.adventure.util.WarIntro.check(openingWorld);
        setDownOffBarrier(); // round 294
        drawNavigationArrow();
        if (player.isMoving())
            waitingForTime = false; // moving cancels an active wait
        if (player.isMoving() || waitingForTime || debugSkipDays > 0) {
            World world = WorldSave.getCurrentSave().getWorld();
            int dayBefore = world.getCurrentDay();
            float timeDelta = fastTimeEnabled ? delta * fastTimeMultiplier() : delta;
            if (isRunKeyHeld())
                timeDelta *= RUN_KEY_SPEED_MULTIPLIER;
            world.advanceTime(timeDelta);
            if (debugSkipDays > 0) { // round 626: console "days skip" - one whole day a frame, through the day tick below
                debugSkipDays--;
                world.debugNextDay();
            }
            int dayAfter = world.getCurrentDay();
            if (dayAfter != dayBefore) {
                // [TFR-DayTick] per-subsystem timing (2026-08-26, user request while chasing the
                // recurring day-end stutter: "don't hesitate to add entries to the game log that
                // you can review later") - one line per day-rollover, milliseconds per subsystem,
                // so any future "day-end lag" report can be attributed from forge.log alone
                // instead of re-root-causing from scratch. Costs two nanoTime() reads per
                // subsystem once per in-game day - negligible.
                long tickStart = System.nanoTime();
                EconomyBuildings.processDaysPassed(dayAfter - dayBefore, dayAfter);
                long tEconomy = System.nanoTime();
                TerritoryControl.processDaysPassed(dayAfter - dayBefore, dayAfter);
                long tTerritory = System.nanoTime();
                DungeonRotation.processDaysPassed(dayAfter);
                forge.adventure.util.LevelPlaces.check("day " + dayAfter); // round 668
                long tDungeons = System.nanoTime();
                QuestExpiry.processDaysPassed(dayAfter);
                forge.adventure.util.ReloadJab.onDayPassed(dayAfter); // round 735: a loss with no reload since is honest
                long tQuests = System.nanoTime();
                world.checkFogOfWarStage2(this::refreshBackgroundTile);
                tickBonfires(world, dayAfter); // round 336
                long tFog = System.nanoTime();
                // World Standings line-chart history (2026-08-15) - checked on every real day
                // advance, but recordStandingsHistoryIfNewWeek() itself no-ops unless the week
                // number actually changed, so this doesn't spam a snapshot every single day.
                java.util.Map<String, Integer> standingsCounts = TerritoryControl.getTownCounts(world);
                standingsCounts.remove("Colorless"); // chart is 5 AI colors + Player only
                world.recordStandingsHistoryIfNewWeek(standingsCounts);
                long tStandings = System.nanoTime();
                // Round 626: the History replay - what changed today (tiles and towns), recorded once a day.
                world.recordHistory(dayAfter);
                long tHistory = System.nanoTime();
                // Round 190: one batched minimap rebake for every subsystem above that dirtied it,
                // AFTER all of them so a single refresh serves the lot. See MapMarkerRefresh.
                MapMarkerRefresh.flush(world, dayAfter);
                long tickEnd = System.nanoTime();
                System.out.println("[TFR-DayTick] day " + dayAfter
                        + ": economy=" + (tEconomy - tickStart) / 1_000_000 + "ms"
                        + " territory=" + (tTerritory - tEconomy) / 1_000_000 + "ms"
                        + " dungeons=" + (tDungeons - tTerritory) / 1_000_000 + "ms"
                        + " quests=" + (tQuests - tDungeons) / 1_000_000 + "ms"
                        + " fog=" + (tFog - tQuests) / 1_000_000 + "ms"
                        + " standings=" + (tStandings - tFog) / 1_000_000 + "ms"
                        + " history=" + (tHistory - tStandings) / 1_000_000 + "ms"
                        + " minimap=" + (tickEnd - tHistory) / 1_000_000 + "ms"
                        + " total=" + (tickEnd - tickStart) / 1_000_000 + "ms");
                // Round 144 (code review 4.1): the systemic weakness in this code base is native
                // resource lifetime - libGDX Pixmap/Texture/TiledMap free only on dispose(), and
                // FOUR separate leaks (the minimap re-bake, per-tile ground sprites, every map
                // entered, every map parsed for its object list) all shipped because the JAVA heap
                // never shows them. Round 123 fixed those four; nothing was watching for the fifth.
                // One line per in-game day is enough to see a trend without touching the frame
                // budget - compare the native figure across a long session, not between two ticks.
                System.out.println("[TFR-Mem] day " + dayAfter
                        + ": native=" + (Gdx.app.getNativeHeap() / (1024 * 1024)) + "MB"
                        + " java=" + (Gdx.app.getJavaHeap() / (1024 * 1024)) + "MB");
            }
            // Per frame while moving, not just on day change - pickups are walk-over, so the
            // collection check has to track the player's live position (cheap; see its comment).
            ResourceSpawns.tick(world, dayAfter);
            forge.adventure.util.TreasureHunt.tick(world, dayAfter); // round 478: obelisks, the X, the weekly moves
            forge.adventure.util.TownPillage.tick(world, dayAfter); // round 484: the weekly roll, the raiders, the deadline
            handleMonsterSpawn(delta);
            handleBiomeEffect(delta);
            collided = collided || handlePointsOfInterestCollision();
            globalTimer += delta;

            for (int i = 0; i < enemies.size(); i++) {
                Pair<Float, EnemySprite> pair = enemies.get(i);
                // Territory Control (MOD_SCOPE.md #7): a mage is exempt from the ordinary
                // roaming-monster despawn timer below - getLifetime() defaults to a real-time
                // 20s floor meant for a monster that wanders near the player and should vanish if
                // never engaged, but a mage may need to travel for a long real-world-equivalent
                // time (especially without 10x speed) to reach a distant town. It already has its
                // own, deliberate lifecycle: removed on arrival (TerritoryControl.onMageArrived())
                // or on defeat (the normal path below, unaffected by this check).
                //
                // Round 289: upstream's 09.22 refactor replaced this loop's Iterator with an indexed
                // walk, so the two removals in the mage-arrival branch below read
                // `enemies.remove(i); i--;` instead of it.remove(). The separate iterator further
                // down this file (removeEnemy) is a different method and still uses its own.
                // Round 350: a sighted legend lives whole DAYS (EnemySprite.legendExpiryDay); every other roamer keeps the
                // travel-time clock. One clock per sprite, never both - the shorter would silently win.
                EnemySprite roamer = pair.getValue();
                boolean expired = roamer.legendExpiryDay >= 0
                        ? Current.world().getCurrentDay() >= roamer.legendExpiryDay
                        : globalTimer >= pair.getKey() + roamer.getLifetime();
                // Round 484: a pillaged town's raiders have no clock - TownPillage removes them when the pillage ends.
                if (roamer.territoryTarget == null && roamer.pillageTown == null && !roamer.wrathHunter && expired) { // round 814
                    if (roamer.legendExpiryDay >= 0)
                        System.out.println("[TFR-Legend] " + roamer.getData().getTieredDisplayName()
                                + " moves on - its days are over (day " + Current.world().getCurrentDay() + ")");
                    AdventureQuestController.instance().updateDespawn(pair.getValue());
                    AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
                    foregroundSprites.removeActor(pair.getValue());
                    enemies.remove(i);
                    i--; // index pointer after index reduction step
                    continue;
                }
                EnemySprite mob = pair.getValue();
                // Round 490: a pillaged town's raider with the player far off goes for the roaming guard hunting there,
                // or holds at its town, instead of crossing the map after the player (TownPillage.raiderGoal).
                Vector2 raiderGoal = mob.pillageTown == null ? null
                        : forge.adventure.util.TownPillage.raiderGoal(mob, player.pos());

                // Territory Control (MOD_SCOPE.md #7): a mage seeks its target town instead of
                // homing toward the player - checked first since it's an unconditional replacement
                // for the whole homing block below, not an addition to it. Still falls through to
                // the ordinary player-collision check afterward, so the player can fight and stop
                // a mage before it arrives - only reaching the town skips that (mage is gone by
                // then, removed here, `continue`s past collision since there's nothing left to hit).
                if (mob.wrathHunter) {
                    // Round 814: the Temple's Wrath walks its own planned path at the player's speed (util/WrathHunt).
                    forge.adventure.util.WrathHunt.move(this, mob, player, delta,
                            currentModifications.containsKey(PlayerModification.Hide));
                } else if (mob.territoryTarget != null) {
                    if (mob.pos().dst(mob.territoryTarget.getPosition()) < TERRITORY_ARRIVAL_EPSILON) {
                        // Roaming guards (MOD_SCOPE #116, round 145): a guard standing at the gate
                        // fights BEFORE the town does. The duel decides whether this mage ever
                        // reaches the town at all, so the arrival is deferred to the result
                        // handler rather than resolved here - see startGuardDuel()/setWinner().
                        // The sprite is pulled off the map either way; the mage object survives in
                        // RoamingGuardRuntime until the fight is over.
                        RoamingGuardRuntime.Arrival arrival = RoamingGuardRuntime.onArrival(mob);
                        if (arrival == RoamingGuardRuntime.Arrival.WAIT)
                            continue; // round 166: a guard fight is running - the mage waits at the gate, asked again next frame
                        if (arrival == RoamingGuardRuntime.Arrival.FIGHT) {
                            foregroundSprites.removeActor(mob);
                            enemies.remove(i);
                            i--;
                            startGuardDuel(mob);
                            continue;
                        }
                        TerritoryControl.onMageArrived(mob);
                        foregroundSprites.removeActor(mob);
                        enemies.remove(i);
                        i--;
                        continue;
                    }
                    enemyMoveVector.set(mob.territoryTarget.getPosition()).sub(mob.pos());
                    enemyMoveVector.setLength(mob.speed() * delta);
                    mob.moveBy(enemyMoveVector.x, enemyMoveVector.y);
                } else if (mob.legendExpiryDay >= 0 && !legendGivesChase(mob)) {
                    // Round 375 (the user chose "hold ground"): a sighted legend stands where it was seen until the
                    // player comes within legends.json chaseTiles - the sighting is a fight to choose, not an ambush.
                    mob.setAnimation(CharacterSprite.AnimationTypes.Idle);
                } else if (raiderGoal != null && raiderGoal.dst2(mob.pos()) < 36f) {
                    mob.setAnimation(CharacterSprite.AnimationTypes.Idle); // round 490: there (or holding its ground)
                } else if (raiderGoal != null || !currentModifications.containsKey(PlayerModification.Hide)) {
                    float goalX = raiderGoal != null ? raiderGoal.x : player.getX(); // round 490: or its goal
                    float goalY = raiderGoal != null ? raiderGoal.y : player.getY();
                    enemyMoveVector.set(goalX, goalY).sub(mob.pos());
                    enemyMoveVector.setLength(mob.speed() * delta);
                    // Round 705: every test uses the feet box (the collision height). The two side slides below tested
                    // the whole sprite height, so a tall enemy snagged on whatever stood above its feet.
                    float feet = mob.getHeight() * mob.getCollisionHeight();
                    tempBoundingRect.set(mob.getX() + enemyMoveVector.x, mob.getY() + enemyMoveVector.y, mob.getWidth(), feet);
                    World chaseWorld = WorldSave.getCurrentSave().getWorld();

                    if (!mob.getData().flying && (forge.adventure.util.ChasePath.detouring(mob) || chaseWorld.collidingTile(tempBoundingRect))) {
                        // Round 705: blocked - walk a planned way around (util/ChasePath) instead of stopping dead.
                        if (forge.adventure.util.ChasePath.step(chaseWorld, mob, goalX, goalY, delta,
                                com.badlogic.gdx.Gdx.graphics.getFrameId(), chaseStepVector)) {
                            mob.moveBy(chaseStepVector.x, chaseStepVector.y);
                        } else if (!chaseWorld.collidingTile(tempBoundingRect)) {
                            mob.moveBy(enemyMoveVector.x, enemyMoveVector.y); // the detour ended in sight of the goal
                        } else {
                            tempBoundingRect.set(mob.getX() + enemyMoveVector.x, mob.getY(), mob.getWidth(), feet);
                            if (chaseWorld.collidingTile(tempBoundingRect)) {
                                tempBoundingRect.set(mob.getX(), mob.getY() + enemyMoveVector.y, mob.getWidth(), feet);
                                if (!chaseWorld.collidingTile(tempBoundingRect)) {
                                    mob.moveBy(0, enemyMoveVector.y);
                                }
                            } else {
                                mob.moveBy(enemyMoveVector.x, 0);
                            }
                        }
                    } else {
                        mob.moveBy(enemyMoveVector.x, enemyMoveVector.y);
                    }
                }

                // Territory Control (MOD_SCOPE.md #7): a mage already fought (and survived) today
                // can't be re-engaged again until the next in-game day - it just keeps moving.
                boolean mageOnCooldownToday = mob.territoryColor != null && mob.lastDuelDay == world.getCurrentDay();
                if (!mageOnCooldownToday && player.collideWith(mob)) {
                    if (collided)
                        return;
                    // Round 557: the Intimidating perk - an enemy the player has a winning record against may flee
                    // instead of fighting. No duel; it is gone from the map. Round 558: it drops half its loot, shown on
                    // the loot screen once this frame is over (so a second contact in the same frame cannot start a duel).
                    if (forge.adventure.util.Ascendance.intimidates(mob)) {
                        String fled = "The " + mob.getTieredDisplayName();
                        GameHUD.getInstance().addNotification(fled + " takes one look at you and flees, dropping half its loot!");
                        Array<Reward> loot = forge.adventure.util.Ascendance.fleeLoot(mob);
                        mob.removeAfterEffects();
                        foregroundSprites.removeActor(mob);
                        enemies.remove(i);
                        Gdx.app.postRunnable(() -> {
                            if (RewardScene.announceDuelPayout(loot, fled)) {
                                RewardScene.instance().loadRewards(loot, RewardScene.Type.Loot, null);
                                Forge.switchScene(RewardScene.instance());
                            }
                        });
                        break;
                    }
                    collided = true;
                    player.setAnimation(CharacterSprite.AnimationTypes.Attack);
                    player.playEffect(Paths.EFFECT_SPARKS, 0.5f);
                    mob.setAnimation(CharacterSprite.AnimationTypes.Attack);
                    SoundSystem.instance.play(SoundEffectType.Block, false);
                    HapticEngine.vibrate(FPref.UI_VIBRATE_ON_ENEMY_ENCOUNTER, mob.getData().boss ? 400 : 200);
                    Forge.advFreezePlayerControls = true;
                    player.clearCollisionHeight();
                    float attackDuration = Math.max(
                            player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.8f),
                            mob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.8f));
                    // Round 1047: a new save's first duel shows "How a Duel Works" first (util/DuelPrimer) - before the
                    // duel exists, so nothing waits on the duel thread; the fight starts when its last page closes.
                    startPause(attackDuration, () -> forge.adventure.util.DuelPrimer.beforeDuel(this, mob.getTieredDisplayName(), () -> {
                        Forge.setCursor(null, Forge.magnifyToggle ? "1" : "2");
                        SoundSystem.instance.play(SoundEffectType.ManaBurn, false);
                        DuelScene duelScene = DuelScene.instance();
                        FThreads.invokeInEdtNowOrLater(() -> {
                            Forge.setTransitionScreen(new TransitionScreen(() -> {
                                collided = false;
                                duelScene.initDuels(player, mob);
                                BiomeData biome = getBiome();
                                duelScene.setEffectLayers(biome == null ? null : biome.effect, null, biome != null && biome.ignoreGlobalEffect);
                                Forge.switchScene(duelScene);
                            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(), mob.getAtlasPath(), Current.player().getName(), mob.getTieredDisplayName())
                                    .withEnemyStatKey(mob.getName()));
                            currentMob = mob;
                            currentMobIsCapitolDefense = false; // round 931 (Fable P1-2): never a stale Capitol flag
                            autoSaveHere();
                        });
                    }));
                    break;
                }
            }
            // Roaming guards (round 145) advance on exactly the same clock as the mages above -
            // in-game time only moves inside this block, so a guard can only ever travel, arrive or
            // intercept while the player is on the overworld and out of dialogs.
            RoamingGuardRuntime.update(delta, enemies, foregroundSprites);
        } else {
            for (int i = 0; i < enemies.size(); i++) {
                enemies.get(i).getValue().setAnimation(CharacterSprite.AnimationTypes.Idle);
            }
            RoamingGuardRuntime.standStill(); // round 233: guards idle with everything else
        }
        collided = false;
    }

    private void removeEnemy(EnemySprite currentMob) {
        currentMob.removeAfterEffects();
        Iterator<Pair<Float, EnemySprite>> it = enemies.iterator();
        while (it.hasNext()) {
            Pair<Float, EnemySprite> pair = it.next();
            if (pair.getValue() == currentMob) {
                it.remove();
                return;
            }
        }
    }

    @Override
    public void setWinner(boolean playerIsWinner, boolean isArena) {
        // Roaming guards (round 145) resolve entirely inside RoamingGuardRuntime: no player XP, no
        // loot, no life change, no ante - the player was a spectator. Checked FIRST so none of the
        // ordinary win/lose machinery below runs for a fight the player was not in.
        if (currentMobIsGuardDuel) {
            currentMobIsGuardDuel = false;
            releaseGuardFoe(RoamingGuardRuntime.onDuelFinished(playerIsWinner));
            currentMob = null;
            return;
        }
        // Round 310: a duel fought inside a map whose result reached the WORLD instead - the scene history had lost the
        // map's entry, so DuelScene's switchToLast() landed on GameScene - found no world enemy here and crashed on
        // currentMob (forge.r301-crash.log, a best-of-1 loss after chained console teleports). Logged and set aside.
        if (currentMob == null) {
            System.out.println("[TFR-SceneStack] a duel result reached the world map with no world enemy (in a map: "
                    + MapStage.getInstance().isInMap() + ", winner=" + playerIsWinner + ") - the scene history had lost"
                    + " the place it was fought in; the result is set aside instead of crashing");
            return;
        }
        boolean isCapitolDefense = currentMobIsCapitolDefense;
        currentMobIsCapitolDefense = false;
        final int treasureRegion = currentMobTreasureRegion; // round 478: a treasure guardian's duel
        currentMobTreasureRegion = -1;
        final PointOfInterest assaultPoi = currentMobIsTownAssault ? townAssaultPoi : null;
        final String assaultColor = townAssaultColor;
        if (currentMobIsTownAssault) {
            currentMobIsTownAssault = false;
            System.out.println("[TFR-TownAssault] " + townAssaultTownName + " vs " + currentMob.getName()
                    + " -> " + (playerIsWinner ? "WON - town captured" : "LOST") + " (ordinary duel rewards/penalties apply)");
            townAssaultTownName = null;
            townAssaultPoi = null;
            townAssaultColor = null;
        }
        if (playerIsWinner) {
            currentMob.clearCollisionHeight();
            Current.player().win();
            player.setAnimation(CharacterSprite.AnimationTypes.Attack);
            float attackDuration = Math.max(1f,
                    player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 1f));
            currentMob.playEffect(Paths.EFFECT_BLOOD, 0.5f);
            scheduleResultTask(new Timer.Task() {
                @Override
                public void run() {
                    currentMob.setAnimation(CharacterSprite.AnimationTypes.Death);
                    currentMob.resetCollisionHeight();
                    float deathDuration = currentMob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Death, 0.3f);
                    startPause(deathDuration, () -> {
                        Array<Reward> loot = currentMob.getRewards();
                        // Round 302: an enemy's +Life is paid once per game, out here as well (PlaceRewards).
                        forge.adventure.util.PlaceRewards.filterWorldPayout(loot, currentMob);
                        forge.adventure.util.WrathHunt.applyBounty(loot, currentMob); // round 813: the hunted color's bounty
                        forge.adventure.util.StreakBounty.applyBounty(loot, currentMob); // round 943: the Bounty
                        forge.adventure.util.WrathHunt.onHunterBeaten(loot, currentMob); // round 814: the Wrath's prize
                        if (treasureRegion >= 0) // round 478: the treasure rides in the guardian's own rewards
                            forge.adventure.util.TreasureHunt.onGuardianBeaten(treasureRegion);
                        forge.adventure.util.TownPillage.onRaiderBeaten(currentMob); // round 484: a pillaged town's raider
                        if (assaultPoi != null) // town assault won: the town changes hands (user spec 2026-09-03)
                            TownRestoration.captureTownForPlayer(Current.world(), assaultPoi, assaultColor);
                        // Bronze Coin ransom reclaim as a visible loot tile (user request
                        // 2026-09-01) - see AdventurePlayer.appendCoinRansomReward. Keyed on the
                        // RAW name, matching what DuelScene stamped the mark with.
                        Current.player().appendCoinRansomReward(loot, currentMob.getName());
                        forge.adventure.util.Ascendance.appendDuelPower(loot); // round 517: paid when collected
                        // The overworld twin of MapStage.getReward(): no bare loot screen for an empty payout.
                        boolean showLoot = RewardScene.announceDuelPayout(loot, currentMob.getName());
                        if (showLoot)
                            RewardScene.instance().loadRewards(loot, RewardScene.Type.Loot, null);
                        WorldStage.this.removeEnemy(currentMob);
                        AdventureQuestController.instance().updateQuestsWin(currentMob);
                        AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
                        if (showLoot)
                            Forge.switchScene(RewardScene.instance());
                        currentMob = null;
                    });
                }
            }, attackDuration);
        } else {
            currentMob.clearCollisionHeight();
            player.setAnimation(CharacterSprite.AnimationTypes.Hit);
            currentMob.setAnimation(CharacterSprite.AnimationTypes.Attack);
            float resultAnimationDuration = Math.max(
                    player.getActionAnimationDuration(CharacterSprite.AnimationTypes.Hit, 0.5f),
                    currentMob.getActionAnimationDuration(CharacterSprite.AnimationTypes.Attack, 0.5f));
            startPause(resultAnimationDuration, () -> {
                currentMob.resetCollisionHeight();
                // Capitol defense (MOD_SCOPE.md #7): losing this one ends the run outright - skip
                // every ordinary loss consequence (life/gold penalty, quest hooks, mage-
                // persistence) entirely, they're meaningless once the game is over.
                if (isCapitolDefense) {
                    currentMob = null;
                    // This path never reaches defeated(), which is what normally consumes the
                    // Bronze Coin gold-loss waiver - drop it here or it survives into the next
                    // loaded game and waives an unrelated defeat (2026-09-01 release review).
                    Current.player().clearSuppressDefeatGoldLoss();
                    triggerCapitolDefeat();
                    return;
                }
                boolean defeated = Current.player().defeated();
                if (treasureRegion >= 0) // round 478
                    forge.adventure.util.TreasureHunt.onGuardianLost(treasureRegion);
                AdventureQuestController.instance().updateQuestsLose(currentMob);
                AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
                boolean defeatedFromBoss = currentMob.getData().boss && !isArena;
                // Territory Control (MOD_SCOPE.md #7): losing to an attack mage no longer removes
                // it - it survives and keeps traveling toward its target, just can't be
                // re-engaged again until the next in-game day (see the collision check below and
                // EnemySprite.lastDuelDay). Killing one (the WIN branch above) still removes it.
                forge.adventure.util.WrathHunt.onHunterWon(currentMob); // round 814: the Wrath goes home, no prize
                if (currentMob.territoryColor != null)
                    currentMob.lastDuelDay = WorldSave.getCurrentSave().getWorld().getCurrentDay();
                else
                    WorldStage.this.removeEnemy(currentMob);
                currentMob = null;
                if (defeated) {
                    WorldStage.getInstance().resetPlayerLocation();
                } else if (defeatedFromBoss) {
                    WorldStage.getInstance().defeatedFromBoss();
                }
            });
        }
    }

    /**
     * Round 708: a drawn duel on the world map (the loop breaker, Forge's loop rules, an accepted Offer Draw). Nobody won:
     * no defeat (life, gold, quests, boss defeat, the Capitol's fall), no loot. The enemy leaves as it does after a
     * loss; an attacking mage keeps traveling, not to be fought again today - the loss branch's handling of the foe,
     * without anything that happens to the player. A spectated guard fight keeps its own result handling.
     */
    @Override
    public void setDrawn(boolean isArena) {
        if (currentMobIsGuardDuel || currentMob == null) {
            setWinner(false, isArena);
            return;
        }
        boolean capitolDefense = currentMobIsCapitolDefense;
        currentMobIsCapitolDefense = false;
        currentMobTreasureRegion = -1;
        if (currentMobIsTownAssault) {
            currentMobIsTownAssault = false;
            townAssaultTownName = null;
            townAssaultPoi = null;
            townAssaultColor = null;
        }
        EnemySprite mob = currentMob;
        mob.resetCollisionHeight();
        forge.adventure.util.WrathHunt.onHunterDrawn(mob); // round 814: the Wrath withdraws, no prize
        if (mob.territoryColor != null)
            mob.lastDuelDay = WorldSave.getCurrentSave().getWorld().getCurrentDay();
        else
            removeEnemy(mob);
        currentMob = null;
        player.setAnimation(CharacterSprite.AnimationTypes.Idle);
        System.out.println("[TFR-Draw] world map: " + mob.getName() + (mob.territoryColor != null
                ? " keeps traveling (no second duel today)" : " leaves the map") + (capitolDefense ? " - the Capitol stands" : ""));
    }

    public boolean handlePointsOfInterestCollision() {
        for (Actor actor : foregroundSprites.getChildren()) {
            if (actor.getClass() == PointOfInterestMapSprite.class) {
                PointOfInterestMapSprite point = (PointOfInterestMapSprite) actor;
                if (!point.getPointOfInterest().getActive())
                {
                    continue;
                }
                if (player.collideWith(point.getBoundingRect())) {
                    if (point == collidingPoint) {
                        continue;
                    }
                    // Color reputation (MOD_SCOPE.md #1) severe-tier consequence: this color's
                    // ordinary towns are barred outright; its CAPITALS charge a gold toll
                    // instead (user request - story content lives there, so a hard bar risks
                    // soft-locks). Player-owned towns are exempt (checked inside
                    // entryBarredColor()). Setting collidingPoint reuses the existing
                    // "don't re-trigger while still standing here" mechanism - walk off and
                    // back on to try again (e.g. after earning gold for the toll).
                    String barredColor = entryBarredColor(point.getPointOfInterest());
                    if (barredColor != null) {
                        collidingPoint = point;
                        if ("capital".equals(point.getPointOfInterest().getData().type)) {
                            showCapitalTollDialog(point.getPointOfInterest(), point);
                        } else {
                            // A real blocking dialog, not a passing notification (user request
                            // 2026-08-08: the old corner notification was easy to miss, making the
                            // barred town read as "I just walk through this area" with no
                            // explanation of why it never opens).
                            showEntryBarredDialog(point.getPointOfInterest(), barredColor);
                        }
                        continue;
                    }
                    // Round 486 (the user: "one of the treasure rewards needs to be a key to get into that AI biomes castle.
                    // So the player can't enter unless they have the key or is at war with that AI"): the five Chapter-1
                    // castles. Reaching the gate still counts as finding the castle (story quest 52's "Find the X Castle" -
                    // the user's choice); only going in needs the key or War.
                    int lockedRegion = forge.adventure.util.TreasureHunt.lockedCastleRegion(point.getPointOfInterest());
                    if (lockedRegion >= 0) {
                        collidingPoint = point;
                        AdventureQuestController.instance().updateArrivedAtGate(point.getPointOfInterest());
                        AdventureQuestController.instance().showQuestDialogs(MapStage.getInstance());
                        showCastleLockedDialog(point.getPointOfInterest(), lockedRegion);
                        continue;
                    }
                    // Legendary endgame content (2026-08-21, v1.00 feedback "Tier 1"): the
                    // Realm of Legends-ported dungeons (questTag "Legendary") are balanced far
                    // above the surrounding world - warn at the door instead of ambushing.
                    // Same walk-off-and-retry mechanism as the barred/toll dialogs above;
                    // "Enter" replicates the normal entry sequence exactly, like the toll's
                    // pay button does.
                    if (isLegendaryPoi(point.getPointOfInterest())) {
                        collidingPoint = point;
                        showLegendaryWarningDialog(point.getPointOfInterest(), point);
                        continue;
                    }
                    // The loadPOI generates booster and other things that may take time to load, so show a little loading text.
                    OverlayText.getInstance().update("[%240]" + GameScene.instance().getLocationColorID() + "{CAROUSEL} A U T O S A V E ");
                    startPause(1f, ()-> {
                        autoSaveHere();
                        loadPOI(point.getPointOfInterest());
                        point.getMapSprite().checkOut();
                        visitPoi(point.getPointOfInterest()); // round 493: the first visit pays Power
                    });
                    return true;
                } else {
                    if (point == collidingPoint) {
                        collidingPoint = null;
                    }
                }
            }
        }
        return false;
    }


    // A tracked quest keeps its objective until the stage is done, so only another destination ends here
    private void clearReachedDestination(PointOfInterest poi) {
        if (poi == Current.player().getNavigationTarget() && Current.player().getQuests().stream().noneMatch(q -> q.isTracked))
            Current.player().setNavigationTarget(null);
    }

    public void loadPOI(PointOfInterest poi) {
        clearReachedDestination(poi); // engine merge 12.09 (upstream #13253)
        forge.adventure.util.WrathHunt.onEnterPlace(this, poi); // round 814: the Wrath waits outside
        if (TerritoryControl.isRingTown(poi)) { // round 100: a visited Ring City lends +1 max life while neutral/player-held
            int tx = (int) (poi.getPosition().x / Current.world().getTileSize()), ty = (int) (poi.getPosition().y / Current.world().getTileSize());
            if (Current.world().markRingVisited(tx, ty)) {
                System.out.println("[TFR-RingVisit] first visit to " + poi.getDisplayName());
                TownRestoration.updateRingLifeBonus(true);
            }
        }
        try {
            stop();
            TileMapScene.instance().load(poi);
            TileMapScene.instance().setFromWorldMap(true);
            Forge.switchScene(TileMapScene.instance());
        } catch (Exception e) {
            System.err.println("Error loading map...");
            e.printStackTrace();
            // Round 934 (Fable P3-33): the player is still on the world map; a map that threw mid-load left isInMap set,
            // so saves said "not saved" and Resume opened a black TileMapScene until another place loaded.
            MapStage.getInstance().clearIsInMap();
        }
    }

    // Color reputation (MOD_SCOPE.md #1): the color whose severe-tier standing bars the player
    // from this POI, or null if entry is fine (not a color's town/capital, standing not severe,
    // or a player-owned town - exempt per explicit user decision).
    private String entryBarredColor(PointOfInterest poi) {
        String color = ColorReputation.colorOfTown(poi.getData());
        // Ring Towns (round 99, user test request 2026-09-03): an AI-held Ring Town always challenges the
        // player at the gate - a 1-vs-2 assault - whatever the standing with its color.
        boolean ringChallenge = color != null && TerritoryControl.isRingTown(poi);
        if (color == null || (!ringChallenge && !ColorReputation.isEntryBarred(color)))
            return null;
        if (TownRestoration.isTownRestored(WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID())))
            return null;
        return color;
    }

    private static String capitalizeColor(String color) {
        return Character.toUpperCase(color.charAt(0)) + color.substring(1);
    }

    // Capitol defense (MOD_SCOPE.md #7 forced duel, user request 2026-08-10): called by
    // TerritoryControl.checkPendingCapitolDefense() once it's safe to interrupt (see
    // GameStage.act()). Duels a one-shot CLONE of the arrived mage's EnemyData with
    // gamesPerMatch bumped to 3 - cloned so ordinary mage interceptions elsewhere stay best-of-1
    // (EnemyData.gamesPerMatch already flows straight into DuelScene's match rules, no other
    // plumbing needed). territoryColor carries over onto the clone so DuelScene's mage-kill 2x
    // reputation bonus still applies on a win. Reuses the same transition-screen/initDuels
    // sequence the ordinary player-collision path uses (WorldStage.onActing()), just triggered
    // directly rather than from a live collision.
    /**
     * Town assault (MOD_SCOPE #87, first cut 2026-09-03): fight a random roamer from the town's color
     * pool; the defender starts with its color's basic land on the battlefield, tapped, whoever goes
     * first (EffectData.startBattleWithCardTapped -> RegisteredPlayer -> Player.initVariantsZones).
     * Win/loss then flow through the ordinary setWinner() branches (loot, life/gold penalty).
     * Capture of the town and a defender tier system are the announced follow-ups, not built here.
     */
    public void startTownAssault(PointOfInterest poi, String color) {
        // Guard dots (MOD_SCOPE #87, user spec 2026-09-03): the town's AI guard level picks the
        // defender's tier one step above the dot - none Apprentice, 1 Adept, 2 Master, 3 Archmage,
        // 4 Archmage with two starting lands.
        forge.adventure.pointofintrest.PointOfInterestChanges assaultChanges = WorldSave.getCurrentSave().peekPointOfInterestChanges(poi.getID());
        int guardLevel = assaultChanges == null ? 0 : assaultChanges.getAiGuardLevel();
        String[] tiers = EconomyBuildings.GUARD_TIERS_ASCENDING;
        boolean capitalAssault = "capital".equals(poi.getData().type); // round 100: capitals field two Archmages with two lands each
        String defenderTier = capitalAssault ? "Mythic" : tiers[Math.min(guardLevel, tiers.length - 1)];
        int lands = TerritoryControl.isRingTown(poi) ? 0 : (capitalAssault || guardLevel >= TerritoryControl.AI_GUARD_MAX_LEVEL ? 2 : 1); // round 106: Ring Cities - a plain 1v2, no bonus lands
        EnemyData base = TerritoryControl.pickRandomRoamer(Current.world(), color, defenderTier);
        if (base == null) {
            System.out.println("[TFR-TownAssault] no eligible defender in the " + color + " pool for " + poi.getDisplayName());
            GameHUD.getInstance().addNotification("No defenders answer the call at " + poi.getDisplayName() + "."); // round 331: black tint (was white text)
            return;
        }
        EnemyData duelData = new EnemyData(base);
        // Defender life by difficulty (user spec 2026-09-03: 1x Easy, 1.5x Normal, 1.75x Hard, 2x
        // Insane), applied to the catalog life; DuelScene's normal enemyLifeFactor still applies on top.
        float[] lifeFactors = Config.instance().getTuningData().townDefenderLifeFactorByDifficulty;
        int diffIndex = TerritoryControl.difficultyIndex();
        float lifeFactor = (lifeFactors != null && lifeFactors.length > 0)
                ? lifeFactors[Math.min(diffIndex, lifeFactors.length - 1)] : 1f;
        int rawLife = duelData.life;
        duelData.life = Math.max(1, Math.round(duelData.life * lifeFactor));
        // Ring Towns (round 99, user test request 2026-09-03): 1-vs-2 - a second defender of the same tier
        // joins the first on one team (EnemyData.nextEnemy is how DuelScene seats extra opponents).
        if (TerritoryControl.isRingTown(poi) || capitalAssault) {
            EnemyData secondBase = TerritoryControl.pickRandomRoamer(Current.world(), color, defenderTier, base.name); // round 100: a different champion when the pool allows
            if (secondBase != null) {
                EnemyData second = new EnemyData(secondBase);
                second.life = Math.max(1, Math.round(second.life * lifeFactor));
                second.teamNumber = 1;
                duelData.teamNumber = 1;
                duelData.nextEnemy = second;
                System.out.println("[TFR-TownAssault] " + poi.getDisplayName() + (capitalAssault ? " is a capital" : " is a Ring City") + " - 1v2: second defender "
                        + second.getName() + " (life " + second.life + ")");
            } else {
                System.out.println("[TFR-TownAssault] " + poi.getDisplayName() + " is a Ring Town but no second defender was available - 1v1");
            }
        }
        EnemySprite defender = new EnemySprite(duelData);
        if (lands > 0) {
            EffectData guardEffect = new EffectData();
            String land = TerritoryControl.basicLandFor(color);
            guardEffect.startBattleWithCardTapped = lands == 2 ? new String[]{land, land} : new String[]{land};
            // setEffect, not the field: an effect is what draws the crown, and a crowned enemy is
            // floored at Master size (round 186). Built first, then set, so the sprite is resized
            // only once the effect is complete.
            defender.setEffect(guardEffect);
        }
        System.out.println("[TFR-TownAssault] " + poi.getDisplayName() + " guard level " + guardLevel
                + " -> defender tier " + defenderTier + " (" + EnemyData.tierDisplayName(defenderTier) + "), " + lands + " starting land(s)"
                + ", life " + rawLife + " x" + lifeFactor + " (difficulty index " + diffIndex + ") = " + duelData.life
                + ", permanentKills=" + SpawnTierWeighting.getPermanentKillCount(duelData.name));
        ColorReputation.applyTownAssaultPenalty(color, Config.instance().getTuningData().townAssaultReputationPenalty,
                "attacked " + poi.getDisplayName());
        currentMob = defender;
        currentMobIsCapitolDefense = false; // round 931
        currentMobIsTownAssault = true;
        townAssaultTownName = poi.getDisplayName();
        townAssaultPoi = poi;
        townAssaultColor = color;
        TerritoryControl.recordAssault(poi, Current.world().getCurrentDay()); // starts the weekly cooldown
        System.out.println("[TFR-TownAssault] " + poi.getDisplayName() + " (" + color + "): defender "
                + defender.getName() + " (tier=" + duelData.tier + ") starts with a tapped "
                + TerritoryControl.basicLandFor(color));
        Forge.advFreezePlayerControls = true;
        DuelScene duelScene = DuelScene.instance();
        FThreads.invokeInEdtNowOrLater(() -> {
            Forge.setTransitionScreen(new TransitionScreen(() -> {
                Forge.advFreezePlayerControls = false;
                duelScene.initDuels(player, defender);
                Forge.switchScene(duelScene);
            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                    defender.getAtlasPath(), Current.player().getName(), defender.getTieredDisplayName())
                    .withEnemyStatKey(defender.getName()));
            autoSaveHere();
        });
    }

    public void startForcedCapitolDuel(EnemySprite mage) {
        EnemyData duelData = new EnemyData(mage.getData());
        duelData.gamesPerMatch = 3;
        EnemySprite duelMage = new EnemySprite(duelData);
        duelMage.territoryColor = mage.territoryColor;
        currentMob = duelMage;
        currentMobIsCapitolDefense = true;
        Forge.advFreezePlayerControls = true;
        DuelScene duelScene = DuelScene.instance();
        FThreads.invokeInEdtNowOrLater(() -> {
            Forge.setTransitionScreen(new TransitionScreen(() -> {
                Forge.advFreezePlayerControls = false;
                duelScene.initDuels(player, duelMage);
                Forge.switchScene(duelScene);
            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                    duelMage.getAtlasPath(), Current.player().getName(), duelMage.getTieredDisplayName())
                    .withEnemyStatKey(duelMage.getName()));
            autoSaveHere();
        });
    }

    // Chest loot spawn - "Dangerous Enemy" event (2026-08-25 user revision: "Start the duel
    // immediately. Don't just spawn the enemy" - replaces the original opt-in
    // spawn-near-player-and-let-them-walk-into-it design). Same direct-launch template as
    // startForcedCapitolDuel above, minus the Capitol-defense-specific bookkeeping (this isn't a
    // run-ending encounter). currentMob still needs setting - WorldStage.setWinner() reads
    // currentMob.getRewards() on a win, the same reward-granting pipeline every other duel uses.
    /**
     * Roaming guards (MOD_SCOPE #116, round 145). Modelled on startChestDuel() below, with three
     * differences: both seats are AI (aiControlsPlayerSide), the "player" seat fights with the
     * guard's own deck and life rather than the player's, and the result is routed to
     * RoamingGuardRuntime instead of being treated as one of the player's own wins.
     * <p>
     * "Simulate" is not a separate resolution path - every guard fight is a real match either way.
     * It only decides whether the player is taken to the board to watch it.
     */
    private void startGuardDuel(EnemySprite mage) {
        forge.adventure.data.RoamingGuardData guard = RoamingGuardRuntime.duellingGuard();
        if (guard == null)
            return;
        forge.deck.Deck deck = RoamingGuards.battleDeck(guard);
        if (deck == null) { // no deck: nothing to fight with, let the town defend itself
            releaseGuardFoe(RoamingGuardRuntime.onDuelVoid("the guard has no playable deck")); // round 183 (G16)
            return;
        }
        // "Simulate" is not a different resolution - it is the same real match, played headless
        // on a background thread, with the same two decks and the same two life totals. Only the
        // watching differs, which is exactly what the user asked for ("All guard matches are
        // simulated, not a dice roll, it's just if the player will be watching").
        if (!guard.watchMatches) {
            simulateGuardDuel(guard, mage, deck);
            return;
        }
        // Round 147 (user: "Guards don't fight for Ante. That will complicate things."). Right -
        // ante stakes a card from the PLAYER's collection, and the player is not in this fight. The
        // guard carries its own cards and the mage is not the player's opponent in the ante sense.
        // Cloned rather than mutated, the same pattern ArenaScene uses for its own noAnte override,
        // so this mage's ordinary appearances are unaffected.
        EnemyData duelData = new EnemyData(mage.getData());
        duelData.noAnte = true;
        final EnemySprite guardFoe = new EnemySprite(duelData);
        // Round 160: DuelScene reads the terrain life modifier from the foe's tile, and an
        // unpositioned clone sat at (0,0) - not where the fight is.
        guardFoe.setPosition(mage.getX(), mage.getY());
        guardFoe.territoryTarget = mage.territoryTarget;
        guardFoe.territoryColor = mage.territoryColor;
        guardFoe.pillageTown = mage.pillageTown; // round 490: a pillaged town's raider
        currentMob = guardFoe;
        currentMobIsCapitolDefense = false; // round 931
        currentMobIsGuardDuel = true;
        Forge.advFreezePlayerControls = true;
        DuelScene duelScene = DuelScene.instance();
        FThreads.invokeInEdtNowOrLater(() -> {
            Forge.setTransitionScreen(new TransitionScreen(() -> {
                Forge.advFreezePlayerControls = false;
                duelScene.initDuels(player, guardFoe, false, null, true);
                duelScene.useGuardLoadout(deck, guard.maxLife + forge.adventure.util.Ascendance.guardLifeBonus(), // round 494: Marshal
                        ArmoryStorage.effectsOf(guard, guardFoe.getData() != null ? guardFoe.getData().colors : null)); // round 163: its gear; round 629: its sets
                Forge.switchScene(duelScene);
            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                    guardFoe.getAtlasPath(), RoamingGuards.displayName(guard.tier) + " Guard",
                    guardFoe.getTieredDisplayName()));
            autoSaveHere();
        });
    }

    /**
     * Round 145: the unwatched half of a guard fight. One real game, headless, on a background
     * thread; the result is marshaled back onto the render thread by DeckTesterSimulator itself,
     * so everything it touches afterwards (the roster, the town, notifications) runs where the
     * rest of the mod expects to run.
     */
    private void simulateGuardDuel(forge.adventure.data.RoamingGuardData guard, EnemySprite mage, forge.deck.Deck deck) {
        forge.deck.Deck mageDeck = mage.getData().generateDeck(Current.player().isFantasyMode(), false);
        if (mageDeck == null) { // nothing to simulate against - let the town defend itself
            releaseGuardFoe(RoamingGuardRuntime.onDuelVoid("the mage has no deck")); // round 183 (G16)
            return;
        }
        // Round 160 (code review): the watched path scales the mage's life by the difficulty's
        // enemyLifeFactor and the day/night terrain rule (DuelScene does that for every fight the
        // player sees); the simulation passed the raw catalog value, so on Insane a watched mage
        // had 2.5x the life of the same mage simulated. Same number both ways now.
        RoamingGuardRuntime.setFoeDeck(mageDeck); // round 570: Spoils of War takes its rare from this deck
        int mageLife = Math.round(mage.getData().life * Current.player().getDifficulty().enemyLifeFactor);
        if (!MapStage.getInstance().isInMap()) {
            int tileSize = Current.world().getTileSize();
            mageLife = Current.world().applyDayNightTerrainLife(mageLife, (int) mage.getX() / tileSize, (int) mage.getY() / tileSize);
        }
        System.out.println("[TFR-RoamGuard] simulating: " + RoamingGuards.displayName(guard.tier)
                + " (" + (guard.maxLife + forge.adventure.util.Ascendance.guardLifeBonus()) + " life) vs " + mage.getName() + " (" + mageLife + " life, raw "
                + mage.getData().life + " x " + Current.player().getDifficulty().enemyLifeFactor + ")"
                + " gear: " + ArmoryStorage.gearNames(guard));
        // Round 163 (MOD_SCOPE #118): the guard's equipment rides into the headless fight through the
        // same DuelScene.applyEffects() the watched fight uses - its own effects on its seat, its
        // items' opponent effects on the mage's. Parity is the rule ("simulate" is presentation only).
        final Array<EffectData> gear = ArmoryStorage.effectsOf(guard, mage.getData().colors); // round 629: with its gear sets
        final Array<EffectData> gearOnMage = ArmoryStorage.opponentEffectsOf(guard);
        EffectData archmageStart = DuelScene.archmageStartEffect(mage.getData()); // round 390: as in the watched fight
        if (archmageStart != null)
            gearOnMage.add(archmageStart);
        // Round 566: Guard Focus - the guard's first mulligan costs no card, as in a watched fight.
        final boolean guardFocus = forge.adventure.util.Ascendance.guardFreeMulligan();
        DeckTesterSimulator.runBatch(
                RoamingGuards.displayName(guard.tier) + " Guard", deck, guard.maxLife + forge.adventure.util.Ascendance.guardLifeBonus(), // round 494: Marshal
                gear.size == 0 && !guardFocus ? null : rp -> {
                    if (gear.size > 0)
                        DuelScene.applyEffects(rp, gear);
                    if (guardFocus)
                        rp.setFreeMulligan(true);
                },
                mage.getName(), mageDeck, mageLife,
                gearOnMage.size == 0 ? null : rp -> DuelScene.applyEffects(rp, gearOnMage),
                1, null, result -> {
                    // Round 183 (code review G12): the result of THIS fight only. One that lands after the fight
                    // stopped being the current one (a load or new game cleared it, or the next interception
                    // began) would score whatever guard is duelling now with a stranger's outcome.
                    if (RoamingGuardRuntime.duellingGuard() != guard || RoamingGuardRuntime.duellingMage() != mage) {
                        System.out.println("[TFR-RoamGuard] stale simulation result ignored - "
                                + RoamingGuards.displayName(guard.tier) + " vs " + mage.getName()
                                + " is no longer the fight in progress");
                        return;
                    }
                    boolean guardWon = result.deckAWins > result.deckBWins;
                    // Round 166 (user: "Guard fights stats should count the same as player stats"): a
                    // watched guard fight passes through DuelScene.afterGameEnd() and so writes the
                    // win/loss record, the kill register and (on a win) colour and town reputation;
                    // the headless one never did. Same two calls, same conditions (a mage is never an
                    // arena or tournament opponent), so Watch and Simulate agree on everything now.
                    if (guardWon)
                        DuelScene.recordReputation(mage);
                    if (mage.getData().fixedDeck == null)
                        DuelScene.recordStatistics(mage, mage.getName(), guardWon);
                    releaseGuardFoe(RoamingGuardRuntime.onDuelFinished(guardWon));
                });
    }

    /**
     * Round 490: a roaming guard on a pillage caught one of the town's raiders (RoamingGuardRuntime, which has already
     * made it the guard fight in progress). Off the map, as a mage is at its gate, and into the same fight. False - and
     * nothing done - when the player's own fight begins this frame.
     */
    public boolean startGuardRaiderDuel(EnemySprite raider) {
        if (collided)
            return false;
        foregroundSprites.removeActor(raider);
        removeEnemy(raider);
        startGuardDuel(raider);
        return true;
    }

    /**
     * Where a guard fight's foe goes when the guard did not stop it (null: it did). A mage walks on into its town, which
     * defends itself; round 490: a pillaged town's raider goes back where it stood, unless its pillage ended meanwhile.
     */
    private void releaseGuardFoe(EnemySprite foe) {
        if (foe == null)
            return;
        if (foe.pillageTown == null) {
            TerritoryControl.onMageArrived(foe);
            return;
        }
        if (Current.world() != null && Current.world().getPillages().containsKey(foe.pillageTown))
            spawnAt(foe, new Vector2(foe.getX(), foe.getY()));
    }

    /** Round 478: a treasure guardian's duel - the chest duel's launch, with the region remembered for setWinner(). */
    public void startTreasureDuel(EnemySprite enemy, int region) {
        currentMobTreasureRegion = region;
        startChestDuel(enemy);
    }

    public void startChestDuel(EnemySprite enemy) {
        currentMob = enemy;
        currentMobIsCapitolDefense = false; // round 931
        Forge.advFreezePlayerControls = true;
        DuelScene duelScene = DuelScene.instance();
        FThreads.invokeInEdtNowOrLater(() -> {
            Forge.setTransitionScreen(new TransitionScreen(() -> {
                Forge.advFreezePlayerControls = false;
                duelScene.initDuels(player, enemy);
                Forge.switchScene(duelScene);
            }, ScreenUtil.getInstance().takeScreenshot(), true, false, false, false, "", Current.player().avatar(),
                    enemy.getAtlasPath(), Current.player().getName(), enemy.getTieredDisplayName())
                    .withEnemyStatKey(enemy.getName()));
            autoSaveHere();
        });
    }

    // Capitol defense loss (MOD_SCOPE.md #7, user request 2026-08-10): nothing like a run-ending
    // state exists elsewhere in Adventure mode - built new for this. Deliberately does NOT delete
    // the save (no permadeath mechanic exists in this codebase to hook into) - a blocking dialog,
    // then back to the main menu, same "leave with a saved preview" pattern openMenu() already
    // uses for an ordinary menu exit. If this turns out too harsh (or not harsh enough), the save
    // itself is untouched either way.
    private void triggerCapitolDefeat() {
        triggerGameLost("[RED]Your Capitol has fallen![]\nWithout it, your hold on this realm is lost.");
    }

    /** Generalized run-over dialog (2026-08-15) - the message-agnostic body of what was
     *  triggerCapitolDefeat(), split out so the new "no towns left anywhere" lose condition
     *  (TerritoryControl.onMageArrived()'s post-capture check) can end the run through the exact
     *  same mechanism with its own explanation. Public: TerritoryControl lives in another package. */
    public void triggerGameLost(String message) {
        forge.adventure.util.Ironman.onRunLost(); // round 1115: an Iron-man run is over - marked and saved at once
        // Every loss path shares this exit, so the Bronze Coin ransom's defeat-gold suppression is
        // cleared HERE for all of them (2026-09-02 research re-verification: round 78 cleared it on
        // the Capitol-defense path only; the "no towns left" path did not). Deliberately before the
        // deferral below - the run is over either way, whatever scene the player happens to be in.
        Current.player().clearSuppressDefeatGoldLoss();
        // Round 209 (user, stuck on the defeat splash with no dialog: "I could not quit the game
        // from here"). The win path has deferred out of a POI map since round 105; this one never
        // did, so a run ending while the player stands inside a town or cave would put a WorldStage
        // dialog over a TileMapScene and freeze them there with no way out. Same fix, same drain
        // point in enter().
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            pendingDefeatMessage = message;
            System.out.println("[TFR-GameLost] inside a map - the defeat dialog is deferred to the world map");
            return;
        }
        showGameLostDialog(message);
    }

    private void showGameLostDialog(String message) {
        Forge.advFreezePlayerControls = true;
        showEndSplash("ui/defeat_splash.jpg");
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        TypingLabel label = Controls.newTypingLabel(message);
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        dialog.getButtonTable().add(Controls.newTextButton("Return to Main Menu", () -> {
            Forge.advFreezePlayerControls = false;
            hideDialog();
            hideEndSplash();
            WorldSave.getCurrentSave().header.createPreview();
            Forge.switchScene(StartScene.instance());
        })).width(240f).row();
        // Round 658: the History replay before leaving - this dialog (and its splash) comes back when it is closed.
        addHistoryButton(dialog, () -> {
            hideEndSplash();
            showGameLostDialog(message);
        });
        dialog.setKeepWithinStage(true);
        showDialog();
        // Round 209: do not rely on add-order for this. showEndSplash() adds a full-screen image to
        // the same stage and only a comment guaranteed the dialog outranked it.
        dialog.toFront();
        System.out.println("[TFR-GameLost] defeat dialog shown - \"Return to Main Menu\" is the way out");
    }

    // Severe-tier ordinary towns show a real blocking dialog (user request 2026-08-08 - the old
    // corner notification was easy to miss, so a barred town just read as "I walk right through
    // this area" with no explanation of why it never opens). Same dialog styling as the capital
    // toll below, single Leave button - there's nothing to pay here, ordinary towns bar outright.
    /** Round 100 (user spec 2026-09-03): the run is won - all five Ring Cities held and all five capitals taken. */
    public void triggerGameWon(String message) {
        forge.adventure.util.Ironman.onRunWon(); // round 1115: an Iron-man run is won - marked and saved at once
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) { // round 105: the last castle falls INSIDE its map - show the win on the world map
            pendingVictoryMessage = message;
            System.out.println("[TFR-Victory] inside a map - the victory dialog is deferred to the world map");
            return;
        }
        showGameWonDialog(message);
    }
    private void showGameWonDialog(String message) {
        Forge.advFreezePlayerControls = true;
        showEndSplash("ui/victory_splash.jpg");
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        TypingLabel label = Controls.newTypingLabel(message);
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        dialog.getButtonTable().add(Controls.newTextButton("Keep Playing", () -> {
            Forge.advFreezePlayerControls = false;
            hideDialog();
            hideEndSplash();
        })).width(240f).row();
        dialog.getButtonTable().add(Controls.newTextButton("Return to Main Menu", () -> {
            Forge.advFreezePlayerControls = false;
            hideDialog();
            hideEndSplash();
            WorldSave.getCurrentSave().header.createPreview();
            Forge.switchScene(StartScene.instance());
        })).width(240f).row();
        addHistoryButton(dialog, () -> { // round 658: the replay of the run just won, then this dialog again
            hideEndSplash();
            showGameWonDialog(message);
        });
        dialog.setKeepWithinStage(true);
        showDialog();
        dialog.toFront(); // round 209, same reason as the defeat dialog
        System.out.println("[TFR-Victory] game won dialog shown");
    }
    /** Round 210 (user: "Make the 2-town warning a blocking dialog"). One AI color being a single
     *  Center Town away from ending the run used to be a corner notification, which is easy to miss
     *  entirely - round 209 found a run that ended while the player was away from the keyboard with
     *  that notification as the only warning. Same judgement made for severe-tier towns on
     *  2026-08-08, for the same reason.
     *
     *  Blocking in the ordinary dialog sense (showDialog() sets dialogOnlyInput, so the world stops
     *  taking input until it is dismissed) and deliberately NOT advFreezePlayerControls - that is
     *  for end states, and this is a warning the player is meant to act on.
     *
     *  Deferred out of a POI map for the reason round 209 documents at length: a WorldStage dialog
     *  over a TileMapScene is unreachable. The world map is also the only place the warning is
     *  actionable. Public: TerritoryControl lives in another package. */
    public void showStarTownWarning(String message) {
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            pendingStarWarningMessage = message;
            System.out.println("[TFR-StarTowns] inside a map - the warning dialog is deferred to the world map");
            return;
        }
        showStarTownWarningDialog(message);
    }

    /** Round 1005: "The War Begins" in this stage's own dialog, page by page (util/WarIntro has the texts). */
    public void showWarIntro(String[][] pages) {
        showWarIntroPage(pages, 0);
    }

    private void showWarIntroPage(String[][] pages, int page) {
        Dialog dialog = getDialog();
        dialog.clearListeners();
        forge.adventure.util.WarIntro.fill(dialog, pages, page, next -> showWarIntroPage(pages, next), () -> {
            hideDialog();
            System.out.println("[TFR-WarIntro] closed");
        });
        dialog.setKeepWithinStage(true);
        showDialog();
        dialog.toFront(); // round 209: never leave this to add-order
    }

    private void showStarTownWarningDialog(String message) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        TypingLabel label = Controls.newTypingLabel(message);
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        dialog.getButtonTable().add(Controls.newTextButton("Understood", this::hideDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog();
        dialog.toFront(); // round 209: never leave this to add-order
        System.out.println("[TFR-StarTowns] warning dialog shown");
    }

    private void showEntryBarredDialog(PointOfInterest poi, String barredColor) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        boolean assaultEnabled = Config.instance().getConfigData().warTownAssaultEnabled
                && TerritoryControl.basicLandFor(barredColor) != null;
        // Once a week per town (user spec 2026-09-03): a repeat visit inside the cooldown gets the
        // remaining days instead of the Attack button.
        int cooldownLeft = assaultEnabled ? TerritoryControl.assaultCooldownDaysLeft(poi, Current.world().getCurrentDay()) : 0;
        boolean canAttack = assaultEnabled && cooldownLeft <= 0;
        if (assaultEnabled && cooldownLeft > 0)
            System.out.println("[TFR-TownAssault] " + poi.getDisplayName() + " on cooldown - " + cooldownLeft + " day(s) left");
        boolean ring = TerritoryControl.isRingTown(poi);
        TypingLabel label = Controls.newTypingLabel((ring
                ? "The garrison of " + poi.getDisplayName() + " bars the gate - " + capitalizeColor(barredColor)
                  + " holds this Ring Town, and two of its champions answer any challenge together!"
                : "The guards of " + poi.getDisplayName()
                + " bar you from entering - you are at [RED]War[] with " + capitalizeColor(barredColor) + "!")
                + (canAttack ? " Their defenders stand ready; you may leave, or attack the town."
                   : (assaultEnabled && cooldownLeft > 0
                      ? " You struck at this town recently and its defenders are on guard - you can attack again in "
                        + cooldownLeft + (cooldownLeft == 1 ? " day." : " days.")
                      : "")));
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        if (canAttack) {
            dialog.getButtonTable().add(TfrButtonIcons.decorate("a barred town", Controls.newTextButton("Attack", () -> { // TFR round 1007: the button icon
                hideDialog();
                startTownAssault(poi, barredColor);
            }), "Attack")).width(240f).row();
        }
        dialog.getButtonTable().add(TfrButtonIcons.decorate("a barred town", Controls.newTextButton("Leave", this::hideDialog), "Leave")).width(240f).row(); // TFR round 1007: the button icon
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    /** Round 486: a Chapter-1 castle's shut gate - the color's treasure key, or War with the color, opens it. */
    private void showCastleLockedDialog(PointOfInterest poi, int region) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        String color = forge.adventure.util.TreasureHunt.REGION_NAMES[region];
        // Round 488 (the user: "secret entrance keys"): the castle's secret entrance, or War through the front gate.
        TypingLabel label = Controls.newTypingLabel("The gates of " + poi.getDisplayName() + " are sealed. A secret"
                + " entrance lies hidden in its walls, and its key is buried with the " + color + " treasure - follow the "
                + color + " map and dig it up. Only the " + forge.adventure.util.TreasureHunt.castleKeyName(region)
                + " opens the secret way in; at [RED]War[] with " + color + " you can fight through the front gate.");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();
        dialog.getButtonTable().add(TfrButtonIcons.decorate("a sealed castle", Controls.newTextButton("Leave", this::hideDialog), "Leave")).width(240f).row(); // TFR round 1007: the button icon
        dialog.setKeepWithinStage(true);
        showDialog();
        System.out.println("[TFR-Treasure] " + poi.getDisplayName() + "'s gate stays shut - no "
                + forge.adventure.util.TreasureHunt.castleKeyName(region) + ", not at War with " + color);
    }

    // Standalone welcome popup (MOD_SCOPE.md #89, relocated here 2026-08-20): plain OK-dialog
    // with the plane's config.json welcomePopupText, shown by GameScene.enter() once per save
    // on the first WORLD-MAP entry - the spawn-dungeon placements collided with the tutorial
    // intro dialog (see TileMapScene.initializeDialogs()).
    public void showWelcomeDialog(String text) {
        // Long-text overflow fix (2026-08-24 user report, screenshot showed the popup spilling
        // off the top of the screen with no scrollbar) - same root cause InfoTextScene's own
        // class comment documents: Dialog.show() packs the WHOLE window to its content with no
        // way to cap it below the 480x270 virtual screen every scene here is laid out on, so an
        // inner ScrollPane's height cap does nothing to stop the outer Dialog overflowing.
        // Delegates to InfoTextScene (the fixed-size, actually-scrollable page already built for
        // this exact problem - see "How Guards Work"/"Mod Details") instead of a raw Dialog.
        // Paragraph breaks match how welcomePopupText is authored in config.json (blank-line-
        // separated), same convention InfoTextScene's other callers use for a hand-split list.
        // welcomePopupLink (config.json, optional) renders as a real browser-opening button.
        // Round 386 (the user's redo: "Feedback/Bug reports on Discord please - Button. Game guide / FAQ - Button"):
        // two buttons - Discord, and the Game Guide & FAQ (guideLink()).
        java.util.List<String[]> links = new java.util.ArrayList<>();
        String discord = Config.instance().getConfigData().welcomePopupLink;
        if (discord != null && !discord.isEmpty())
            links.add(new String[]{"Discord", discord});
        // Round 767 (the user: "add the Ko-fi link/button next to the discord button on the welcome scroll"): the
        // Settings row's label and link; InfoTextScene.openLink sends it through SupportPrompt.open, like Settings.
        String support = forge.adventure.util.SupportPrompt.supportLink();
        if (support != null)
            links.add(new String[]{"Support TFR", support});
        String guide = guideLink();
        if (guide != null)
            links.add(new String[]{"Game Guide & FAQ", guide});
        InfoTextScene.show("Welcome", Arrays.asList(text.split("\n\n")), links);
    }

    /**
     * Round 386: where the Game Guide & FAQ opens. On a computer, the GUIDE.html that ships in the plane folder, as a
     * file the browser opens; anywhere else - Android cannot hand an app's own file to a browser - or when the file is
     * missing, config.json's welcomeGuideLink (the guide on the project's GitHub page). Null when neither exists.
     */
    public static String guideLink() {
        if (com.badlogic.gdx.Gdx.app.getType() == com.badlogic.gdx.Application.ApplicationType.Desktop) {
            java.io.File html = Config.instance().planeFile("GUIDE.html");
            if (html.isFile()) {
                System.out.println("[TFR-Welcome] guide button -> " + html.getAbsolutePath());
                return html.getAbsoluteFile().toPath().normalize().toUri().toString(); // round 386b: no "./" in it
            }
        }
        String web = Config.instance().getConfigData().welcomeGuideLink;
        System.out.println("[TFR-Welcome] guide button -> " + (web == null ? "none (no GUIDE.html, no welcomeGuideLink)" : web));
        return web == null || web.isEmpty() ? null : web;
    }

    // Side-quest timer expiry (user request 2026-08-08): a real blocking dialog, same pattern as
    // the war-entry dialog above - the old corner toast was easy to miss entirely, especially at
    // 100x fast-forward. One dialog lists every quest that failed on the same day tick.
    public void showQuestsFailedDialog(java.util.List<String> questNames) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        StringBuilder text = new StringBuilder("[RED]Quest Failed![]");
        for (String questName : questNames)
            text.append("\nYou did not complete [!]").append(questName).append("[] in time.");
        TypingLabel label = Controls.newTypingLabel(text.toString());
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        dialog.getButtonTable().add(Controls.newTextButton("OK", this::hideDialog)).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    // Severe-tier capitals charge a toll instead of barring outright (user request - capitals
    // hold story content, a hard bar risks soft-locks; and paying your way past hostile guards
    // is good flavor). Paying replicates the exact entry sequence the normal collision path
    // runs (autoSave -> loadPOI -> checkOut -> visit). Declining just closes - collidingPoint
    // is already set by the caller, so it won't re-prompt until the player walks off and back.
    private void showCapitalTollDialog(PointOfInterest poi, PointOfInterestMapSprite point) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        TypingLabel label = Controls.newTypingLabel("The guards of " + poi.getDisplayName()
                + " bar your way, but greed outweighs grudges: they'll let you pass for "
                + ColorReputation.CAPITAL_ENTRY_TOLL + " [+Gold].");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        // NEGATIVE GOLD BUG (Android tester report 2026-08-30, reproduced by arithmetic: toll 500,
        // tester ended on -167, i.e. they paid with 333). This is the SAME latent trap the round-44
        // review found on the Upgrade-to-Exchange button: this UI framework's setDisabled() greys a
        // button but does NOT detach its click handler, so the handler below stayed live while the
        // button looked unavailable - and takeGold() does not clamp at zero (`gold -= price`), so
        // the payment simply went through into the negative.
        // Fixed the way MapDialog already does it correctly: decide affordability FIRST and only
        // attach a handler when it is actually payable, so there is no live handler to fire. The
        // in-handler re-check is belt-and-braces in case gold changes between build and click.
        boolean canAffordToll = Current.player().getGold() >= ColorReputation.CAPITAL_ENTRY_TOLL;
        TextraButton payButton = canAffordToll
                ? Controls.newTextButton("Pay " + ColorReputation.CAPITAL_ENTRY_TOLL + " [+Gold]", () -> {
                    if (Current.player().getGold() < ColorReputation.CAPITAL_ENTRY_TOLL)
                        return;
                    Current.player().takeGold(ColorReputation.CAPITAL_ENTRY_TOLL);
                    hideDialog();
                    autoSaveHere();
                    loadPOI(poi);
                    point.getMapSprite().checkOut();
                    visitPoi(poi); // round 493
                })
                : Controls.newTextButton("Pay " + ColorReputation.CAPITAL_ENTRY_TOLL + " [+Gold] (you have "
                    + Current.player().getGold() + " [+Gold])"); // round 934 (P3-56): the amount's icon
        payButton.setDisabled(!canAffordToll);
        TfrButtonIcons.decorate("a capital's toll", payButton, "Pay "); // TFR round 1007: the button icon: the purse
        dialog.getButtonTable().add(payButton).width(240f).row();
        // Round 100 (user spec 2026-09-03): storm the capital - a 1-vs-2 against two Archmages (weekly cooldown as for towns)
        String capitalColor = ColorReputation.colorOfTown(poi.getData());
        boolean capitalAssault = Config.instance().getConfigData().warTownAssaultEnabled
                && capitalColor != null && TerritoryControl.basicLandFor(capitalColor) != null;
        int capitalCooldown = capitalAssault ? TerritoryControl.assaultCooldownDaysLeft(poi, Current.world().getCurrentDay()) : 0;
        if (capitalAssault && capitalCooldown <= 0) {
            dialog.getButtonTable().add(TfrButtonIcons.decorate("a capital's toll", Controls.newTextButton("Attack (two Archmages)", () -> { // TFR round 1007: the button icon
                hideDialog();
                startTownAssault(poi, capitalColor);
            }), "Attack (two Archmages)")).width(240f).row();
        } else if (capitalAssault) {
            TextraButton cooldownButton = Controls.newTextButton("Attack again in " + capitalCooldown + (capitalCooldown == 1 ? " day" : " days"));
            cooldownButton.setDisabled(true);
            TfrButtonIcons.decorate("a capital's toll", cooldownButton, "Attack again"); // TFR round 1007: the button icon
            dialog.getButtonTable().add(cooldownButton).width(240f).row();
        }
        dialog.getButtonTable().add(TfrButtonIcons.decorate("a capital's toll", Controls.newTextButton("Leave", this::hideDialog), "Leave")).width(240f).row(); // TFR round 1007: the button icon
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    private static boolean isLegendaryPoi(PointOfInterest poi) {
        if (poi == null || poi.getData() == null || poi.getData().questTags == null)
            return false;
        for (String tag : poi.getData().questTags) {
            if ("Legendary".equals(tag))
                return true;
        }
        return false;
    }

    // Legendary-dungeon entry warning (2026-08-21, v1.00 feedback "Tier 1"): plain Enter/Turn
    // Back gate, styled after showCapitalTollDialog above - Enter replicates the exact normal
    // entry sequence (autoSave -> loadPOI -> checkOut -> visit).
    private void showLegendaryWarningDialog(PointOfInterest poi, PointOfInterestMapSprite point) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        TypingLabel label = Controls.newTypingLabel("[RED]" + poi.getDisplayName() + "[] radiates "
                + "power far beyond the surrounding lands. The legends within were never scaled "
                + "to this world's dangers - turn back unless you are truly ready.");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        dialog.getButtonTable().add(TfrButtonIcons.decorate("a Legendary gate", Controls.newTextButton("Enter", () -> { // TFR round 1007: the button icon
            hideDialog();
            autoSaveHere();
            loadPOI(poi);
            point.getMapSprite().checkOut();
            visitPoi(poi); // round 493
        }), "Enter")).width(240f).row();
        dialog.getButtonTable().add(TfrButtonIcons.decorate("a Legendary gate", Controls.newTextButton("Turn Back", this::hideDialog), "Turn Back")).width(240f).row(); // TFR round 1007: the button icon
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    // Chest loot spawn - "Duplicate" event (2026-08-25 user spec). Public: ChestEvents lives in
    // util, not stage, and needs WorldStage's private Dialog infra the same way every other
    // world-map popup above does. A free-form card-picker UI doesn't exist anywhere in this
    // codebase's simple Dialog+TypingLabel+buttons pattern, so - same documented simplification
    // as the Thief Merchant event below - the traveling artificer duplicates a RANDOM owned card
    // instead of letting the player choose one. cheapCard/expensiveCard are pre-picked by
    // ChestEvents.duplicateOffer() and are never banned cards (round 968): expensiveCard is the
    // deck's rarest allowed card, cheapCard one of a lower tier; expensiveCard is null when the
    // deck's allowed cards are all one card, and then only the cheap button is offered.
    public void showChestDuplicateDialog(forge.item.PaperCard cheapCard, forge.item.PaperCard expensiveCard) {
        Dialog dialog = getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();

        TypingLabel label = Controls.newTypingLabel("A traveling artificer emerges from the chest: "
                + "\"I can duplicate one of your cards, for a price.\"");
        label.setWrap(true);
        label.skipToTheEnd();
        dialog.getContentTable().add(label).width(250f).row();

        final int cheapCost = 25;
        final int expensiveCost = 200;
        // Round 174 (user: "For the Duplicate Random event, can we show the card and also use the shard
        // symbol"): each offered card is shown face up with its price, through the same RewardActor the
        // reward and Spell Smith screens use - hovering it (tapping, on Android) shows it full size.
        // Answering the dialog removes them; RewardActor.removeTooltip() also disposes its textures.
        final java.util.List<RewardActor> shownCards = new java.util.ArrayList<>();
        com.badlogic.gdx.scenes.scene2d.ui.Table cardRow = new com.badlogic.gdx.scenes.scene2d.ui.Table();
        addDuplicateOffer(cardRow, shownCards, cheapCard, cheapCost);
        if (expensiveCard != null)
            addDuplicateOffer(cardRow, shownCards, expensiveCard, expensiveCost);
        dialog.getContentTable().add(cardRow).padTop(4f).row();
        final Runnable dropCards = () -> {
            for (RewardActor shown : shownCards) {
                shown.removeTooltip();
                shown.remove();
            }
            shownCards.clear();
        };

        // Round 174: each handler re-checks the price. setDisabled() greys a TextraButton but leaves its click
        // handler live (the 2026-08-30 toll-dialog finding), and takeShards() does not clamp - a player with too
        // few shards could still press the greyed button and go negative.
        TextraButton cheapButton = Controls.newTextButton("Duplicate " + cheapCard.getName() + " (" + cheapCost + " [+Shards])", () -> {
            if (Current.player().getShards() < cheapCost)
                return;
            dropCards.run();
            Current.player().takeShards(cheapCost);
            // Goes to the general Inventory/collection, NOT the active deck itself (2026-08-26
            // user revision: "the duplicate was returned to Inventory" / "The player might have 4
            // of the card and if we add it to his deck, it will be illegal" - a deck already at
            // its 4-copy limit for this card would become an illegal decklist. The card is still
            // CHOSEN from the active deck's contents - only where the duplicate itself lands
            // changed).
            Current.player().addCard(cheapCard, 1);
            hideDialog();
            GameHUD.getInstance().addNotification("The artificer duplicates your " + cheapCard.getName() + "!");
        });
        cheapButton.setDisabled(Current.player().getShards() < cheapCost);
        dialog.getButtonTable().add(cheapButton).width(240f).row();

        if (expensiveCard != null) {
            TextraButton expensiveButton = Controls.newTextButton("Duplicate " + expensiveCard.getName() + " (" + expensiveCost + " [+Shards])", () -> {
                if (Current.player().getShards() < expensiveCost)
                    return;
                dropCards.run();
                Current.player().takeShards(expensiveCost);
                Current.player().addCard(expensiveCard, 1);
                hideDialog();
                GameHUD.getInstance().addNotification("The artificer duplicates your " + expensiveCard.getName() + "!");
            });
            expensiveButton.setDisabled(Current.player().getShards() < expensiveCost);
            dialog.getButtonTable().add(expensiveButton).width(240f).row();
        }
        dialog.getButtonTable().add(Controls.newTextButton("Decline", () -> {
            dropCards.run();
            hideDialog();
        })).width(240f).row();
        dialog.setKeepWithinStage(true);
        showDialog();
    }

    /** Round 174: one offered card for the Duplicate dialog - the card face up (not flippable, no
     *  reward-screen overlay) with its shard price under it. */
    private static void addDuplicateOffer(com.badlogic.gdx.scenes.scene2d.ui.Table row, java.util.List<RewardActor> shown,
                                          forge.item.PaperCard card, int cost) {
        RewardActor actor = new RewardActor(new Reward(card), false, null, false);
        shown.add(actor);
        com.badlogic.gdx.scenes.scene2d.ui.Table offer = new com.badlogic.gdx.scenes.scene2d.ui.Table();
        offer.add(actor).size(56f, 78f).row();
        offer.add(Controls.newTextraLabel("[%80]" + cost + " [+Shards]")).padTop(1f);
        row.add(offer).padLeft(6f).padRight(6f);
    }

    // Round 1102: a solid tile under the icon of a place the player can enter does not stop the walk onto it
    // (EntranceFooting). Gathered before each move: the places near the player that would let it in - active, not barred
    // (a capital's toll still lets it in), not a locked castle - and the one underfoot, which it may only back out of.
    private final EntranceFooting entranceFooting = new EntranceFooting();

    @Override
    public void prepareCollision(Vector2 pos, Vector2 direction, Rectangle boundingRect) {
        entranceFooting.gather(foregroundSprites, boundingRect, poi -> poi.getData() != null
                && (entryBarredColor(poi) == null || "capital".equals(poi.getData().type))
                && TreasureHunt.lockedCastleRegion(poi) < 0, collidingPoint);
    }

    @Override
    public boolean isColliding(Rectangle boundingRect) {
        if (currentModifications.containsKey(PlayerModification.Fly))
            return false;
        return entranceFooting.collidingTile(WorldSave.getCurrentSave().getWorld(), boundingRect); // round 1102
    }

    /**
     * Round 294 (the barrier - user: "impassable. Unless you can fly"). Nobody stands on it without flying: a flight
     * that ends over it, a save reloaded mid-flight, a teleport onto it - the player is set down on the nearest open
     * ground instead. Without this, adjustMovement() below lets a player already inside collision walk freely,
     * which over the barrier is walking straight through it.
     */
    private void setDownOffBarrier() {
        if (currentModifications.containsKey(PlayerModification.Fly))
            return;
        World world = WorldSave.getCurrentSave().getWorld();
        if (!world.hasBarrier() || !world.rectOnBarrier(player.boundingRect()))
            return;
        int tile = world.getTileSize();
        float w = player.getWidth();
        float h = player.getHeight();
        int cx = (int) ((player.getX() + w / 2f) / tile);
        int cy = (int) ((player.getY() + h / 2f) / tile);
        Rectangle probe = new Rectangle();
        for (int ring = 1; ring <= 96; ring++) {
            float bestX = 0f, bestY = 0f;
            int bestD = Integer.MAX_VALUE;
            for (int dx = -ring; dx <= ring; dx++) {
                for (int dy = -ring; dy <= ring; dy++) {
                    if (Math.max(Math.abs(dx), Math.abs(dy)) != ring)
                        continue; // this ring's tiles only
                    float x = (cx + dx) * tile + (tile - w) / 2f;
                    float y = (cy + dy) * tile;
                    probe.set(x, y, w, h);
                    if (world.collidingTile(probe) || world.rectOnBarrier(probe))
                        continue;
                    int d = dx * dx + dy * dy;
                    if (d < bestD) {
                        bestD = d;
                        bestX = x;
                        bestY = y;
                    }
                }
            }
            if (bestD != Integer.MAX_VALUE) {
                player.setPosition(bestX, bestY);
                System.out.println("[TFR-Barrier] the player stood on the barrier without flying - set down on open"
                        + " ground " + ring + " tile(s) away, at tile (" + (int) (bestX / tile) + "," + (int) (bestY / tile) + ")");
                return;
            }
        }
        System.err.println("[TFR-Barrier] the player stands on the barrier and no open ground lies within 96 tiles");
    }

    @Override
    public Vector2 adjustMovement(Vector2 direction, Rectangle boundingRect) {
        if (isColliding(boundingRect)) //if player is already colliding (after flying or teleport) allow to move off collision
            return direction;
        return super.adjustMovement(direction, boundingRect);
    }

    public boolean spawn(String enemy) {
        return spawn(WorldData.getEnemy(enemy));
    }

    private boolean onPlayerRoad; // round 346: the last road kind logged

    // Territory Effects (MOD_SCOPE.md #17, user spec 2026-08-14 - the first concrete numbers ever
    // given for this item; before this round it was only a "candidate effect, none committed" in
    // the doc, confirmed via a direct code search that nothing implemented it yet). Multiplicative
    // with the existing road/sprint modifiers in handleMonsterSpawn() below - a road through
    // hostile land still gets its own flat 1.5x, unaffected (this only applies to the off-road
    // case, the only one with a well-defined "whose biome is this" lookup already on hand without
    // unmasking the road bit from a road tile's own highestBiome() result). All 5 percentages are
    // user-tunable via tuning.json (TuningData.java) rather than hardcoded here.
    // Diagnostic logging state (standing practice, CLAUDE.md) - this modifier recomputes every
    // frame from handleMonsterSpawn(), so logging every call would flood forge.log; only log when
    // the biome name OR the computed modifier actually changed (a reputation-tier crossing can
    // change the modifier while the player stays on one continuously-named biome, e.g. standing
    // still during a fight that shifts that color's reputation - biome-name-only tracking missed
    // that case, adversarial review finding 2026-08-15). Reset in clearCache() so a stale value
    // from a previous session's last-logged biome can't suppress the first real entry after
    // loading a save.
    // (Round 188 correction: this used to say a brand new game does not route through
    // clearCache(), leaving a residual gap. It does - World's generation calls
    // WorldStage.getInstance().clearCache() as its last step - so both paths are covered and there
    // is no gap. Re-verified while fixing the Speed-Up/Wait toggles, which rely on the same reset.)
    private String lastLoggedSpeedBiome = null;
    private float lastLoggedSpeedModifier = Float.NaN;

    // Floor (2026-08-15 adversarial review finding): tuning.json's penalty percentages are
    // user-editable with no validation anywhere in the load path. An edited value >= 1.0 would
    // drive this to zero or negative, and libGDX's Vector2.setLength() squares its argument
    // (discarding sign) while also being unable to un-zero an already-zeroed vector via a later
    // call - either outcome silently breaks player movement rather than just being "extra harsh."
    // Ships safe today (max shipped penalty is 0.10), but the accessor itself should never be able
    // to produce an unusable result regardless of what a modder puts in the config.
    private static final float MIN_TERRITORY_SPEED_MODIFIER = 0.1f;

    private float territorySpeedModifier(BiomeData data) {
        float modifier = territorySpeedValue(data);
        if (data != null && data.name != null
                && (!data.name.equals(lastLoggedSpeedBiome) || modifier != lastLoggedSpeedModifier)) {
            lastLoggedSpeedBiome = data.name;
            lastLoggedSpeedModifier = modifier;
            System.out.println("[TFR-TerritorySpeed] entered '" + data.name + "' terrain, move modifier now " + modifier + "x");
        }
        return modifier;
    }

    /**
     * Round 814: the player's move multiplier for a world point's ground, without Sprint, the Run key or any log - a road
     * x1.5 (a player road x1.5 x playerRoadSpeedBonus), otherwise the land's (territorySpeedValue). The rule
     * handleMonsterSpawn applies to the player; WrathHunt reads it at the Wrath's feet, so roads and lands move the hunter
     * as they move the player.
     */
    public float terrainSpeedAt(float x, float y) {
        World world = WorldSave.getCurrentSave().getWorld();
        int biome = World.highestBiome(world.getBiome((int) (x / world.getTileSize()), (int) (y / world.getTileSize())));
        List<BiomeData> biomeData = world.getData().GetBiomes();
        if (biomeData.size() <= biome)
            return 1.5f * (biome == world.playerRoadIndex() ? Config.instance().getTuningData().playerRoadSpeedBonus : 1f);
        return territorySpeedValue(biomeData.get(biome));
    }

    /** The land's part of the player's speed (player land, the owner's standing), floored - no log (round 814 split it off). */
    private float territorySpeedValue(BiomeData data) {
        if (data == null || data.name == null)
            return 1f;
        TuningData tuning = Config.instance().getTuningData();
        float modifier;
        if ("player".equals(data.name)) {
            modifier = 1f + tuning.playerTerritorySpeedBonus;
        } else if (!ColorReputation.isEnabled()) {
            modifier = 1f;
        } else {
            boolean isAiColor = false;
            for (String c : ColorReputation.COLORS)
                if (c.equals(data.name)) { isAiColor = true; break; }
            if (!isAiColor) {
                modifier = 1f; // colorless/wasteland/ocean/base - no effect
            } else {
                switch (ColorReputation.getStatus(data.name)) {
                    case PARTNER: modifier = 1f + tuning.aiTerritoryPartnerSpeedBonus; break;
                    case HAPPY: modifier = 1f + tuning.aiTerritoryHappySpeedBonus; break;
                    case UNHAPPY: modifier = 1f - tuning.aiTerritoryUnhappySpeedPenalty; break;
                    case WAR: modifier = 1f - tuning.aiTerritoryWarSpeedPenalty; break;
                    default: modifier = 1f; break; // Neutral
                }
            }
        }
        return Math.max(MIN_TERRITORY_SPEED_MODIFIER, modifier);
    }

    private void handleMonsterSpawn(float delta) {
        for (EnemySprite questSprite : AdventureQuestController.instance().getQuestSprites()) {
            if (!foregroundSprites.getChildren().contains(questSprite, true)) {
                spawnQuestSprite(questSprite,2.5f);
            }
        }

        World world = WorldSave.getCurrentSave().getWorld();
        int currentBiome = World.highestBiome(world.getBiome((int) ((player.getX() + player.getWidth() / 2f) / world.getTileSize()), (int) (player.getY() / world.getTileSize())));
        List<BiomeData> biomeData = WorldSave.getCurrentSave().getWorld().getData().GetBiomes();
        float sprintingMod = currentModifications.containsKey(PlayerModification.Sprint) ? 2 : 1;
        float runMod = isRunKeyHeld() ? RUN_KEY_SPEED_MULTIPLIER : 1f;
        if (biomeData.size() <= currentBiome) {// "if isOnRoad
            // Round 346 (the user: "the new roads increase player movement by 15% more than the old roads"): the
            // player road (PlayerRoads), the layer above the old road, takes 1.5x times settings.json's
            // playerRoadSpeedBonus. Logged when the kind underfoot changes, not every frame.
            boolean playerRoad = currentBiome == world.playerRoadIndex();
            float roadMod = 1.5f * (playerRoad ? Config.instance().getTuningData().playerRoadSpeedBonus : 1f);
            if (playerRoad != onPlayerRoad) {
                onPlayerRoad = playerRoad;
                System.out.println("[TFR-Roads] the player is " + (playerRoad ? "on a player road - x" + roadMod : "off the player road"));
            }
            player.setMoveModifier(roadMod * sprintingMod * runMod);
            // Round 357 (the user: "make sure the player terrain does not hinder Quest creature spawns"): a road
            // used to stop the spawn clock outright, and the player roads now run all over the player's land. The
            // clock keeps running on a road; ordinary monsters still stay off it, a Defeat quest's creatures don't.
            spawnDelay -= spawnClock(delta); // round 383: game time
            if (spawnDelay < 0) {
                spawnDelay = spawnInterval + (rand.nextFloat() * 4.0f);
                if (spawnCrowded())
                    return;
                spawnQuestExtraOnly("on a road"); // round 383: the quest's own roll, whatever the rest does
                if (!rollLegendSighting(world, biomeData)) { // round 375: a legend's spot is judged on its own
                    // Round 384: the land under the road sets the split; the road keeps the land's own pick off it.
                    String under = landUnder(world, biomeData, player.getX() + player.getWidth() / 2f, player.getY());
                    rollDungeonSource(world, biomeData, 1f - landShareOn(under)); // round 377/383: the dungeons in reach
                }
            }
            return;
        }
        BiomeData data = biomeData.get(currentBiome);
        if (data == null) return;
        if (onPlayerRoad) { // round 346: off any road now - the log's other half
            onPlayerRoad = false;
            System.out.println("[TFR-Roads] the player is off the player road");
        }
        player.setMoveModifier(1.0f * sprintingMod * territorySpeedModifier(data) * runMod);

        spawnDelay -= spawnClock(delta); // round 383: game time - see spawnClock()
        if (spawnDelay >= 0) return;
        spawnDelay = spawnInterval + (rand.nextFloat() * 4.0f);
        if (spawnCrowded())
            return;
        // Round 383 (the user: "Make sure though, that this does not affect Quest spawns. If you get a quest to stop
        // Elf Invasion or something like that, that should still spawn normally"). An active Defeat quest's creature
        // rolls first and on its own, at the 80% the old 50/30/20 split gave it - never thinned by the land's share, a
        // lit spot, a legend or a dungeon below. (The split also held the ordinary monster back on 30% of the rolls
        // while a quest ran; it no longer does.)
        spawnQuestExtraOnly("on land");
        // Round 375: the legend table rolls first, on a spot of its own - a legend placed spends this roll.
        if (rollLegendSighting(world, biomeData))
            return;
        // Round 377/383: the dungeons in reach send their share - see rollDungeonSource(). The land's own roll below
        // is a separate share of the budget, not spent by them.
        float landShare = landShareOn(data.name); // round 384: this land's split, before any intrusion swaps the roster
        rollDungeonSource(world, biomeData, 1f - landShare);

        // Round 338 (user spec 2026-09-25, "adjust the spawn rates of enemies in areas with lifted FoW"): the fog zone at
        // the SPOT this roll would spawn on - drawn now the way spawn() draws it, and handed to spawn() so the enemy lands
        // there - decides the roll. Lit (in view: the player's own light, their land, a town's or a bonfire's lift): the
        // roll goes ahead with fogLitSpawnChance and the tier row tilts to the easy end. Dark (dim or unexplored): the
        // next roll comes fogDarkSpawnRate x as fast and the row tilts to the hard end. Speed in the dark is
        // EnemySprite.fogSpeedFactor()'s business. Grep forge.log for "fog=" on [TFR-Spawn] and for [TFR-FogZone].
        Vector2 spawnOffset = new Vector2(1, 1);
        spawnOffset.setLength(spawnDistance()); // round 339: spawnMinTiles..spawnMaxTiles
        spawnOffset.setAngleDeg(360 * rand.nextFloat());
        int spotTileX = (int) ((player.getX() + spawnOffset.x) / world.getTileSize());
        int spotTileY = (int) ((player.getY() + spawnOffset.y) / world.getTileSize());
        boolean lit = world.isLitTile(spotTileX, spotTileY);
        TuningData fogTuning = Config.instance().getTuningData();
        if (lit && fogTuning != null && rand.nextFloat() >= fogTuning.fogLitSpawnChance) {
            System.out.println("[TFR-FogZone] lit spot (" + spotTileX + "," + spotTileY + ") - this roll skipped (chance "
                    + fogTuning.fogLitSpawnChance + ")");
            // Round 357: the player's land is always lit, so this skip thinned quest creatures there - since round 383
            // their roll comes before this one.
            return;
        }
        if (!lit && fogTuning != null && fogTuning.fogDarkSpawnRate > 0f)
            spawnDelay /= fogTuning.fogDarkSpawnRate;
        // Round 383: the land's share of the budget - the rest is the dungeons'. Round 384: the share by land and
        // standing (landShareOn). One line per roll it holds back.
        if (landShare < 1f && rand.nextFloat() >= landShare) {
            System.out.println("[TFR-SpawnBudget] land roll held back (land share " + landShare + ") in " + data.name
                    + " territory");
            return;
        }

        // Roaming-spawn intrusion (MOD_SCOPE.md #7 follow-up, user request 2026-08-10): a nearby
        // foreign-color town/capital/castle can bleed its color's monsters into this spawn roll,
        // scaled by reputation with that color (War-tier borders are actively hostile; Partner-tier
        // ones never intrude). Only substitutes THIS roll's biome, not the player's actual location
        // - a cheap per-roll override rather than a real territory change.
        //
        // Moved BELOW the spawnDelay gate (2026-08-13 log review): this block previously ran on
        // EVERY frame, not once per spawn attempt - at ~60fps in War territory that was ~37
        // [TFR-Intrusion] log lines per second (89.5% of an entire play session's forge.log, 57.6k
        // lines), plus a wasted RNG draw and territory scan per frame. Only the roll landing on
        // the frame the delay expired ever affected a spawn; the per-spawn substitution
        // probability is unchanged by evaluating it once, here, after the gate.
        if (ColorReputation.isEnabled()) {
            String foreignColor = TerritoryControl.findNearbyForeignColor(world, player.pos(), data.name);
            if (foreignColor != null) {
                float chance = SPAWN_INTRUSION_BASE_CHANCE * ColorReputation.getSpawnIntrusionMultiplier(foreignColor);
                if (chance > 0f && rand.nextFloat() < chance) {
                    BiomeData intruding = findBiomeByName(biomeData, foreignColor);
                    if (intruding != null) {
                        // Diagnostic-only logging (user request 2026-08-10, "hard to test in-game")
                        // - greppable in forge.log as "[TFR-Intrusion]". See MOD_CHANGELOG.md's
                        // "Playtest logging" entry for the full checklist this feeds.
                        System.out.println("[TFR-Intrusion] " + data.name + " territory -> " + foreignColor
                                + " intrusion fired (chance=" + chance + ", status=" + ColorReputation.getStatus(foreignColor) + ")");
                        data = intruding;
                    }
                }
            }
        }

        // Colorless/Wasteland mix-in (user request 2026-08-14, see PLAYER_COLORLESS_MIX_CHANCE's
        // own comment) - only when this roll is still genuinely on the player's own biome (an
        // intrusion substitution above already picked a different roster for this roll, and
        // shouldn't be double-overridden by an unrelated mechanic).
        // Round 177: the chance is tunable (settings.json playerColorlessMixChance, 0.4), and the biome is found
        // by its real name - colorless.json calls it "waste"; the old lookup for "colorless" never matched, so
        // this mix-in had never fired once.
        TuningData mixTuning = Config.instance().getTuningData();
        float mixChance = mixTuning == null ? PLAYER_COLORLESS_MIX_CHANCE : mixTuning.playerColorlessMixChance;
        if ("player".equals(data.name) && rand.nextFloat() < mixChance) {
            BiomeData colorless = findBiomeByName(biomeData, "waste");
            if (colorless == null)
                colorless = findBiomeByName(biomeData, "colorless");
            if (colorless != null) {
                System.out.println("[TFR-ColorlessMix] player territory -> Wasteland roster for this roll (chance=" + mixChance + ")");
                data = colorless;
            }
        }

        ArrayList<EnemyData> list = data.getEnemyList();
        if (list == null)
            return;
        // BiomeData.getEnemy() used to silently discard whatever was passed here and substitute
        // player rank itself (a real bug, fixed 2026-08-10) - now the caller's job. Player rank
        // is still the base signal (unchanged progression feel), the intrusion substitution above
        // is a separate, independent axis (which biome's list to draw from, not how hard within it).
        float lifetimeRank = Current.player().getStatistic().rank();
        float difficultyFactor = SpawnTierWeighting.effectiveRank(lifetimeRank); // round 447: a 30+ streak opens the next step

        // Very-rare War-tier boss encounter (user request 2026-08-10): only once the effective
        // color for THIS roll (post-intrusion above) is one the player is genuinely At War with -
        // "in those colored areas, when the player is at war with that color." Falls through to
        // the ordinary pick below on a miss, same as any other roll.
        EnemyData enemyData = null;
        if (ColorReputation.isEnabled() && ColorReputation.getStatus(data.name) == ColorReputation.Status.WAR) {
            enemyData = TerritoryControl.rollWarTierBoss(data.name, rand);
            if (enemyData != null) {
                // Diagnostic-only (user request 2026-08-10) - this fires ~4% of eligible rolls by
                // design, so seeing it at all during a session confirms the mechanic works.
                System.out.println("[TFR-WarBoss] " + enemyData.getName() + " spawned in " + data.name + " territory (War-tier)");
            }
        }
        if (enemyData == null) {
            enemyData = pickNonClusteringEnemy(data, difficultyFactor, lit);
            if (enemyData != null) {
                // Diagnostic-only (user request 2026-08-10) - the bulk of the log; see
                // MOD_CHANGELOG.md's "Playtest logging" entry for how to summarize this instead of
                // reading it line by line (tier distribution, color variety, confirming the 11
                // colors:"C" enemies fixed this round actually appear, etc.). speed/life added
                // 2026-08-13 (diagnostic logging standard) - the raw catalog values for a roaming
                // enemy at the moment it spawns, otherwise not printed anywhere.
                String spawnTierInfo = "";
                if (SpawnTierWeighting.isEnabled()) {
                    int week = SpawnTierWeighting.currentWeek(world);
                    spawnTierInfo = ", week=" + week + ", permanentKills=" + SpawnTierWeighting.getPermanentKillCount(enemyData.getName());
                }
                // shown= is the tiered display name the player actually sees on screen (2026-08-27:
                // a "day-1 Master" report was un-greppable because this line only had the raw name).
                String shown = enemyData.getTieredDisplayName();
                String shownInfo = shown.equals(enemyData.getName()) ? "" : ", shown=\"" + shown + "\"";
                System.out.println("[TFR-Spawn] " + enemyData.getName() + " (tier=" + enemyData.tier
                        + shownInfo
                        + ", colors=" + enemyData.colors + ", speed=" + enemyData.speed
                        + ", life=" + enemyData.life + ", fog=" + (lit ? "lit" : "dark") + ") in " + data.name
                        + " territory (rank=" + difficultyFactor
                        + (difficultyFactor != lifetimeRank ? " - the streak's step from " + lifetimeRank : "") // round 447
                        + spawnTierInfo + ")");
                // Round 173 (review S1): the groups BiomeData appends to the roll say so when they land. Round 375:
                // legends come through the legend table only (rollLegendSighting) - one here slipped past it.
                if (forge.adventure.util.LegendSpawns.isMember(enemyData))
                    System.out.println("[TFR-LegendTable] LEAK: " + enemyData.name + " (tier=" + enemyData.tier
                            + ", colors=" + enemyData.colors + ") came through the ordinary roll in " + data.name + " territory");
                else if (forge.adventure.util.WarChampions.isBiomeAtWar(data.name)
                        && forge.adventure.util.WarChampions.championNames(data.name).contains(enemyData.getName()))
                    System.out.println("[TFR-WarChampion] " + enemyData.getName() + " rides with the war in "
                            + data.name + " territory");
            }
        }
        // Round 358's quest pick moved to the top of the roll in round 383 (spawnQuestExtraOnly) - this is the land's own.
        spawn(enemyData, spawnOffset); // round 338: on the spot the fog zone was judged for
    }

    /**
     * Round 357: a spawn roll the terrain holds back from ordinary monsters (a road, a lit spot's skip) still sends out
     * an active Defeat quest's creature, at the chance an ordinary roll would (the old 50/30/20 split let it out 80%
     * of the time). Since round 383 EVERY roll starts here - the quest's creatures are their own roll, untouched by the
     * land's share, the dungeons and the fog. Nothing happens without such a quest. Grep forge.log for [TFR-QuestSpawn].
     */
    private void spawnQuestExtraOnly(String where) {
        float difficultyFactor = Current.player().getStatistic().rank();
        AdventureQuestController.QuestSpawnPick pick = AdventureQuestController.instance().pickExtraQuestSpawn(difficultyFactor, rand);
        if (pick == null || rand.nextFloat() <= 0.2f)
            return;
        EnemyData extra = pick.enemy;
        boolean spawned = spawn(extra);
        System.out.println("[TFR-QuestSpawn] " + extra.getName() + " (tier=" + extra.tier + ", shown=\""
                + extra.getTieredDisplayName() + "\") " + where + (spawned ? "" : " - no free spot, not placed")
                + " for \"" + pick.quest + "\" (1 of " + pick.questCount + " quest(s))");
    }

    /**
     * The ordinary weighted biome pick, re-rolled while it keeps landing on an enemy the player
     * already has too many of standing next to them.
     * <p>
     * User report 2026-09-01: "I found 3 instances where there were multiples of the exact same
     * enemy. There was 3 Khenra Warriors close to each other" - confirmed in forge.log, which
     * shows three consecutive {@code [TFR-Spawn] Khenra Warrior} lines in the same week and
     * territory. Nothing was broken: {@code BiomeData.getEnemy()} is a memoryless weighted draw
     * over the biome's list, so a common entry naturally comes up several rolls running, and no
     * code had ever looked at what was already on screen.
     * <p>
     * Deliberately a RE-ROLL, never a skipped spawn. Refusing to spawn would silently thin the
     * world wherever a biome list is short, and would be invisible in play - a rarer bug than the
     * one being fixed but a worse one. After {@code sameEnemySpawnRerolls} attempts the duplicate
     * is spawned regardless, so a one-entry biome list still populates normally.
     * <p>
     * Only the ORDINARY pick routes through here. War-tier bosses (already ~4% of eligible rolls)
     * and quest-tag extra spawns are authored encounters and keep spawning as authored.
     *
     * @return the chosen enemy, or null if the biome list itself yields nothing
     */
    private EnemyData pickNonClusteringEnemy(BiomeData data, float difficultyFactor, boolean fogLit) {
        EnemyData pick = data.getEnemy(difficultyFactor, true, fogLit); // round 338: the zone tilts the tier row
        ConfigData config = Config.instance().getConfigData();
        if (pick == null || config == null || !config.spawnDuplicateLimitEnabled)
            return pick;
        TuningData tuning = Config.instance().getTuningData();
        int limit = tuning == null ? 2 : tuning.maxSameEnemyNearby;
        int rerolls = tuning == null ? 4 : tuning.sameEnemySpawnRerolls;
        float radius = tuning == null ? 220f : tuning.sameEnemyNearbyRadius;
        if (limit <= 0 || rerolls <= 0)
            return pick;
        for (int attempt = 0; attempt < rerolls; attempt++) {
            int nearby = countSameEnemyNearby(pick.getName(), radius);
            if (nearby < limit)
                return pick;
            EnemyData retry = data.getEnemy(difficultyFactor, true, fogLit);
            // A null retry means the list stopped yielding - keep what we already had rather than
            // losing the spawn entirely.
            if (retry == null)
                break;
            System.out.println("[TFR-SpawnDedupe] " + pick.getName() + " already has " + nearby
                    + " within " + radius + " units (limit " + limit + ") - re-rolled to "
                    + retry.getName() + " (attempt " + (attempt + 1) + "/" + rerolls + ")");
            pick = retry;
        }
        int finalNearby = countSameEnemyNearby(pick.getName(), radius);
        if (finalNearby >= limit)
            System.out.println("[TFR-SpawnDedupe] gave up after " + rerolls + " re-rolls - spawning "
                    + pick.getName() + " anyway with " + finalNearby + " already nearby (biome '"
                    + data.name + "' may not have enough distinct entries at this difficulty)");
        return pick;
    }

    /** Live roaming enemies of this exact name within {@code radius} world units of the player.
     *  Keyed on the RAW catalog name, not the tiered display name - two different tiers of the
     *  same creature are what the player sees as "the same enemy". */
    private int countSameEnemyNearby(String enemyName, float radius) {
        if (enemyName == null)
            return 0;
        float radiusSq = radius * radius;
        float px = player.getX();
        float py = player.getY();
        int count = 0;
        for (Pair<Float, EnemySprite> entry : enemies) {
            EnemySprite other = entry.getValue();
            if (other == null || other.getData() == null || !enemyName.equals(other.getData().getName()))
                continue;
            float dx = other.getX() - px;
            float dy = other.getY() - py;
            if (dx * dx + dy * dy <= radiusSq)
                count++;
        }
        return count;
    }

    private static BiomeData findBiomeByName(List<BiomeData> biomes, String name) {
        for (BiomeData b : biomes) {
            if (name.equals(b.name))
                return b;
        }
        return null;
    }

    private boolean spawn(EnemySprite sprite) {
        return spawn(sprite, null);
    }

    /** preferred (round 338): the offset from the player that handleMonsterSpawn() judged for its fog zone - tried
     *  first, then the usual random ones when it is blocked. */
    private boolean spawn(EnemySprite sprite, Vector2 preferred) {
        if (sprite == null)
            return false;
        Vector2 spawnPos = new Vector2(1, 1);
        for (int j = 0; j < 10; j++) {
            if (j == 0 && preferred != null) {
                spawnPos.set(preferred);
            } else {
                spawnPos.setLength(spawnDistance()); // round 339
                spawnPos.setAngleDeg(360 * rand.nextFloat());
            }
            for (int i = 0; i < 10; i++) {
                boolean enemyXIsBigger = sprite.getX() > player.getX();
                boolean enemyYIsBigger = sprite.getY() > player.getY();
                sprite.setX(player.getX() + spawnPos.x + (i * sprite.getWidth() * (enemyXIsBigger ? 1 : -1)));//maybe find a better way to get spawn points
                sprite.setY(player.getY() + spawnPos.y + (i * sprite.getHeight() * (enemyYIsBigger ? 1 : -1)));
                if (sprite.getData().flying || !WorldSave.getCurrentSave().getWorld().collidingTile(sprite.boundingRect())) {
                    enemies.add(Pair.of(globalTimer, sprite));
                    foregroundSprites.addActor(sprite);
                    return true;
                }
            }
        }
        return false;
    }

    /** Round 814: is this sprite on the map (WrathHunt.keep)? */
    public boolean hasEnemy(EnemySprite sprite) {
        for (Pair<Float, EnemySprite> pair : enemies)
            if (pair.getValue() == sprite)
                return true;
        return false;
    }

    /** Round 814: the Wrath leaves the map - off the enemy list at once (nothing can touch it), the sprite faded out. */
    public void removeWrathHunter(EnemySprite sprite, boolean fade) {
        if (!fade || sprite.getStage() == null) {
            removeEnemy(sprite);
            foregroundSprites.removeActor(sprite);
            return;
        }
        // Round 906: off the list without removeEnemy's removeAfterEffects, which took the actor on the next frame
        // (MapActor.act) and the fade never played.
        enemies.removeIf(pair -> pair.getValue() == sprite);
        long started = System.currentTimeMillis();
        sprite.addAction(com.badlogic.gdx.scenes.scene2d.actions.Actions.sequence(
                com.badlogic.gdx.scenes.scene2d.actions.Actions.fadeOut(1f),
                com.badlogic.gdx.scenes.scene2d.actions.Actions.run(() -> {
                    foregroundSprites.removeActor(sprite);
                    System.out.println("[TFR-Wrath] the hunter faded out in " + (System.currentTimeMillis() - started) + " ms");
                })));
    }

    // Territory Control (MOD_SCOPE.md #7): places a mage directly at a given world position
    // (a castle) rather than scattered near the player like every other spawn(...) overload here -
    // for TerritoryControl (a different package) to call. No collision retry loop since castles
    // sit in open territory; the mage's own movement (onActing's homing block) handles obstacles
    // once it's underway.
    public void spawnAt(EnemySprite sprite, Vector2 pos) {
        sprite.setX(pos.x);
        sprite.setY(pos.y);
        enemies.add(Pair.of(globalTimer, sprite));
        foregroundSprites.addActor(sprite);
    }

    private boolean spawn(EnemyData enemyData) {
        return spawn(enemyData, null);
    }

    private boolean spawn(EnemyData enemyData, Vector2 preferred) {
        if (enemyData == null)
            return false;
        // Round 347 (user: "it appears to be the same legend... Should never be 2 of the same on the map at
        // the same time"). Two Traxos were out at once on their day six - the weighted pick has no memory of
        // what is already roaming, and a legend lives legendLifetimeFactor times as long as an ordinary
        // roamer, so the window for a second roll to land on the same one is three times as wide. One of a
        // given legend at a time; a DIFFERENT legend is still free to appear.
        if (forge.adventure.util.RoamingChampions.isLegend(enemyData) && isLegendAlive(enemyData.name)) {
            System.out.println("[TFR-Legend] " + enemyData.name + " is already roaming - second sighting skipped");
            return false;
        }
        EnemySprite sprite = new EnemySprite(enemyData);
        boolean spawned = spawn(sprite, preferred);
        if (spawned && forge.adventure.util.RoamingChampions.isLegend(enemyData))
            onLegendSighted(sprite); // a quest's or the console's legend - the legend table places its own
        return spawned;

    }

    /**
     * Round 383: an autosave from the world map keeps the spot the player stands on. The player sprite writes its
     * position into the save's data only on a scene leave (or F5, which calls storePos() first) - so the autosave before
     * a duel or a door recorded wherever the player last LEFT the world map, and loading it put them back there, far
     * from where they were. Found while tracing the agent bridge's load-from-the-world-map ocean bug.
     * Round 981: and its picture is this spot too. The auto save never asked for one, so it carried the last menu or
     * inventory capture, from wherever that was. Every caller runs before the next scene is drawn.
     */
    private void autoSaveHere() {
        if (player != null)
            player.storePos();
        WorldSave.requestPreview();
        WorldSave.getCurrentSave().autoSave();
    }

    /** Round 377: the source the player was last within reach of - its id, for the one log line per zone change. */
    private String dungeonSourceZone = null;
    /** Round 383: the share of the land in dungeon reach is measured once per world - see logDungeonCoverage(). */
    private World dungeonCoverageLogged = null;

    /**
     * Round 383 (the user: "Enemy spawns are timed in real time, so fast time means fewer spawns per game day - should
     * increase with speed-up"). The spawn clock's step: game time, the way the day clock takes it - Speed-Up's
     * multiplier and the run key - so a game day sees the same rolls at any speed, up to spawnCrowded()'s limit.
     */
    private float spawnClock(float delta) {
        TuningData tuning = Config.instance().getTuningData();
        if (tuning == null || !tuning.spawnClockFollowsSpeedUp)
            return delta;
        float clock = fastTimeEnabled ? delta * fastTimeMultiplier() : delta;
        if (isRunKeyHeld())
            clock *= RUN_KEY_SPEED_MULTIPLIER;
        return clock;
    }

    /** Round 383: the crowd state last logged - one line when it turns, not one per roll. */
    private boolean spawnCrowdedLogged = false;

    /** Round 383: true while spawnCrowdLimit ordinary roamers stand within spawnCrowdRadiusTiles - the roll waits. */
    private boolean spawnCrowded() {
        TuningData tuning = Config.instance().getTuningData();
        if (tuning == null || tuning.spawnCrowdLimit <= 0 || player == null)
            return false;
        float radius = tuning.spawnCrowdRadiusTiles * Current.world().getTileSize();
        float radiusSq = radius * radius;
        int count = 0;
        for (Pair<Float, EnemySprite> pair : enemies) {
            EnemySprite e = pair.getValue();
            if (e.territoryTarget != null || e.legendExpiryDay >= 0 || e.wrathHunter) // round 814: nor the Wrath
                continue;
            if (e.pos().dst2(player.pos()) <= radiusSq)
                count++;
        }
        boolean crowded = count >= tuning.spawnCrowdLimit;
        if (crowded != spawnCrowdedLogged) {
            spawnCrowdedLogged = crowded;
            System.out.println("[TFR-SpawnBudget] " + (crowded ? count + " roamers within "
                    + Math.round(tuning.spawnCrowdRadiusTiles) + " tiles (limit " + tuning.spawnCrowdLimit + ") - rolls wait"
                    + (fastTimeEnabled ? " (Speed-Up on)" : "") : "the crowd thinned - rolls resume"));
        }
        return crowded;
    }

    /**
     * Round 377, dungeons as sources of enemies (util/DungeonSources - the user: "Think of dungeons as a source of
     * enemies and needs to be removed"), reweighted in round 383 (the user: "85% of spawns should come from dungeons and
     * the remaining 15% from the land. So if you clear out all the dungeons in an area, it will feel safe"). Once per
     * spawn roll, after the legend table: the active regular dungeons and caves in reach pull together (full near one,
     * fading out at dungeonSourceReachTiles, saturating at one, escalated by age - DungeonSources.totalWeight), and the
     * roll sends dungeonSourceShare x that pull
     * of their creatures - 0.85 beside one young dungeon, the fraction a coin flip. Each comes from a source drawn by
     * its pull: its color's before the first visit, its living inhabitants after, never a special one. No message on
     * screen - the "Find a Dungeon" quest explains it; the log says when the nearest source changes, and each creature.
     * True when one was placed.
     */
    private boolean rollDungeonSource(World world, List<BiomeData> biomes, float dungeonShare) {
        if (!forge.adventure.util.DungeonSources.isEnabled() || player == null)
            return false;
        if (dungeonCoverageLogged != world) {
            dungeonCoverageLogged = world;
            logDungeonCoverage(world, biomes);
        }
        List<forge.adventure.util.DungeonSources.Source> sources = forge.adventure.util.DungeonSources.inReach(world,
                player.getX() + player.getWidth() / 2f, player.getY() + player.getHeight() / 2f);
        float pull = forge.adventure.util.DungeonSources.totalWeight(sources);
        forge.adventure.util.DungeonSources.Source nearest = null;
        for (forge.adventure.util.DungeonSources.Source s : sources)
            if (nearest == null || s.distanceTiles < nearest.distanceTiles)
                nearest = s;
        String zone = nearest == null ? null : nearest.poi.getID();
        if (!java.util.Objects.equals(zone, dungeonSourceZone)) {
            if (nearest != null)
                System.out.println("[TFR-DungeonSource] nearest source " + nearest.poi.getDisplayName() + " ("
                        + Math.round(nearest.distanceTiles) + " tiles, standing " + nearest.ageDays + " day(s), x"
                        + nearest.escalation + ") - " + sources.size() + " in reach, pull " + pull);
            else
                System.out.println("[TFR-DungeonSource] out of reach of any dungeon source");
            dungeonSourceZone = zone;
        }
        if (sources.isEmpty() || pull <= 0f)
            return false;
        float share = Math.max(0f, dungeonShare); // round 384: 1 - the land's share here (landShareOn)
        float expected = share * pull;
        int count = (int) expected + (rand.nextFloat() < expected - (int) expected ? 1 : 0);
        boolean placed = false;
        for (int n = 0; n < count; n++) {
            forge.adventure.util.DungeonSources.Source source = forge.adventure.util.DungeonSources.draw(sources, rand);
            if (source == null)
                break;
            forge.adventure.util.DungeonSources.Pick pick = forge.adventure.util.DungeonSources.pick(world, source.poi,
                    SpawnTierWeighting.effectiveRank(Current.player().getStatistic().rank()), rand); // round 447
            if (pick == null)
                continue;
            EnemySprite sprite = placeFromSource(pick.enemy, source.poi, world, biomes);
            int ts = world.getTileSize();
            System.out.println("[TFR-DungeonSource] " + source.poi.getDisplayName() + " sends " + pick.enemy.getName()
                    + " (" + pick.enemy.getTieredDisplayName() + ") from " + pick.from
                    + (sprite == null ? " - no open ground on its way, not placed"
                            : " at (" + (int) (sprite.getX() / ts) + "," + (int) (sprite.getY() / ts) + "), "
                            + Math.round(sprite.pos().dst(player.pos()) / ts) + " tiles from the player")
                    + "; " + Math.round(source.distanceTiles) + " tiles off, standing " + source.ageDays
                    + " day(s), roll " + (n + 1) + " of " + count + " (expected " + expected + ")");
            placed |= sprite != null;
        }
        return placed;
    }

    /**
     * Round 383: a creature from a source "on its way out" - at its door when the player is within the ordinary spawn
     * distance of it, otherwise at the ordinary spawn distance from the player on the dungeon's side (within 35
     * degrees of the line to it), so the player meets it rather than it starting a screen or two away. Falls back to
     * the door.
     */
    private EnemySprite placeFromSource(EnemyData enemyData, forge.adventure.pointofintrest.PointOfInterest poi,
                                        World world, List<BiomeData> biomes) {
        TuningData tuning = Config.instance().getTuningData();
        int ts = world.getTileSize();
        float maxTiles = tuning == null ? 13f : tuning.spawnMaxTiles;
        Rectangle b = poi.getBoundingRectangle();
        float px = player.getX() + player.getWidth() / 2f;
        float py = player.getY() + player.getHeight() / 2f;
        float doorTiles = forge.adventure.util.DungeonSources.edgeDistanceTiles(poi, px, py, ts);
        if (doorTiles > maxTiles) {
            float toward = MathUtils.atan2(b.y + b.height / 2f - py, b.x + b.width / 2f - px);
            EnemySprite sprite = new EnemySprite(enemyData);
            for (int attempt = 0; attempt < 16; attempt++) {
                float angle = toward + (rand.nextFloat() * 2f - 1f) * 35f * MathUtils.degreesToRadians;
                float dist = spawnDistance();
                float x = px + dist * MathUtils.cos(angle) - sprite.getWidth() / 2f;
                float y = py + dist * MathUtils.sin(angle);
                if (landAt(world, biomes, x + sprite.getWidth() / 2f, y) == null)
                    continue;
                sprite.setX(x);
                sprite.setY(y);
                if (enemyData.flying || !world.collidingTile(sprite.boundingRect())) {
                    enemies.add(Pair.of(globalTimer, sprite));
                    foregroundSprites.addActor(sprite);
                    return sprite;
                }
            }
        }
        return placeAtDoor(enemyData, poi, world, biomes);
    }

    /**
     * Round 383: once per world (the first roll after a load or a new game), how much of the land lies in dungeon reach
     * - the check on the 85/15 budget, since a spot out of every source's reach only ever gets the land's 15%. Samples
     * every 4th tile of land (not roads, not water or other colliding ground).
     */
    private void logDungeonCoverage(World world, List<BiomeData> biomes) {
        long start = System.nanoTime();
        int ts = world.getTileSize();
        int land = 0, full = 0, partial = 0;
        float pullSum = 0f, landSum = 0f;
        Rectangle probe = new Rectangle(0, 0, ts / 2f, ts / 2f);
        for (int tx = 0; tx < world.getWidthInTiles(); tx += 4) {
            for (int ty = 0; ty < world.getHeightInTiles(); ty += 4) {
                float x = tx * ts + ts / 2f;
                float y = ty * ts + ts / 2f;
                if (landAt(world, biomes, x, y) == null)
                    continue;
                probe.setPosition(x - ts / 4f, y - ts / 4f);
                if (world.collidingTile(probe))
                    continue;
                land++;
                float sampleLand = landShareOn(landAt(world, biomes, x, y)); // round 384: this spot's split
                landSum += sampleLand;
                List<forge.adventure.util.DungeonSources.Source> in = forge.adventure.util.DungeonSources.inReach(world, x, y, false);
                if (in.isEmpty())
                    continue;
                pullSum += (1f - sampleLand) * forge.adventure.util.DungeonSources.totalWeight(in);
                boolean atFull = false;
                for (forge.adventure.util.DungeonSources.Source src : in)
                    atFull |= src.falloff >= 1f;
                if (atFull)
                    full++;
                else
                    partial++;
            }
        }
        float landShare = land == 0 ? 0f : landSum / land;
        float dungeonPerRoll = land == 0 ? 0f : pullSum / land;
        float total = dungeonPerRoll + landShare;
        System.out.println("[TFR-DungeonSource] coverage: " + land + " land samples - " + pct(full, land) + "% at full pull, "
                + pct(partial, land) + "% fading, " + pct(land - full - partial, land) + "% out of reach; per roll on average "
                + String.format(java.util.Locale.ROOT, "%.2f from dungeons + %.2f from the land (dungeons %.0f%%)",
                        dungeonPerRoll, landShare, total <= 0f ? 0f : 100f * dungeonPerRoll / total)
                + " in " + (System.nanoTime() - start) / 1_000_000 + "ms");
    }

    /**
     * Round 384 (the user: "I think 15% attribution to spawns from Terrain is good for the player, but low for other
     * areas" - Player 15%, Waste 25%, and on a color's land by the player's standing: Partner 15, Happy 20, Neutral 25,
     * Unhappy 30, War 40; the dungeons take the rest). The land's own pick's share of a roll on this land.
     */
    private static float landShareOn(String land) {
        TuningData t = Config.instance().getTuningData();
        if (t == null)
            return 1f;
        if ("player".equals(land))
            return t.landSpawnSharePlayer;
        if ("waste".equals(land) || "colorless".equals(land))
            return t.landSpawnShareWaste;
        if (land == null || !ColorReputation.isEnabled() || forge.adventure.util.LegendSpawns.colorLetterOf(land) == null)
            return t.landSpawnShareNeutral;
        switch (ColorReputation.getStatus(land)) {
            case PARTNER: return t.landSpawnSharePartner;
            case HAPPY: return t.landSpawnShareHappy;
            case UNHAPPY: return t.landSpawnShareUnhappy;
            case WAR: return t.landSpawnShareWar;
            default: return t.landSpawnShareNeutral;
        }
    }

    /** Round 384: the land under (x, y), world units, a road's bits left out - which color's land a road crosses. */
    private static String landUnder(World world, List<BiomeData> biomes, float x, float y) {
        int tx = (int) (x / world.getTileSize());
        int ty = (int) (y / world.getTileSize());
        if (tx < 0 || ty < 0 || tx >= world.getWidthInTiles() || ty >= world.getHeightInTiles())
            return null;
        int index = World.highestBiome(world.getBiome(tx, ty) & ~world.roadMask());
        return index >= 0 && index < biomes.size() ? biomes.get(index).name : null;
    }

    private static int pct(int part, int whole) {
        return whole <= 0 ? 0 : Math.round(100f * part / whole);
    }

    /** Round 377: a creature 1-3 tiles outside the place's footprint - on land (not a road, not off the map), not on a
     *  colliding tile, never right beside the player. Null when 16 tries find nowhere. */
    private EnemySprite placeAtDoor(EnemyData enemyData, forge.adventure.pointofintrest.PointOfInterest poi, World world,
                                    List<BiomeData> biomes) {
        Rectangle b = poi.getBoundingRectangle();
        float cx = b.x + b.width / 2f;
        float cy = b.y + b.height / 2f;
        float half = Math.max(b.width, b.height) / 2f;
        int ts = world.getTileSize();
        EnemySprite sprite = new EnemySprite(enemyData);
        for (int attempt = 0; attempt < 16; attempt++) {
            float dist = half + ts * (1f + 2f * rand.nextFloat());
            float angle = MathUtils.PI2 * rand.nextFloat();
            float x = cx + dist * MathUtils.cos(angle) - sprite.getWidth() / 2f;
            float y = cy + dist * MathUtils.sin(angle);
            if (landAt(world, biomes, x + sprite.getWidth() / 2f, y) == null)
                continue;
            float pdx = x - player.getX();
            float pdy = y - player.getY();
            if (pdx * pdx + pdy * pdy < 4f * ts * ts)
                continue;
            sprite.setX(x);
            sprite.setY(y);
            if (enemyData.flying || !world.collidingTile(sprite.boundingRect())) {
                enemies.add(Pair.of(globalTimer, sprite));
                foregroundSprites.addActor(sprite);
                return sprite;
            }
        }
        return null;
    }

    /** Round 375: every legend sighting, whichever path placed it - the day clock (round 350), the legend table's
     *  count and cooldown, and the announcement (round 239). */
    private void onLegendSighted(EnemySprite sprite) {
        sprite.legendExpiryDay = legendExpiryDayFromNow();
        forge.adventure.util.LegendSpawns.recordSighting(Current.world(), sprite.getData());
        announceLegendSighting(sprite);
    }

    /**
     * Round 375, the legend table (LegendSpawns - the user: "Legends have their own spawn-pool/table... pretty Rare",
     * and the best-of-3 fights gated behind Unhappy and War terrain). Once per spawn roll, before the ordinary pick: a
     * spot is drawn legends.json spawnMinTiles..spawnMaxTiles out and the land UNDER IT decides - a color at Unhappy or
     * War gives its chance, any other land none - so a legend only ever stands in hostile land, whatever the player is
     * standing on. Then the cooldown and the cap on legends alive, then the draw (least-sighted first, none already
     * roaming). Silent on a miss; one [TFR-LegendTable] line per hit. True when a legend was placed: that spends the roll.
     */
    private boolean rollLegendSighting(World world, List<BiomeData> biomes) {
        if (!forge.adventure.util.LegendSpawns.isEnabled() || player == null)
            return false;
        Vector2 offset = new Vector2(1, 1);
        offset.setLength(forge.adventure.util.LegendSpawns.spawnTiles(rand) * world.getTileSize());
        offset.setAngleDeg(360 * rand.nextFloat());
        String land = landAt(world, biomes, player.getX() + offset.x, player.getY() + offset.y);
        float chance = forge.adventure.util.LegendSpawns.chanceFor(land);
        if (chance <= 0f || rand.nextFloat() >= chance)
            return false;
        return drawLegend(world, biomes, land, offset, "roll hit in " + land + " ("
                + ColorReputation.getStatus(land).label + ", chance " + chance + ")", false);
    }

    /** Round 375: the legend table's draw for a land and its placement - the roll above, and the console's
     *  {@code legend <color>} with {@code force} (no cooldown, no cap on legends alive). */
    private boolean drawLegend(World world, List<BiomeData> biomes, String land, Vector2 offset, String where, boolean force) {
        List<EnemySprite> alive = getLegendSightings();
        if (!force && !forge.adventure.util.LegendSpawns.roomFor(alive.size())) {
            System.out.println("[TFR-LegendTable] " + where + " - " + alive.size() + " legend(s) already roaming, none sighted");
            return false;
        }
        if (!force && !forge.adventure.util.LegendSpawns.cooledDown(world)) {
            System.out.println("[TFR-LegendTable] " + where + " - cooling down until day "
                    + forge.adventure.util.LegendSpawns.nextSightingDay(world) + ", none sighted");
            return false;
        }
        java.util.Set<String> aliveNames = new java.util.HashSet<>();
        for (EnemySprite legend : alive)
            aliveNames.add(legend.getData().name);
        float rank = Current.player().getStatistic().rank();
        forge.adventure.util.LegendSpawns.Pick pick = forge.adventure.util.LegendSpawns.pick(world,
                forge.adventure.util.LegendSpawns.candidatesFor(land, rank, aliveNames), rand);
        if (pick == null) {
            System.out.println("[TFR-LegendTable] " + where + " - no legend fits this land at rank " + rank);
            return false;
        }
        System.out.println("[TFR-LegendTable] " + where + ": drew " + pick.enemy.name + " from " + pick.poolSize + " ("
                + pick.leastSeen + " at the fewest sightings, " + pick.fewestSightings + "; its share "
                + String.format("%.1f%%", 100f * pick.share) + ")");
        if (placeLegend(pick.enemy, offset, force ? null : land, world, biomes))
            return true;
        System.out.println("[TFR-LegendTable] no open ground for " + pick.enemy.name + " in " + land + " - not placed");
        return false;
    }

    /** Round 375, console: sight a legend of this color's pool now, on any open ground at the legend range - no chance
     *  roll, cooldown or cap (the one-of-each rule and the rank gate still hold). */
    public String forceLegendSighting(String color) {
        World world = WorldSave.getCurrentSave().getWorld();
        if (forge.adventure.util.LegendSpawns.colorLetterOf(color) == null)
            return "Command needs a color: white/blue/black/red/green";
        Vector2 offset = new Vector2(1, 1);
        offset.setLength(forge.adventure.util.LegendSpawns.spawnTiles(rand) * world.getTileSize());
        offset.setAngleDeg(360 * rand.nextFloat());
        boolean placed = drawLegend(world, world.getData().GetBiomes(), color, offset, "console legend " + color, true);
        return placed ? "A " + color + " legend was sighted - see forge.log [TFR-LegendTable]" : "No legend placed - see forge.log";
    }

    /** Round 375: the legend on the drawn spot, or on another spot at the same range in the same land - never in other
     *  terrain (a null land: any), never on a colliding tile. The ordinary spawn()'s nudging would drift it off the
     *  hostile ground. */
    private boolean placeLegend(EnemyData enemyData, Vector2 offset, String land, World world, List<BiomeData> biomes) {
        EnemySprite sprite = new EnemySprite(enemyData);
        Vector2 spot = new Vector2(offset);
        for (int attempt = 0; attempt < 12; attempt++) {
            if (attempt > 0) {
                spot.set(1, 1);
                spot.setLength(forge.adventure.util.LegendSpawns.spawnTiles(rand) * world.getTileSize());
                spot.setAngleDeg(360 * rand.nextFloat());
            }
            float x = player.getX() + spot.x;
            float y = player.getY() + spot.y;
            if (land != null && !land.equals(landAt(world, biomes, x + sprite.getWidth() / 2f, y)))
                continue;
            sprite.setX(x);
            sprite.setY(y);
            if (enemyData.flying || !world.collidingTile(sprite.boundingRect())) {
                enemies.add(Pair.of(globalTimer, sprite));
                foregroundSprites.addActor(sprite);
                onLegendSighted(sprite);
                return true;
            }
        }
        return false;
    }

    /** Round 375: the land a world position lies in - a biome's name, or null off the map and on a road (a road's layer
     *  index lies past the biomes: nobody's land). */
    private static String landAt(World world, List<BiomeData> biomes, float x, float y) {
        int tx = (int) (x / world.getTileSize());
        int ty = (int) (y / world.getTileSize());
        if (tx < 0 || ty < 0 || tx >= world.getWidthInTiles() || ty >= world.getHeightInTiles())
            return null;
        int index = World.highestBiome(world.getBiome(tx, ty));
        return index >= 0 && index < biomes.size() ? biomes.get(index).name : null;
    }

    /** Round 375: does this sighted legend chase the player now? It starts within legends.json chaseTiles and gives up
     *  past leashTiles, standing where it stopped. One log line per change. */
    private boolean legendGivesChase(EnemySprite legend) {
        float tile = Current.world().getTileSize();
        float dist = legend.pos().dst(player.pos());
        if (!legend.legendChasing && dist <= forge.adventure.util.LegendSpawns.chaseTiles() * tile) {
            legend.legendChasing = true;
            System.out.println("[TFR-Legend] " + legend.getData().getTieredDisplayName() + " sees the player "
                    + Math.round(dist / tile) + " tile(s) away - it gives chase");
        } else if (legend.legendChasing && dist > forge.adventure.util.LegendSpawns.leashTiles() * tile) {
            legend.legendChasing = false;
            System.out.println("[TFR-Legend] " + legend.getData().getTieredDisplayName()
                    + " lets the player go - it holds its ground again");
        }
        return legend.legendChasing;
    }

    /**
     * Round 239 (user: "I like the 'Legend sightings.' Let's implement that"). The frontier legends - the
     * oversized legend/commander cycle that roams hostile and unowned land (FrontierSpawns, round 142) - used
     * to arrive without a word; the only trace was a [TFR-Frontier] log line. Now the player is told which
     * legend and in which direction, a gold dot marks it on the corner minimap and the map view for as long
     * as it lives (GameHUD.updateMageMinimapMarkers, MapViewScene.enter), and it lives legendLifetimeFactor
     * times as long as an ordinary roamer (EnemySprite.getLifetime) so the sighting can be acted on.
     */
    private void announceLegendSighting(EnemySprite legend) {
        float dx = legend.getX() - player.getX();
        float dy = legend.getY() - player.getY();
        String direction = compassDirection(dx, dy);
        String name = legend.getData().getTieredDisplayName();
        int days = legendDaysLeft(legend);
        System.out.println("[TFR-Legend] sighting: " + name + " at (" + (int) legend.getX() + ", " + (int) legend.getY()
                + "), " + direction + " of the player, " + (int) Math.sqrt(dx * dx + dy * dy) + " units away, stays "
                + days + " day(s) - until day " + legend.legendExpiryDay);
        // Round 331: the plain black tint - this took the white tint with no color tag and drew white on the paper
        // (VeggieShark's v1.14 report). Round 350: the days it stays, counted down in the quest log.
        // Round 375: legends hold their ground now - the message says so.
        GameHUD.getInstance().addNotification("A legend has been sighted to the " + direction + ": " + name
                + "! It holds its ground for " + days + " day" + (days == 1 ? "" : "s") + " - a gold dot marks it on the map.");
    }

    /** Round 350 (the user: "give legends a day-based lifetime"): the day a legend sighted now moves on -
     *  TuningData.legendLifetimeDays whole days from today, at least one. */
    private static int legendExpiryDayFromNow() {
        TuningData tuning = Config.instance().getTuningData();
        int days = tuning == null ? 3 : Math.max(1, tuning.legendLifetimeDays);
        return Current.world().getCurrentDay() + days;
    }

    /** Round 350: whole days until this legend moves on - 0 on its last (it leaves with the next step), -1 for a
     *  sprite on the travel-time clock. The quest log's legend rows read it. */
    public static int legendDaysLeft(EnemySprite legend) {
        if (legend == null || legend.legendExpiryDay < 0 || Current.world() == null)
            return -1;
        return Math.max(0, legend.legendExpiryDay - Current.world().getCurrentDay());
    }

    /** Round 239's compass, shared since round 350 by the sighting message and the quest log (round 668: and LevelPlaces). */
    public static String compassDirection(float dx, float dy) {
        String[] compass = {"east", "north-east", "north", "north-west", "west", "south-west", "south", "south-east"};
        float degrees = (com.badlogic.gdx.math.MathUtils.atan2(dy, dx) * com.badlogic.gdx.math.MathUtils.radiansToDegrees + 360f) % 360f;
        return compass[Math.round(degrees / 45f) % 8];
    }

    /** Round 350: which way this legend lies from the player right now - live, where the sighting's was a snapshot. */
    public String directionFromPlayer(EnemySprite legend) {
        if (legend == null || player == null)
            return "";
        return compassDirection(legend.getX() - player.getX(), legend.getY() - player.getY());
    }

    /** Round 347: is this exact catalog entry already roaming as a legend? Matched on EnemyData.name, the
     *  catalog key RoamingChampions/FrontierSpawns select on - not getName(), which is the display name and
     *  would read "Karona, False God" for the entry called "Karona (Boss)". Territory mages are skipped: a
     *  dispatched attack mage is not a sighting and never blocks one. */
    private boolean isLegendAlive(String catalogName) {
        if (catalogName == null)
            return false;
        for (Pair<Float, EnemySprite> pair : enemies) {
            EnemySprite mob = pair.getValue();
            if (mob == null || mob.getData() == null || mob.territoryTarget != null)
                continue;
            if (catalogName.equals(mob.getData().name) && forge.adventure.util.RoamingChampions.isLegend(mob.getData()))
                return true;
        }
        return false;
    }

    /** Round 239: the frontier legends alive on the overworld right now, for the map view's gold dots - the
     *  same reason getTerritoryMages() exists (the enemy list is not visible from the scene package). */
    /** Round 484: a pillaged town's raiders on the map (EnemySprite.pillageTown) - all of them for a null id. */
    public List<EnemySprite> getPillageRaiders(String townId) {
        List<EnemySprite> raiders = new ArrayList<>();
        for (Pair<Float, EnemySprite> pair : enemies) {
            EnemySprite mob = pair.getValue();
            if (mob != null && mob.pillageTown != null && (townId == null || townId.equals(mob.pillageTown)))
                raiders.add(mob);
        }
        return raiders;
    }

    /** Round 484: the pillage is over - its raiders leave the map. */
    public void removePillageRaiders(String townId) {
        for (EnemySprite raider : getPillageRaiders(townId)) {
            foregroundSprites.removeActor(raider);
            removeEnemy(raider);
        }
    }

    /** Round 484: the compass direction from the player to a world position (the quest log's pillage rows). */
    public String directionFromPlayer(float x, float y) {
        if (player == null)
            return "";
        return compassDirection(x - player.getX(), y - player.getY());
    }

    public List<EnemySprite> getLegendSightings() {
        List<EnemySprite> legends = new ArrayList<>();
        for (Pair<Float, EnemySprite> pair : enemies) {
            EnemySprite mob = pair.getValue();
            if (mob != null && mob.territoryTarget == null && forge.adventure.util.RoamingChampions.isLegend(mob.getData()))
                legends.add(mob);
        }
        return legends;
    }

    // Round 339 (user: "tweak spawn spot: 3 to 13 tiles"): how far from the player a roaming enemy appears - a random
    // distance in settings.json spawnMinTiles..spawnMaxTiles, at a random angle. Was 1-4 sixths of the screen height,
    // 2.8-11.25 tiles at the 270 px design height. Quest sprites take the same span times their own multiplier.
    private float spawnDistance() {
        TuningData tuning = Config.instance().getTuningData();
        float min = tuning == null ? 3f : tuning.spawnMinTiles;
        float max = tuning == null ? 13f : Math.max(min, tuning.spawnMaxTiles);
        return Current.world().getTileSize() * (min + (max - min) * rand.nextFloat());
    }

    private boolean spawnQuestSprite(EnemySprite sprite, float distanceMultiplier){
        if (sprite == null)
            return false;
        Vector2 spawnPos = new Vector2(1, 1);
        for (int j = 0; j < 10; j++) {
            spawnPos.setLength(spawnDistance() * distanceMultiplier); // round 339: the same span, times the quest's own factor
            spawnPos.setAngleDeg(360 * rand.nextFloat());
            for (int i = 0; i < 10; i++) {
                boolean enemyXIsBigger = sprite.getX() > player.getX();
                boolean enemyYIsBigger = sprite.getY() > player.getY();
                sprite.setX(player.getX() + spawnPos.x + (i * sprite.getWidth() * (enemyXIsBigger ? 1 : -1)));//maybe find a better way to get spawn points
                sprite.setY(player.getY() + spawnPos.y + (i * sprite.getHeight() * (enemyYIsBigger ? 1 : -1)));
                if (sprite.getData().flying || !WorldSave.getCurrentSave().getWorld().collidingTile(sprite.boundingRect())) {
                    enemies.add(Pair.of(globalTimer, sprite));
                    foregroundSprites.addActor(sprite);
                    // Was the last completely silent world-map spawn source (2026-08-27) -
                    // Hunt-quest targets land here via AdventureQuestController.getQuestSprites().
                    System.out.println("[TFR-Spawn] quest-sprite " + sprite.getData().getName()
                            + " (tier=" + sprite.getData().tier + ", shown=\""
                            + sprite.getData().getTieredDisplayName() + "\")");
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public void draw() {
        background.setPlayerPos(player.getX(), player.getY());
        //spriteGroup.setCullingArea(new Rectangle(player.getX()-getViewport().getWorldHeight()/2,player.getY()-getViewport().getWorldHeight()/2,getViewport().getWorldHeight(),getViewport().getWorldHeight()));
        super.draw();
    }

    public void enterSpawnPOI(){
        enterSpawnPOI = true; //On a new game, we want to automatically enter spawn POI the player overlaps with.
        showGlobalEffectDialog = true;
        shownBiomeEffect = null;
    }

    /** Returns true once after a new game starts, when the plane-wide effect should be shown. */
    public boolean consumeGlobalEffectDialog() {
        boolean show = showGlobalEffectDialog;
        showGlobalEffectDialog = false;
        return show;
    }

    private BiomeData getBiome() {
        return GameScene.instance().getBiomeDataByPosition(biomePosition.set(player.getX(), player.getY()));
    }

    /** Returns the biome at the world position stored when the player last left the world map. */
    public BiomeData getStoredBiome() {
        return GameScene.instance().getBiomeDataByPosition(biomePosition.set(Current.player().getWorldPosX(), Current.player().getWorldPosY()));
    }

    private void handleBiomeEffect(float delta) {
        BiomeData biome = getBiome();
        EffectData biomeEffect = biome == null ? null : biome.effect;
        if (biomeEffect != nextBiomeEffect) {
            nextBiomeEffect = biomeEffect;
            nextBiomeEffectTimer = 0;
        }
        if (biomeEffect == null || biomeEffect == shownBiomeEffect)
            return;
        nextBiomeEffectTimer += delta;
        //Notifications queue, so waiting avoids showing an effect after the player has left its biome.
        if (nextBiomeEffectTimer < biomeEffectDelay || GameHUD.getInstance().isShowingNotification())
            return;
        shownBiomeEffect = biomeEffect;
        GameHUD.getInstance().addNotification(biomeEffect.getIntro(Forge.getLocalizer().getMessage("lblBiomeEffectDescription"))
                + "\n" + biomeEffect.getEnemySideDescription());
    }

    public PointOfInterestMapSprite getMapSprite(PointOfInterest poi) {
        if (poi == null)
            return null;
        for (Actor actor : foregroundSprites.getChildren()) {
            if (actor.getClass() == PointOfInterestMapSprite.class) {
                PointOfInterestMapSprite point = (PointOfInterestMapSprite) actor;
                if (poi == point.getPointOfInterest() && poi.getPosition() == point.getPointOfInterest().getPosition())
                    return point;
            }
        }
        return null;
    }

    @Override
    public void enter() {
        if (pendingVictoryMessage != null) { // round 105: victory earned inside a castle map
            String won = pendingVictoryMessage;
            pendingVictoryMessage = null;
            showGameWonDialog(won);
        }
        if (pendingDefeatMessage != null) { // round 209: the run ended while inside a POI map
            String lost = pendingDefeatMessage;
            pendingDefeatMessage = null;
            showGameLostDialog(lost);
        }
        // Round 210: dropped, not shown, when the run is already over - advFreezePlayerControls is
        // set by the defeat dialog just above, and a warning about the thing that already happened
        // must never land on top of it.
        if (pendingStarWarningMessage != null) {
            String warn = pendingStarWarningMessage;
            pendingStarWarningMessage = null;
            if (!Forge.advFreezePlayerControls)
                showStarTownWarning(warn);
        }
        getPlayerSprite().LoadPos();
        getPlayerSprite().setMovementDirection(Vector2.Zero);
        if (enterSpawnPOI) {
            enterSpawnPOI = false;
            PointOfInterest poi = Current.world().findPointsOfInterest("Spawn");
            if (poi != null) { //shouldn't be null
                WorldStage.getInstance().loadPOI(poi);
                // adjust player sprite to prevent triggering the poi collision point when leaving the spawn on New Game
                WorldStage.getInstance().getPlayerSprite().storePos(poi.getPosition().x, poi.getPosition().y + 18f);
            }
        }
        else {
            collidingPoint = null;
            for (Actor actor : foregroundSprites.getChildren()) {
                if (!(actor instanceof PointOfInterestMapSprite)) {
                    continue;
                }
                PointOfInterestMapSprite point = (PointOfInterestMapSprite) actor;
                if (player.collideWith(point.getBoundingRect())) {
                    collidingPoint = point;
                    break;
                }
            }
        }
        setBounds(WorldSave.getCurrentSave().getWorld().getWidthInPixels(), WorldSave.getCurrentSave().getWorld().getHeightInPixels());
        GridPoint2 pos = background.translateFromWorldToChunk(player.getX(), player.getY());
        background.loadChunk(pos.x, pos.y);
        if (!enterSpawnPOI && !Forge.advFreezePlayerControls)
            forge.adventure.util.LevelPlaces.check("overworld entered"); // round 668: a level just reached, or a load
        forge.adventure.util.Ironman.onWorldEntered(); // round 1113: a new run's first save; round 1115: an ended run's dialog
        super.enter();
    }

    /** Round 121: replays a town's discovery burst when the player walks back out of it - see WorldBackground.flashDiscoveryAround(). */
    public void flashDiscoveryAround(PointOfInterest poi) {
        if (background != null)
            background.flashDiscoveryAround(poi);
    }

    /** Round 124: the Torch pulse - see WorldBackground.pulseVision(); returns the flared radius in tiles (0 = nothing done). */
    public int pulseVision(float multiplier, float seconds, int maxRadiusTiles) {
        return background != null ? background.pulseVision(multiplier, seconds, maxRadiusTiles) : 0;
    }

    @Override
    public void leave() {
        getPlayerSprite().storePos();
        background.dispose();
    }

    @Override
    public void load(SaveFileData data) {
        try {
            clearCache();
            showGlobalEffectDialog = false;
            MapStage.getInstance().clearIsInMap();
            GameHUD.getInstance().clearNotifications();
            // Round 711: the notice log comes back with the save (see save()). Its own try - this method's catch below is
            // silent, and a bad log must not cost the enemies, nor the other way round.
            try {
                GameHUD.getInstance().restoreNoticeLog(data.containsKey("noticeLog") ? (List<String>) data.readObject("noticeLog") : null);
            } catch (Exception e) {
                System.err.println("[TFR-Notices] restoring the notice log failed: " + e);
            }
            List<Float> timeouts = (List<Float>) data.readObject("timeouts");
            List<String> names = (List<String>) data.readObject("names");
            List<Float> x = (List<Float>) data.readObject("x");
            List<Float> y = (List<Float>) data.readObject("y");
            List<String> questStageIDs = (List<String>) data.readObject("questStageIDs");
            // Both absent on a save predating mage persistence (see save() below) - such a save's
            // mages simply load the old way, as plain roaming monsters.
            List<String> territoryColors = data.containsKey("territoryColors") ? (List<String>) data.readObject("territoryColors") : null;
            List<String> territoryTargetIds = data.containsKey("territoryTargetIds") ? (List<String>) data.readObject("territoryTargetIds") : null;
            // Absent on a save predating the mage-persists-on-loss change - defaults to "never
            // engaged" (-1), same as a freshly-dispatched mage.
            List<Integer> lastDuelDays = data.containsKey("lastDuelDays") ? (List<Integer>) data.readObject("lastDuelDays") : null;
            // Round 350: a legend's expiry DAY - absent on older saves, where a legend in flight starts a fresh day lifetime.
            List<Integer> legendExpiryDays = data.containsKey("legendExpiryDays") ? (List<Integer>) data.readObject("legendExpiryDays") : null;
            // Round 422: the opening-wave flag - absent on older saves, where every mage counts toward the cap.
            List<Boolean> openingMages = data.containsKey("openingMages") ? (List<Boolean>) data.readObject("openingMages") : null;
            // Round 484: a pillaged town's raiders (EnemySprite.pillageTown) - absent on older saves.
            List<String> pillageTowns = data.containsKey("pillageTowns") ? (List<String>) data.readObject("pillageTowns") : null;
            for (int i = 0; i < timeouts.size(); i++) {
                // Null-guard (2026-08-13, Challenger-rename companion): an unresolvable saved name
                // previously hit `new EnemySprite(null)` -> NPE swallowed by this method's empty
                // catch, silently dropping EVERY remaining roaming enemy plus the globalTimer read.
                // Reachable via stale saves after a nameOverride change (e.g. pre-rename saves
                // stored "Challenger", which only resolved through the override fallback).
                EnemyData resolved = WorldData.getEnemy(names.get(i));
                if (resolved == null) {
                    System.err.println("[TFR-RoamLoad] dropping unresolvable roaming enemy \"" + names.get(i)
                            + "\" from save (renamed or removed from enemies.json?)");
                    continue;
                }
                // Round 264: NO scale override here. What stood here forced `resolved.scale = 1.0f`
                // for every territory mage, as the companion to a clone TerritoryControl.dispatch()
                // made on 2026-08-26 - back when `scale` meant "this creature is deliberately drawn
                // big" and 1.0 meant "ordinary size". Round 178 inverted that: `scale` is now the
                // NORMALIZING factor, art x scale = the hero's body, so 1.0 means "draw this art
                // raw". Round 178 removed the override from dispatch() for exactly that reason and
                // missed this copy, so a mage drew correctly when it set out and was inflated by
                // 1/scale the moment it came back from a save - which, with autosave on the day
                // tick, is nearly always. The user saw it colour by colour, in proportion to each
                // mage's own scale: a 16px wizard (1.08) looked right, a 124px dragon (0.30) was
                // three times too big. The sprite is built from the template's own normalized scale
                // now, exactly like a freshly dispatched one.
                EnemySprite sprite = new EnemySprite(resolved);
                sprite.setX(x.get(i));
                sprite.setY(y.get(i));
                sprite.questStageID = questStageIDs.get(i);
                if (sprite.questStageID != null)
                    AdventureQuestController.instance().rematchQuestSprite(sprite);
                if (lastDuelDays != null && i < lastDuelDays.size() && lastDuelDays.get(i) != null)
                    sprite.lastDuelDay = lastDuelDays.get(i);
                if (legendExpiryDays != null && i < legendExpiryDays.size() && legendExpiryDays.get(i) != null)
                    sprite.legendExpiryDay = legendExpiryDays.get(i);
                else if (forge.adventure.util.RoamingChampions.isLegend(resolved))
                    sprite.legendExpiryDay = legendExpiryDayFromNow(); // round 350: a legend saved before the day clock
                if (pillageTowns != null && i < pillageTowns.size())
                    sprite.pillageTown = pillageTowns.get(i); // round 484
                if (territoryTargetIds != null && i < territoryTargetIds.size() && territoryTargetIds.get(i) != null) {
                    // WorldSave.load() loads World (and its POIs) before this method runs, so the
                    // id resolves against the same world state the save captured. If it somehow
                    // doesn't resolve, the mage degrades to a plain roaming monster (the same
                    // no-op-on-stale-state stance TerritoryControl.onMageArrived() already takes)
                    // rather than failing the whole load.
                    String targetId = territoryTargetIds.get(i);
                    for (PointOfInterest poi : WorldSave.getCurrentSave().getWorld().getAllPointOfInterest()) {
                        if (targetId.equals(poi.getID())) {
                            sprite.territoryTarget = poi;
                            sprite.territoryColor = territoryColors != null && i < territoryColors.size() ? territoryColors.get(i) : null;
                            sprite.openingMage = openingMages != null && i < openingMages.size() && Boolean.TRUE.equals(openingMages.get(i));
                            break;
                        }
                    }
                }
                enemies.add(Pair.of(timeouts.get(i), sprite));
                foregroundSprites.addActor(sprite);
            }
            // Round 173 (code review G6): a guard saved in the middle of its fight lost it - see save().
            // Its own try: this method's catch below is silent, and a failure here must not cost the
            // global timer read, nor the other way round.
            try {
                RoamingGuardRuntime.resolveInterruptedDuels(enemies);
            } catch (Exception e) {
                System.err.println("[TFR-RoamGuard] resolving an interrupted guard fight failed: " + e);
            }
            // Round 998: the mage that waited at the Capitol (or was in its duel) when the save was taken - see save().
            // Its own try, like the guard fight's above. A save from before this round has no keys: none pending.
            try {
                CapitolDefenseSave.Pending capitol = CapitolDefenseSave.read(data, WorldData::getEnemy);
                if (capitol != null) {
                    EnemySprite mage = new EnemySprite(capitol.data);
                    mage.territoryColor = capitol.color;
                    for (PointOfInterest poi : WorldSave.getCurrentSave().getWorld().getAllPointOfInterest()) {
                        if (TownRestoration.CAPITOL_POI_NAME.equals(poi.getData().name)) {
                            mage.territoryTarget = poi;
                            break;
                        }
                    }
                    TerritoryControl.restorePendingCapitolDefense(mage);
                }
            } catch (Exception e) {
                System.err.println("[TFR-CapitolDefense] restoring the waiting Capitol mage failed: " + e);
            }
            globalTimer = data.readFloat("globalTimer");
            BiomeData biome = getStoredBiome();
            shownBiomeEffect = biome == null ? null : biome.effect;
        } catch (Exception e) {

        }
    }

    /** Round 126: see GameStage.cancelPendingActions(). */
    @Override
    public void cancelPendingActions() {
        super.cancelPendingActions();
        currentMob = null;
        currentMobIsCapitolDefense = false;
        currentMobIsTownAssault = false;
        currentMobTreasureRegion = -1; // round 478
    }

    public void clearCache() {
        // Round 126: every load and every new game passes through here - drop whatever match
        // result or defeat follow-up is still waiting on either stage before the new game exists.
        cancelPendingActions();
        MapStage.getInstance().cancelPendingActions();
        // Round 934 (Fable P3-29): the deferred victory, defeat and one-away splashes belong to the game being left; kept,
        // a load or New Game+ showed the old one at the new game's first world-map entry.
        pendingVictoryMessage = null;
        pendingDefeatMessage = null;
        pendingStarWarningMessage = null;
        // Round 129: same treatment for a floating pickup label caught mid-animation by the load.
        clearStatusMessages();
        MapStage.getInstance().clearStatusMessages();
        for (Pair<Float, EnemySprite> enemy : enemies)
            foregroundSprites.removeActor(enemy.getValue());
        enemies.clear();
        // Resource spawn actors are also stale now - drop them and let the next tick rebuild from
        // whatever spawn list the incoming world state carries.
        for (Actor actor : resourceSpawnActors)
            foregroundSprites.removeActor(actor);
        resourceSpawnActors.clear();
        ResourceSpawns.forceResync();
        // Round 145: guard actors belong to the world we are leaving. The ROSTER is persisted and
        // reloaded with the player; only the live sprites and any in-flight duel are dropped here.
        RoamingGuardRuntime.reset(foregroundSprites);
        // Session-static state in the mod's world-level helpers (2026-09-02 review): neither is
        // persisted, both must forget the previous run/save here.
        DungeonRotation.resetSessionState();
        MapMarkerRefresh.resetSessionState(); // round 190: the shared marker-refresh batch baseline
        forge.adventure.util.TreasureHunt.resetSessionState(); // round 478
        forge.adventure.util.WrathHunt.resetSessionState(); // round 814
        forge.adventure.util.StreakBounty.resetSessionState(); // round 943
        World.resetVisionLog(); // round 790: [TFR-Vision] prints once per load
        treasureActorsStamp = -1;
        forge.adventure.util.TownPillage.resetSessionState(); // round 484
        forge.adventure.util.LevelPlaces.resetSessionState(); // round 716: a spot-less place is logged once per load
        // Round 711: the notice log travels in the save now, so a new game must not inherit (and then save) the last
        // game's - World generation reaches here before the player and the Ring's gifts exist. A load clears it too
        // and then restores its own (load()).
        GameHUD.getInstance().clearNotifications();
        // Round 188, user: "The Speed up and Wait seems to persist on load. I save, then check
        // them, when I load they are checked still, even though they were not checked before save."
        // Both are HUD toggles over session state on this singleton - neither is written to the
        // save - so loading a save left whatever the previous session had switched on still
        // running, and the clock either raced or sat waiting in a save that never asked for it.
        // They belong with the rest of the not-persisted state cleared here.
        waitingForTime = false;
        fastTimeEnabled = false;
        debugSkipDays = 0; // round 906: the console's "days skip" must not run on in the next save
        TerritoryControl.clearPendingCapitolDefense();
        TerritoryControl.resetSessionState(); // round 123 review S2-5: per-session territory caches must not outlive the save
        background.clear();
        player = null;
        // A loaded save's first tile should always get its own log line, not get silently
        // suppressed by matching whatever biome name/modifier happened to be logged last in a
        // previous session on this same long-lived singleton (see territorySpeedModifier()'s own
        // comment).
        lastLoggedSpeedBiome = null;
        lastLoggedSpeedModifier = Float.NaN;
    }

    @Override
    public SaveFileData save() {
        SaveFileData data = new SaveFileData();
        List<Float> timeouts = new ArrayList<>();
        List<String> names = new ArrayList<>();
        List<Float> x = new ArrayList<>();
        List<Float> y = new ArrayList<>();
        List<String> questStageIDs = new ArrayList<>();
        // Territory Control (MOD_SCOPE.md #7): a mage's target/color must survive a save/load, or
        // a mid-flight mage comes back as an ordinary roaming monster - it stops seeking its town
        // (the seek branch in onActing() requires territoryTarget != null), starts homing on the
        // player instead, and loses its despawn-timer exemption (its spawn-time timeout plus
        // getLifetime()'s 20s floor has usually already elapsed by load, so it vanishes almost
        // immediately) - the announced attack silently never resolves. The target is stored by its
        // POI id (PointOfInterest.getID(), stable across save/load - derived from position+name+map,
        // which only change via transformInto(), and a capture removes the mage before that) and
        // re-resolved against the freshly-loaded world in load() below.
        List<String> territoryColors = new ArrayList<>();
        List<String> territoryTargetIds = new ArrayList<>();
        // Per-mage cooldown (MOD_SCOPE.md #7 mage-persistence change) - see EnemySprite.lastDuelDay.
        List<Integer> lastDuelDays = new ArrayList<>();
        // Round 350: a legend's day clock (EnemySprite.legendExpiryDay) - without it every legend in flight would
        // start its days over on each load.
        List<Integer> legendExpiryDays = new ArrayList<>();
        List<Boolean> openingMages = new ArrayList<>(); // round 422
        List<String> pillageTowns = new ArrayList<>(); // round 484
        for (Pair<Float, EnemySprite> enemy : enemies) {
            if (enemy.getValue().wrathHunter)
                continue; // round 814: the Wrath lives on the World (WrathHunt rebuilds it), not in this list
            timeouts.add(enemy.getKey());
            // Raw name field, NOT getName() (2026-08-13 holistic review, pre-existing bug): the 3
            // Arena champions share nameOverride "Challenger", and getName() prefers the override -
            // so all three saved as "Challenger" and load()'s WorldData.getEnemy() lookup (raw-name
            // pass first, nameOverride fallback second) resolved every one of them back to the
            // FIRST match, silently swapping a roaming Challenger 21/22 into Challenger 20 with its
            // deck/rewards. The raw name round-trips exactly; old saves that already stored an
            // override string still resolve through the same fallback they always used.
            String rawName = enemy.getValue().getData().name;
            // Round 643: a family enemy at another tier than its own saves as "Name|Tier" (EnemyTiers.saveName).
            names.add(forge.adventure.util.EnemyTiers.saveName(enemy.getValue().getData(),
                    rawName != null && !rawName.isEmpty() ? rawName : enemy.getValue().getData().getName()));
            x.add(enemy.getValue().getX());
            y.add(enemy.getValue().getY());
            questStageIDs.add(enemy.getValue().questStageID);
            territoryColors.add(enemy.getValue().territoryColor);
            territoryTargetIds.add(enemy.getValue().territoryTarget == null ? null : enemy.getValue().territoryTarget.getID());
            lastDuelDays.add(enemy.getValue().lastDuelDay);
            legendExpiryDays.add(enemy.getValue().legendExpiryDay);
            openingMages.add(enemy.getValue().openingMage);
            pillageTowns.add(enemy.getValue().pillageTown);
        }
        // Round 173 (code review G6, user: "should lose the fight"): the mage a roaming guard is fighting
        // right now was pulled off `enemies` at the gate, so a save taken mid-fight - the watched fight's
        // own autosave, any autosave inside a simulation window, a manual save - left it out: reloaded,
        // the attack had vanished and the guard walked home unhurt. It is written back at the gate here,
        // and the guard carries inDuel, so load() scores the unfinished fight as the guard's loss and
        // this mage walks on into the town (RoamingGuardRuntime.resolveInterruptedDuels()).
        EnemySprite duelling = RoamingGuardRuntime.duellingMage();
        if (duelling != null && duelling.getData() != null) {
            boolean listed = false;
            for (Pair<Float, EnemySprite> enemy : enemies)
                listed |= enemy.getValue() == duelling;
            if (!listed) {
                timeouts.add(globalTimer);
                String rawName = duelling.getData().name;
                // Round 906: "Name|Tier" as the main loop writes it, so a tiered mage keeps its tier through a reload.
                names.add(forge.adventure.util.EnemyTiers.saveName(duelling.getData(),
                        rawName != null && !rawName.isEmpty() ? rawName : duelling.getData().getName()));
                x.add(duelling.getX());
                y.add(duelling.getY());
                questStageIDs.add(duelling.questStageID);
                territoryColors.add(duelling.territoryColor);
                territoryTargetIds.add(duelling.territoryTarget == null ? null : duelling.territoryTarget.getID());
                lastDuelDays.add(duelling.lastDuelDay);
                legendExpiryDays.add(duelling.legendExpiryDay);
                openingMages.add(duelling.openingMage);
                pillageTowns.add(duelling.pillageTown);
            }
        }
        data.storeObject("timeouts", timeouts);
        data.storeObject("names", names);
        data.storeObject("x", x);
        data.storeObject("y", y);
        data.storeObject("questStageIDs", questStageIDs);
        data.storeObject("territoryColors", territoryColors);
        data.storeObject("lastDuelDays", lastDuelDays);
        data.storeObject("legendExpiryDays", legendExpiryDays);
        data.storeObject("openingMages", openingMages);
        data.storeObject("pillageTowns", pillageTowns);
        data.storeObject("territoryTargetIds", territoryTargetIds);
        // Round 998 (Fable 2026-11-02 P1-2's last note): the mage waiting at the Capitol lived only in a static field,
        // so a save and quit while it waited lost the attack. Its duel's own autosave (startForcedCapitolDuel) is taken
        // after the mage left the queue, so the mage in a running Capitol duel is written too: a quit mid-duel brings the
        // duel back on load instead of erasing it. load() queues it again (CapitolDefenseSave).
        EnemySprite capitolMage = TerritoryControl.pendingCapitolDefenseMage();
        if (capitolMage == null && currentMobIsCapitolDefense)
            capitolMage = currentMob;
        if (capitolMage != null && capitolMage.getData() != null) {
            String rawName = capitolMage.getData().name;
            CapitolDefenseSave.write(data, forge.adventure.util.EnemyTiers.saveName(capitolMage.getData(),
                    rawName != null && !rawName.isEmpty() ? rawName : capitolMage.getData().getName()), capitolMage.territoryColor);
        }
        data.store("globalTimer", globalTimer);
        data.storeObject("noticeLog", GameHUD.getInstance().exportNoticeLog()); // round 711: the notice log (load() restores it)
        return data;
    }

    @Override
    public Viewport getViewport() {
        return super.getViewport();
    }


    public void removeNearestEnemy() {
        float shortestDist = Float.MAX_VALUE;
        EnemySprite enemy = null;
        for (Pair<Float, EnemySprite> pair : enemies) {
            float dist = pair.getValue().pos().sub(player.pos()).len();
            if (dist < shortestDist) {
                shortestDist = dist;
                enemy = pair.getValue();
            }
        }
        if (enemy != null) {
            enemy.playEffect(Paths.EFFECT_KILL);
            removeEnemy(enemy);
            player.playEffect(Paths.TRIGGER_KILL);
        }
    }

    /** The POI the arrow points at, or null when it follows an enemy or nothing. A tracked quest keeps one objective until it is done, then moves to the nearest left. */
    public PointOfInterest getNavigationPOI() {
        AdventurePlayer player = Current.player();
        for (AdventureQuestData adq : player.getQuests()) {
            if (!adq.isTracked)
                continue;
            PointOfInterest destination = player.getNavigationTarget();
            if (destination == null || adq.getActiveStages().stream().noneMatch(stage -> stage.hasValidPOI(destination)))
                player.setNavigationTarget(adq.getClosestValidPOI(getPlayerSprite().getCenter()));
            break;
        }
        return player.getNavigationTarget();
    }

    private void drawNavigationArrow() {
        Vector2 navDirection = null;
        PointOfInterest destination = getNavigationPOI();
        for (AdventureQuestData adq : Current.player().getQuests()) {
            if (adq.isTracked && destination == null) {
                if (adq.getTargetEnemySprite() == null
                        && adq.getActiveStages().size() > 0
                        && adq.qualifiesForDetachedQuest(adq.getActiveStages().get(0))) {
                    AdventureQuestStage brokenStage = adq.getActiveStages().get(0);
                    adq.fixOrphanedHuntQuest(brokenStage);
                    AdventureQuestController.instance().addQuestSprites(brokenStage);
                    // When we first load, we will not do this in time to actually spawn the sprite
                    // until the next loop, but as soon as the player moves, if the On the Hunt quest
                    // is tracked, we will immediately point to that sprite
                }

                if (adq.getTargetEnemySprite() != null) {
                    EnemySprite target = adq.getTargetEnemySprite();
                    for (int i = 0; i < enemies.size(); i++) {
                        EnemySprite sprite = enemies.get(i).getValue();
                        if (sprite.equals(target)) {
                            navDirectionVec.set(adq.getTargetEnemySprite().getCenter()).sub(player.getCenter());
                            navDirection = navDirectionVec;
                        }
                    }
                }
                break;
            }
        }
        if (destination != null)
            navDirection = navDirectionVec.set(destination.getCenter()).sub(player.getCenter());
        if (navDirection != null) {
            navArrow.navTargetAngle = navDirection.angleDeg();
            navArrow.setVisible(true);
            navArrow.setPosition(getPlayerSprite().getX() + (getPlayerSprite().getWidth() / 2), getPlayerSprite().getY() + (getPlayerSprite().getHeight() / 2));
        } else {
            navArrow.setVisible(false);
        }
    }
}
