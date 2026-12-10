package forge.adventure.world;

import com.badlogic.gdx.utils.TimeUtils;
import forge.Forge;
import forge.OverlayText;
import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.files.FileHandle;
import forge.adventure.data.DifficultyData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.scene.MapViewScene;
import forge.adventure.scene.SaveLoadScene;
import forge.adventure.scene.StartScene;
import forge.adventure.stage.PointOfInterestMapSprite;
import forge.adventure.stage.WorldStage;
import forge.adventure.util.*;
import forge.card.CardEdition;
import forge.card.ColorSet;
import forge.deck.Deck;
import forge.gui.GuiBase;
import forge.localinstance.properties.ForgeConstants;
import forge.player.GamePlayerUtil;
import forge.util.FileUtil;
import forge.util.ZipUtil;

import java.io.*;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * Represents everything that will be saved, like the player and the world.
 */
public class WorldSave {

    /**
     * Round 144 (code review 4.7). Every serializable class in the save is pinned, but until now
     * the save carried no version of its own and no migration hook - compatibility rested entirely
     * on nobody ever removing or retyping a field, and DecompressibleInputStream's local-descriptor
     * substitution (a good safety net for ADDED fields) would happily read a mismatched stream into
     * the wrong shape rather than refuse it.
     * <p>
     * Bump this ONLY for a change that older code cannot read correctly. Adding a field does not
     * qualify - that is exactly what the descriptor substitution handles - so this number is
     * expected to move rarely. A save written before this round has no entry at all, which reads
     * as version 1 (see load()), so nothing existing is invalidated.
     */
    static final public int SAVE_FORMAT_VERSION = 1;
    /** The oldest format this build still knows how to read. */
    static final public int MIN_READABLE_SAVE_FORMAT = 1;

    static final public int AUTO_SAVE_SLOT = -1;
    static final public int QUICK_SAVE_SLOT = -2;
    static final public int INVALID_SAVE_SLOT = -3;
    private static final int VERSION_BACKUPS_KEPT = 2;
    static final WorldSave currentSave = new WorldSave();
    public WorldSaveHeader header = new WorldSaveHeader();
    private final AdventurePlayer player = new AdventurePlayer();
    private final World world = new World();
    private final PointOfInterestChanges.Map pointOfInterestChanges = new PointOfInterestChanges.Map();


    private final SignalList onLoadList = new SignalList();
    private static long lastPreviewTimestamp = 0L;
    private static final long COOLDOWN_WINDOW_MS = 800L;
    private static final ExecutorService SAVE_EXECUTOR =
        Executors.newSingleThreadExecutor(r -> {
            Thread thread = new Thread(r, "Forge-Adventure-Save");
            thread.setDaemon(true);
            return thread;
        });

    public final World getWorld() {
        return world;
    }

    public AdventurePlayer getPlayer() {
        return player;
    }

    public void onLoad(Runnable run) {
        onLoadList.add(run);
    }

    public PointOfInterestChanges getPointOfInterestChanges(String id) {
        if (id == null) { // fallback
            return new PointOfInterestChanges();
        }

        PointOfInterestChanges changes = pointOfInterestChanges.get(id);
        if (changes == null) {
            changes = new PointOfInterestChanges();
            pointOfInterestChanges.put(id, changes);
        }

        return changes;
    }

    // Read-only lookup, returns null if the POI has no recorded changes. Unlike the get-OR-CREATE
    // accessor above (the right semantics when something is about to record a change), this never
    // inserts - Territory Control's daily expansion sweep and the World Standings town count query
    // every POI on the map, and letting pure reads materialize an empty PointOfInterestChanges for
    // every dungeon/cave/town ever scanned would permanently grow this map (and the save file) for
    // no benefit. Callers must handle null (TownRestoration.isTownRestored(null) already does).
    public PointOfInterestChanges peekPointOfInterestChanges(String id) {
        return pointOfInterestChanges.get(id);
    }

    /**
     * Round 140 (code review S2-4, user decision 2026-09-07): destroy a POI's saved changes
     * outright. A capture re-keys the POI (PointOfInterest.transformInto() derives getID() from
     * data.name), and the entry under the OLD id used to be left behind - so a later revert to
     * that same name handed the player back every building, guard and flag they had lost. The
     * user's rule is that a town changing hands keeps nothing, so the entry is deleted rather
     * than migrated.
     */
    public void removePointOfInterestChanges(String id) {
        pointOfInterestChanges.remove(id);
    }

    // Lets a global per-day sweep (see EconomyBuildings.processDailyTick()) find every built
    // mine/bank across every town without needing to know their POI ids in advance.
    public java.util.Collection<PointOfInterestChanges> getAllPointOfInterestChanges() {
        return pointOfInterestChanges.values();
    }

    /** Round 299: every saved-changes entry of one place - its own map (keyed by the POI id) and each level below it
     *  (TileMapScene keys those "poiId + map path"), so a place can be restocked as a whole. Existing entries only. */
    public java.util.List<PointOfInterestChanges> getPointOfInterestChangesTree(String poiId) {
        java.util.List<PointOfInterestChanges> tree = new java.util.ArrayList<>();
        if (poiId == null)
            return tree;
        for (java.util.Map.Entry<String, PointOfInterestChanges> entry : pointOfInterestChanges.entrySet())
            if (entry.getKey() != null && entry.getKey().startsWith(poiId))
                tree.add(entry.getValue());
        return tree;
    }

    /** Round 183: true once a game exists in this session (a load or a new game succeeded) - only then is
     *  there a running game worth snapshotting before a load. */
    private static boolean liveGame = false;
    /** Round 183: set by readSave() the moment it starts overwriting the live header / player / world. */
    private static boolean loadTouchedLiveState = false;
    /** Round 183: a load failed after touching the live game and the rollback failed too - the in-memory
     *  game is a hybrid of two saves, so nothing may be written until a load or a new game succeeds. */
    private static boolean saveBlocked = false;
    /** Round 1040 (follow-up): why saving is off, for the log and Settings' restart question; null = a failed load. */
    private static String saveBlockReason = null;
    /** Round 898. */
    private static final String SAVE_OUT_OF_MEMORY = "The game ran out of memory.\nYour last save is safe, but nothing since it is saved.\nRestart the game soon.";
    private String saveFailure;

    public boolean isPointOfInterestCleared(String id) {
        PointOfInterestChanges changes = pointOfInterestChanges.get(id);
        return changes != null && changes.isCleared();
    }

