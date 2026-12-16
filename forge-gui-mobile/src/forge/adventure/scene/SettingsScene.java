package forge.adventure.scene;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.InputListener;
import com.badlogic.gdx.scenes.scene2d.ui.*;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Align;
import com.badlogic.gdx.utils.Array;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TextraLabel;
import forge.Forge;
import forge.Graphics;
import forge.adventure.data.RewardData;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.stage.GameStage;
import forge.adventure.util.AdventureBackgroundDownloader;
import forge.adventure.util.Config;
import forge.adventure.util.Controls;
import forge.adventure.util.WindowMode;
import forge.adventure.world.WorldSave;
import forge.assets.FSkinTexture;
import forge.assets.ImageCache;
import forge.gui.GuiBase;
import forge.localinstance.properties.ForgeConstants;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.screens.match.CardFlightOverlay;
import forge.screens.match.views.VPlayerPanel;
import forge.sound.SoundSystem;
import forge.util.Localizer;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;

import static java.nio.file.StandardCopyOption.REPLACE_EXISTING;

/**
 * Scene to handle settings of the base forge and adventure mode
 */
public class SettingsScene extends UIScene {
    private final Table settingGroup;
    /** TFR round 993: the "Show tooltips" box, kept in step with New Game's button on entry. */
    private SelectBox<String> tfrTipsBox;
    private boolean rebuildOnEnter;
    private Slider worldScale;
    TextraButton backButton;
    TextraButton newPlane;
    ScrollPane scrollPane;

    SelectBox<String> selectSourcePlane;
    TextField newPlaneName;
    Dialog createNewPlane, copyPlane, errorDialog, restartDialog;

    private void copyNewPlane() {
        Localizer localizer = Forge.getLocalizer();
        String plane = selectSourcePlane.getSelected();
        Path source = Paths.get(Config.instance().getPlanePath(plane));
        Path destination = Paths.get(Config.instance().getPlanePath("<user>" + newPlaneName.getText()));
        AtomicBoolean somethingWentWrong = new AtomicBoolean(false);
        try (Stream<Path> stream = Files.walk(source)) {
            Files.createDirectories(destination);
            stream.forEach(s -> {
                try {
                    Files.copy(s, destination.resolve(source.relativize(s)), REPLACE_EXISTING);
                } catch (IOException e) {
                    somethingWentWrong.set(true);
                }
            });
        } catch (IOException e) {
            somethingWentWrong.set(true);
        }
        if (somethingWentWrong.get()) {
            if (errorDialog == null) {
                errorDialog = createGenericDialog("Something went wrong", "Copy was not successful check your access right\n and if the folder is in use",
                        localizer.getMessage("lblOK"), localizer.getMessage("lblAbort"), this::removeDialog, this::removeDialog);
            }
            showDialog(errorDialog);
        } else {
            if (copyPlane == null) {
                copyPlane = createGenericDialog("Copied plane", "New plane " + newPlaneName.getText() +
                                " was created\nYou can now start the editor to change the plane\n" +
                                "or edit it manually from the folder\n" + Config.instance().getPlanePath("<user>" + newPlaneName.getText()),
                        localizer.getMessage("lblOK"), localizer.getMessage("lblAbort"), this::removeDialog, this::removeDialog);
            }
            Config.instance().getSettingData().plane = "<user>" + newPlaneName.getText();
            Config.instance().saveSettings();
            Forge.getLocalizer().loadAdventureBundle(Config.instance().getPlanePath(Config.instance().getSettingData().plane) + "languages/");
            showDialog(copyPlane);
        }
    }

    private void createNewPlane() {
        if (createNewPlane == null) {
            createNewPlane = createGenericDialog("Create your own Plane", "Select a plane to copy",
                    Forge.getLocalizer().getMessage("lblOK"),
                    Forge.getLocalizer().getMessage("lblAbort"), () -> {
                        this.copyNewPlane();
                        removeDialog();
                    }, this::removeDialog);
            createNewPlane.getContentTable().row();
            createNewPlane.getContentTable().add(selectSourcePlane);
            createNewPlane.getContentTable().row();
            createNewPlane.text("Set new plane name");
            createNewPlane.getContentTable().row();
            createNewPlane.getContentTable().add(newPlaneName);
            newPlaneName.setText(selectSourcePlane.getSelected() + "_copy");
        }
        showDialog(createNewPlane);
    }

    private SettingsScene() {
        super(Forge.isLandscapeMode() ? "ui/settings.json" : "ui/settings_portrait.json");

        settingGroup = new Table();
        selectSourcePlane = Controls.newComboBox();
        newPlaneName = Controls.newTextField("");
        selectSourcePlane.setItems(Config.instance().getAllAdventures());
        fillSettings();

        backButton = ui.findActor("return");
        ui.onButtonPress("return", SettingsScene.this::back);
        ui.onButtonPress("general", () -> {
            rebuildOnEnter = true;
            Forge.switchScene(GeneralSettingsScene.instance());
        });
        TextraButton general = ui.findActor("general");
        if (general != null) {
            general.getTextraLabel().setWrap(true);
            general.getTextraLabel().setAlignment(Align.center);
            // TFR round 1049 (the user: hide it): Forge's classic preferences hold Selector Mode, Forge's own bug
            // reports and rows TFR doesn't manage; a plane that is Adventure only (round 945) has no way to Classic.
            if (Forge.isClassicLocked()) {
                general.setVisible(false);
                general.setTouchable(com.badlogic.gdx.scenes.scene2d.Touchable.disabled);
                // portrait halved Back for it (settings_portrait.json): Back takes the whole row again
                if (backButton != null && Math.abs(backButton.getY() - general.getY()) < 1f) {
                    float left = Math.min(backButton.getX(), general.getX());
                    float right = Math.max(backButton.getX() + backButton.getWidth(), general.getX() + general.getWidth());
                    backButton.setBounds(left, backButton.getY(), right - left, backButton.getHeight());
                }
                System.out.println("[TFR-Classic] Settings: General Settings hidden (adventureOnly plane)");
            }
        }

        scrollPane = ui.findActor("settings");
        scrollPane.setActor(settingGroup);
        addToSelectable(settingGroup);
    }

