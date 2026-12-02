package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.ui.CheckBox;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import forge.Forge;
import forge.adventure.data.ConfigData;
import forge.adventure.scene.UIScene;
import forge.adventure.stage.GameHUD;
import forge.adventure.world.WorldSave;
import forge.adventure.world.WorldSaveHeader;
import forge.util.TextUtil;

import java.io.File;
import java.text.DateFormat;
import java.util.function.IntConsumer;

/**
 * Round 1113 (the user: "What about adding in an Iron-man mode?", then "Yes, all three"; the design is
 * notes/design-ironman.md, picks A-H): an Iron-man run. Chosen at New Game or New Game+ only, never on an existing save,
 * and never switched off. The run owns one numbered slot (1-10): every automatic save of the run goes there and
 * {@code auto_save.sav} is never written while it runs. Save, F5 and F8 are refused; the Save screen never writes into
 * an Iron-man slot from any game. The slot's button carries the marker in a fourth segment of the header name.
 *
 * <p>All the rules live here; the stock files call it in one line each (WorldSave, World, SaveLoadScene, StartScene,
 * NewGameScene, GameStage). The run's state is kept in the save's key-value data as optional keys ({@link #KEY},
 * {@link #SLOT_KEY}, and later rounds' {@link #ENDED_KEY}, {@link #WON_KEY}, {@link #MARK_KEY}): an absent key is a
 * normal game, so every older save loads unchanged, and an older build plays an Iron-man save as a normal game. No
 * class field is added to a save-bound class: the state of the one game in memory is held here, read by World.load and
 * written by World.save, and set by World.generateNew from the New Game (or New Game+) choice.
 *
 * <p>Log lines: {@code [TFR-Ironman]}. A plane turns it on with {@code ConfigData.ironmanEnabled}.
 */
public final class Ironman {
    public static final String KEY = "ironman";
    public static final String SLOT_KEY = "ironmanSlot";
    /** Round 1115: the day the realm fell (the run is over). */
    public static final String ENDED_KEY = "ironmanEnded";
    /** Round 1115: the day the run was won. */
    public static final String WON_KEY = "ironmanWon";
    /** Round 1115: why the run is marked "Iron-man (console)" ("console", "older save"); absent when it is not. */
    public static final String MARK_KEY = "ironmanMark";
    /** The marker's word, the first word of the header name's fourth segment. */
    public static final String WORD = "Iron-man";
    public static final String REFUSAL = "An Iron-man run saves itself.";
    /** SaveLoadScene's numbered slots are 1 to 10 (its NUMBEROFSAVESLOTS is 11, slot 0 unused). */
    public static final int LAST_SLOT = 10;
    private static final char SEGMENT = '\u2502'; // SaveLoadScene.ASCII_179

    // The game in memory.
    private static boolean run;
    private static int slot;
    private static int endedDay;
    private static int wonDay;
    private static String mark;

    // The New Game (or New Game+) choice, taken by the next World.generateNew.
    private static boolean pendingOn;
    private static int pendingSlot;
    private static String pendingFrom;
    /**
     * Set by a new run's world; cleared only when a write of the run's slot lands ({@link #recordWrite}). Round 1122:
     * until then every world-map entry asks again ({@link #claimSlotIfNew}), so a walk-out of the start place before its
     * in-map save was written saves the run on the world map.
     */
    private static boolean claimPending;
    /** Round 1122: the run's slot notice is shown once per run, not at every claim attempt. */
    private static boolean claimNoticed;

    private Ironman() {
    }

    public static boolean isEnabled() {
        ConfigData c = Config.instance().getConfigData();
        return c != null && c.ironmanEnabled;
    }

    /** The game in memory is an Iron-man run (ended or not). */
    public static boolean isRun() {
        return run && slot >= 1 && isEnabled();
    }

    public static int slot() {
        return slot;
    }

    // ---- the save's keys (World.load / World.save / World.generateNew) ----------------------------------------------

    /** World.load: the save's run, or a normal game when the keys are absent (every save before round 1113). */
    public static void read(SaveFileData data) {
        run = data.containsKey(KEY) && data.readBool(KEY);
        slot = run && data.containsKey(SLOT_KEY) ? data.readInt(SLOT_KEY) : 0;
        endedDay = run && data.containsKey(ENDED_KEY) ? data.readInt(ENDED_KEY) : 0;
        wonDay = run && data.containsKey(WON_KEY) ? data.readInt(WON_KEY) : 0;
        mark = run && data.containsKey(MARK_KEY) ? data.readString(MARK_KEY) : null;
        claimPending = false;
        claimNoticed = false; // round 1122
        dueAfter = null; // round 1114: a due save belongs to the game that was running
        deathPending = false; // round 1115
        if (run)
            System.out.println("[TFR-Ironman] loaded an Iron-man run: slot " + slot + ", " + state()
                    + (mark != null ? ", marked (" + mark + ")" : "") + (isEnabled() ? "" : " - this plane has it off"));
    }