    static public boolean load(int currentSlot) {
        forge.adventure.util.Ironman.awaitWrite("a load"); // TFR round 1114: never read a slot mid-write
        JSONStringLoader.clearCache();
        CardUtil.clearPriceCache();
        Forge.getLocalizer().loadAdventureBundle(Config.instance().getPlanePath(Config.instance().getSettingData().plane) + "languages/");

        Forge.invokeWorldSave = true; // This is for dispose method check
        long loadStarted = System.currentTimeMillis(); // round 777: [TFR-Perf] load
        lastLoadError = null; // round 934 (Fable P3-1): this load's reason only, never an older one's
        String fileName = WorldSave.getSaveFile(currentSlot);
        if (!new File(fileName).exists())
            return false;
        new File(getSaveDir()).mkdirs();
        // Round 183 (code review E4): a load overwrites the live player and world IN PLACE. One that failed
        // halfway left a hybrid - the loaded save's player with a half-applied world - that the menu then
        // returned to, and the next of WorldStage's autosaves wrote it over auto_save.sav. A running game is
        // now snapshotted first (the same serializers a save uses, into memory) and restored if the load
        // fails after touching anything. A RuntimeException inside player.load() also escaped both catches.
        byte[] rollback = liveGame ? currentSave.snapshotForRollback() : null;
        loadTouchedLiveState = false;
        sweepStaleTemps();
        boolean loaded;
        boolean readFailed = false;
        try (FileInputStream in = new FileInputStream(fileName)) {
            loaded = readSave(in, currentSlot);
        } catch (Exception e) {
            if (lastLoadError == null)
                lastLoadError = e.getClass().getSimpleName() + (e.getMessage() == null ? "" : ": " + e.getMessage());
            System.err.println("[TFR-Load] load of slot " + currentSlot + " failed: " + e);
            e.printStackTrace();
            loaded = false;
            readFailed = true;
        }
        // Round 858 (logs-1029 P1): a .sav that would not even read (cut off by an app killed mid-save - every 1.24
        // save could be) loads the slot's .old instead, the save before it. Only when nothing live was touched.
        boolean rescued = false;
        if (readFailed && !loadTouchedLiveState)
            loaded = rescued = loadOld(currentSlot, fileName);
        if (loaded) {
            liveGame = true;
            saveBlocked = false;
            // Round 726: a save from before the last lost duel undoes it - counted, with the Notices log's jab. Here, not
            // in readSave(), so a rollback to the running game never counts; after WorldStage.load() restored the log.
            // Round 862: a rescued cut-off save (the .old) was forced on the player - never counted.
            forge.adventure.util.ReloadJab.onLoaded(currentSave.header == null ? null : currentSave.header.saveDate, rescued);
            forge.adventure.util.PrintingIndex.preload("at a load"); // round 926: the player's load dropped it
            forge.adventure.util.PrintSheetWarm.start("after a load"); // round 985: the first booster off the GL thread
            forge.adventure.util.SessionLog.onGameLoaded(currentSlot, System.currentTimeMillis() - loadStarted); // round 777
            return true;
        }
        // Round 921: a .sav can read whole and still fail in the load of its player or world. readsWhole() passes it, so
        // the next save copied it over the good .old. A refused format is left out: that file is whole, only newer.
        if ((readFailed || loadTouchedLiveState) && brokenSaves.add(new File(fileName).getPath()))
            System.err.println("[TFR-Load] slot " + currentSlot + " did not load - the next save of it keeps the backup (.old)");
        if (loadTouchedLiveState)
            rollBack(rollback);
        return false;
    }

    /** Round 858: the slot's .old in place of its unreadable .sav, with a notice. False when there is no .old or it
     *  fails too; the .sav's error then stays the one the menu shows. Writes nothing: the next save of the slot
     *  replaces the broken .sav and keeps this .old (brokenSaves). */
    private static boolean loadOld(int currentSlot, String fileName) {
        File old = new File(fileName.replace(".sav", ".old"));
        if (!old.isFile() || old.length() == 0)
            return false;
        String savError = lastLoadError;
        lastLoadError = null;
        boolean loaded;
        try (FileInputStream in = new FileInputStream(old)) {
            loaded = readSave(in, currentSlot);
        } catch (Exception e) {
            System.err.println("[TFR-Load] slot " + currentSlot + ": the .old did not load either: " + e);
            loaded = false;
        }
        if (!loaded) {
            lastLoadError = savError;
            return false;
        }
        brokenSaves.add(new File(fileName).getPath());
        Date saved = currentSave.header == null || currentSave.header.saveDate == null
                ? new Date(old.lastModified()) : currentSave.header.saveDate;
        String when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(saved);
        System.out.println("[TFR-Load] slot " + currentSlot + ": the save was cut off - loaded the one before it (.old, saved "
                + when + ")");
        try {
            forge.adventure.stage.GameHUD.getInstance().addNotification("[BLACK]That save was cut off, so the one before it "
                    + "was loaded (saved " + when + ").", true);
        } catch (RuntimeException e) {
            System.err.println("[TFR-Load] the cut-off notice could not be shown: " + e);
        }
        return true;
    }

    /** Round 861: a save file's header (name, date, preview), or null when it will not read - a cut-off or empty file. */
    public static WorldSaveHeader readHeader(File file) {
        if (!file.isFile() || file.length() == 0)
            return null;
        try (FileInputStream in = new FileInputStream(file);
             InflaterInputStream inf = new InflaterInputStream(in);
             ObjectInputStream ois = new ObjectInputStream(inf)) {
            Object header = ois.readObject();
            return header instanceof WorldSaveHeader ? (WorldSaveHeader) header : null;
        } catch (Exception e) { // GdxRuntimeException from the preview too
            return null;
        }
    }

    /**
     * Round 861: the header of the slot's .old when its .sav's will not read (a save cut off by 1.24, a 0-byte .sav
     * beside a whole .old), else null. The Save/Load list shows such a slot from the .old, and load() takes it through
     * loadOld. A slot found this way is marked like one load() fell back from (brokenSaves), so a save over it keeps
     * this .old instead of copying the broken .sav over it.
     */
    public static WorldSaveHeader readCutOffHeader(int slot) {
        File sav = new File(getSaveFile(slot));
        if (!sav.isFile())
            return null; // no .sav: a deleted slot, whose stale .old is not this slot's save
        WorldSaveHeader header = readHeader(new File(sav.getPath().replace(".sav", ".old")));
        if (header != null && brokenSaves.add(sav.getPath()))
            System.out.println("[TFR-Load] slot " + slot + ": the save is cut off (" + sav.length()
                    + " bytes) - the Save/Load list shows the one before it (.old)");
        return header;
    }

    private static final String TEMP_PREFIX = "forge-save-";
    private static final String TEMP_SUFFIX = ".tmp";
    /** Round 858: .sav files load() could not read and replaced with their .old this launch - the next save of the
     *  slot must not copy one over that good .old. Round 921: and any .sav that failed to load, rescued or not. */
    private static final java.util.Set<String> brokenSaves = new java.util.HashSet<>();
    /** Round 858: save folders already swept this launch. */
    private static final java.util.Set<String> sweptDirs = new java.util.HashSet<>();

    /** Round 858: a temp file over a minute old in the save folder is a save the app was killed in the middle of -
     *  the .sav beside it is whole. Once per folder per launch, at the first load or save. */
    private static void sweepStaleTemps() {
        String dir = getSaveDir();
        if (!sweptDirs.add(dir))
            return;
        File[] temps = new File(dir).listFiles((d, name) -> name.startsWith(TEMP_PREFIX) && name.endsWith(TEMP_SUFFIX));
        if (temps == null)
            return;
        long cutoff = System.currentTimeMillis() - 60_000L;
        int removed = 0;
        for (File temp : temps)
            if (temp.lastModified() < cutoff && temp.delete())
                removed++;
        if (removed > 0)
            System.out.println("[TFR-Save] removed " + removed + " stale temp save file(s) in " + dir);
    }

