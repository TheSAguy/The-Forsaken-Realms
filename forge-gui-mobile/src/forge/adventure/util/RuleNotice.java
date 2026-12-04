package forge.adventure.util;

import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.scene.GameScene;
import forge.adventure.scene.SettingsScene;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.stage.WorldStage;

import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

/**
 * TFR round 1128 (logs-1204 P3-61; the user: "Yes, with Apply button"): a save that loads with a per-save rule unlike
 * the choice the player made in Settings with no game running asks once whether to take that choice.
 *
 * <p>Why: with no game running, Settings' three rule rows (leveling, Disable Notoriety, the reload promise) set only the
 * profile - the next new game's seed (round 825; round 1109's gray note says so). A save that keeps its own rules
 * ({@link forge.adventure.player.AdventurePlayer#hasRulesPerSave}) never reads the profile again. A veteran ticked
 * Disable Notoriety with no game, loaded their save (still on, Notoriety 101) and conceded 12 duels on turn 0, about
 * 8,600 gold, to bring Notoriety down before they found the in-game row.
 *
 * <p>Once per change: a no-game switch stamps the time in ReloadJab's store (outside every save, in the profile's
 * adventure folder: {@code ruleNoGame.<field>}). On a load, a rule is due when the save keeps its own value, that value
 * differs from the profile's, the save was last written before the switch (it was not played since), and the player has
 * not answered Keep for this very switch on this world ({@code ruleNotice.kept.<seed>.<field>} = that stamp). Apply
 * makes the save match, so nothing stays due; Keep writes the record, so a reload of the same unsaved file stays quiet.
 * A newer switch is a new stamp and may ask again. A save from before per-save rules reads the profile already, so it
 * is never due; a save that never differed is never due. An Iron-man run is always watched (round 1115), so the reload
 * promise is never offered there. [TFR-RuleNotice].
 */
public final class RuleNotice {
    private RuleNotice() {
    }

    /** Settings' three per-save rule rows, in the screen's order. */
    public static final String[] FIELDS = {"ascendanceDisabled", "notorietyDisabled", "reloadJabOptOut"};
    static final String CHANGED = "ruleNoGame.";
    static final String KEPT = "ruleNotice.kept.";
    static final String APPLY = "Apply to this save", KEEP = "Keep";
    private static final float POLL_SECONDS = 0.5f;

    /** One rule as the load sees it. {@code save} null: the save reads the profile (no own value, or no knob). */
    static final class Rule {
        final String field;
        final Boolean save;
        final boolean profile;
        final long changedAt, keptFor;

        Rule(String field, Boolean save, boolean profile, long changedAt, long keptFor) {
            this.field = field;
            this.save = save;
            this.profile = profile;
            this.changedAt = changedAt;
            this.keptFor = keptFor;
        }
    }

    /** The whole decision, pure for the unit test: the fields the notice lists, in order (empty = no notice). */
    static List<String> due(List<Rule> rules, Long saveDate, boolean ironmanRun) {
        List<String> out = new ArrayList<>();
        for (Rule r : rules) {
            if (r.save == null || r.save == r.profile || r.changedAt <= 0)
                continue; // reads the profile, or matches it, or no switch made with no game
            if (saveDate != null && saveDate >= r.changedAt)
                continue; // played (written) since the switch: what it keeps is the player's own pick
            if (r.keptFor == r.changedAt)
                continue; // Keep was the answer to this very switch on this world
            if (ironmanRun && "reloadJabOptOut".equals(r.field))
                continue; // a run is always watched: the promise row changes nothing there
            out.add(r.field);
        }
        return out;
    }

    /** The row's check box for a rule value: leveling and the promise read inverted (their rows say "on"). */
    static boolean checked(String field, boolean value) {
        return "notorietyDisabled".equals(field) ? value : !value;
    }

    /** One line of the notice: the row's own name, then the save's and the choice's check box. */
    static String line(String rowName, String field, boolean save, boolean choice) {
        return "[GOLD]" + rowName + "[]\nThis save: " + (checked(field, save) ? "on" : "off") + ". Your new choice: "
                + (checked(field, choice) ? "on" : "off") + ".";
    }

    /** The notice's text above the buttons. */
    static String text(List<String> lines) {
        StringBuilder b = new StringBuilder(lines.size() == 1
                ? "You changed this rule in Settings with no game running, so this save kept its own:"
                : "You changed these rules in Settings with no game running, so this save kept its own:");
        for (String l : lines)
            b.append("\n\n").append(l);
        b.append("\n\nApply your new choice to this save? You can change it later in Settings.");
        return b.toString();
    }

    // ---- the game ---------------------------------------------------------------------------------------------------

    /** SettingsScene's rule row with no game running: stamps the switch (the profile's own value is saved there). */
    public static void onNoGameSwitch(String field, boolean value) {
        try {
            long now = System.currentTimeMillis();
            ReloadJab.updateStore(p -> p.setProperty(CHANGED + field, String.valueOf(now)));
            System.out.println("[TFR-RuleNotice] no-game switch: " + field + " = " + value + " (stamp " + now
                    + ") - a save that keeps its own value and was last saved before now asks once on load");
        } catch (RuntimeException e) {
            System.err.println("[TFR-RuleNotice] stamp failed: " + e);
        }
    }

    private static List<String> pending;
    private static long pendingSeed;
    private static Timer.Task task;