    /** World.save: the keys only for a run, so a normal game's save is unchanged. */
    public static void store(SaveFileData data) {
        if (!run)
            return;
        data.store(KEY, true);
        data.store(SLOT_KEY, slot);
        if (endedDay > 0)
            data.store(ENDED_KEY, endedDay);
        if (wonDay > 0)
            data.store(WON_KEY, wonDay);
        if (mark != null)
            data.store(MARK_KEY, mark);
    }

    /** New Game or New Game+: the choice the next World.generateNew takes. {@code slot} 1-10 when on. */
    public static void setPendingNewGame(boolean on, int chosenSlot, String from) {
        pendingOn = on && chosenSlot >= 1 && chosenSlot <= LAST_SLOT;
        pendingSlot = pendingOn ? chosenSlot : 0;
        pendingFrom = from;
    }

    /** World.generateNew: a new world is an Iron-man run only when the New Game (or New Game+) screen chose it. */
    public static void onNewWorld() {
        boolean was = run;
        run = pendingOn && isEnabled();
        slot = run ? pendingSlot : 0;
        endedDay = 0;
        wonDay = 0;
        mark = null;
        claimPending = run;
        claimNoticed = false; // round 1122
        dueAfter = null; // round 1114
        deathPending = false; // round 1115
        if (run)
            System.out.println("[TFR-Ironman] chosen at " + (pendingFrom == null ? "a new game" : pendingFrom) + ": slot "
                    + slot + (slotFile(slot).exists() ? " (its old save is replaced at the first save)" : " (empty)"));
        else if (was)
            System.out.println("[TFR-Ironman] the new world is not an Iron-man run (" + (pendingFrom == null ? "a new game"
                    : pendingFrom) + ")");
        pendingOn = false;
        pendingSlot = 0;
        pendingFrom = null;
    }

    // ---- where the run saves (WorldSave) ----------------------------------------------------------------------------

    /** WorldSave.autoSave: the run's own slot in place of the auto save slot. */
    public static int autoSaveSlot(int autoSlot) {
        return isRun() ? slot : autoSlot;
    }

    /** WorldSave.autoSave: the save's name, the header name's first segment - the hero's name for a run. */
    public static String autoSaveName(String autoName) {
        if (!isRun())
            return autoName;
        String name = Current.player() == null ? null : Current.player().getName();
        return name == null || name.trim().isEmpty() || name.indexOf(SEGMENT) >= 0 ? WORD + " run" : name;
    }