    /** Round 183: puts the pre-load snapshot back, or - when there is none or it will not load - blocks saving. */
    private static void rollBack(byte[] snapshot) {
        if (snapshot != null) {
            try {
                if (readSave(new ByteArrayInputStream(snapshot), INVALID_SAVE_SLOT)) {
                    System.err.println("[TFR-Load] rolled back to the game that was running before the failed load");
                    lastLoadError = (lastLoadError == null ? "" : lastLoadError + "\n\n")
                            + "Your current game was restored exactly as it was.";
                    return;
                }
            } catch (Exception e) {
                System.err.println("[TFR-Load] rollback failed: " + e);
                e.printStackTrace();
            }
        }
        saveBlocked = true;
        saveBlockReason = null;
        System.err.println("[TFR-Load] the running game could NOT be restored - saving is OFF until a load or a new game succeeds");
        lastLoadError = (lastLoadError == null ? "" : lastLoadError + "\n\n")
                + "Your current game could not be restored, so saving is switched off until you load a save or start a new game.";
    }

    /** Round 183: the running game, serialized exactly as save() would write it, into memory. Null when a
     *  serializer reports an error (then a failed load blocks saving instead of rolling back). */
    private byte[] snapshotForRollback() {
        try {
            SaveFileData playerData = player.save();
            SaveFileData worldData = world.save();
            SaveFileData worldStageData = WorldStage.getInstance().save();
            SaveFileData poiData = pointOfInterestChanges.save();
            if (!getExceptionMessage(playerData, worldData, worldStageData, poiData).isEmpty()) {
                System.err.println("[TFR-Load] no rollback snapshot - a serializer reported an error");
                return null;
            }
            SaveFileData mainData = new SaveFileData();
            mainData.store("saveFormatVersion", SAVE_FORMAT_VERSION);
            mainData.store("player", playerData);
            mainData.store("world", worldData);
            mainData.store("worldStage", worldStageData);
            mainData.store("pointOfInterestChanges", poiData);
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            // Round 770: a new game has no header name until its first save, and the header's writeUTF(null)
            // threw - the load then ran without a rollback. "" stands in for the snapshot only (the next save
            // names it anyway); the live header gets its null back even if the write throws.
            String liveName = header.name;
            boolean unsaved = liveName == null;
            if (unsaved)
                header.name = "";
            try (DeflaterOutputStream def = new DeflaterOutputStream(bytes);
                 ObjectOutputStream oos = new ObjectOutputStream(def)) {
                oos.writeObject(header);
                oos.writeObject(mainData);
            } finally {
                header.name = liveName;
            }
            System.out.println("[TFR-Load] rollback snapshot taken (" + bytes.size() + " bytes"
                    + (unsaved ? ", a new game not saved yet" : "") + ")");
            return bytes.toByteArray();
        } catch (Exception e) {
            System.err.println("[TFR-Load] no rollback snapshot: " + e);
            return null;
        }
    }

    /** The body of a load, from any source - a save file, or the rollback snapshot. */
    private static boolean readSave(InputStream source, int currentSlot) throws IOException, ClassNotFoundException {
        {
            try (InputStream fos = source;
                 InflaterInputStream inf = new InflaterInputStream(fos);
                 ObjectInputStream oos = new ObjectInputStream(inf)) {
                WorldSaveHeader loadedHeader = (WorldSaveHeader) oos.readObject();
                SaveFileData mainData = (SaveFileData) oos.readObject();
                // Round 144 (code review 4.7): checked BEFORE any sub-object is read, which is the
                // whole point - a format this build cannot read must be refused while the save on
                // disk is still untouched, not discovered halfway through deserialising it. Saves
                // written before this round carry no entry and read as version 1.
                int savedFormat = mainData.containsKey("saveFormatVersion")
                        ? mainData.readInt("saveFormatVersion") : 1;
                if (savedFormat < MIN_READABLE_SAVE_FORMAT || savedFormat > SAVE_FORMAT_VERSION) {
                    lastLoadError = "save format version " + savedFormat + ", this build reads "
                            + MIN_READABLE_SAVE_FORMAT + " to " + SAVE_FORMAT_VERSION;
                    System.err.println("[TFR-Load] REFUSED slot " + currentSlot + ": " + lastLoadError
                            + ". The save on disk is unchanged.");
                    return false;
                }
                loadTouchedLiveState = true; // round 183: from here on the live game is being overwritten
                currentSave.header = loadedHeader;
                currentSave.player.load(mainData.readSubData("player"));
                GamePlayerUtil.getGuiPlayer().setName(currentSave.player.getName());
                try {
                    currentSave.world.load(mainData.readSubData("world"));
                    currentSave.pointOfInterestChanges.load(mainData.readSubData("pointOfInterestChanges"));
                    // After BOTH world and pointOfInterestChanges are loaded - the rebuild reads
                    // town-ownership flags from the latter, and World.load() alone runs too early
                    // (see its own comment). Caches which map areas count as fog-of-war Revealed
                    // around player-owned towns.
                    currentSave.world.rebuildPlayerTownVision();
                    // Same both-halves-loaded requirement: Capitol per-building state repair
                    // (inn auto-repaired, economy buildings moved off the fixed land shops) and
                    // the town-count life bonus both read pointOfInterestChanges flags. Both are
                    // idempotent, both inert unless the mod plane's config flags are on.
                    forge.adventure.util.TownRestoration.repairCapitolState(currentSave.world);
                    // FoW Stage-3 reveal gap (2026-08-13 fix, user report) - self-heals every
                    // player-owned restored town's vision-circle reveal, not just the Capitol's
                    // (repairCapitolState() above only covers the Capitol). Same both-halves-loaded
                    // requirement as the Capitol repair above (reads pointOfInterestChanges flags).
                    forge.adventure.util.TownRestoration.repairAllTownVisionReveal(currentSave.world);
                    forge.adventure.util.TownRestoration.updateTownLifeBonus(false);
                    forge.adventure.util.TownRestoration.updateRingLifeBonus(false);
                    // Player/AI edition-shard exclusivity (2026-08-16) - idempotent migration for
                    // saves whose shards were seeded before the race-edition reservation existed
                    // (same pattern as the two repair calls above): strips the player's race
                    // editions from the AI color shards on every load, no-op once clean.
                    forge.adventure.util.EditionProgression.reservePlayerEditions(currentSave.world, currentSave.player);
                    // Round 249: a save baked before map icons were centered on their POI gets its one re-bake
                    // here - after pointOfInterestChanges (each town's icon follows its ruined/restored state) and
                    // before the fog overlay below copies the image.
                    // Round 307: a save laid out or baked from other ground (patch bands, ground art) follows the
                    // plane's current one - its own re-bake leaves the icon re-bake below nothing to do.
                    currentSave.world.migrateGround();
                    currentSave.world.migrateMapIconLayout();
                    forge.adventure.util.PlayerRoads.migrateOnLoad(currentSave.world); // round 346: a Capitol from before
                    forge.adventure.util.DungeonRotation.returnQuestTargetLairs(currentSave.world); // round 389
                    // Re-derive the minimap fog overlay now that the vision cache is real -
                    // World.load()'s own rebuild ran before pointOfInterestChanges loaded, so its
                    // Revealed tier (owned-town vision circles) was computed against an empty
                    // cache. No-op when fog of war is off.
                    currentSave.world.rebuildFogOfWarPixmap();
                    // Round 626: a save from before the History replay starts its history today - after
                    // pointOfInterestChanges, whose restored flags make a town the player's.
                    currentSave.world.ensureHistory();
                    forge.adventure.util.Ascendance.enforceGuardLimits(); // round 629: a guard over its rank's limit
                    WorldStage.getInstance().load(mainData.readSubData("worldStage"));
                    // Round 717: what this save has already done earns its TFR achievements (kept per profile).
                    forge.adventure.util.TfrAchievements.backfill("save loaded");
                    // Round 394: a save from before the per-kind balance gets its dungeon mix balanced once - after the
                    // stage load, so "farthest from the player first" knows where the player stands.
                    forge.adventure.util.DungeonRotation.balanceOnLoad(currentSave.world);
                    // generateNew() never runs for a loaded save, so nothing has pre-built Territory
                    // Control's per-color WFC structure patterns yet - kick that off now, in the
                    // background, so the first in-game day that triggers expansion doesn't have to
                    // (see World.claimWastelandRing()'s own comment - building one of these cold, on
                    // the game thread, mid-play, is what caused a real, reported freeze).
                    currentSave.world.prewarmTerritoryControlCaches();

                    // WorldStage/WorldBackground are long-lived singletons for the whole app session
                    // (WorldStage.getInstance() never gets torn down between games) - loading a save
                    // mid-session (the in-game Load menu, no app restart) replaces World's own data
                    // (biomeMap/terrainMap/mapObjectIds) outright, but WorldBackground caches its
                    // per-chunk rendering in TWO independent places that are only ever built once
                    // (see WorldBackground.reloadChunkObjects()'s and invalidateChunkTexture()'s own
                    // comments) - nothing about a plain load tells either of them that's now stale.
                    // Real, reported bugs: loading an earlier save while standing at the same spot
                    // still showed decoration doodads from the *later* session (fixed first), then a
                    // follow-up report showed a captured town's "player"-recolored GROUND also stuck
                    // showing the later session's color after loading a save that should have reverted
                    // it to neutral - the ground-texture cache is separate from the doodad Actor cache
                    // and needed its own invalidation. Force every chunk to refresh both from the
                    // freshly-loaded data - both methods already no-op instantly for any chunk that
                    // was never loaded in the first place, so this is cheap even for a large map.
                    int chunksWide = currentSave.world.getWidthInChunks();
                    int chunksHigh = currentSave.world.getHeightInChunks();
                    for (int cx = 0; cx < chunksWide; cx++)
                        for (int cy = 0; cy < chunksHigh; cy++) {
                            WorldStage.getInstance().reloadBackgroundChunkObjects(cx, cy);
                            WorldStage.getInstance().invalidateBackgroundChunkTexture(cx, cy);
                        }

                } catch (Exception e) {
                    // Round 140 (code review S1-1, Critical). This used to print "Generating New
                    // World" - not the exception - and then REPLACE the player's world with a
                    // fresh random one, in place, on the save they had just asked to load. Any
                    // failure anywhere in the block above reached it: a serialization drift, a
                    // missing plane resource, an NPE in one of the mod's nine load hooks. The
                    // player kept their character and lost the map.
                    //
                    // It now refuses. Returning false is already the "load failed" contract every
                    // caller implements (SaveLoadScene and StartScene both clear the transition
                    // screen and stay on the menu), so the save is left untouched on disk and can
                    // be recovered or reported instead of being silently overwritten by the next
                    // autosave. Regeneration remains available deliberately, through New Game+.
                    lastLoadError = e.getClass().getSimpleName()
                            + (e.getMessage() == null ? "" : ": " + e.getMessage());
                    System.err.println("[TFR-Load] WORLD LOAD FAILED for slot " + currentSlot
                            + " - refusing to regenerate. The save on disk is unchanged.");
                    e.printStackTrace();
                    return false;
                }

                currentSave.onLoadList.emit();

            }
        }
        return true;
    }

