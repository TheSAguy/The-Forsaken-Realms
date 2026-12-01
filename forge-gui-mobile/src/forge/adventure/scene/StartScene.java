package forge.adventure.scene;

import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.SelectBox;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.data.ConfigData;
import forge.adventure.stage.GameHUD;
import forge.adventure.stage.GameStage;
import forge.adventure.stage.MapStage;
import forge.adventure.util.AdventureBackgroundDownloader;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.world.WorldSave;
import forge.assets.FSkinTexture;
import forge.gui.GuiBase;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgeProfileProperties;
import forge.screens.TransitionScreen;
import forge.sound.SoundSystem;
import forge.util.ZipUtil;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

/**
 * First scene after the splash screen
 */
public class StartScene extends UIScene {
    private static StartScene object;
    Dialog exitDialog, backupDialog, zipDialog, unzipDialog;
    TextraButton saveButton, resumeButton, continueButton;
    TypingLabel version = Controls.newTypingLabel("{GRADIENT}[%80]v." + Forge.getDeviceAdapter().getVersionString() + "{ENDGRADIENT}");


    public StartScene() {
        super(Forge.isLandscapeMode() ? "ui/start_menu.json" : "ui/start_menu_portrait.json");
        ui.onButtonPress("Start", StartScene.this::NewGame);
        ui.onButtonPress("Start+", this::NewGamePlus);
        ui.onButtonPress("Load", StartScene.this::Load);
        ui.onButtonPress("Save", StartScene.this::Save);
        ui.onButtonPress("Resume", StartScene.this::Resume);
        ui.onButtonPress("Continue", StartScene.this::Continue);
        ui.onButtonPress("Settings", StartScene.this::settings);
        ui.onButtonPress("Backup", StartScene.this::backup);
        ui.onButtonPress("Exit", StartScene.this::Exit);
        ui.onButtonPress("Switch", StartScene.this::switchToClassic);


        saveButton = ui.findActor("Save");
        resumeButton = ui.findActor("Resume");
        continueButton = ui.findActor("Continue");

        saveButton.setVisible(false);
        resumeButton.setVisible(false);
        // Standalone-game version tag (MOD_SCOPE.md #89): planes that set modVersion in their
        // config.json get it appended to the engine version on the start menu.
        // Format overhauled 2026-08-22 (user spec): "v<engine build> | TFR v<mod version> -
        // <mod build date>" - engineBuildVersion tracks the last upstream Forge snapshot merged
        // (static across TFR-only rounds), modVersion/modVersionDate bump every TFR round. Falls
        // back to the raw engine version string if engineBuildVersion isn't set.
        ConfigData configData = Config.instance().getConfigData();
        String modVersion = configData == null ? null : configData.modVersion;
        if (modVersion != null && !modVersion.isEmpty()) {
            String engineBuild = configData.engineBuildVersion != null && !configData.engineBuildVersion.isEmpty()
                    ? configData.engineBuildVersion : Forge.getDeviceAdapter().getVersionString();
            String dateSuffix = configData.modVersionDate != null && !configData.modVersionDate.isEmpty()
                    ? " - " + configData.modVersionDate : "";
            version.setText("{GRADIENT}[%80]v" + engineBuild + " | TFR v" + modVersion + dateSuffix + "{ENDGRADIENT}");
            // VeggieShark report: this title line is read from config.json - the DATA. The PROGRAM is the jar, and its
            // build time is in the jar's own build.txt. A log from an old program under new data (an update unzipped
            // over a running game, an old shortcut) read exactly like the new one; this line tells them apart.
            java.util.Date built = programBuildTime();
            System.out.println("[TFR-Build] data TFR v" + modVersion + dateSuffix + " | program built "
                    + (built == null ? "(unknown)" : new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm").format(built)));
        }
        forge.adventure.util.SessionLog.onStart(); // round 777
        version.setHeight(5);
        version.skipToTheEnd();
        ui.addActor(version);
    }

    /**
     * Round 704 (auto-shared Android logs): the program's build time. On Android the APK carries build.txt as an asset,
     * not on the classpath - AssetsDownloader reads it the same way - so BuildInfo.getTimestamp() found no stream and
     * printed a NullPointerException trace on every launch, and the [TFR-Build] line said "(unknown)".
     */
    private static java.util.Date programBuildTime() {
        if (!GuiBase.isAndroid())
            return forge.util.BuildInfo.getTimestamp();
        try {
            FileHandle buildTxt = com.badlogic.gdx.Gdx.files.internal("build.txt");
            if (!buildTxt.exists())
                return null;
            return new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss").parse(buildTxt.readString().trim());
        } catch (Exception e) {
            System.out.println("[TFR-Build] the APK's build.txt could not be read: " + e);
            return null;
        }
    }

    public static StartScene instance() {
        if (object == null)
            object = new StartScene();
        return object;
    }

    public boolean NewGame() {
        Forge.switchScene(NewGameScene.instance());
        return true;
    }

    public boolean Save() {
        if (forge.adventure.util.Ironman.refused("Save")) { // TFR round 1113
            showDialog(createGenericDialog("", forge.adventure.util.Ironman.REFUSAL, Forge.getLocalizer().getMessage("lblOK"), null, null, null));
        } else if (TileMapScene.instance().currentMap().isInMap()) {
            Dialog noSave = createGenericDialog("", Forge.getLocalizer().getMessage("lblGameNotSaved"), Forge.getLocalizer().getMessage("lblOK"),null, null, null);
            showDialog(noSave);
        } else {
            SaveLoadScene.instance().setMode(SaveLoadScene.Modes.Save);
            Forge.switchScene(SaveLoadScene.instance());
        }
        return true;
    }

    public boolean Load() {
        SaveLoadScene.instance().setMode(SaveLoadScene.Modes.Load);
        Forge.switchScene(SaveLoadScene.instance());
        return true;
    }

    public boolean Resume() {
        if (MapStage.getInstance().isInMap())
            Forge.switchScene(TileMapScene.instance());
        else
            Forge.switchScene(GameScene.instance());
        GameHUD.getInstance().getTouchpad().setVisible(false);
        return true;
    }

    boolean loaded = false;

    public boolean Continue() {
        final String lastActiveSave = Config.instance().getSettingData().lastActiveSave;

        if (WorldSave.isSafeFile(lastActiveSave)) {
            if (loaded)
                return true;
            loaded = true;
            try {
                Forge.setTransitionScreen(new TransitionScreen(() -> {
                    loaded = false;
                    if (WorldSave.load(WorldSave.filenameToSlot(lastActiveSave))) {
                        SoundSystem.instance.changeBackgroundTrack();
                        Forge.switchScene(GameScene.instance());
                    } else {
                        Forge.clearTransitionScreen();
                        showContinueFailed(); // TFR round 931 (Fable P2-14): it used to say nothing
                    }
                }, null, false, true, Forge.getLocalizer().getMessage("lblLoadingWorld")));
            } catch (Exception e) {
                loaded = false;
                Forge.clearTransitionScreen();
            }
        }

        return true;
    }

    public boolean settings() {
        Forge.switchScene(SettingsScene.instance());
        return true;
    }

    public boolean backup() {
        if (Forge.getDeviceAdapter().needFileAccess()) {
            Forge.getDeviceAdapter().requestFileAcces();
            return true;
        }
        if (backupDialog == null) {
            backupDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblData"),
                null, Forge.getLocalizer().getMessage("lblBackup"),
                Forge.getLocalizer().getMessage("lblRestore"),
                    () -> {
                        removeDialog();
                        Timer.schedule(new Timer.Task() {
                            @Override
                            public void run() {
                                generateBackup();
                            }
                        }, 0.2f);
                    },
                    () -> {
                        removeDialog();
                        Timer.schedule(new Timer.Task() {
                            @Override
                            public void run() {
                                restoreBackup();
                            }
                        }, 0.2f);
                    }, true, Forge.getLocalizer().getMessage("lblCancel"), false);
        }
        showDialog(backupDialog);
        return true;
    }
    private final SelectBox<String> backupSelectBox = Controls.newComboBox();
    private final Array<String> fileNames = new Array<>();
    private final String prefixPattern = ZipUtil.backupAdvFile.replace(".adv", "");
    private final Pattern strictBackupRegex = Pattern.compile("^" + Pattern.quote(prefixPattern) + "_\\d{6}_\\d{6}\\.adv$");
    public boolean generateBackup() {
        try {
            File source = new FileHandle(ForgeProfileProperties.getUserDir() + "/adventure").file();
            File targetDir = new FileHandle(Forge.getDeviceAdapter().getDownloadsDir()).file();

            String timestampedFileName = ZipUtil.newAdvBackupName();
            File targetFile = new File(targetDir, timestampedFileName);

            ZipUtil.zip(source, targetDir, timestampedFileName);

            if (targetFile.exists() && ZipUtil.isValidZip(targetFile)) {
                zipDialog = createGenericDialog("",
                    Forge.getLocalizer().getMessage("lblSaveLocation") + "\n" + targetFile.getAbsolutePath(),
                    Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
            } else {
                throw new IOException("Backup verification failed. The generated file is corrupted.");
            }
        } catch (IOException e) {
            zipDialog = createGenericDialog("",
                Forge.getLocalizer().getMessage("lblErrorSavingFile") + "\n\n" + e.getMessage(),
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
        } finally {
            showDialog(zipDialog);
        }
        return true;
    }
    public void showVersionBackupResult(boolean backedUp) {
        // TFR round 1040 (logs-1115 P2-4): the stock text sends every updating player to Data > Restore; the plane's
        // tips.json says the saves are safe and Restore is for when something goes wrong (stock text elsewhere)
        String tfrText = null;
        if (backedUp) {
            try {
                tfrText = forge.adventure.util.TfrTips.text("versionBackup.done");
            } catch (RuntimeException e) {
                System.err.println("[TFR-Restore] tips.json versionBackup.done failed: " + e);
            }
        }
        TextraLabel message = Controls.newTextraLabel(tfrText != null ? tfrText
                : Forge.getLocalizer().getMessage(backedUp ? "lblVersionBackupDone" : "lblVersionBackupFailed"));
        message.setWrap(true);
        Dialog dialog = createGenericDialog("", null, Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
        dialog.getContentTable().add(message).width(Forge.isLandscapeMode() ? 250f : 150f);
        showDialog(dialog);
    }
    public boolean restoreBackup() {
        File downloadDir = new FileHandle(Forge.getDeviceAdapter().getDownloadsDir()).file();

        List<File> files = new ArrayList<>();
        for (File dir : new File[] {downloadDir, new File(ForgeConstants.USER_ADVENTURE_BACKUP_DIR)}) {
            File[] found = dir.listFiles((d, name) -> strictBackupRegex.matcher(name).matches());
            if (found != null)
                files.addAll(Arrays.asList(found));
        }

        if (files.isEmpty()) {
            zipDialog = createGenericDialog("",
                Forge.getLocalizer().getMessageorUseDefault("lblNoBackupsFound", "No backups found!"),
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
            showDialog(zipDialog);
            return false;
        }

        files.sort((f1, f2) -> Long.compare(f2.lastModified(), f1.lastModified()));

        fileNames.clear();
        for (File file : files) {
            fileNames.add(file.getName());
        }
        backupSelectBox.clearItems();
        backupSelectBox.setItems(fileNames);

        unzipDialog = createGenericDialog("",
            Forge.getLocalizer().getMessage("lblDoYouWantToRestoreBackup"),
            Forge.getLocalizer().getMessage("lblYes"), Forge.getLocalizer().getMessage("lblNo"),
            () -> {
                File source = files.get(backupSelectBox.getSelectedIndex());
                File target = new FileHandle(ForgeProfileProperties.getUserDir() + "/adventure").file().getParentFile();
                removeDialog();

                if (!ZipUtil.isValidZip(source)) {
                    zipDialog = createGenericDialog("",
                        Forge.getLocalizer().getMessageorUseDefault("lblCorruptedBackupError", "Corrupted Backup!"),
                        Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null);
                    showDialog(zipDialog);
                    return;
                }

                Timer.schedule(new Timer.Task() {
                    @Override
                    public void run() {
                        try {
                            extract(source, target);
                        } catch (Exception e) {
                            e.printStackTrace();
                        }
                    }
                }, 0.1f);
            },
            this::removeDialog, false, "", true
        );

        unzipDialog.getContentTable().row();
        unzipDialog.getContentTable().add(backupSelectBox).width(150).pad(5).center();
        unzipDialog.pack();

        showDialog(unzipDialog);
        return true;
    }
    public boolean extract(File source, File target) {
        String title = "", val = "";
        //boolean isError = false;
        // TFR round 1040 (follow-up): file times step by 2 s on some file systems; a false "written" only hides Resume
        long restoreStarted = System.currentTimeMillis() - 2000L;

        try {
            String files = ZipUtil.unzip(source, target);
            val = Forge.getLocalizer().getMessage("lblFiles") + ":\n" + files;
            // TFR round 1040 (logs-1115 P2-4): a restore used to leave no trace in forge.log
            // Round 1040 (follow-up): the game still loaded is the one from before the restore - Resume went back to it
            // and its next save wrote it over the restored files. It is dropped: Resume and Save hide, saves are refused.
            boolean dropped = WorldSave.blockSavesAfterRestore();
            System.out.println("[TFR-Restore] restored " + source.getName() + " into " + target.getName()
                    + ": " + (files.split(" \\* ", -1).length - 1) + " files; "
                    + (dropped ? "loaded world dropped, Resume hidden, saves off until a Load or a New Game"
                               : "no world was loaded"));
        } catch (IOException e) {
            title = Forge.getLocalizer().getMessage("lblError");
            val = e.getMessage();
            // Round 1040 (follow-up): the unzip writes file by file, so a failure partway may have replaced some saves;
            // then the loaded world is dropped as above. One that wrote nothing leaves the game as it was.
            boolean partial = WorldSave.filesWrittenSince(new File(target, "adventure"), restoreStarted);
            boolean dropped = partial && WorldSave.blockSavesAfterRestore();
            System.err.println("[TFR-Restore] restore of " + source.getName() + " failed: " + e + "; "
                    + (partial ? "some files were written" : "no file was written") + ", "
                    + (dropped ? "loaded world dropped, Resume hidden" : "the game is as it was"));
            //isError = true;
        } finally {
            Config.instance().getSettingData().lastActiveSave = null;
            Config.instance().saveSettings();
            // TFR round 1040 (logs-1115 P2-4): Continue stayed on screen with no save to continue, and tapping it threw
            // (the Android app closed). Timer tasks run on the GL thread, so the buttons can change here.
            updateResumeContinue();
            saveButton.setVisible(saveButton.isVisible() && !WorldSave.isSaveBlocked()); // round 1040 (follow-up)

            TextraLabel messageLabel = Controls.newTextraLabel(val);
            messageLabel.setWrap(true);

            ScrollPane scrollPane = new ScrollPane(messageLabel);
            scrollPane.setFadeScrollBars(false);

            var resultsDialog = createGenericDialog(title, "",
                Forge.getLocalizer().getMessage("lblOK"), null, () -> {
                    messageLabel.remove();
                    scrollPane.remove();
                    removeDialog();
                }, null);

            //resultsDialog.getContentTable().row().pad(10);

            float dialogWidth = Forge.isLandscapeMode() ? 150f : 100f;
            float dialogHeight = Forge.isLandscapeMode() ? 100f : 150f;

            resultsDialog.getContentTable().add(scrollPane).width(dialogWidth).height(dialogHeight).expand().fill();
            resultsDialog.pack();

            showDialog(resultsDialog);
        }
        return true;
    }

    public boolean Exit() {
        if (exitDialog == null) {
            exitDialog = createGenericDialog(Forge.getLocalizer().getMessage("lblExitForge"),
                    Forge.getLocalizer().getMessage("lblAreYouSureYouWishExitForge"), Forge.getLocalizer().getMessage("lblQuit"),
                    Forge.getLocalizer().getMessage("lblCancel"), () -> { // TFR round 754: Quit / Cancel, not OK / Abort
                        Forge.exit(true);
                        removeDialog();
                    }, this::removeDialog);
        }
        showDialog(exitDialog);
        return true;
    }

    /** TFR round 931 (Fable P2-14): why Continue failed, as the Load screen says it, and Resume hidden while the
     *  half-loaded game can't be saved. */
    private void showContinueFailed() {
        String reason = WorldSave.getLastLoadError();
        WorldSave.clearLastLoadError();
        System.err.println("[TFR-Load] Continue failed" + (WorldSave.isSaveBlocked() ? " - Resume hidden, saving is off" : ""));
        updateResumeContinue();
        showDialog(createGenericDialog("Could not continue", "Your last save could not be opened"
                        + (reason == null ? "." : ":\n\n" + reason)
                        + "\n\nThe file on disk has NOT been changed. Try Load to pick another save, and please report this "
                        + "with your forge.log so it can be looked at.",
                Forge.getLocalizer().getMessage("lblOK"), null, this::removeDialog, null));
    }

    public void switchToClassic() {
        SoundSystem.instance.stopBackgroundMusic();
        Forge.switchToClassic();
    }

    public void updateResumeContinue() {
        // TFR round 931 (Fable P2-14): not a half-loaded game a failed load left, whose saves are refused
        boolean hasResumeButton = WorldSave.getCurrentSave().getWorld().getData() != null && !WorldSave.isSaveBlocked();
        resumeButton.setVisible(hasResumeButton);

        // Continue button mutually exclusive with resume button
        if (Config.instance().getSettingData().lastActiveSave != null && !hasResumeButton) {
            continueButton.setVisible(true);
            if (!Forge.isLandscapeMode()) {
                continueButton.setX(resumeButton.getX());
                continueButton.setY(resumeButton.getY());
            }
        } else {
            continueButton.setVisible(false);
        }
    }

    @Override
    public void enter() {
        // a new game or load starts from the overworld, so a dungeon's lift ends here
        Config.instance().setPlaceIgnoresExcludedSets(false);
        boolean hasSaveButton = WorldSave.getCurrentSave().getWorld().getData() != null && !WorldSave.isSaveBlocked(); // round 931
        if (hasSaveButton) {
            TileMapScene scene = TileMapScene.instance();
            hasSaveButton = !scene.currentMap().isInMap() || scene.isAutoHealLocation();
        }
        saveButton.setVisible(hasSaveButton);
        saveButton.setDisabled(TileMapScene.instance().currentMap().isInMap());
        updateResumeContinue();

        FSkinTexture.invalidateAdventureTextures();
        GuiBase.setAdventureDirectory(Config.instance().getPrefix());
        GuiBase.setAdventureCacheDirectory(Config.instance().getCachePrefix());
        AdventureBackgroundDownloader.start();

        if (Forge.createNewAdventureMap) {
            this.NewGame();
            GameStage.maximumScrollDistance = 4f;
        }

        super.enter();
        // round 1104: upstream #13079 - only a plane with ignoreExcludedSets says this (TFR's plane has none)
        if (Config.instance().takeExcludedSetsNotice())
            showDialog(createGenericDialog(Forge.getLocalizer().getMessage("lblExcludedSets"),
                    Forge.getLocalizer().getMessage("lblPlaneIgnoresExcludedSets"), Forge.getLocalizer().getMessage("lblOK"),
                    null, this::removeDialog, null, false, "", true));
        if (forge.adventure.util.SecondCopy.takeWarning())
            warnSecondCopy(); // round 1013: asks the log question itself after Play anyway
        else
            askOrShareLogs();
        forge.adventure.util.UpdateNotice.attach(ui); // round 782: PC update notice
    }

    /**
     * Round 1013 (logs-1111b P3-26: two desktop copies played one save for 14 minutes): another copy of the game holds
     * LastExit's lock, so warn before the player can load or start a game. Quit is the default (the first button, the
     * one the keyboard lands on); Play anyway keeps the behavior before this round. Texts in tips.json (secondCopy.*).
     */
    private void warnSecondCopy() {
        System.out.println("[TFR-SecondCopy] warning shown on the start screen");
        Dialog dialog = createGenericDialog(forge.adventure.util.SecondCopy.text("title"),
                forge.adventure.util.SecondCopy.text("body"),
                forge.adventure.util.SecondCopy.text("quit"), forge.adventure.util.SecondCopy.text("play"), () -> {
                    forge.adventure.util.SecondCopy.answered(true);
                    removeDialog();
                    Forge.exit(true);
                }, () -> {
                    forge.adventure.util.SecondCopy.answered(false);
                    removeDialog();
                    // round 1039: the version backup skipped at launch runs now, in the copy that plays (zips on the
                    // save thread, off the GL thread)
                    forge.adventure.world.WorldSave.backupOnVersionChange();
                    askOrShareLogs();
                }, false, "", true);
        showDialog(dialog);
        forge.adventure.util.DialogFit.fitToStage(dialog); // round 1006: never taller than the screen
    }

    /** Round 698: the one-time log-sharing question (Yes first, the default the user asked for), else the previous
     *  session's log goes out in the background if the player said yes before. */
    private void askOrShareLogs() {
        if (!forge.adventure.util.LogShare.shouldAsk()) {
            forge.adventure.util.LogShare.uploadPreviousSession();
            return;
        }
        showDialog(createGenericDialog("Help fix bugs",
                "Share your game logs with the developer to help fix bugs?\n"
                        + "(No personal files - your PC user name is removed.)\nYou can change this in Settings.",
                "Yes, share", "No", () -> {
                    forge.adventure.util.LogShare.setEnabled(true);
                    removeDialog();
                }, () -> {
                    forge.adventure.util.LogShare.setEnabled(false);
                    removeDialog();
                }, false, "", true));
    }

    private void NewGamePlus() {
        SaveLoadScene.instance().setMode(SaveLoadScene.Modes.NewGamePlus);
        Forge.switchScene(SaveLoadScene.instance());
    }
}