    /** ReloadJab.onLoaded (WorldSave.load, a load that succeeded): decides; the notice waits for a calm game screen. */
    static void onLoaded(java.util.Date saveDate) {
        pending = null;
        try {
            Properties p = ReloadJab.readStore();
            long seed = ReloadJab.seed();
            List<Rule> rules = new ArrayList<>();
            for (String f : FIELDS)
                rules.add(new Rule(f, CustomDifficulty.rule(f), CustomDifficulty.profileRule(f), longProp(p, CHANGED + f),
                        longProp(p, KEPT + seed + "." + f)));
            List<String> due = due(rules, saveDate == null ? null : saveDate.getTime(), Ironman.isRun());
            if (due.isEmpty())
                return;
            StringBuilder why = new StringBuilder();
            for (Rule r : rules)
                if (due.contains(r.field))
                    why.append(why.length() == 0 ? "" : ", ").append(r.field).append(" save=").append(r.save)
                            .append(" choice=").append(r.profile).append(" switched=").append(r.changedAt);
            System.out.println("[TFR-RuleNotice] due on load (world " + seed + ", saved "
                    + (saveDate == null ? "?" : saveDate.getTime()) + "): " + why);
            pending = due;
            pendingSeed = seed;
            if (task != null && task.isScheduled())
                return;
            task = Timer.schedule(new Timer.Task() {
                @Override
                public void run() {
                    tick();
                }
            }, POLL_SECONDS, POLL_SECONDS);
        } catch (Exception e) {
            pending = null;
            System.err.println("[TFR-RuleNotice] load check failed: " + e);
        }
    }

    private static void tick() {
        try {
            if (pending == null || ReloadJab.seed() != pendingSeed || "ended".equals(Ironman.state())) {
                if (pending != null)
                    System.out.println("[TFR-RuleNotice] dropped - another world loaded or the run is over");
                pending = null;
                stop();
                return;
            }
            if (!(Forge.getCurrentScene() instanceof GameScene) || !calm())
                return;
            List<String> fields = pending;
            pending = null;
            stop();
            show(fields);
        } catch (Exception e) {
            System.err.println("[TFR-RuleNotice] tick failed: " + e);
            pending = null;
            stop();
        }
    }

    private static void stop() {
        if (task != null)
            task.cancel();
        task = null;
    }

    /** No transition, no other dialog up, the player standing still (DifficultyHints' test). */
    private static boolean calm() {
        WorldStage world = WorldStage.getInstance();
        return !Forge.advFreezePlayerControls && Forge.getTransitionScreen() == null
                && !world.isDialogOnlyInput() && !MapStage.getInstance().isDialogOnlyInput()
                && (world.getPlayerSprite() == null || !world.getPlayerSprite().isMoving());
    }

    private static void show(List<String> fields) {
        List<String> lines = new ArrayList<>();
        StringBuilder names = new StringBuilder();
        for (String f : fields) {
            Boolean save = CustomDifficulty.rule(f);
            lines.add(line(SettingsScene.ruleRowName(f), f, save != null && save, CustomDifficulty.profileRule(f)));
            names.append(names.length() == 0 ? "" : ", ").append(f);
        }
        long seed = pendingSeed;
        GameStage stage = MapStage.getInstance().isInMap() ? MapStage.getInstance() : WorldStage.getInstance();
        Dialog dialog = stage.getDialog();
        dialog.getContentTable().clear();
        dialog.getButtonTable().clear();
        dialog.clearListeners();
        TypingLabel heading = Controls.newTypingLabel("[%120]Your Settings Choice");
        heading.skipToTheEnd();
        dialog.getContentTable().add(heading).padBottom(6f).row();
        TypingLabel label = Controls.newTypingLabel(text(lines));
        label.setWrap(true);
        label.skipToTheEnd();
        // The stage is 480x270 in landscape, 270x480 in portrait (config.json). Landscape: wide text and the buttons
        // side by side, so three rules still fit the 270 height; portrait: DifficultyHints' 250 / 240, stacked, each
        // button a whole row to tap on a phone.
        boolean wide = Forge.isLandscapeMode();
        dialog.getContentTable().add(label).width(wide ? 400f : 250f).row();
        dialog.getButtonTable().add(Controls.newTextButton(APPLY, () -> {
            stage.hideDialog();
            apply(fields);
        })).width(wide ? 200f : 240f).pad(0f, 0f, wide ? 0f : 4f, wide ? 8f : 0f);
        if (!wide)
            dialog.getButtonTable().row();
        dialog.getButtonTable().add(Controls.newTextButton(KEEP, () -> {
            stage.hideDialog();
            keep(fields, seed);
        })).width(wide ? 160f : 240f).row();
        dialog.setKeepWithinStage(true);
        stage.showDialog();
        System.out.println("[TFR-RuleNotice] shown: " + names + " (" + (forge.gui.GuiBase.isAndroid() ? "Android" : "desktop")
                + ", " + (stage instanceof MapStage ? "in a map" : "world map") + ")");
    }

    /** Apply: each rule through the in-game rule row's own path (SettingsScene.applyRule), so it logs and acts alike. */
    private static void apply(List<String> fields) {
        System.out.println("[TFR-RuleNotice] answered Apply: " + String.join(", ", fields));
        for (String f : fields)
            SettingsScene.applyRule(f, CustomDifficulty.profileRule(f), "load notice");
    }

    /** Keep: the save stays; this switch is answered for this world, so the next load does not ask again. */
    private static void keep(List<String> fields, long seed) {
        Properties p = ReloadJab.readStore();
        ReloadJab.updateStore(s -> {
            for (String f : fields)
                s.setProperty(KEPT + seed + "." + f, String.valueOf(longProp(p, CHANGED + f)));
        });
        System.out.println("[TFR-RuleNotice] answered Keep: " + String.join(", ", fields) + " - the save keeps its own"
                + " (world " + seed + ")");
    }

    private static long longProp(Properties p, String key) {
        try {
            return Long.parseLong(p.getProperty(key, "0"));
        } catch (NumberFormatException e) {
            return 0L;
        }
    }
}