    /** Round 140 (S1-1): why the last load() returned false, for the menu to show. Null when
     *  the last load succeeded or none has been attempted. */
    private static String lastLoadError = null;

    public static String getLastLoadError() {
        return lastLoadError;
    }

    public static void clearLastLoadError() {
        lastLoadError = null;
    }

    /** TFR round 931 (Fable P2-14): true while a failed load left a half-loaded game that must not be resumed or saved. */
    public static boolean isSaveBlocked() {
        return saveBlocked;
    }

    /** Round 1040 (follow-up): why saving is off, in a few words; null while it is on. */
    public static String getSaveBlockReason() {
        if (!saveBlocked)
            return null;
        return saveBlockReason != null ? saveBlockReason : "a failed load could not be rolled back";
    }

    /**
     * TFR round 1040 (follow-up): Data > Restore replaced the save files under a game still loaded in memory. Resume went
     * back to that old game, and its next save or autosave wrote it over the files just restored. The loaded game is
     * marked stale the way round 183 marks a half-loaded one: Resume and Save hide, every save is refused, and a Load or
     * a New Game ends it. False when no game was loaded (nothing to drop).
     */
    public static boolean blockSavesAfterRestore() {
        if (!liveGame)
            return false;
        saveBlocked = true;
        saveBlockReason = "the save files were restored from a backup";
        return true;
    }

    /**
     * TFR round 1040 (follow-up): true when a file under dir was written at or after since (a failed restore's unzip
     * writes file by file, so one that stopped partway may have replaced some saves). File times on some file systems
     * step by 2 seconds; the caller passes a time with that margin, and a false true only hides Resume.
     */
    public static boolean filesWrittenSince(File dir, long since) {
        File[] files = dir == null ? null : dir.listFiles();
        if (files == null)
            return false;
        for (File f : files) {
            if (f.isDirectory() ? filesWrittenSince(f, since) : f.lastModified() >= since)
                return true;
        }
        return false;
    }

    public static boolean isSafeFile(String name) {
        // TFR round 1040 (logs-1115 P2-4): null after Data > Restore clears lastActiveSave; Continue's call threw an NPE
        if (name == null)
            return false;
        return filenameToSlot(name) != INVALID_SAVE_SLOT;
    }

    static public int filenameToSlot(String name) {
        if (name.equals("auto_save.sav"))
            return AUTO_SAVE_SLOT;
        if (name.equals("quick_save.sav"))
            return QUICK_SAVE_SLOT;
        // TFR round 931 (Fable P2-13): only the names filename() writes. An Explorer copy ("auto_save - Copy.sav") threw
        // NumberFormatException here every time Save/Load opened, and "1_save_slot - Copy.sav" took slot 1's listing.
        if (!name.matches("\\d{1,9}_save_slot\\.sav"))
            return INVALID_SAVE_SLOT;
        return Integer.parseInt(name.substring(0, name.indexOf('_')));
    }

    static public String filename(int slot) {
        if (slot == AUTO_SAVE_SLOT)
            return "auto_save.sav";
        if (slot == QUICK_SAVE_SLOT)
            return "quick_save.sav";
        return slot + "_save_slot.sav";
    }

    public static String getSaveDir() {
        return ForgeConstants.USER_ADVENTURE_DIR + Config.instance().getPlane();
    }

    public static String getSaveFile(int slot) {
        return ForgeConstants.USER_ADVENTURE_DIR + Config.instance().getPlane() + File.separator + filename(slot);
    }