    private void fillSettings() {
        Localizer localizer = Forge.getLocalizer();
        settingGroup.clear();
        ruleLabels.clear(); // round 1109: rebuilt below
        // 2026-08-29 fix (user report: a crash traced back to the wrong plane's assets loading
        // for a whole session): the 3-arg newComboBox persists+saves via its own internal
        // ChangeListener on every selection, UNCONDITIONALLY - firing BEFORE this widget's own
        // second listener even shows the "restart required" dialog below. Aborting that dialog
        // never undid the write, so settings.json could end up pointing at whatever plane was
        // briefly selected even if the player declined to restart (or force-closed instead) -
        // silently wrong on the NEXT real launch, well after the moment looked harmless. Fixed
        // by making the combobox's own callback a no-op and doing the actual persist ONLY
        // inside a dedicated confirm dialog's OK branch (not the shared restartForge()/
        // restartDialog, which is also used by the unrelated Android landscape-mode setting and
        // caches its OK callback across calls - reusing it here would risk that callback getting
        // wired to whichever setting happened to trigger it first).
        final String originalPlane = Config.instance().getSettingData().plane;
        SelectBox<String> plane = Controls.newComboBox(Config.instance().getAllAdventures(), originalPlane, o -> null);
        plane.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                String selected = plane.getSelected();
                if (selected == null || selected.equals(Config.instance().getSettingData().plane))
                    return;
                Localizer localizer = Forge.getLocalizer();
                // Round 755: Restart / Cancel, not OK / Abort (the exit dialog's style, round 754).
                showDialog(createGenericDialog("",
                        restartQuestion(), // round 975: says whether the game is saved first
                        localizer.getMessage("lblRestart"),
                        localizer.getMessage("lblCancel"), () -> {
                            removeDialog();
                            // Round 975: the save goes first, while the settings still name the game's own plane.
                            restartAfterSave(() -> {
                                Config.instance().getSettingData().plane = selected;
                                Config.instance().saveSettings();
                                // Round 222 (upstream da6148f71eb, adventure localization): the plane's
                                // language bundle follows the plane. Upstream reloads it from the
                                // combobox callback; ours is a no-op there (2026-08-29 fix) and persists
                                // only here, so the reload lives here too - the restart reloads it anyway.
                                Forge.getLocalizer().loadAdventureBundle(Config.instance().getPlanePath(selected) + "languages/");
                            });
                        }, () -> {
                            plane.setSelected(originalPlane);
                            removeDialog();
                        }));
            }
        });
        /*newPlane = Controls.newTextButton("Create own plane");
        newPlane.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                createNewPlane();
            }
        });*/
        addLabel(localizer.getMessage("lblWorld") + " (" + localizer.getMessage("lblRestartRequired") + ")");
        settingGroup.add(plane).align(Align.right).pad(2);
        //addLabel(localizer.getMessage("lblCreate") + localizer.getMessage("lblWorld"));
        settingGroup.add(newPlane).align(Align.right).pad(2);
        // Round 696 (the user: "Does Android have a log they can share or is that PC only?", then "Let's implement this"):
        // the engine's Export Logs (classic Forge's Settings > Files) one row from the top here, so a player can send a
        // bug report without finding forge.log - on Android 13+ a file manager cannot even open Android/obb.
        addLabel(localizer.getMessage("lblLogsForBugReports"));
        settingGroup.add(Controls.newTextButton(localizer.getMessage("lblExportLogs"), this::exportLogs)).align(Align.right).pad(2);
        // Round 698: the log-sharing switch beside it (only in a build that ships a webhook - see util/LogShare).
        if (forge.adventure.util.LogShare.available()) {
            addSettingField(localizer.getMessage("lblShareLogs"), forge.adventure.util.LogShare.isEnabled(), new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    forge.adventure.util.LogShare.setEnabled(((CheckBox) actor).isChecked());
                }
            });
        }
        // Round 1047: "How a Duel Works" again (util/DuelPrimer; shown once before a new save's first duel). TFR only.
        if (forge.adventure.util.DuelPrimer.available()) {
            addLabel("Duel help");
            settingGroup.add(Controls.newTextButton("How a Duel Works",
                    () -> forge.adventure.util.DuelPrimer.reopen(this))).align(Align.right).pad(2);
        }
        // Round 756: the tip page, always here - the play-time asks (util/SupportPrompt) are not the only way.
        if (forge.adventure.util.SupportPrompt.supportLink() != null) {
            addLabel("Support the developer");
            settingGroup.add(Controls.newTextButton("Support TFR", () -> forge.adventure.util.SupportPrompt.open(
                    forge.adventure.util.SupportPrompt.supportLink()))).align(Align.right).pad(2);
        }

        if (!GuiBase.isAndroid()) {
            SelectBox<String> videomode = Controls.newComboBox(ForgeConstants.VIDEO_MODES, Config.instance().getSettingData().videomode, o -> {
                String mode = (String) o;
                if (mode == null)
                    mode = "720p";
                Graphics.setVideoMode(mode);

                //update
                if (!FModel.getPreferences().getPref(ForgePreferences.FPref.UI_VIDEO_MODE).equalsIgnoreCase(mode)) {
                    FModel.getPreferences().setPref(ForgePreferences.FPref.UI_VIDEO_MODE, mode);
                    FModel.getPreferences().save();
                }
                return null;
            });
            addLabel(localizer.getMessage("lblVideoMode"));
            settingGroup.add(videomode).align(Align.right).pad(2);
        }
        if (!GuiBase.isAndroid()) {
            SelectBox<String> displayMode = Controls.newComboBox(WindowMode.getAvailableLabels(), WindowMode.getCurrent().getLabel(), o -> {
                WindowMode mode = WindowMode.fromLabel((String) o);
                if (mode != null && mode != WindowMode.getCurrent()) {
                    mode.apply();
                }
                return null;
            });
            addLabel(localizer.getMessage("lblDisplayMode"));
            settingGroup.add(displayMode).align(Align.right).pad(2);
            addCheckBox(localizer.getMessage("lblKeepMouseInFullscreen"),
                    ForgePreferences.FPref.UI_KEEP_MOUSE_IN_FULLSCREEN, Forge::updateMouseConfine);
        }
        // one step per whole-number magnification, so each step changes the size and the pixel font stays sharp
        float scale = Scene.getDefaultUIScale();
        Array<Integer> steps = new Array<>();
        // below about a third of the default size the pixel font is too small to read
        for (int magnification = Math.max(1, (int) Math.ceil(scale * 0.35f)); magnification < scale; magnification++)
            steps.add(Math.round(magnification * 100 / scale));
        steps.add(100);
        int saved = Config.instance().getSettingData().uiScaling;
        int current = saved <= 0 ? 100 : saved;
        int index = steps.size - 1;
        for (int i = 0; i < steps.size; i++)
            if (Math.abs(steps.get(i) - current) < Math.abs(steps.get(index) - current))
                index = i;
        Slider scaling = Controls.newSlider(0, steps.size - 1, 1, false);
        scaling.setValue(index);
        scaling.setDisabled(steps.size == 1);
        TextraLabel percent = Controls.newTextraLabel(steps.get(index) + "%");
        scaling.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                int chosen = steps.get((int) scaling.getValue());
                percent.setText(chosen + "%");
                // applied when the drag ends, so the bar does not move under the pointer
                if (scaling.isDragging())
                    return;
                Config.instance().getSettingData().uiScaling = chosen == 100 ? 0 : chosen;
                Config.instance().saveSettings();
                ui.fitToUICanvas();
            }
        });
        addSliderRow(localizer.getMessage("lblUIScaling"), scaling, percent);

        int smallest = (int) Math.ceil(100 / GameStage.maximumScrollDistance / 5) * 5;
        int largest = (int) (100 / GameStage.minimumScrollDistance / 5) * 5;
        worldScale = Controls.newSlider(smallest, largest, 5, false);
        worldScale.setValue(worldScalePercent());
        TextraLabel worldPercent = Controls.newTextraLabel((int) worldScale.getValue() + "%");
        worldScale.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                worldPercent.setText((int) worldScale.getValue() + "%");
                // also fired when enter() shows a mouse-wheel zoom, which must not be rounded to a step
                if (worldScale.isDragging() || worldScale.getValue() == worldScalePercent())
                    return;
                Config.instance().getSettingData().worldZoom = 100f / worldScale.getValue();
                Config.instance().saveSettings();
            }
        });
        addSliderRow(localizer.getMessage("lblWorldScale"), worldScale, worldPercent);

        addSettingField(localizer.getMessage("lblDay") + " | " + localizer.getMessage("lblNight") + " " + localizer.getMessage("lblBackgroundImage"), Config.instance().getSettingData().dayNightBG, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean value = ((CheckBox) actor).isChecked();
                Config.instance().getSettingData().dayNightBG = value;
                Config.instance().saveSettings();
                if (value) {
                    updateBG(true);
                }
            }
        });
        // Round 826: the running save's difficulty ("Custom (Hard) - 3 changed"); Edit... opens the Advanced panel on it,
        // new-game-only knobs locked (CustomDifficultyScene.openMidGame). Only on a plane with custom_difficulty.json.
        if (!forge.adventure.util.CustomDifficulty.knobs().isEmpty()) {
            difficultyLabel = addLabel("").getActor();
            difficultyEdit = Controls.newTextButton(localizer.getMessageorUseDefault("lblEditCustomDifficulty", "Edit..."), () -> {
                if (forge.adventure.util.CustomDifficulty.gameRunning())
                    CustomDifficultyScene.instance().openMidGame(forge.adventure.player.AdventurePlayer.current());
            });
            difficultyEdit.setName("difficultyEdit");
            settingGroup.add(difficultyEdit).align(Align.right).pad(2);
        }
        // Round 493: Ascendance (the player's level) on or off - see util/Ascendance.switchedOffInSettings().
        ascendanceBox = addRuleField(ruleRowName("ascendanceDisabled"), !Config.instance().getSettingData().ascendanceDisabled, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean off = !((CheckBox) actor).isChecked();
                if (refreshingRules || off == forge.adventure.util.Ascendance.switchedOffInSettings())
                    return;
                applyRule("ascendanceDisabled", off, "Settings"); // round 1128: the load notice's Apply takes the same path
            }
        });
        // Round 772: Notoriety off - no Walls, bonus life, spawn tilt, rank step or dungeon upgrades
        // (AdventurePlayer.notorietyDisabled); the score still counts. Only on a plane with Notoriety Walls.
        forge.adventure.data.TuningData notorietyTuning = Config.instance().getTuningData();
        if (notorietyTuning != null && notorietyTuning.notorietyWinsPerLevel > 0 && notorietyTuning.notorietyWallsPlain != null
                && notorietyTuning.notorietyWallsPlain.length > 0) {
            notorietyBox = addRuleField(ruleRowName("notorietyDisabled"),
                    Config.instance().getSettingData().notorietyDisabled, new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    boolean disabled = ((CheckBox) actor).isChecked();
                    if (refreshingRules || disabled == forge.adventure.player.AdventurePlayer.notorietyDisabled())
                        return;
                    applyRule("notorietyDisabled", disabled, "Settings"); // round 1128: the load notice's Apply too
                }
            });
        }
        // Round 796: "I won't cheat by loading after a loss" - checked by default; unchecked switches the reload feature
        // off (ReloadJab.optedOut). Only on a plane that has it (reloadJabEnabled).
        if (forge.adventure.util.ReloadJab.isEnabled()) {
            reloadBox = addRuleField(ruleRowName("reloadJabOptOut"),
                    !Config.instance().getSettingData().reloadJabOptOut, new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    boolean checked = ((CheckBox) actor).isChecked();
                    if (refreshingRules || checked == !forge.adventure.util.ReloadJab.optedOut())
                        return;
                    applyRule("reloadJabOptOut", !checked, "Settings"); // round 1128: the load notice's Apply too
                }
            });
        }
        // Round 778: a land drops cell (lands played / allowed this turn) in each player's stat column in duels
        // (VPlayerPanel.InfoTabLand); off by default. The duel screen is built per duel, so it shows from the next duel.
        addSettingField(localizer.getMessageorUseDefault("lblShowLandDrops", "Show land drops in duels"),
                Config.instance().getSettingData().showLandDrops, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean show = ((CheckBox) actor).isChecked();
                if (show == Config.instance().getSettingData().showLandDrops)
                    return;
                Config.instance().getSettingData().showLandDrops = show;
                Config.instance().saveSettings();
                System.out.println("[TFR-LandDrops] Settings: land drops cell " + (show ? "on" : "off") + " - from the next duel");
            }
        });
        // TFR round 993: "Show tooltips: Auto / On / Off" - one global value (TfrTips); Auto = on for Easy and Normal,
        // off for Hard and Insane. Only on a plane with ConfigData.tfrTooltips.
        if (forge.adventure.util.TfrTips.enabled()) {
            SelectBox<String> tipsBox = Controls.newComboBox(forge.adventure.util.TfrTips.MODES, forge.adventure.util.TfrTips.mode(), o -> {
                String picked = o == null ? forge.adventure.util.TfrTips.AUTO : o.toString();
                if (!picked.equals(forge.adventure.util.TfrTips.mode()))
                    forge.adventure.util.TfrTips.set(picked, "Settings");
                return null;
            });
            tipsBox.setName("tfrTooltips");
            tfrTipsBox = tipsBox;
            addLabel(localizer.getMessageorUseDefault("lblShowTooltips", "Show tooltips"));
            settingGroup.add(tipsBox).align(Align.right).pad(2);
            forge.adventure.util.TfrTips.row(this, tipsBox, "settings.tooltips");
        }
        CheckBox fogBox = addSettingField(localizer.getMessage("lblFogOfWar"), Config.instance().getSettingData().fogOfWarEnabled, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().fogOfWarEnabled = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        // TFR round 993: hover tips on the rules rows (the tooltip audit's spots 32 and 55-58)
        forge.adventure.util.TfrTips.row(this, fogBox, "settings.fog");
        forge.adventure.util.TfrTips.row(this, ascendanceBox, "settings.leveling");
        forge.adventure.util.TfrTips.row(this, notorietyBox, "settings.notoriety");
        forge.adventure.util.TfrTips.row(this, reloadBox, "settings.reload");
        forge.adventure.util.TfrTips.region(this, difficultyLabel, "settings.difficulty");
        forge.adventure.util.TfrTips.region(this, difficultyEdit, "settings.difficulty");
        String off = localizer.getMessage("lblOff");
        String planeDefault = localizer.getMessage("lblPlaneDefault");
        String customSource = localizer.getMessage("lblCustomSource");
        boolean useCustomSource = Config.instance().isUsingCustomBattleBackgroundSource();
        String configuredSource = Config.instance().getCustomBattleBackgroundSource();
        SelectBox<String> backgroundSource = Controls.newComboBox();
        backgroundSource.setItems(off, planeDefault, customSource);
        backgroundSource.setSelected(!Config.instance().isExtraBattleBackgroundsEnabled()
                ? off : useCustomSource ? customSource : planeDefault);
        TextField backgroundSourceUrl = Controls.newTextField(configuredSource == null ? "" : configuredSource);
        addLabel(localizer.getMessage("lblBattleBackgrounds", Config.instance().getPlane()));
        settingGroup.add(backgroundSource).align(Align.right).pad(2);
        Cell<TextraLabel> backgroundUrlLabelCell = addLabel(localizer.getMessage("lblBattleBackgroundIndexUrl"));
        TextraLabel backgroundUrlLabel = backgroundUrlLabelCell.getActor();
        Cell<TextField> backgroundUrlCell = settingGroup.add(backgroundSourceUrl).align(Align.right).pad(2);
        // Round 928: a text field's preferred width is 150, and hidden or not this one set the column's width, which put
        // every control in portrait past the pane's right edge.
        if (!Forge.isLandscapeMode())
            backgroundUrlCell.width(130);
        Runnable updateBackgroundUrlVisibility = () -> {
            boolean custom = customSource.equals(backgroundSource.getSelected());
            backgroundUrlLabel.setVisible(custom);
            backgroundSourceUrl.setVisible(custom);
            backgroundUrlLabelCell.height(custom ? Value.prefHeight : Value.zero)
                    .padTop(custom ? 2 : 0).padBottom(custom ? 2 : 0)
                    .spaceTop(custom ? 5 : 0).spaceBottom(custom ? 5 : 0);
            backgroundUrlCell.height(custom ? Value.prefHeight : Value.zero)
                    .padTop(custom ? 2 : 0).padBottom(custom ? 2 : 0)
                    .spaceTop(custom ? 5 : 0).spaceBottom(custom ? 5 : 0);
            settingGroup.invalidateHierarchy();
        };
        updateBackgroundUrlVisibility.run();
        backgroundSource.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean custom = customSource.equals(((SelectBox<?>) actor).getSelected());
                boolean enabled = !off.equals(backgroundSource.getSelected());
                updateBackgroundUrlVisibility.run();
                Config.instance().setExtraBattleBackgroundsEnabled(enabled);
                if (enabled) {
                    Config.instance().setUseCustomBattleBackgroundSource(custom);
                }
                Config.instance().saveSettings();
                AdventureBackgroundDownloader.cancel();
                FSkinTexture.invalidateAdventureTextures();
            }
        });
        backgroundSourceUrl.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                if (customSource.equals(backgroundSource.getSelected())) {
                    Config.instance().setBattleBackgroundSource(((TextField) actor).getText());
                    Config.instance().saveSettings();
                    AdventureBackgroundDownloader.cancel();
                }
            }
        });
        addSettingField(localizer.getMessage("lblDisableWinLose"), Config.instance().getSettingData().disableWinLose, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().disableWinLose = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        // Round 703: "Disable Not For Sale Overlay" left off the page - the overlay never draws in Adventure mode whatever it
        // says (ImageView: !(Forge.isMobileAdventureMode || disableNotForSale), upstream de89d557dd4), and this page only
        // exists there. The saved value stays untouched.
        addSettingField(localizer.getMessage("lblShowShopOverlay"), Config.instance().getSettingData().showShopOverlay, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().showShopOverlay = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        addSettingField(localizer.getMessage("lblUseAllCardVariants"), Config.instance().getSettingData().useAllCardVariants, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().useAllCardVariants = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
                RewardData.invalidateCardPool();
            }
        });
        addSettingField(localizer.getMessage("lblPreferEraMatchedTokenArt"), Config.instance().getSettingData().preferEraMatchedTokenArt, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean enabled = ((CheckBox) actor).isChecked();
                Config.instance().getSettingData().preferEraMatchedTokenArt = enabled;
                forge.model.FModel.getMagicDb().getAllTokens().setPreferEraMatchedArt(enabled);
                Config.instance().saveSettings();
            }
        });
        TextraButton excludedSets = Controls.newTextButton(String.valueOf(FModel.getExcludedEditionCodes().size()));
        excludedSets.addListener(new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                Forge.switchScene(ExcludedSetsScene.getInstance(
                    () -> excludedSets.setText(String.valueOf(FModel.getExcludedEditionCodes().size()))));
            }
        });
        // Round 1104 (upstream #12388/#13079): Excluded Sets takes the place of "Exclude Alchemy variants" (a ticked box
        // became the Rebalanced tag) and of "Enable Non-Legal Cards" (now the Un-cards tag).
        addLabel(localizer.getMessage("lblExcludedSets"));
        settingGroup.add(excludedSets).align(Align.right).pad(2);
        // Round 410: MTG Arena's digital-only sets (config.json digitalOnlyEditions) - the card pools read them once at
        // startup, so this offers the restart, like the unknown/non-legal card options below.
        addSettingField(localizer.getMessage("lblAllowDigitalOnlyCards") + " (" + localizer.getMessage("lblRestartRequired") + ")",
                Config.instance().getSettingData().allowDigitalOnlyCards, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().allowDigitalOnlyCards = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
                restartForge();
            }
        });
        // Round 723: the Font (TfrFonts), Clean or Pixel; the labels hold their font, so it takes a restart
        if (forge.adventure.util.TfrFonts.offered()) {
            String font = forge.adventure.util.TfrFonts.PIXEL.equalsIgnoreCase(Config.instance().getSettingData().tfrFont)
                    ? forge.adventure.util.TfrFonts.PIXEL : forge.adventure.util.TfrFonts.CLEAN;
            SelectBox<String> fontBox = Controls.newComboBox(new String[]{forge.adventure.util.TfrFonts.CLEAN,
                    forge.adventure.util.TfrFonts.PIXEL}, font, o -> {
                String picked = o == null ? forge.adventure.util.TfrFonts.CLEAN : o.toString();
                if (picked.equals(Config.instance().getSettingData().tfrFont))
                    return null;
                Config.instance().getSettingData().tfrFont = picked;
                Config.instance().saveSettings();
                System.out.println("[TFR-Font] Settings: Font " + picked + " (after a restart)");
                restartForge();
                return null;
            });
            addLabel("Font (" + localizer.getMessage("lblRestartRequired") + ")");
            settingGroup.add(fontBox).align(Align.right).pad(2);
        }
        // Restricted-edition art (2026-08-30 user request) - purely cosmetic, so it gets a plain
        // toggle rather than a restart prompt. No invalidateCardPool() needed: this changes which
        // PRINTING a reward resolves to at generation time, not which cards are in the pool.
        addSettingField(localizer.getMessage("lblAvoidRestrictedEditionArt"),
                Config.instance().getSettingData().avoidRestrictedEditionArt, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().avoidRestrictedEditionArt = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        addCheckBox(localizer.getMessage("lblEnableUnknownCards") + " (" +
            localizer.getMessage("lblRestartRequired") + ")", ForgePreferences.FPref.UI_LOAD_UNKNOWN_CARDS, this::restartForge);
        // Round 703 (the user: "if this has no effect, let's remove it from the settings page"): a plane with
        // disableGeneticDeckOverrides never swaps an enemy's deck (EnemyData.generateDeck), so this choice does nothing there.
        if (!Config.instance().getConfigData().disableGeneticDeckOverrides)
            addSettingField(localizer.getMessage("lblGenerateLDADecks"), Config.instance().getSettingData().generateLDADecks, new ChangeListener() {
                @Override
                public void changed(ChangeEvent event, Actor actor) {
                    Config.instance().getSettingData().generateLDADecks = ((CheckBox) actor).isChecked();
                    Config.instance().saveSettings();
                }
            });
        addSettingField(localizer.getMessage("lbldisableCrackedItems"), Config.instance().getSettingData().disableCrackedItems, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().disableCrackedItems = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        addSettingField(localizer.getMessage("lblBindEquipmentLoadoutsToDecks"), Config.instance().getSettingData().bindEquipmentLoadoutsToDecks, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().bindEquipmentLoadoutsToDecks = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        addSettingField(localizer.getMessage("lblDrawChevronsToHiddenEnemiesInClearQuest"), Config.instance().getSettingData().drawChevronsToHiddenEnemiesInClearQuest, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().drawChevronsToHiddenEnemiesInClearQuest = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        // Inn tournament AI-vs-AI simulation (2026-08-17 user spec, default off - see
        // SettingData's own field comment for why).
        addSettingField(localizer.getMessage("lblSimulateInnTournamentAIMatches"), Config.instance().getSettingData().simulateInnTournamentAIMatches, new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                Config.instance().getSettingData().simulateInnTournamentAIMatches = ((CheckBox) actor).isChecked();
                Config.instance().saveSettings();
            }
        });
        CheckBox cbAnte = addCheckBox(localizer.getMessage("cbAnte"), ForgePreferences.FPref.UI_ANTE);
        CheckBox cbAnteMatchRarity = addCheckBox(localizer.getMessage("cbAnteMatchRarity"), ForgePreferences.FPref.UI_ANTE_MATCH_RARITY);
        CheckBox cbAnteIncludeBasicLands = addCheckBox(localizer.getMessage("cbAnteIncludeBasicLands"), ForgePreferences.FPref.UI_ANTE_INCLUDE_BASIC_LANDS);
        boolean anteEnabled = FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_ANTE);
        cbAnteMatchRarity.setDisabled(!anteEnabled);
        cbAnteIncludeBasicLands.setDisabled(!anteEnabled);
        cbAnte.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                boolean enabled = ((CheckBox) actor).isChecked();
                cbAnteMatchRarity.setDisabled(!enabled);
                cbAnteIncludeBasicLands.setDisabled(!enabled);
                RewardData.invalidateCardPool();
            }
        });
        addCheckBox(localizer.getMessage("lblPromptAutoSell"), ForgePreferences.FPref.PROMPT_FOR_AUTOSELL);
        if (planeOffersCommander()) // round 703: read only in a Commander run (RewardActor), which TFR never offers
            addCheckBox(localizer.getMessage("lblAutoSellVariantsCommander"), ForgePreferences.FPref.ADV_COMMANDER_AUTOSELL_VARIANT);
        addCheckBox(localizer.getMessage("lblShowCardPriceRewardScreen"), ForgePreferences.FPref.ADV_DISPLAY_PRICE_IN_REWARD_SCREEN);
        addCheckBox(localizer.getMessage("lblCardName"), ForgePreferences.FPref.UI_OVERLAY_CARD_NAME);
        addSettingSlider(localizer.getMessage("cbAdjustMusicVolume"), ForgePreferences.FPref.UI_VOL_MUSIC, 0, 100);
        addSettingSlider(localizer.getMessage("cbAdjustSoundsVolume"), ForgePreferences.FPref.UI_VOL_SOUNDS, 0, 100);
        addCheckBox(localizer.getMessage("cbShowAutoTapPreview"), ForgePreferences.FPref.UI_SHOW_AUTOTAP_PREVIEW);
        addCheckBox(localizer.getMessage("lblManaCost"), ForgePreferences.FPref.UI_OVERLAY_CARD_MANA_COST);
        addCheckBox(localizer.getMessage("lblPerpetualManaCost"), ForgePreferences.FPref.UI_OVERLAY_CARD_PERPETUAL_MANA_COST);
        addCheckBox(localizer.getMessage("lblPowerOrToughness"), ForgePreferences.FPref.UI_OVERLAY_CARD_POWER);
        addCheckBox(localizer.getMessage("lblCardID"), ForgePreferences.FPref.UI_OVERLAY_CARD_ID);
        addCheckBox(localizer.getMessage("lblAbilityIcon"), ForgePreferences.FPref.UI_OVERLAY_ABILITY_ICONS);
        addCheckBox(localizer.getMessage("cbImageFetcher"), ForgePreferences.FPref.UI_ENABLE_ONLINE_IMAGE_FETCHER);

        if (!GuiBase.isAndroid()) {
            addCheckBox(localizer.getMessage("lblBattlefieldTextureFiltering"), ForgePreferences.FPref.UI_LIBGDX_TEXTURE_FILTERING);
            //addCheckBox(localizer.getMessage("lblAltZoneTabs"), ForgePreferences.FPref.UI_ALT_PLAYERZONETABS);
        } else {
            addCheckBox(localizer.getMessage("lblLandscapeMode") + " (" +
                localizer.getMessage("lblRestartRequired") + ")",
                    ForgePreferences.FPref.UI_LANDSCAPE_MODE, () -> {
                        boolean landscapeMode = FModel.getPreferences().getPrefBoolean(ForgePreferences.FPref.UI_LANDSCAPE_MODE);
                        //ensure device able to save off ini file so landscape change takes effect
                        Forge.getDeviceAdapter().setLandscapeMode(landscapeMode);
                        if (Forge.isLandscapeMode() != landscapeMode) {
                            restartForge();
                        }
                    });
        }

        VPlayerPanel.reloadCompactLayout(); //also converts the old on/off value of this setting
        SelectBox<String> compactLayout = Controls.newComboBox(new String[]{"Off", "Left", "Right", "Alternate"},
                FModel.getPreferences().getPref(ForgePreferences.FPref.UI_COMPACT_LANDSCAPE_LAYOUT), o -> {
            String mode = (String) o;
            if (mode != null && !mode.equals(FModel.getPreferences().getPref(ForgePreferences.FPref.UI_COMPACT_LANDSCAPE_LAYOUT))) {
                FModel.getPreferences().setPref(ForgePreferences.FPref.UI_COMPACT_LANDSCAPE_LAYOUT, mode);
                FModel.getPreferences().save();
                VPlayerPanel.reloadCompactLayout();
            }
            return null;
        });
        addLabel(localizer.getMessage("lblCompactLayout"));
        settingGroup.add(compactLayout).align(Align.right).pad(2);
        addCheckBox(localizer.getMessageorUseDefault("lblCompactHideMenu", "Hide Top Menu (Compact Layout)"), ForgePreferences.FPref.UI_COMPACT_HIDE_MENU, VPlayerPanel::reloadMenuHidden);
        addCheckBox(localizer.getMessageorUseDefault("lblCompactZoneTabs", "Compact Zone Tabs (Landscape Mode)"), ForgePreferences.FPref.UI_COMPACT_ZONE_TABS, VPlayerPanel::reloadZoneOverlay);
        addCheckBox(localizer.getMessageorUseDefault("lblFrostedStyle", "Frosted Style (Match Screen)"), ForgePreferences.FPref.UI_FROSTED_STYLE, VPlayerPanel::reloadFrosted);
        addCheckBox(localizer.getMessage("lblAnimatedCardTapUntap"), ForgePreferences.FPref.UI_ANIMATED_CARD_TAPUNTAP);
        String currentAnim;
        switch (CardFlightOverlay.style()) { // maps legacy "true"/"false" values too
            case OFF: currentAnim = "Off"; break;
            case SLIDE: currentAnim = "Slide"; break;
            case POPUP: currentAnim = "Popup"; break;
            default: currentAnim = "Rotate"; break;
        }
        SelectBox<String> cardPlayAnim = Controls.newComboBox(new String[]{"Rotate", "Slide", "Popup", "Off"}, currentAnim, o -> {
            String mode = (String) o;
            if (mode == null)
                mode = "Rotate";
            if (!mode.equalsIgnoreCase(FModel.getPreferences().getPref(ForgePreferences.FPref.UI_CARD_PLAY_ANIMATION_STYLE))) {
                FModel.getPreferences().setPref(ForgePreferences.FPref.UI_CARD_PLAY_ANIMATION_STYLE, mode);
                FModel.getPreferences().save();
            }
            return null;
        });
        addLabel(localizer.getMessageorUseDefault("lblCardPlayOption", "Card Play Animation Style"));
        settingGroup.add(cardPlayAnim).align(Align.right).pad(2);
        // Round 615 (the user: "Default Undo to Single step in TFR ... keep the Settings choice"): upstream's duel Undo
        // (the 10.14 merge) has its setting only in Classic's settings - here too. Single step is TFR's default.
        String[] undoModes = {ForgeConstants.UNDO_MODE_OFF, ForgeConstants.UNDO_MODE_SINGLE, ForgeConstants.UNDO_MODE_FREE};
        String currentUndo = FModel.getPreferences().getPref(ForgePreferences.FPref.UI_UNDO_MODE);
        SelectBox<String> undoMode = Controls.newComboBox(undoModes,
                java.util.Arrays.asList(undoModes).contains(currentUndo) ? currentUndo : ForgeConstants.UNDO_MODE_SINGLE, o -> {
            String mode = o == null ? ForgeConstants.UNDO_MODE_SINGLE : (String) o;
            if (!mode.equals(FModel.getPreferences().getPref(ForgePreferences.FPref.UI_UNDO_MODE))) {
                FModel.getPreferences().setPref(ForgePreferences.FPref.UI_UNDO_MODE, mode);
                FModel.getPreferences().save();
                System.out.println("[TFR-Undo] Settings: duel Undo " + mode);
            }
            return null;
        });
        addLabel(localizer.getMessageorUseDefault("lblUndoMode", "Undo in Duels"));
        settingGroup.add(undoMode).align(Align.right).pad(2);
        // Round 464 (the user: "Add both an on/off setting and have it start without a tap"): Forge's own Coin Flip
        // Animation switch - the opening toss and every card's coin flip - here too, not only in Classic's settings.
        // Round 472 (the 10.07 merge): upstream renamed it UI_COIN_DICE_ANIMATION and it now also covers the new dice
        // rolls (#12167) - same switch, Forge's new name and label.
        addCheckBox(localizer.getMessageorUseDefault("lblCoinDiceAnimation", "Coin/Dice Animation"),
                ForgePreferences.FPref.UI_COIN_DICE_ANIMATION);
        if (!GuiBase.isAndroid()) {
            final String[] item = {FModel.getPreferences().getPref(ForgePreferences.FPref.UI_ENABLE_BORDER_MASKING)};
            SelectBox<String> borderMask = Controls.newComboBox(new String[]{"Off", "Crop", "Full", "Art"}, item[0], o -> {
                String mode = (String) o;
                if (mode == null)
                    mode = "Crop";
                item[0] = mode;
                //update
                if (!FModel.getPreferences().getPref(ForgePreferences.FPref.UI_ENABLE_BORDER_MASKING).equalsIgnoreCase(mode)) {
                    FModel.getPreferences().setPref(ForgePreferences.FPref.UI_ENABLE_BORDER_MASKING, mode);
                    FModel.getPreferences().save();
                    Forge.enableUIMask = FModel.getPreferences().getPref(ForgePreferences.FPref.UI_ENABLE_BORDER_MASKING);
                }
                ImageCache.getInstance().disposeTextures();
                return null;
            });
            addLabel(localizer.getMessage("lblBorderMaskOption"));
            settingGroup.add(borderMask).align(Align.right).pad(2);

            addCheckBox(localizer.getMessage("lblAutoCacheSize"), ForgePreferences.FPref.UI_AUTO_CACHE_SIZE);
            addCheckBox(localizer.getMessage("lblDisposeTextures"), ForgePreferences.FPref.UI_ENABLE_DISPOSE_TEXTURES);
        }


        addSettingSlider(localizer.getMessage("lblVibrationIntensity"), ForgePreferences.FPref.UI_VIBRATE_INTENSITY, 0, 100);
        addCheckBox(localizer.getMessage("lblVibrateAfterLongPress"), ForgePreferences.FPref.UI_VIBRATE_ON_LONG_PRESS);
        addCheckBox(localizer.getMessage("lblVibrateWhenLosingLife"), ForgePreferences.FPref.UI_VIBRATE_ON_LIFE_LOSS);
        addCheckBox(localizer.getMessage("lblVibrateOnEnemyEncounter"), ForgePreferences.FPref.UI_VIBRATE_ON_ENEMY_ENCOUNTER);
        addCheckBox(localizer.getMessage("lblVibrateOnAdventureReward"), ForgePreferences.FPref.UI_VIBRATE_ON_ADVENTURE_REWARD);
        addCheckBox(localizer.getMessage("lblVibrateOnShopAction"), ForgePreferences.FPref.UI_VIBRATE_ON_SHOP_ACTION);

        settingGroup.row();
    }


    /** Round 825: the three rule rows - Ascendance leveling, Disable Notoriety, the reload promise (null when hidden). */
    private CheckBox ascendanceBox, notorietyBox, reloadBox;
    /** Round 1109: the rule rows' labels and their own text, so enter() can add the no-game note under each. */
    private final java.util.LinkedHashMap<TextraLabel, String> ruleLabels = new java.util.LinkedHashMap<>();

    /** Round 1109: a rule row (setSaveRule) - an addSettingField whose label enter() keeps current. */
    private CheckBox addRuleField(String name, boolean value, ChangeListener change) {
        CheckBox box = Controls.newCheckBox("");
        box.setChecked(value);
        box.addListener(change);
        ruleLabels.put(addLabel(name).getActor(), name);
        settingGroup.add(box).align(Align.right);
        return box;
    }

    /** Round 1109: with no game running a rule row sets only the profile (setSaveRule), so each says so in gray;
     *  with a game running the rows read as before. */
    private void refreshRuleLabels() {
        boolean running = forge.adventure.util.CustomDifficulty.gameRunning();
        String note = Forge.getLocalizer().getMessageorUseDefault("lblRuleNoGameNote",
                "Applies to your next new game; load a save to change it there");
        for (java.util.Map.Entry<TextraLabel, String> e : ruleLabels.entrySet())
            e.getKey().setText(running ? e.getValue() : e.getValue() + "\n[%80][LIGHT_GRAY]" + note);
    }
    private boolean refreshingRules;
    /** Round 826: the Difficulty row (null on a plane without custom difficulty). */
    private TextraLabel difficultyLabel;
    private TextraButton difficultyEdit;

    /** Round 826: the Difficulty row - the running save's ("Custom (Hard) - 3 changed"), else how a new game sets it. */
    private void refreshDifficultyRow() {
        if (difficultyLabel == null)
            return;
        Localizer localizer = Forge.getLocalizer();
        String title = localizer.getMessageorUseDefault("lblDifficulty", "Difficulty");
        forge.adventure.player.AdventurePlayer p = forge.adventure.util.CustomDifficulty.gameRunning()
                ? forge.adventure.player.AdventurePlayer.current() : null;
        if (p != null && p.getDifficulty() != null) {
            int n = forge.adventure.util.CustomDifficulty.count(p);
            // round 939: a game that changed level says when ("Changed on day 34."); the title says where it started
            String story = forge.adventure.util.CustomDifficulty.levelDetail(p);
            if (story != null && story.contains(", "))
                story = story.substring(story.indexOf(", ") + 2);
            difficultyLabel.setText(title + ": " + forge.adventure.util.CustomDifficulty.displayName(p)
                    + (n > 0 ? " - " + n + " changed" : "") + "\n[%80][LIGHT_GRAY]"
                    + (story == null ? "" : Character.toUpperCase(story.charAt(0)) + story.substring(1) + ". ")
                    + localizer.getMessageorUseDefault("lblCustomDifficultyMidGame", "Change the settings or the level mid-game"));
            difficultyEdit.setDisabled(false);
        } else {
            difficultyLabel.setText(title + "\n[%80][LIGHT_GRAY]"
                    + localizer.getMessageorUseDefault("lblCustomDifficultyNoGame", "Set at a new game (Advanced...)"));
            difficultyEdit.setDisabled(true);
        }
    }

    /** Round 825: with a game running, a rule row is that save's own (CustomDifficulty.setRule); the profile keeps the
     *  value too, as the next new game's seed. With no game, the profile alone - round 1128 stamps that switch, so a
     *  save that kept its own value asks once on load (RuleNotice). */
    private static void setSaveRule(String field, boolean value, String source) {
        if (forge.adventure.util.CustomDifficulty.gameRunning())
            forge.adventure.util.CustomDifficulty.setRule(forge.adventure.player.AdventurePlayer.current(), field, value, source);
        else {
            System.out.println("[TFR-Custom] Settings (no game running): profile " + field + " = " + value
                    + " - the next new game starts with it");
            forge.adventure.util.RuleNotice.onNoGameSwitch(field, value);
        }
        forge.adventure.util.CustomDifficulty.onProfileRule(field, value); // round 841: after the Advanced panel too
    }

    /** Round 1128: a rule row's name as the row shows it (RuleNotice's lines use the same words). */
    public static String ruleRowName(String field) {
        Localizer localizer = Forge.getLocalizer();
        switch (field) {
            case "ascendanceDisabled":
                return localizer.getMessage("lblAscendanceLeveling");
            case "notorietyDisabled":
                return localizer.getMessageorUseDefault("lblDisableNotoriety",
                        "Disable Notoriety: no Walls or stronger foes from your wins");
            case "reloadJabOptOut":
                return localizer.getMessageorUseDefault("lblNoReloadCheating", "I won't cheat by loading after a loss");
            default:
                return field;
        }
    }

    /**
     * Round 1128: a rule row's switch, moved here from the three rows unchanged so the load notice's Apply
     * (RuleNotice) takes the very same path: the save's own value (setSaveRule) first, so an older save seeds from the
     * profile as it was (round 825), then the profile's copy as the next new game's seed, then the row's own extra.
     * {@code value} is the SettingData field's value (true = leveling off, Notoriety off, reloads not judged).
     */
    public static void applyRule(String field, boolean value, String source) {
        setSaveRule(field, value, source);
        forge.adventure.data.SettingData settings = Config.instance().getSettingData();
        switch (field) {
            case "ascendanceDisabled":
                settings.ascendanceDisabled = value; // the next new game's seed
                Config.instance().saveSettings();
                break;
            case "notorietyDisabled":
                settings.notorietyDisabled = value; // the next new game's seed
                Config.instance().saveSettings();
                // round 1109: with no game running only the next new game gets it (the [TFR-Custom] line above)
                System.out.println("[TFR-Notoriety] " + source + ": Notoriety " + (value ? "disabled" : "enabled")
                        + (forge.adventure.util.CustomDifficulty.gameRunning() ? " - from the next duel"
                        : " for the next new game (no game running; a save keeps its own)")
                        + (value ? "; the score still counts" : ""));
                break;
            case "reloadJabOptOut":
                settings.reloadJabOptOut = value; // the next new game's seed
                Config.instance().saveSettings();
                forge.adventure.util.ReloadJab.onSettingChanged(!value);
                break;
            default:
                break;
        }
    }

    /** Round 825: the rows show what the running save plays with (its own rules, else the profile's). */
    @Override
    public void enter() {
        // upstream #12896: General Settings can change preferences that rows here also show (round 1049 merge; on an
        // adventureOnly plane the button is hidden, so this stays false there)
        if (rebuildOnEnter) {
            rebuildOnEnter = false;
            fillSettings();
        }
        if (worldScale != null) // engine merge 12.16 (upstream #13269): show a mouse-wheel zoom
            worldScale.setValue(worldScalePercent());
        if (tfrTipsBox != null) // TFR round 993: New Game's button may have changed the value
            tfrTipsBox.setSelected(forge.adventure.util.TfrTips.mode());
        refreshingRules = true;
        // named for the agent bridge (its click finds an unlabeled check box by name)
        if (ascendanceBox != null)
            ascendanceBox.setName("rule:ascendanceDisabled");
        if (notorietyBox != null)
            notorietyBox.setName("rule:notorietyDisabled");
        if (reloadBox != null)
            reloadBox.setName("rule:reloadJabOptOut");
        try {
            if (ascendanceBox != null)
                ascendanceBox.setChecked(!forge.adventure.util.Ascendance.switchedOffInSettings());
            if (notorietyBox != null)
                notorietyBox.setChecked(forge.adventure.player.AdventurePlayer.notorietyDisabled());
            if (reloadBox != null)
                reloadBox.setChecked(!forge.adventure.util.ReloadJab.optedOut());
        } finally {
            refreshingRules = false;
        }
        refreshDifficultyRow();
        refreshRuleLabels(); // round 1109
        super.enter();
    }

    public boolean back() {
        GuiBase.setAdventureCacheDirectory(Config.instance().getCachePrefix());
        FSkinTexture.invalidateAdventureTextures();
        AdventureBackgroundDownloader.start();
        Forge.switchToLast();
        return true;
    }

    /** Round 703: can a run on this plane be a Commander run (AdventureModes.isCommanderLike) - a difficulty with
     *  commanderDecks, Commander precon decks, or Chaos with chaosDeckFormat "Commander" (as NewGameScene offers them)? */
    private static boolean planeOffersCommander() {
        forge.adventure.data.ConfigData config = Config.instance().getConfigData();
        if ("Commander".equalsIgnoreCase(config.chaosDeckFormat) || Config.instance().hasCommanderPreconDecks())
            return true;
        if (config.difficulties != null)
            for (forge.adventure.data.DifficultyData difficulty : config.difficulties)
                if (difficulty.commanderDecks != null)
                    return true;
        return false;
    }

    private void addInputField(String name, ForgePreferences.FPref pref) {
        TextField box = Controls.newTextField("");
        box.setText(FModel.getPreferences().getPref(pref));
        box.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                FModel.getPreferences().setPref(pref, ((TextField) actor).getText());
                FModel.getPreferences().save();
            }
        });

        addLabel(name);
        settingGroup.add(box).align(Align.right);
    }

    private CheckBox addCheckBox(String name, ForgePreferences.FPref pref) {
        return addCheckBox(name, pref, null);
    }

    private CheckBox addCheckBox(String name, ForgePreferences.FPref pref, Runnable runnable) {
        CheckBox box = Controls.newCheckBox("");
        box.setChecked(FModel.getPreferences().getPrefBoolean(pref));
        box.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                FModel.getPreferences().setPref(pref, ((CheckBox) actor).isChecked());
                FModel.getPreferences().save();
                if (runnable != null)
                    runnable.run();
            }
        });

        addLabel(name);
        settingGroup.add(box).align(Align.right);
        return box;
    }

    private void addSettingSlider(String name, ForgePreferences.FPref pref, int min, int max) {
        Slider slide = Controls.newSlider(min, max, 1, false);
        slide.setValue(FModel.getPreferences().getPrefInt(pref));
        slide.addListener(new ChangeListener() {
            @Override
            public void changed(ChangeEvent event, Actor actor) {
                FModel.getPreferences().setPref(pref, String.valueOf((int) ((Slider) actor).getValue()));
                FModel.getPreferences().save();
                if (ForgePreferences.FPref.UI_VOL_MUSIC.equals(pref))
                    SoundSystem.instance.refreshVolume();
            }
        });
        addLabel(name);
        settingGroup.add(slide).align(Align.right);
    }

    private CheckBox addSettingField(String name, boolean value, ChangeListener change) {
        CheckBox box = Controls.newCheckBox("");
        box.setChecked(value);
        box.addListener(change);
        addLabel(name);
        settingGroup.add(box).align(Align.right);
        return box;
    }

    private void addSettingField(String name, int value, ChangeListener change) {
        TextField text = Controls.newTextField(String.valueOf(value));
        text.setTextFieldFilter((textField, c) -> Character.isDigit(c));
        text.addListener(change);
        addLabel(name);
        settingGroup.add(text).align(Align.right);
    }

    /** Round 696: every forge*.log (the running one through its own channel) as one zip in Downloads, named for the game;
     *  where it went, or why not, in a dialog. Android first asks for file access, as classic Forge's Files page does. */
    private void exportLogs() {
        Localizer localizer = Forge.getLocalizer();
        if (Forge.getDeviceAdapter().needFileAccess()) {
            Forge.getDeviceAdapter().requestFileAcces();
            return;
        }
        String message;
        try {
            java.io.File downloads = new com.badlogic.gdx.files.FileHandle(Forge.getDeviceAdapter().getDownloadsDir()).file();
            downloads.mkdirs();
            java.io.File zip = forge.adventure.util.LogShare.exportScrubbed(downloads); // round 934: no user name
            if (zip == null) {
                message = localizer.getMessage("lblNoLogFilesFound");
            } else {
                java.io.File named = new java.io.File(downloads, zip.getName().replace("forge-logs-", "forsaken-realms-logs-"));
                if (zip.renameTo(named))
                    zip = named;
                message = localizer.getMessage("lblExportLogsDone", zip.getAbsolutePath());
                System.out.println("[TFR-Logs] exported to " + zip.getAbsolutePath() + " (" + zip.length() / 1024 + " KB)");
                showInFolder(zip);
            }
        } catch (IOException e) {
            message = localizer.getMessage("lblError") + ": " + e;
            System.err.println("[TFR-Logs] export failed: " + e);
        }
        showDialog(createGenericDialog(localizer.getMessage("lblExportLogs"), message, localizer.getMessage("lblOK"), null,
                this::removeDialog, null, false, "", true));
    }

    /** Round 699 (the user: "can we open the Downloads folder also, so it's easy for them to grab"): on a PC the folder
     *  opens with the zip selected (Windows Explorer's /select; elsewhere the folder itself), off the render thread.
     *  Android has no folder view to open from here - the dialog's path stands. */
    private static void showInFolder(java.io.File zip) {
        if (GuiBase.isAndroid())
            return;
        new Thread(() -> {
            try {
                if (System.getProperty("os.name", "").toLowerCase(java.util.Locale.ROOT).contains("windows"))
                    new ProcessBuilder("explorer.exe", "/select," + zip.getAbsolutePath()).start();
                else
                    java.awt.Desktop.getDesktop().open(zip.getParentFile());
                System.out.println("[TFR-Logs] opened " + zip.getParent());
            } catch (Exception e) {
                System.out.println("[TFR-Logs] could not open " + zip.getParent() + " (" + e + ")");
            }
        }, "TFR-ShowLogs").start();
    }

    private static int worldScalePercent() {
        return Math.round(100 / GameStage.getWorldZoom() / 5) * 5;
    }

    private void addSliderRow(String name, Slider slider, TextraLabel value) {
        // a vertical drift would let the settings pane take the drag over, ending it before the button is released
        slider.addListener(new InputListener() {
            @Override
            public boolean touchDown(InputEvent event, float x, float y, int pointer, int button) {
                event.stop();
                return false;
            }
        });
        addLabel(name);
        Table row = new Table();
        row.add(slider).width(90);
        row.add(value).padLeft(4).width(28);
        settingGroup.add(row).align(Align.right).pad(2);
    }

    Cell<TextraLabel> addLabel(String name) {
        TextraLabel label = Controls.newTextraLabel(name);
        label.setWrap(true);
        settingGroup.row().space(5);
        int w = Forge.isLandscapeMode() ? 160 : 80;
        return settingGroup.add(label).align(Align.left).pad(2, 2, 2, 5).width(w).expand();
    }

    private void restartForge() {
        Localizer localizer = Forge.getLocalizer();
        // Round 975: built each time - its text says whether the game is saved first (see restartSaveBlocker).
        restartDialog = createGenericDialog("", restartQuestion(),
                localizer.getMessage("lblRestart"), // round 755: Restart / Cancel
                localizer.getMessage("lblCancel"), () -> {
                    removeDialog();
                    restartAfterSave(null);
                }, this::removeDialog);
        showDialog(restartDialog);
    }

    /**
     * Round 975 (the 1.26 RC's P2-c): Restart used to throw away everything since the last save - a won duel's payout
     * among it, since Continue loads that save. Settings is opened from the main menu only, so a loaded game is on the
     * world map or inside a map (town, dungeon); this answers like the main menu's Save button (StartScene.enter):
     * null when the game can be saved now, the reason when it cannot, "" when no game is loaded (nothing to lose).
     */
    private static String restartSaveBlocker() {
        WorldSave save = WorldSave.getCurrentSave();
        if (save == null || save.getWorld() == null || save.getWorld().getData() == null)
            return "";
        if (WorldSave.isSaveBlocked())
            return "saving is off: " + WorldSave.getSaveBlockReason(); // round 1040 (follow-up): a restore too
        if (TileMapScene.instance().currentMap().isInMap()) {
            PointOfInterest place = TileMapScene.instance().rootPoint;
            return "inside a map (" + (place == null ? "?" : place.getDisplayName()) + ")";
        }
        return null;
    }

    /** Round 975: the restart question, with what happens to the game in progress. */
    private static String restartQuestion() {
        String question = Forge.getLocalizer().getMessage("lblAreYouSureYouWishRestartForge");
        String blocker = restartSaveBlocker();
        if (blocker == null)
            return question + "\n\nYour game will be saved to the auto save first.";
        if (blocker.isEmpty())
            return question;
        return question + "\n\nUnsaved progress since your last save will be lost.";
    }

    /**
     * Round 975: saves the game in progress to the auto save (Continue's slot from then on) when it can be saved, then
     * runs beforeRestart (the plane picker's settings write) and restarts. A save that fails stops the restart and asks
     * again, with the loss spelled out.
     */
    private void restartAfterSave(Runnable beforeRestart) {
        String blocker = restartSaveBlocker();
        if (blocker == null) {
            if (WorldSave.getCurrentSave().autoSave()) {
                System.out.println("[TFR-Restart] saved before restart (auto save)");
            } else {
                System.err.println("[TFR-Restart] no save possible: the auto save failed - asking again");
                Localizer localizer = Forge.getLocalizer();
                showDialog(createGenericDialog("",
                        "The game could not be saved.\n\nRestart anyway? Unsaved progress since your last save will be lost.",
                        localizer.getMessage("lblRestart"), localizer.getMessage("lblCancel"), () -> {
                            removeDialog();
                            System.out.println("[TFR-Restart] restarting without a save (the player chose to)");
                            restartNow(beforeRestart);
                        }, this::removeDialog));
                return;
            }
        } else {
            System.out.println("[TFR-Restart] no save possible: " + (blocker.isEmpty() ? "no game loaded" : blocker));
        }
        restartNow(beforeRestart);
    }

    private static void restartNow(Runnable beforeRestart) {
        if (beforeRestart != null)
            beforeRestart.run();
        Forge.restart(true);
    }

    private static SettingsScene object;

    public static SettingsScene instance() {
        if (object == null)
            object = new SettingsScene();
        return object;
    }


    @Override
    public void dispose() {
        if (stage != null)
            stage.dispose();
    }

}