    /**
     * WorldStage.enter, the first time a new run's world is entered: the run's first save goes into its slot at once, so
     * the slot is the run's from the start (a later New Game sees it taken) and Continue opens it. A new game starts
     * inside the spawn town, so it is round 1095's in-map save (InMapAutoSave), written once the town is on screen with
     * the entrance as the world spot; on the world map it is written here. Then the one notice.
     *
     * <p>Round 1122 (notes/r1121/conflicts.md): the claim used to end when it was asked for. A player who walked out of
     * the start place before it was idle on screen had the in-map save cancelled ("the player left the map first"), and
     * the slot (and Continue's last save) stayed the old game's until the run's next save point - a duel result, the
     * menu, the app's pause. Now the claim stays open until a write of the slot lands ({@link #recordWrite}); the
     * walk-out enters the world map, and this writes it there.
     */
    private static void claimSlotIfNew() {
        if (!claimPending)
            return;
        if (!isRun()) {
            claimPending = false;
            return;
        }
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            InMapAutoSave.request("the Iron-man run's first save (slot " + slot + ")");
            System.out.println("[TFR-Ironman] forced save (the run's first, slot " + slot + ") asked for - written once the"
                    + " place is on screen, or on the world map if the player leaves first");
        } else {
            try {
                forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().storePos();
            } catch (RuntimeException e) {
                System.out.println("[TFR-Ironman] the first save keeps the start position: " + e);
            }
            WorldSave.requestPreview(true);
            long started = System.currentTimeMillis();
            boolean saved = WorldSave.getCurrentSave().autoSave();
            System.out.println("[TFR-Ironman] forced save (the run's first, slot " + slot + ") " + (saved ? "done" : "FAILED")
                    + " in " + (System.currentTimeMillis() - started) + " ms on the world map"
                    + (claimNoticed ? " (the start place was left before its save)" : ""));
        }
        if (claimNoticed)
            return;
        claimNoticed = true;
        try {
            GameHUD.getInstance().addNotification("[BLACK]Iron-man run: slot " + slot + ". Only the game saves it.", true);
        } catch (RuntimeException e) {
            System.out.println("[TFR-Ironman] the slot notice could not be shown: " + e);
        }
    }

    // ---- refusals ---------------------------------------------------------------------------------------------------

    /** Save, F5, F8 (and the agent bridge's save): refused in a run, with the one line. True when refused. */
    public static boolean refused(String what) {
        if (!isRun())
            return false;
        System.out.println("[TFR-Ironman] refused " + what + " - an Iron-man run saves itself (slot " + slot + ")");
        return true;
    }

    /** As {@link #refused} on the world map or in a place: the line goes to the notices. */
    public static boolean refusedWithNotice(String what) {
        if (!refused(what))
            return false;
        try {
            GameHUD.getInstance().addNotification("[BLACK]" + REFUSAL, true);
        } catch (RuntimeException e) {
            System.out.println("[TFR-Ironman] the refusal notice could not be shown: " + e);
        }
        return true;
    }

    /**
     * SaveLoadScene's Save: why this save may not be written (the run saves itself, or the target slot is an Iron-man
     * run's), or null when it may.
     */
    public static String saveRefusal(int targetSlot, String targetHeaderName) {
        if (refused("the Save screen (slot " + targetSlot + ")"))
            return REFUSAL;
        if (isEnabled() && markerOf(targetHeaderName) != null) {
            System.out.println("[TFR-Ironman] refused a save into slot " + targetSlot + " - an Iron-man run's slot");
            return "Slot " + targetSlot + " holds an Iron-man run. Only that run writes it.";
        }
        return null;
    }

    // ---- the marker (the header name's fourth segment) --------------------------------------------------------------

    /** SaveLoadScene.getSaveFileSuffix: "" for a normal game, else the fourth segment (with its separator). */
    public static String headerSegment() {
        if (!isRun())
            return "";
        String text = WORD + (mark != null ? " (console)" : "");
        if (endedDay > 0)
            text += " - fell on day " + endedDay;
        else if (wonDay > 0)
            text += " - won";
        return SEGMENT + text;
    }

    /** SaveLoadScene.getSaveFileSuffix: the third segment when the run needs one and there is none (split skips empties). */
    public static boolean needsThirdSegment() {
        return isRun();
    }

    /** The Iron-man segment of a save's header name, or null for a normal save (or an older build's, of 3 segments). */
    public static String markerOf(String headerName) {
        if (headerName == null || headerName.indexOf(SEGMENT) < 0)
            return null;
        String[] split = TextUtil.split(headerName, SEGMENT);
        if (split.length < 4)
            return null;
        String s = split[3].trim();
        return s.startsWith(WORD) ? s : null;
    }

    /** SaveLoadScene's slot button: the marker after the difficulty, silver for a run, gray when it fell, gold when won. */
    public static String slotTag(String headerName) {
        String m = isEnabled() ? markerOf(headerName) : null;
        if (m == null)
            return "";
        String color = m.contains("fell on day") ? "[GRAY]" : m.endsWith("- won") ? "[GOLD]" : "[#C8C8D0]";
        return "   [%85]" + color + m;
    }

    /** SaveLoadScene's preview: the line under the save's place (below the picture). */
    public static String previewNote(String headerName) {
        return isEnabled() && markerOf(headerName) != null ? "\n[%80][LIGHT_GRAY]Only the game saves this run." : "";
    }

    // ---- the slot a new run takes ------------------------------------------------------------------------------------

    private static File slotFile(int s) {
        return new File(WorldSave.getSaveFile(s));
    }

    /** The first numbered slot with no save, or -1. */
    public static int firstEmptySlot() {
        for (int s = 1; s <= LAST_SLOT; s++)
            if (!slotFile(s).exists())
                return s;
        return -1;
    }

    /** A slot's header name (null when it has none or it does not read). */
    private static String headerName(int s) {
        WorldSaveHeader h = WorldSave.readHeader(slotFile(s));
        if (h == null)
            return null;
        String name = h.name;
        h.dispose();
        return name;
    }

    /**
     * The New Game (or New Game+) Iron-man box was checked: the first empty slot, else the player picks a normal slot to
     * replace (named, with its date), never an Iron-man run's. {@code picked} gets the slot; {@code cancelled} runs when
     * the player backs out or every slot is an Iron-man run's.
     */
    public static void chooseSlot(UIScene scene, IntConsumer picked, Runnable cancelled) {
        int empty = firstEmptySlot();
        if (empty > 0) {
            picked.accept(empty);
            return;
        }
        Runnable cancel = () -> {
            scene.removeDialog();
            System.out.println("[TFR-Ironman] slot pick cancelled - every slot is in use");
            cancelled.run();
        };
        Dialog dialog = scene.createGenericDialog(WORD, "Every save slot is in use. Pick the slot this run will use;\n"
                + "its save is replaced at the run's first save.", Forge.getLocalizer().getMessage("lblCancel"), null, cancel, null);
        Table list = new Table();
        boolean landscape = Forge.isLandscapeMode();
        int offered = 0;
        for (int s = 1; s <= LAST_SLOT; s++) {
            File f = slotFile(s);
            WorldSaveHeader h = WorldSave.readHeader(f);
            String name = h == null ? null : h.name;
            String when = h == null || h.saveDate == null ? "" : " (" + DateFormat.getDateInstance(DateFormat.SHORT).format(h.saveDate) + ")";
            if (h != null)
                h.dispose();
            if (markerOf(name) != null)
                continue; // an Iron-man run's slot is never replaced
            String shown = name == null ? "(does not read)" : name.indexOf(SEGMENT) >= 0 ? TextUtil.split(name, SEGMENT)[0] : name;
            final int s0 = s;
            list.add(Controls.newTextButton("[%80]Slot " + s + ": " + shown + when, () -> {
                scene.removeDialog();
                System.out.println("[TFR-Ironman] every slot was in use - the player picked slot " + s0 + " to replace");
                picked.accept(s0);
            })).width(landscape ? 240 : 220).height(landscape ? 16 : 22).pad(1).row();
            offered++;
        }
        if (offered == 0) {
            System.out.println("[TFR-Ironman] every slot holds an Iron-man run - no slot for a new one");
            scene.showDialog(scene.createGenericDialog(WORD, "Every save slot holds an Iron-man run.\nNo slot is free for a new one.",
                    Forge.getLocalizer().getMessage("lblOK"), null, () -> {
                        scene.removeDialog();
                        cancelled.run();
                    }, null));
            return;
        }
        com.badlogic.gdx.scenes.scene2d.ui.ScrollPane scroll = new com.badlogic.gdx.scenes.scene2d.ui.ScrollPane(list);
        scroll.setFadeScrollBars(false);
        scroll.setScrollingDisabled(true, false);
        Table content = dialog.getContentTable();
        content.row();
        content.add(scroll).width(landscape ? 250 : 230).height(landscape ? 120 : 220).colspan(2);
        scene.showDialog(dialog);
    }

    /** The box's label: "Iron-man", or "Iron-man (slot 4)" once a slot is chosen. */
    public static String boxLabel(int chosenSlot) {
        return chosenSlot >= 1 ? WORD + " (slot " + chosenSlot + ")" : WORD;
    }

    /**
     * The "Iron-man" box of the New Game screen and the New Game+ dialog: unchecked by default; checking it picks the
     * run's slot ({@link #chooseSlot}) and shows it in the label; backing out of the pick unchecks it. {@code resized}
     * runs when the label changed width. Null on a plane without Iron-man.
     */
    public static CheckBox newBox(UIScene scene, String from, Runnable resized) {
        if (!isEnabled())
            return null;
        CheckBox box = Controls.newCheckBox(WORD);
        box.setUserObject(0);
        box.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (!box.isChecked()) {
                    box.setUserObject(0);
                    box.setText(boxLabel(0));
                    resized.run();
                    System.out.println("[TFR-Ironman] " + from + ": box unchecked");
                    return;
                }
                chooseSlot(scene, s -> {
                    box.setUserObject(s);
                    box.setText(boxLabel(s));
                    resized.run();
                    System.out.println("[TFR-Ironman] " + from + ": box checked - the run takes slot " + s);
                }, () -> {
                    box.setProgrammaticChangeEvents(false);
                    box.setChecked(false);
                    box.setProgrammaticChangeEvents(true);
                });
            }
        });
        return box;
    }

    /** The slot the box chose, or 0 when it is unchecked (or absent). */
    public static int chosenSlot(CheckBox box) {
        return box != null && box.isChecked() && box.getUserObject() instanceof Integer ? (Integer) box.getUserObject() : 0;
    }

    /**
     * At Start: the chosen slot is still free for the run - since the box was checked another run may have taken it. When
     * it has, the box is unchecked and the player told; false then.
     */
    public static boolean stillFree(UIScene scene, CheckBox box) {
        int s = chosenSlot(box);
        if (s <= 0 || markerOf(headerName(s)) == null)
            return true;
        System.out.println("[TFR-Ironman] slot " + s + " was taken by an Iron-man run since the box was checked");
        box.setProgrammaticChangeEvents(false);
        box.setChecked(false);
        box.setProgrammaticChangeEvents(true);
        box.setUserObject(0);
        box.setText(boxLabel(0));
        scene.showDialog(scene.createGenericDialog(WORD, "Slot " + s + " now holds an Iron-man run.\nCheck Iron-man again to"
                + " pick a slot.", Forge.getLocalizer().getMessage("lblOK"), null, scene::removeDialog, null));
        return false;
    }

    // ---- round 1114: the save points ---------------------------------------------------------------------------------
    //
    // A TFR game saves at fixed points (doors and places, duel start, waking after a death, the in-dungeon save after a
    // win); a world-map loss that does not kill the player wrote nothing, so Exit and Continue went back to before it. A
    // run also saves after every duel result (DuelScene's end, the one place every result - world map, town or dungeon,
    // Arena, Inn - passes), when the menu opens from the game (Exit is only on the menu) and when the app is paused
    // (Android's background, a minimized or closed window).

    /** What the post-duel save is due for ("the duel with Badger (lost)"), or null when none is. */
    private static String dueAfter;
    /** The previous scene, for the menu save (Forge's own scene stack is not public). */
    private static Object previousScene, currentScene;
    /** Set by {@link #forcedSave} for the one save that may be written in the background. */
    private static boolean backgroundNext;
    private static final java.util.concurrent.ExecutorService WRITER = java.util.concurrent.Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "TFR-Ironman-Save");
        t.setDaemon(true);
        return t;
    });
    private static volatile java.util.concurrent.Future<?> pendingWrite;

    /**
     * DuelScene's end, once the scene the duel came from has the result (setWinner / setDrawn): the run's save is due.
     * Arena and Inn (the scene is ArenaScene or EventScene) save at once - their scene keeps the screen until the event
     * ends. Inside a town or dungeon it is round 1095's in-map save, written once the result has played out; on the
     * world map {@link #tickWorldMap} writes it once the result animation, the reward screen and any dialog are done.
     */
    public static void onDuelResult(String result, String enemy, Object resultScene) {
        if (!isRun())
            return;
        dueAfter = "the duel with " + (enemy == null ? "?" : enemy) + " (" + result + ")";
        String where = resultScene == null ? "?" : resultScene.getClass().getSimpleName();
        if (resultScene instanceof forge.adventure.scene.ArenaScene || resultScene instanceof forge.adventure.scene.EventScene) {
            forcedSave(dueAfter + " in the " + (resultScene instanceof forge.adventure.scene.ArenaScene ? "Arena" : "Inn event"));
        } else if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            InMapAutoSave.request("Iron-man: " + dueAfter);
            System.out.println("[TFR-Ironman] save due after " + dueAfter + " - the in-map save writes it once the result has"
                    + " played out (" + where + ")");
        } else {
            System.out.println("[TFR-Ironman] save due after " + dueAfter + " - written once the world map is idle (" + where + ")");
        }
    }

    /**
     * WorldStage.onActing, past its guard (no result animation, no dialog, controls not frozen): the due post-duel save,
     * once the world map is on screen with no duel's foe in hand ({@code noMob}). A loss that killed the player has
     * already saved on waking (the waking save clears what is due, {@link #beforeWrite}).
     */
    public static void tickWorldMap(boolean noMob) {
        if (dueAfter == null || !noMob || !isRun() || Forge.getCurrentScene() != forge.adventure.scene.GameScene.instance())
            return;
        if (deathPending) { // round 1115: the left duel's loss killed the player - home first; the waking save saves it
            deathPending = false;
            System.out.println("[TFR-Ironman] the left duel's loss took the last life - the player wakes at home");
            forge.adventure.stage.WorldStage.getInstance().resetPlayerLocation();
            return;
        }
        try {
            forge.adventure.stage.WorldStage.getInstance().getPlayerSprite().storePos();
        } catch (RuntimeException e) {
            System.out.println("[TFR-Ironman] the post-duel save keeps the last stored spot: " + e);
        }
        WorldSave.requestPreview(true);
        forcedSave(dueAfter);
    }

    /**
     * SessionLog.onScene, every scene change: the menu opened from the game (the world map or a place) saves the run - so
     * Exit, which is only on the menu, leaves nothing unsaved. Not while a duel's result is still playing out there.
     */
    public static void onScene(Object scene) {
        previousScene = currentScene;
        currentScene = scene;
        if (!(scene instanceof forge.adventure.scene.StartScene) || !isRun())
            return;
        if (!(previousScene instanceof forge.adventure.scene.GameScene) && !(previousScene instanceof forge.adventure.scene.TileMapScene))
            return;
        String busy = resultInFlight();
        if (busy != null) {
            System.out.println("[TFR-Ironman] the menu opened while " + busy + " - not saved here (the result saves when it"
                    + " has played out)");
            return;
        }
        forcedSave("the menu opened");
    }

    /** Forge.pause (Android's background, a minimized or closing window): the run is saved, unless a duel is on. */
    public static void onAppPause() {
        if (!isRun())
            return;
        Object scene = Forge.getCurrentScene();
        if (!(scene instanceof forge.adventure.scene.GameScene) && !(scene instanceof forge.adventure.scene.TileMapScene)
                && !(scene instanceof forge.adventure.scene.StartScene)) {
            System.out.println("[TFR-Ironman] the app paused in " + (scene == null ? "no scene" : scene.getClass().getSimpleName())
                    + " - not saved (a duel left now is judged on the next load; elsewhere the last save stands)");
            return;
        }
        String busy = resultInFlight();
        if (busy != null) {
            System.out.println("[TFR-Ironman] the app paused while " + busy + " - not saved");
            return;
        }
        if (scene instanceof forge.adventure.scene.StartScene && dueAfter == null) {
            System.out.println("[TFR-Ironman] the app paused on the menu - the menu's save stands");
            return;
        }
        forcedSave("the app paused");
    }

    /** A duel's result still playing out on the world map or in a place, or null. */
    private static String resultInFlight() {
        if (forge.adventure.stage.WorldStage.getInstance().isPaused())
            return "a result plays out on the world map";
        if (forge.adventure.stage.MapStage.getInstance().isInMap() && forge.adventure.stage.MapStage.getInstance().isPaused())
            return "a result plays out in a place";
        return null;
    }

    /** One forced save of the run's slot, timed and logged. The post-duel save is written in the background. */
    private static void forcedSave(String why) {
        if (WorldSave.isSaveBlocked()) {
            System.out.println("[TFR-Ironman] forced save (" + why + ") skipped: saves are blocked (" + WorldSave.getSaveBlockReason() + ")");
            return;
        }
        boolean postDuel = why.equals(dueAfter) || (dueAfter != null && why.startsWith(dueAfter));
        dueAfter = null;
        backgroundNext = postDuel;
        long started = System.currentTimeMillis();
        boolean saved;
        try {
            saved = WorldSave.getCurrentSave().autoSave();
        } finally {
            backgroundNext = false;
        }
        System.out.println("[TFR-Ironman] forced save (" + why + ", slot " + slot + ") " + (saved ? "done" : "FAILED") + ": "
                + (System.currentTimeMillis() - started) + " ms on the game thread" + (postDuel ? " (written in the background)" : ""));
    }

    /** WorldSave.writeSave, first: a background write still running finishes first; a save of the run's slot is the due one. */
    public static void beforeWrite(int savingSlot) {
        awaitWrite("a save");
        if (dueAfter != null && isRun() && savingSlot == slot) {
            System.out.println("[TFR-Ironman] the save due after " + dueAfter + " is made by this one");
            dueAfter = null;
        }
    }

    /** WorldSave.load and writeSave: never read or write a slot while the background save may still be writing it. */
    public static void awaitWrite(String before) {
        java.util.concurrent.Future<?> f = pendingWrite;
        if (f == null || f.isDone())
            return;
        long started = System.currentTimeMillis();
        try {
            f.get(30, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception e) {
            System.out.println("[TFR-Ironman] the background save did not finish before " + before + ": " + e);
        }
        System.out.println("[TFR-Ironman] waited " + (System.currentTimeMillis() - started) + " ms for the background save"
                + " before " + before);
    }

    /** Write the save file. */
    public interface SaveWrite {
        void write(WorldSaveHeader header) throws java.io.IOException;
    }

    /** Detach the header (its preview) from the game thread. */
    public interface HeaderSnapshot {
        WorldSaveHeader take() throws java.io.IOException;
    }

    /**
     * WorldSave.writeSave, the save built in memory (the serializing stays on the game thread, it reads the live game):
     * the post-duel save's file work - deflate, write, fsync, the read-back check, the .old copy and the move - runs on
     * this class's own thread. True when it was handed over; false writes it on the game thread as before. A later save
     * or load of any slot waits for it ({@link #awaitWrite}).
     */
    public static boolean writeInBackground(int savingSlot, long started, HeaderSnapshot snapshot, SaveWrite write) {
        if (!backgroundNext || !isRun() || savingSlot != slot)
            return false;
        backgroundNext = false;
        final WorldSaveHeader header;
        try {
            header = snapshot.take();
        } catch (Exception e) {
            System.out.println("[TFR-Ironman] the header would not detach - written on the game thread: " + e);
            return false;
        }
        final long gameThreadMs = System.currentTimeMillis() - started;
        final String file = WorldSave.filename(savingSlot);
        pendingWrite = WRITER.submit(() -> {
            long t0 = System.currentTimeMillis();
            String error = null;
            try {
                write.write(header);
            } catch (Exception e) {
                error = e.toString();
                e.printStackTrace();
            }
            long backgroundMs = System.currentTimeMillis() - t0;
            final String failed = error;
            System.out.println("[TFR-Perf] Iron-man save slot=" + savingSlot + ": " + gameThreadMs + " ms on the game thread"
                    + " (building it), " + backgroundMs + " ms in the background (writing it)"
                    + (failed == null ? "" : " - FAILED, the save on disk is unchanged: " + failed));
            post(() -> {
                if (failed == null) {
                    Config.instance().getSettingData().lastActiveSave = file;
                    Config.instance().saveSettings();
                    System.out.println("[TFR-Perf] save slot=" + savingSlot + " took " + (gameThreadMs + backgroundMs) + " ms ("
                            + new File(WorldSave.getSaveFile(savingSlot)).length() / 1024 + " KB)");
                    recordWrite(savingSlot, header.saveDate); // round 1115: the date written, not the live header's
                } else {
                    try {
                        GameHUD.getInstance().addNotification("[RED]The Iron-man save failed - see forge.log.", true);
                    } catch (RuntimeException e) {
                        System.out.println("[TFR-Ironman] the save-failed notice could not be shown: " + e);
                    }
                }
            });
        });
        return true;
    }

    /**
     * ReloadJab.onLoaded (every load). Round 1114: the run's .sav was cut off and its .old was loaded - one save step back,
     * logged. Round 1115 (pick F): a run's save older than this profile's record of the run's last write (a restore from
     * Data or Settings > Files, or a copied file) marks the run "Iron-man (console)". The game's own .old rescue never
     * marks.
     */
    public static void onLoaded(java.util.Date saveDate, boolean rescued) {
        if (!isRun())
            return;
        if (rescued) {
            System.out.println("[TFR-Ironman] the run's save (slot " + slot + ") was cut off - loaded its .old, the save before"
                    + " it (the game's own backup; the player cannot pick it)");
            return;
        }
        long last = lastWrite();
        long saved = saveDate == null ? 0L : saveDate.getTime();
        if (last > 0 && saved > 0 && saved < last - 1000L) {
            String when = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date(saved));
            String lastWhen = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").format(new java.util.Date(last));
            markRun("older save", "a save of the run from " + when + " was loaded; the run last saved at " + lastWhen);
        }
    }

    // ---- round 1115: the marks, a left duel, the run's end ------------------------------------------------------------

    /** A loss applied on load killed the player: home on the first idle world-map frame ({@link #tickWorldMap}). */
    private static boolean deathPending;
    /** The profile's record of each run's last write, outside the adventure folder that Data > Restore and the version
     *  backups rewind, and outside the profile folder that Settings > Files restores: the cache folder. */
    private static final String RECORD_FILE = forge.localinstance.properties.ForgeConstants.CACHE_DIR + "tfr_ironman.properties";

    private static long seed() {
        WorldSave save = WorldSave.getCurrentSave();
        return save == null || save.getWorld() == null ? 0L : save.getWorld().getSeed();
    }

    private static java.util.Properties readRecord() {
        java.util.Properties p = new java.util.Properties();
        File f = new File(RECORD_FILE);
        if (f.isFile()) {
            try (java.io.InputStream in = new java.io.FileInputStream(f)) {
                p.load(in);
            } catch (java.io.IOException e) {
                System.out.println("[TFR-Ironman] could not read " + RECORD_FILE + ": " + e);
            }
        }
        return p;
    }

    private static long lastWrite() {
        try {
            return Long.parseLong(readRecord().getProperty("lastSave." + seed(), "0"));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    /** Every write of the run's slot (WorldSave's on the game thread through SessionLog.onSaved, or the background one). */
    static void recordWrite(int savedSlot, java.util.Date saved) {
        if (!isRun() || savedSlot != slot || saved == null)
            return;
        if (claimPending) { // round 1122: the run's first save is on disk; the slot is the run's
            claimPending = false;
            System.out.println("[TFR-Ironman] the run's first save is on disk (slot " + slot + ") - the slot is the run's");
        }
        java.util.Properties p = readRecord();
        p.setProperty("lastSave." + seed(), String.valueOf(saved.getTime()));
        File f = new File(RECORD_FILE);
        f.getParentFile().mkdirs();
        try (java.io.OutputStream out = new java.io.FileOutputStream(f)) {
            p.store(out, "TFR round 1115: each Iron-man run's last save, per world seed (an older load marks the run)");
        } catch (java.io.IOException e) {
            System.out.println("[TFR-Ironman] could not write " + RECORD_FILE + ": " + e);
        }
    }

    /** SessionLog.onSaved: a save written on the game thread. */
    static void onSaved(int savedSlot) {
        WorldSave save = WorldSave.getCurrentSave();
        recordWrite(savedSlot, save == null || save.header == null ? null : save.header.saveDate);
    }

    /**
     * The agent bridge's console and the player's (Console.command): a typed command that ran marks the run "Iron-man
     * (console)" (pick F). A place's own scripted command (a dialog's runCommand, an item's rune) is play, not a mark.
     */
    public static void onConsole(String text, String response) {
        if (!isRun() || text == null || text.trim().isEmpty() || text.trim().equalsIgnoreCase("exit"))
            return;
        if (response != null && response.startsWith("Command not found"))
            return;
        markRun("console", "a console command: \"" + text.trim() + "\"");
    }

    private static void markRun(String why, String detail) {
        if (mark != null) {
            System.out.println("[TFR-Ironman] already marked (" + mark + "); also " + detail);
            return;
        }
        mark = why;
        if (dueAfter == null) // saved on the next idle world-map frame, so the mark is on disk at once
            dueAfter = "the mark (" + why + ")";
        System.out.println("[TFR-Ironman] the run is marked \"Iron-man (console)\" (" + why + "): " + detail
                + " - saved with the next save");
    }

    /**
     * ReloadJab.onLoaded in a run (pick G: the mid-duel-quit judge runs, its penalties do not): a duel left mid-fight that
     * round 735 counts, or a lost duel the loaded save is older than, is lost now - the defeat's cost (gold and life,
     * AdventurePlayer.defeated) once, the notice, and the save. Home after it if it took the last life.
     */
    public static void applyLostDuel(String enemy, String how) {
        if (!isRun() || Current.player() == null)
            return;
        String foe = enemy == null || enemy.isEmpty() ? "your foe" : enemy;
        int goldBefore = Current.player().getGold(), lifeBefore = Current.player().getLife();
        boolean dead = Current.player().defeated();
        System.out.println("[TFR-Ironman] " + how + " (" + foe + ") - counted as a lost duel: gold " + goldBefore + " -> "
                + Current.player().getGold() + ", life " + lifeBefore + " -> " + Current.player().getLife()
                + (dead ? " (the last life - the player wakes at home)" : ""));
        try {
            GameHUD.getInstance().addNotification("[BLACK]You left the duel with " + foe + " - it counts as lost.", true);
        } catch (RuntimeException e) {
            System.out.println("[TFR-Ironman] the left-duel notice could not be shown: " + e);
        }
        deathPending = dead;
        dueAfter = "the left duel with " + foe + " (lost)";
    }

    /** WorldStage.triggerGameLost (every caller - the Capitol, the last free town, the Star, the console): the run is over. */
    public static void onRunLost() {
        if (!isRun() || endedDay > 0)
            return;
        endedDay = Math.max(1, Current.world() == null ? 1 : Current.world().getCurrentDay());
        System.out.println("[TFR-Ironman] run over: the realm fell on day " + endedDay + " (slot " + slot + " kept, never deleted)");
        saveRunEnd("the realm fell");
    }

    /** WorldStage.triggerGameWon: the run is won; play goes on. */
    public static void onRunWon() {
        if (!isRun() || wonDay > 0)
            return;
        wonDay = Math.max(1, Current.world() == null ? 1 : Current.world().getCurrentDay());
        System.out.println("[TFR-Ironman] run won on day " + wonDay + " (slot " + slot + ")");
        saveRunEnd("the run was won");
    }

    private static void saveRunEnd(String why) {
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            InMapAutoSave.request("Iron-man: " + why);
            return;
        }
        WorldSave.requestPreview(true);
        forcedSave(why);
    }

    /**
     * WorldStage.enter: a new run's first save ({@link #claimSlotIfNew}); and a run whose realm fell shows only the defeat
     * dialog again (History and Return to Main Menu) - an ended run is never played on.
     */
    public static void onWorldEntered() {
        claimSlotIfNew();
        if (!isRun() || endedDay <= 0)
            return;
        System.out.println("[TFR-Ironman] an ended run was loaded (fell on day " + endedDay + ") - only the defeat dialog");
        forge.adventure.stage.WorldStage.getInstance().triggerGameLost("[RED]This Iron-man run is over.[]\nYour realm fell on day "
                + endedDay + ".");
    }

    // ---- the log ----------------------------------------------------------------------------------------------------

    /** The session lines' {@code ironman=} value: off, on, ended or won. */
    public static String state() {
        if (!run)
            return "off";
        return endedDay > 0 ? "ended" : wonDay > 0 ? "won" : "on";
    }

    /** For a caller off the GL thread that needs the notice on it. */
    static void post(Runnable r) {
        if (Gdx.app != null)
            Gdx.app.postRunnable(r);
    }
}