    /**
     * Zips the adventure folder the first time a new build opens adventure mode. A build that cannot read part of
     * a save loads what it can, and the next save writes that loss over the original.
     */
    public static void backupOnVersionChange() {
        FileHandle buildTxt = GuiBase.isAndroid() ? Gdx.files.internal("build.txt") : Gdx.files.classpath("build.txt");
        String stockBuild = Forge.getDeviceAdapter().getVersionString() + (buildTxt.exists() ? " " + buildTxt.readString().trim() : "");
        // TFR round 1031: build.txt is the jar's build time, new on every TFR package - a plane with its own version backs
        // up once per release or engine merge instead (modVersion + engineBuildVersion), not after every update.
        forge.adventure.data.ConfigData tfrConfig = Config.instance().getConfigData();
        final String build = tfrConfig != null && tfrConfig.modVersion != null
                ? "TFR " + tfrConfig.modVersion + " engine " + tfrConfig.engineBuildVersion : stockBuild;
        File backupDir = new File(ForgeConstants.USER_ADVENTURE_BACKUP_DIR);
        File marker = new File(backupDir, "build.txt");
        if (build.equals(FileUtil.readFileToString(marker)))
            return;
        // TFR round 1039 (logs-1114d P3-35): not in a second copy the start screen may tell to quit - no zip, no marker, so
        // the copy that plays backs up: this one after Play anyway (StartScene calls this again), or the next one alone.
        if (forge.adventure.util.SecondCopy.holdsVersionBackup()) {
            System.out.println("[TFR-Backup] skipped: another copy is open (new version " + build + "); the copy that plays"
                    + " backs up");
            return;
        }
        System.out.println("[TFR-Backup] new version " + build + " (last backed-up " + FileUtil.readFileToString(marker).trim()
                + ")" + (forge.adventure.util.SecondCopy.playingAnyway() ? ", play anyway beside another copy" : "")
                + ": zipping " + ForgeConstants.USER_ADVENTURE_DIR + " into " + backupDir + ", the newest "
                + VERSION_BACKUPS_KEPT + " kept");
        // Queued ahead of any async autosave, which runs on the same single thread
        SAVE_EXECUTOR.execute(() -> {
            File backup = new File(backupDir, ZipUtil.newAdvBackupName());
            boolean backedUp = false;
            try {
                if (!backupDir.isDirectory() && !backupDir.mkdirs())
                    throw new IOException("Could not create backup directory: " + backupDir);
                if (!hasSaveFiles()) {
                    FileUtil.writeFile(marker, build);
                    System.out.println("[TFR-Backup] nothing to back up: no saves yet (marker set to " + build + ")"); // TFR round 1043
                    return;
                }
                ZipUtil.zip(new File(ForgeConstants.USER_ADVENTURE_DIR), backupDir, backup.getName());
                if (!ZipUtil.isValidZip(backup))
                    throw new IOException("Backup verification failed: " + backup);
                String prefix = ZipUtil.backupAdvFile.replace(".adv", "_");
                File[] backups = backupDir.listFiles((dir, name) -> name.startsWith(prefix) && name.endsWith(".adv"));
                // Names carry the timestamp, so reverse name order is newest first
                Arrays.sort(backups, Comparator.reverseOrder());
                for (int i = VERSION_BACKUPS_KEPT; i < backups.length; i++)
                    backups[i].delete();
                FileUtil.writeFile(marker, build);
                backedUp = true;
            } catch (Exception e) {
                backup.delete();
                e.printStackTrace();
            }
            boolean result = backedUp;
            System.out.println("[TFR-Backup] " + (backedUp ? "done: " + backup.getName() + ", " + (backup.length() / 1024) + " KB" : "failed"));
            Gdx.app.postRunnable(() -> StartScene.instance().showVersionBackupResult(result));
        });
    }

    private static boolean hasSaveFiles() throws IOException {
        Path dir = Paths.get(ForgeConstants.USER_ADVENTURE_DIR);
        if (!Files.isDirectory(dir))
            return false;
        try (Stream<Path> paths = Files.walk(dir)) {
            return paths.anyMatch(p -> p.toString().endsWith(".sav"));
        }
    }

    public static WorldSave getCurrentSave() {
        return currentSave;
    }

    /** @param startingColorId the plane color id the player actually PICKED ("W"/"U"/"B"/"R"/"G"),
     *  or null for modes with no real pick. Separate from startingColorIdentity, which is only a
     *  starter-deck lookup key and reports White for Chaos/Precon/Custom - see
     *  NewGameScene.getStartingColorId() and AdventurePlayer.seedStartingShopTypes(). */
    public static WorldSave generateNewWorld(String name, boolean male, int race, int avatarIndex, ColorSet startingColorIdentity, DifficultyData diff, AdventureModes mode, int customDeckIndex, CardEdition starterEdition, long seed, String startingColorId) {
        // Order fixed 2026-08-24 (real bug, user report: "10 working neutral towns" never
        // appeared in a fresh game) - this used to clear AFTER generateNew(), silently wiping any
        // pointOfInterestChanges writes generateNew() itself makes (TownRestoration.
        // seedFunctioningNeutralTowns(), called from inside World.generateNew(), writes its
        // NEUTRAL_SEEDED_FLAG here - confirmed via direct save-file inspection: the world-gen log
        // showed "seeded 10/10", but the saved pointOfInterestChanges had zero). Nothing in
        // generateNew() ever READS pointOfInterestChanges, so clearing first is behaviorally
        // identical for everything else and matches the already-correct order SaveLoadScene's
        // NewGamePlus path uses (clearChanges() before generateNew()).
        // Round 222 (upstream da6148f71eb): the plane's adventure language bundle is (re)loaded before a
        // new world is generated. A plane with no languages/ folder - this one - gets a null bundle and
        // every string falls back to the main properties (Localizer.lookup), so this is a no-op here.
        Forge.getLocalizer().loadAdventureBundle(Config.instance().getPlanePath(Config.instance().getSettingData().plane) + "languages/");
        currentSave.pointOfInterestChanges.clear();
        // Round 822: a custom difficulty's values are in place before world generation reads them, and diff becomes a
        // copy of the preset with its difficulty overrides on (the preset itself when there are none).
        diff = forge.adventure.util.CustomDifficulty.beginNewGame(diff);
        // Round 241: world-gen thins the wasteland towns by difficulty, and the player (who carries the
        // difficulty) is only created below - so the World is told first.
        currentSave.world.setGenerationDifficulty(diff == null ? null : diff.name);
        currentSave.world.generateNew(seed);
        boolean chaos = mode == AdventureModes.Chaos;
        boolean custom = mode == AdventureModes.Custom;

        Deck starterDeck = Config.instance().starterDeck(startingColorIdentity, diff, mode, customDeckIndex, starterEdition, race);
        currentSave.player.create(name, starterDeck, male, race, avatarIndex, chaos, custom, diff, mode, startingColorId);
        // Player/AI edition exclusivity (2026-08-16 user spec) - the shard seeding inside
        // world.generateNew() above ran before this player existed, so the player's race
        // editions are pulled back OUT of the AI color shards here, right after create()
        // establishes who the player is.
        forge.adventure.util.EditionProgression.reservePlayerEditions(currentSave.world, currentSave.player);
        forge.adventure.util.CustomDifficulty.onCreated(currentSave.player); // round 822: the overrides go on the save

        currentSave.player.setWorldPosY((int) (currentSave.world.getData().playerStartPosY * currentSave.world.getData().height * currentSave.world.getTileSize()));
        currentSave.player.setWorldPosX((int) (currentSave.world.getData().playerStartPosX * currentSave.world.getData().width * currentSave.world.getTileSize()));
        currentSave.onLoadList.emit();
        // [TFR-NeutralTowns] persistence check (2026-08-24, same user report as the clear()-order
        // fix above) - re-counts live neutralSeeded flags at the very end of new-game setup, not
        // just at the moment World.generateNew() wrote them. The original log line alone couldn't
        // have caught this bug: it logged "seeded 10/10" truthfully, then a later clear() silently
        // wiped it, and nothing downstream ever re-confirmed the count survived. This line is that
        // re-confirmation - if it ever again reads 0 despite World.generateNew() logging a
        // non-zero seed count, something between those two points is clearing
        // pointOfInterestChanges, the same failure mode as before.
        if (currentSave.world.isFunctioningNeutralTownsEnabled()) {
            long stillSeeded = currentSave.pointOfInterestChanges.values().stream()
                    .filter(c -> c.getMapFlags().get(forge.adventure.util.TownRestoration.NEUTRAL_SEEDED_FLAG) != null)
                    .count();
            System.out.println("[TFR-NeutralTowns] post-setup persistence check: " + stillSeeded
                    + " town(s) still flagged neutralSeeded in this save");
        }
        currentSave.world.ensureHistory(); // round 626: the History replay's first page, where the new world starts
        liveGame = true;     // round 183 (E4): a real game now exists; a blocked save state is over
        saveBlocked = false;
        forge.adventure.util.SessionLog.onNewGame(starterEdition == null ? "-" : starterEdition.getCode(), startingColorId); // round 777
        forge.adventure.util.PrintSheetWarm.start("after a new world"); // round 985: the first booster off the GL thread
        return currentSave;
    }

