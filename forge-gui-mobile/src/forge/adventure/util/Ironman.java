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
    /** Set by a new run's world; the first world-map frame saves it into its slot ({@link #claimSlotIfNew}). */
    private static boolean claimPending;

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
     */
    public static void claimSlotIfNew() {
        if (!claimPending)
            return;
        claimPending = false;
        if (!isRun())
            return;
        if (forge.adventure.stage.MapStage.getInstance().isInMap()) {
            InMapAutoSave.request("the Iron-man run's first save (slot " + slot + ")");
            System.out.println("[TFR-Ironman] forced save (the run's first, slot " + slot + ") asked for - written once the"
                    + " place is on screen");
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
                    + " in " + (System.currentTimeMillis() - started) + " ms");
        }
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