    private void createAutoSavePreview() {
        try {
            header.createMapPreview(world.getBiomeImage(),
                    WorldStage.getInstance().getPlayerSprite().getX() / world.getWidthInPixels(),
                    WorldStage.getInstance().getPlayerSprite().getY() / world.getHeightInPixels());
        } catch (Exception e) {
            e.printStackTrace(); // a preview problem must not stop the save
        }
    }

    public boolean autoSave() {
        createAutoSavePreview(); // engine merge 12.09 (upstream 71f1d262212): the slot preview is a map crop
        int slot = forge.adventure.util.Ironman.autoSaveSlot(AUTO_SAVE_SLOT); // TFR round 1113: an Iron-man run's own slot
        return save(forge.adventure.util.Ironman.autoSaveName("auto save") + SaveLoadScene.instance().getSaveFileSuffix(), slot);
    }

    public boolean quickSave() {
        return save("quick save" + SaveLoadScene.instance().getSaveFileSuffix(), QUICK_SAVE_SLOT);
    }

    public boolean quickLoad() {
        return load(QUICK_SAVE_SLOT);
    }

    private void writeSaveSnapshot(
            String text,
            int currentSlot,
            WorldSaveHeader saveHeader,
            SaveFileData mainData) throws IOException {

        File saveDir = new File(getSaveDir());
        if (!saveDir.exists() && !saveDir.mkdirs() && !saveDir.isDirectory()) {
            throw new IOException("Could not create save directory: " + saveDir);
        }

        File currentFile = new File(WorldSave.getSaveFile(currentSlot));
        File backupFile = new File(currentFile.getPath().replace(".sav", ".old"));
        File tempFile = File.createTempFile(TEMP_PREFIX, TEMP_SUFFIX, saveDir);
        boolean replaced = false;
        boolean broken = false;

        try {
            // Write to a separate file. Never expose a partially written .sav to the UI.
            try (FileOutputStream fos = new FileOutputStream(tempFile);
                 DeflaterOutputStream def = new DeflaterOutputStream(fos);
                 ObjectOutputStream oos = new ObjectOutputStream(def)) {
                oos.writeObject(saveHeader);
                oos.writeObject(mainData);
                // TFR (round 858): on disk before the move, so a power loss cannot leave the moved .sav empty.
                oos.flush();
                def.finish();
                fos.getFD().sync();
            }
            mainData.clear(); // round 898: written; the check below reads the file, so this memory can go first

            // Verify the completed compressed stream before replacing the current save.
            // TFR (round 858): kept - 22-31 ms of a ~430 ms save on PC (a 2 MB save).
            validateSaveFile(tempFile);

            // Keep the last known-good save as a recovery copy. Copying does not make
            // the live .sav disappear while the new save is being prepared.
            // TFR (round 858): not an empty .sav, or one load() fell back from - that would overwrite the good .old
            // with the broken file. A slot with no .sav drops a stale .old (a deleted slot's) so no other game's
            // save is ever offered as this slot's fallback.
            broken = brokenSaves.remove(currentFile.getPath());
            if (currentFile.isFile() && currentFile.length() > 0 && !broken) {
                if (readsWhole(currentFile)) // round 863
                    Files.copy(currentFile.toPath(), backupFile.toPath(),
                            StandardCopyOption.REPLACE_EXISTING);
                else
                    keptBackup(currentSlot, currentFile, backupFile);
            } else if (!currentFile.exists() && backupFile.exists()) {
                backupFile.delete();
            } else if (broken) {
                keptBackup(currentSlot, currentFile, backupFile); // round 921
            }

            try {
                Files.move(tempFile.toPath(), currentFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING,
                        StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException e) {
                // Some filesystems do not support atomic rename. The source is still
                // a fully written and validated file, so use the best available move.
                Files.move(tempFile.toPath(), currentFile.toPath(),
                        StandardCopyOption.REPLACE_EXISTING);
            }
            replaced = true;
        } finally {
            if (tempFile.exists() && !tempFile.delete()) {
                System.err.println("Could not delete temporary save: " + tempFile);
            }
            // If replacement failed, currentFile was never intentionally deleted or
            // renamed. Leave the .old recovery copy in place for manual recovery.
            if (!replaced && backupFile.exists()) {
                System.err.println("Save replacement failed; recovery copy retained: " + backupFile);
            }
            if (!replaced && broken)
                brokenSaves.add(currentFile.getPath()); // round 858: still the broken file
        }
    }

    /**
     * Round 863: the slot's current .sav reads whole before it becomes the .old. A .sav cut off after its header (1.24
     * wrote the header first) lists as a normal slot (round 861 reads headers only), and a save over it without loading
     * it first copied the cut file over the good .old. About 25 ms for a 2 MB save on PC, once a save.
     */
    private boolean readsWhole(File file) {
        try {
            validateSaveFile(file);
            return true;
        } catch (Exception e) { // IOException for a cut stream; a GdxRuntimeException from a damaged preview
            System.err.println("[TFR-Save] " + file.getName() + " does not read whole: " + e);
            return false;
        }
    }

    /** Round 863: the damaged .sav is replaced by the new save, and the existing .old (if any) stays the backup. Round
     *  921: "damaged" also means one that failed to load. */
    private static void keptBackup(int slot, File damaged, File backup) {
        WorldSaveHeader old = readHeader(backup);
        if (old == null) {
            System.out.println("[TFR-Save] slot " + slot + ": the old save was damaged (" + damaged.length()
                    + " bytes) - not kept as the backup" + (backup.exists() ? " (the backup does not read either)" : " (no backup)"));
            return;
        }
        String when = old.saveDate == null ? "?" : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(old.saveDate);
        old.dispose();
        System.out.println("[TFR-Save] slot " + slot + ": the old save was damaged (" + damaged.length()
                + " bytes) - kept the backup from " + when);
    }

    private void validateSaveFile(File file) throws IOException {
        try (FileInputStream fis = new FileInputStream(file);
             InflaterInputStream inflater = new InflaterInputStream(fis);
             ObjectInputStream in = new ObjectInputStream(inflater)) {
            Object headerObject;
            Object dataObject;
            try {
                headerObject = in.readObject();
                dataObject = in.readObject();
            } catch (ClassNotFoundException e) {
                throw new IOException("Could not validate save file: " + file, e);
            }

            if (!(headerObject instanceof WorldSaveHeader)
                    || !(dataObject instanceof SaveFileData)) {
                throw new IOException("Invalid save file contents: " + file);
            }

            // Reading the header decodes a native Pixmap; release it on this worker.
            ((WorldSaveHeader) headerObject).dispose();
        }
    }

    public boolean autoSaveAsync() {
        final int slot = AUTO_SAVE_SLOT;
        final String text =
                "auto save" + SaveLoadScene.instance().getSaveFileSuffix();

        final WorldSaveHeader saveHeader;
        final SaveFileData playerData;
        final SaveFileData worldStageData;
        final SaveFileData poiData;
        final World.AsyncSaveSnapshot worldSnapshot;

        World.AsyncSaveSnapshot capturedWorld = null;
        try {
            // Capture all live game state on the calling thread. The world snapshot
            // copies the biome Pixmap and serializes the maps, but defers PNG encoding.
            header.name = text;
            createAutoSavePreview();
            playerData = currentSave.player.save();
            capturedWorld = currentSave.world.snapshotForAsyncSave();
            worldStageData = WorldStage.getInstance().save();
            poiData = currentSave.pointOfInterestChanges.save();

            String message = getExceptionMessage(playerData, worldStageData, poiData);
            if (!message.isEmpty()) {
                capturedWorld.dispose();
                finish(message);
                return false;
            }

            // Snapshot the header on the calling thread; the worker must not read
            // the live header or its native Pixmap.
            header.saveDate = new Date();
            saveHeader = header.snapshotForAsyncSave();
            worldSnapshot = capturedWorld;
        } catch (Exception e) {
            if (capturedWorld != null) {
                capturedWorld.dispose();
            }
            e.printStackTrace();
            finish("Please check forge.log for errors.");
            return false;
        }

        // Only detached snapshots and serialized data cross onto the worker thread.
        try {
            SAVE_EXECUTOR.execute(() -> {
                String error = null;
                try {
                    // PNG encoding is the expensive part; do it off the UI/game thread.
                    SaveFileData worldData = worldSnapshot.encode();
                    String message = getExceptionMessage(
                            playerData, worldData, worldStageData, poiData);
                    if (!message.isEmpty()) {
                        throw new IOException(message);
                    }

                    SaveFileData mainData = new SaveFileData();
                    mainData.store("player", playerData);
                    mainData.store("world", worldData);
                    mainData.store("worldStage", worldStageData);
                    mainData.store("pointOfInterestChanges", poiData);

                    if (mainData.readString("IOException") != null) {
                        throw new IOException("Could not assemble save data.");
                    }

                    writeSaveSnapshot(text, slot, saveHeader, mainData);
                } catch (Exception e) {
                    e.printStackTrace();
                    error = "Please check forge.log for errors.";
                } finally {
                    // encode() normally consumes the Pixmap; dispose() is also safe
                    // if encoding failed before consuming it.
                    worldSnapshot.dispose();
                }

                final String result = error;
                Gdx.app.postRunnable(() -> {
                    if (result == null) {
                        Config.instance().getSettingData().lastActiveSave =
                                WorldSave.filename(slot);
                        Config.instance().saveSettings();
                    }
                    finish(result);
                });
            });
        } catch (RuntimeException e) {
            // For example, the executor may reject the task during shutdown.
            worldSnapshot.dispose();
            e.printStackTrace();
            finish("Please check forge.log for errors.");
            return false;
        }

        // Means the save was queued, not that disk writing has finished.
        return true;
    }

    /**
     * Round 898 (notes/logs-1031.md P1-1, the user: "Yes, build it"): an OutOfMemoryError in a save used to pass the two
     * catches of {@link #writeSave} and kill the GL thread, every save caller's thread: a frozen screen, no message, and
     * on a phone a lost win. It is caught here. The failed attempt's buffers are gone with its frames, so a collection
     * can get them back, and the save runs once more. If that fails too the player is told, and the game goes on: false
     * for the callers that look, the stage's announcement for the ones that don't (the world map and a town show it
     * when they next open, never over a duel; the Save screen shows it at once, {@link #saveFailure()}). The .sav is
     * not touched until the finished file moves in, so it stays the last whole save on all of these paths.
     */
    public boolean save(String text, int currentSlot) {
        try {
            return writeSave(text, currentSlot);
        } catch (OutOfMemoryError first) {
            return retryAfterOutOfMemory(text, currentSlot);
        }
    }

    private boolean retryAfterOutOfMemory(String text, int slot) {
        try {
            System.err.println("[TFR-Save] slot " + slot + " ran out of memory - the save on disk is unchanged, trying once more");
            forge.adventure.util.MemoryWatch.report("save");
        } catch (Throwable ignored) { // the heap is full: a lost log line must not cost the save
        }
        boolean saved;
        try {
            Runtime.getRuntime().gc(); // not System.gc(): on Android that one can be a no-op
            saved = writeSave(text, slot);
        } catch (OutOfMemoryError again) {
            outOfMemory(slot);
            return false;
        }
        try {
            System.out.println("[TFR-Save] slot " + slot + ": the second try saved");
        } catch (Throwable ignored) { // saved; only the line is lost
        }
        return saved;
    }

    private void outOfMemory(int slot) {
        try {
            System.err.println("[TFR-Save] slot " + slot + " ran out of memory twice - NOT saved, the save on disk is unchanged");
        } catch (Throwable ignored) { // the player's message below still matters
        }
        try {
            saveFailure = SAVE_OUT_OF_MEMORY;
            finish(SAVE_OUT_OF_MEMORY);
        } catch (Throwable t) { // finish() also clears the autosave overlay, which only a failure here leaves up
            saveFailure = null;
        }
    }

    /** Round 898: what the failed save has to tell the player, until {@link #clearSaveFailure()}; else null. */
    public String saveFailure() {
        return saveFailure;
    }

    /** Round 898: the Save screen said it - the stage's announcement need not say it again. */
    public void clearSaveFailure() {
        saveFailure = null;
        currentSave.player.getCurrentGameStage().clearExtraAnnouncement();
    }

    /**
     * Round 898: mainData.store(key, sub), the same bytes (SaveFileData.store writes this stream) at half the peak. The
     * failed allocation of logs-1031 P1-1 was this stream doubling to 19.5 MB with 12.7 MB free, on top of the sub-record
     * and before toByteArray's copy. The size is counted first, so the stream grows no more and its array is the
     * result, and the sub-record is emptied the moment it is stored: the caller's four are never read again.
     */
    private static void storeAndRelease(SaveFileData mainData, String key, SaveFileData sub) throws IOException {
        int[] size = {0};
        try (ObjectOutputStream counter = new ObjectOutputStream(new OutputStream() {
            @Override
            public void write(int b) {
                size[0]++;
            }

            @Override
            public void write(byte[] b, int off, int len) {
                size[0] += len;
            }
        })) {
            counter.writeObject(sub);
        }
        ExactBytes bytes = new ExactBytes(size[0]);
        try (ObjectOutputStream stream = new ObjectOutputStream(bytes)) {
            stream.writeObject(sub);
        }
        sub.clear();
        mainData.put(key, bytes.array());
    }

    /** Round 898: a stream sized to its content hands over its array instead of copying it. */
    private static final class ExactBytes extends ByteArrayOutputStream {
        ExactBytes(int size) {
            super(size);
        }

        byte[] array() {
            return count == buf.length ? buf : toByteArray();
        }
    }

    private boolean writeSave(String text, int currentSlot) {
        if (saveBlocked) { // round 183 (E4): the in-memory game is two saves mixed - never write it over a real file
            System.err.println("[TFR-Save] refused \"" + text + "\": " + getSaveBlockReason() + " -"
                    + " load a save or start a new game first");
            return false;
        }
        forge.adventure.util.Ironman.beforeWrite(currentSlot); // TFR round 1114: a background write first; the due save
        header.name = text;
        long saveStarted = System.currentTimeMillis(); // round 777: [TFR-Perf] save

        // Round 858 (logs-1029 P1): the save is built in memory first and written through writeSaveSnapshot - a temp
        // file in the save folder, then an atomic move over the .sav, the previous .sav kept as the .old. It used to
        // rename the .sav to .old and open an EMPTY .sav before the ~0.9 s (Android) of serializing; an app killed in
        // that window left a 0-byte .sav and Continue could not load it. Now the .sav on disk is always a whole save,
        // the old one or the new one, and nothing has to be restored when something fails.
        new File(getSaveDir()).mkdirs();
        sweepStaleTemps();
        try {
            SaveFileData player = currentSave.player.save();
            SaveFileData world = currentSave.world.save();
            SaveFileData worldStage = WorldStage.getInstance().save();
            SaveFileData poiChanges = currentSave.pointOfInterestChanges.save();

            String message = getExceptionMessage(player, world, worldStage, poiChanges);
            if (!message.isEmpty()) {
                finish(message);
                return true;
            }

            SaveFileData mainData = new SaveFileData();
            mainData.store("saveFormatVersion", SAVE_FORMAT_VERSION);
            storeAndRelease(mainData, "player", player); // round 898
            storeAndRelease(mainData, "world", world);
            storeAndRelease(mainData, "worldStage", worldStage);
            storeAndRelease(mainData, "pointOfInterestChanges", poiChanges);

            if (mainData.readString("IOException") != null) {
                finish("Please check forge.log for errors.");
                return true;
            }

            header.saveDate = new Date();
            if (forge.adventure.util.Ironman.writeInBackground(currentSlot, saveStarted, header::snapshotForAsyncSave,
                    h -> writeSaveSnapshot(text, currentSlot, h, mainData))) // TFR round 1114: the post-duel save's file work
                return true;
            writeSaveSnapshot(text, currentSlot, header, mainData);
        } catch (IOException e) {
            System.err.println("[TFR-Save] writing slot " + currentSlot + " failed: " + e + " - the save on disk is unchanged");
            e.printStackTrace();
            finish("Please check forge.log for errors.");
            return true;
        } catch (RuntimeException e) {
            // Round 123 (2026-09-05 code review S1-2): a non-IO failure inside the serializers (an NPE in one of
            // the mod's save() hooks, an unserializable field) used to escape this method with the .sav already
            // renamed to .old and a truncated new file in its place - the next launch then failed to load it and
            // silently regenerated the world. Since round 858 the .sav is untouched until the finished file moves in.
            System.err.println("[TFR-Save] save failed with " + e + " - restoring the previous save file");
            e.printStackTrace();
            announceError("Please check forge.log for errors.");
            return true;
        }

        Config.instance().getSettingData().lastActiveSave = WorldSave.filename(currentSlot);
        Config.instance().saveSettings();
        forge.adventure.util.SessionLog.onSaved(currentSlot, System.currentTimeMillis() - saveStarted); // round 777
        if (saveFailure != null) // round 898: an earlier failure's "restart soon" no longer holds
            clearSaveFailure();
        finish(null);
        return true;
    }

    private void finish(String errors) {
        if (errors != null)
            announceError(errors);
        // TFR (round 769): upstream dropped this with its async autosave; TFR keeps the synchronous autosave and its
        // "A U T O S A V E" overlay (WorldStage.handlePointsOfInterestCollision), which this clears.
        Gdx.app.postRunnable(() -> {
            OverlayText.getInstance().update("");
        });
    }

    public void restoreBackup(String oldFilename, String currentFilename) {
        File f = new File(currentFilename);
        if (f.exists())
            f.delete();
        File b = new File(oldFilename);
        if (b.exists())
            b.renameTo(new File(currentFilename));
    }

    public String getExceptionMessage(SaveFileData... datas) {
        StringBuilder message = new StringBuilder();

        for (SaveFileData data : datas) {
          String s = data.readString("IOException");
          if (s != null)
              message.append(s).append("\n");
        }

        return message.toString();
    }

    private void announceError(String message) {
        currentSave.player.getCurrentGameStage().setExtraAnnouncement("Error Saving File!\n" + message);
    }

    public void clearChanges() {
        pointOfInterestChanges.clear();
    }

    public void clearBookmarks() {
        for (PointOfInterest poi : currentSave.world.getAllPointOfInterest()) {
            if (poi == null)
                continue;
            PointOfInterestMapSprite mapSprite = WorldStage.getInstance().getMapSprite(poi);
            if (mapSprite != null)
                mapSprite.setBookmarked(false, poi);
            PointOfInterestChanges p = pointOfInterestChanges.get(poi.getID());
            if (p == null)
                continue;
            p.setIsBookmarked(false);
            p.save();
        }
        MapViewScene.instance().clearBookMarks();
    }

    // prevent spam of preview if user repeatedly/accidentally reopen scene that request previews
    public static void requestPreview() {
        requestPreview(false);
    }

    /**
     * @param force skip the cooldown, for a caller that uses the preview right away (quick save)
     */
    public static void requestPreview(final boolean force) {
        final long currentTimestamp = TimeUtils.millis();
        final PreviewAction action = previewAction(GuiBase.getInterface().isGuiThread(),
                currentTimestamp, lastPreviewTimestamp, force);
        if (action == PreviewAction.SKIP) {
            return;
        }
        lastPreviewTimestamp = currentTimestamp;
        if (action == PreviewAction.NOW) {
            currentSave.header.createPreview();
            System.out.println("[TFR-Preview] captured now (" + sceneName() + ")"); // TFR round 981
            return;
        }
        System.out.println("[TFR-Preview] posted - off the GL thread (" + sceneName() + ")"); // TFR round 981
        Gdx.app.postRunnable(new Runnable() {
            @Override
            public void run() {
                currentSave.header.createPreview();
            }
        });
    }

    enum PreviewAction { SKIP, NOW, LATER }

    static PreviewAction previewAction(final boolean onGlThread, final long now, final long last, final boolean force) {
        // If 800ms has not passed since the last generation, skip
        if (!force && now - last < COOLDOWN_WINDOW_MS) {
            return PreviewAction.SKIP;
        }
        // On the GL thread the capture has to happen now. Queued, it runs after the frame that already shows the next
        // scene (the menu) was swapped, and what the back buffer holds then depends on the driver: the frame before
        // (the world) or the frame just drawn (the menu). Input is handled before the frame is drawn, so now the back
        // buffer still holds a world frame. Other threads cannot read the GL buffer at all and have to queue.
        return onGlThread ? PreviewAction.NOW : PreviewAction.LATER;
    }

    /** TFR round 981: the scene on screen when a preview was asked for, for the [TFR-Preview] line. */
    private static String sceneName() {
        return Forge.getCurrentScene() == null ? "no scene" : Forge.getCurrentScene().getClass().getSimpleName();
    }

    public static void dispose() {
        Forge.safeDispose(currentSave.world);
    }
}
