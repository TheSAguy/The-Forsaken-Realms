package forge.adventure.util;

import com.badlogic.gdx.Gdx;
import com.badlogic.gdx.audio.Music;
import com.badlogic.gdx.files.FileHandle;
import com.badlogic.gdx.graphics.g2d.Sprite;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.Group;
import com.badlogic.gdx.scenes.scene2d.InputEvent;
import com.badlogic.gdx.scenes.scene2d.ui.Dialog;
import com.badlogic.gdx.scenes.scene2d.ui.Image;
import com.badlogic.gdx.scenes.scene2d.ui.ScrollPane;
import com.badlogic.gdx.scenes.scene2d.ui.Table;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import com.badlogic.gdx.scenes.scene2d.utils.ClickListener;
import com.badlogic.gdx.utils.Array;
import com.badlogic.gdx.utils.Timer;
import com.github.tommyettinger.textra.TextraButton;
import com.github.tommyettinger.textra.TypingAdapter;
import com.github.tommyettinger.textra.TypingLabel;
import forge.Forge;
import forge.adventure.character.CharacterSprite;
import forge.adventure.character.EnemySprite;
import forge.adventure.data.AdventureQuestData;
import forge.adventure.data.DialogData;
import forge.adventure.player.AdventurePlayer;
import forge.adventure.scene.TileMapScene;
import forge.adventure.stage.GameHUD;
import forge.adventure.scene.RewardScene;
import forge.adventure.stage.ConsoleCommandInterpreter;
import forge.adventure.stage.MapStage;
import forge.adventure.world.WorldSave;
import forge.card.ColorSet;
import forge.localinstance.properties.ForgePreferences;
import forge.model.FModel;
import forge.util.Localizer;
import org.apache.commons.lang3.tuple.Pair;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.function.Predicate;

/**
 * MapDialog
 * Implements a dialogue/event tree for dialogs.
 */

public class MapDialog {

    private final MapStage stage;
    private Array<DialogData> data;
    private final int parentID;
    private final static float WIDTH = 250f;
    /** Option count above which the button list is wrapped in a vertical ScrollPane instead of
     *  being added straight to the dialog's button table (2026-08-30). At or below this the old
     *  direct-add path is used unchanged, so no existing dialog's layout shifts. */
    private final static int MAX_UNSCROLLED_OPTIONS = 6;
    // Round 281: the dialog watchdog's cadence (see the safety net in loadDialog). Twice a second costs
    // nothing against the frame it shares, and four consecutive quiet polls is two orders of magnitude past
    // the default per-character cooldown - no plane's dialog text uses a {WAIT} or a speed token, so the
    // typing speed is uniform and a two-second gap is not slow typing.
    private final static float DIALOG_POLL = 0.5f;
    private final static float DIALOG_STALL = 2f;
    // Round 290: extra polls the watchdog may spend WAITING while its map scene is not on screen (see run()).
    // Two minutes at DIALOG_POLL - after that it expires, as it always did once its deadline passed.
    private final static int DIALOG_OFFSCREEN_POLLS = 240;
    public String questAccepted = "";
    private final String blockedGateText = "YOU ARE NOT WORTHY, BEGONE!";
    static private final String defaultJSON = "[\n" +
            "  {\n" +
            //"    \"effect\":[],\n" +
            "    \"name\":\"Error\",\n" +
            "    \"text\":\"This is a fallback dialog.\\nPlease check Forge logs for errors.\",\n" +
            "    \"condition\":[],\n" +
            "    \"options\":[\n" +
            "        { \"name\":\"OK\" }\n" +
            "    ]\n" +
            "  }\n" +
            "]";

    private static final HashMap<String, String> upperCaseMap = new HashMap<>(32);
    private final ClickListener skipClickListener;
    private final ChangeListener signalChangeListener;
    private float volumeFade = 1.0f;
    private int volumeFadeStepCount = 0;

    /**
     * Finds the dialogue's TypingLabel, including labels nested inside
     * scrolling containers and other Scene2D groups.
     */
    private static TypingLabel findTypingLabel(Actor actor) {
        if (actor instanceof TypingLabel label)
            return label;

        if (actor instanceof Group group) {
            for (Actor child : group.getChildren()) {
                TypingLabel label = findTypingLabel(child);
                if (label != null)
                    return label;
            }
        }

        return null;
    }

    public MapDialog(String S, MapStage stage, int parentID) {
        this(S, stage, parentID, null);
    }

    public MapDialog(String S, MapStage stage, int parentID, String sourceMapFile) {
        this.stage = stage;
        this.parentID = parentID;
        // An "issueQuest" action in a map object's dialog gives the player that quest (unless they already have it).
        this.signalChangeListener = new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                if (questAccepted == null || questAccepted.isEmpty())
                    return;
                int questID = Integer.parseInt(questAccepted);
                if (Current.player().getQuests().stream().noneMatch(q -> q.getID() == questID))
                    Current.player().addQuest(questID, false);
            }
        };
        addQuestAcceptedListener(signalChangeListener);
        this.skipClickListener = new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (event.getListenerActor() instanceof Dialog d) {
                    TypingLabel label = findTypingLabel(d.getContentTable());
                    if (label != null)
                        label.skipToTheEnd();
                }
                super.clicked(event, x, y);
            }
        };

        try {
            if (S == null || S.isEmpty()) {
                System.err.print("Dialog error. Dialog property is empty.\n");
                this.data = JSONStringLoader.parse(Array.class, DialogData.class, defaultJSON, defaultJSON);
                return;
            }
            this.data = JSONStringLoader.parse(Array.class, DialogData.class, S, defaultJSON);
        } catch (Exception exception) {
            exception.printStackTrace();
        }
    }

    public MapDialog(DialogData prebuiltDialog, MapStage stage, int parentID, AdventureQuestData prebuiltQuestData) {
        this.stage = stage;
        this.parentID = parentID;
        this.skipClickListener = new ClickListener() {
            @Override
            public void clicked(InputEvent event, float x, float y) {
                if (event.getListenerActor() instanceof Dialog d) {
                    TypingLabel label = findTypingLabel(d.getContentTable());
                    if (label != null)
                        label.skipToTheEnd();
                }
                super.clicked(event, x, y);
            }
        };

        this.signalChangeListener = new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                if (prebuiltQuestData != null && questAccepted != null && !questAccepted.isEmpty() && Integer.parseInt(questAccepted) == prebuiltQuestData.getID()) {
                    Current.player().addQuest(prebuiltQuestData, false);
                } else {
                    Current.player().addQuest(questAccepted, false);
                }
            }
        };

        try {
            if (prebuiltDialog == null) {
                System.err.print("Dialog error. Dialog provided is null.\n");
                this.data = JSONStringLoader.parse(Array.class, DialogData.class, defaultJSON, defaultJSON);
                return;
            }
            this.data = new Array<>();
            this.data.add(prebuiltDialog);
            addQuestAcceptedListener(signalChangeListener);
        } catch (Exception exception) {
            exception.printStackTrace();
        }
    }

    Pair<FileHandle, Music> audio = null;

    void unload() {
        if (audio != null) {
            audio.getRight().setOnCompletionListener(null);
            audio.getRight().stop();
            Forge.getAssets().manager().unload(audio.getLeft().path());
            audio = null;
        }
    }

    void disposeAudio() {
        disposeAudio(false);
    }

    void disposeAudio(boolean fadeout) {
        if (fadeout && audio != null) {
            this.volumeFade = 1.0f;
            this.volumeFadeStepCount = 10;

            Timer.schedule(new Timer.Task() {
                @Override
                public void run() {
                    volumeFadeStepCount--;
                    volumeFade -= 0.1f;
                    if (volumeFade < 0.1f) {
                        volumeFade = 0.1f;
                    }

                    if (audio != null) {
                        audio.getRight().setVolume(volumeFade);
                        if (volumeFadeStepCount <= 0) {
                            unload();
                            this.cancel(); // Terminate the recurring timer safely
                        }
                    } else {
                        this.cancel();
                    }
                }
            }, 0.1f, 0.1f, 10);
        } else {
            unload();
        }
    }

    private boolean loadDialog(DialogData dialog) { //Displays a dialog with dialogue and possible choices.
        if (dialog.onFirstShow != null) { // TFR round 773: options built on first show
            Runnable fill = dialog.onFirstShow;
            dialog.onFirstShow = null;
            fill.run();
        }
        setEffects(dialog.action);
        if (dialog.options.length == 0 && dialog.text.isEmpty() && dialog.action.length > 0){
            stage.hideDialog();
            emitDialogFinished();
            return false; //Allows for use of empty dialogs as area-based effect triggers
        }

        Dialog D = stage.getDialog();
        Localizer L = Forge.getLocalizer();
        D.getTitleTable().clear();
        D.getContentTable().clear();
        D.getButtonTable().clear(); //Clear tables to start fresh.
        D.clearListeners();
        Sprite sprite = null;

        Actor actor = stage.getByID(parentID);
        if (actor instanceof CharacterSprite && !dialog.narrator)
            sprite = ((CharacterSprite) actor).getAvatar();
        String text; //Check for localized string (locname), otherwise print text.
        if (dialog.loctext != null && !dialog.loctext.isEmpty()) text = L.getMessageorUseDefault(dialog.loctext, dialog.text);
        else text = dialog.text;
        disposeAudio();
        if (dialog.voiceFile != null) {
            FileHandle file = Gdx.files.absolute(Config.instance().getFilePath(dialog.voiceFile));
            if (file.exists()) {
                Music voice = Forge.getAssets().getMusic(file);
                if (voice != null) {
                    audio = Pair.of(file, voice);
                }
            }
            if (audio != null) {
                int vol = FModel.getPreferences().getPrefInt(ForgePreferences.FPref.UI_VOL_MUSIC);
                if (vol > 0) {
                    fadeOut();
                    audio.getRight().setOnCompletionListener(music -> fadeIn());
                    audio.getRight().play();
                }
            } else {
                fadeIn();
            }
        } else {
            fadeIn();
        }
        // Only used by castle though this should be controlled by map creator as dialog option but no one has updated it in ages
        boolean blockedGate;
        if (blockedGateText.equalsIgnoreCase(text))
            blockedGate = true;
        else {
            blockedGate = false;
        }
        TypingLabel A = Controls.newTypingLabel(text);
        A.setWrap(true);
        Array<TextraButton> buttons = new Array<>();
        // Round 281: how many characters the animation has actually put on screen. TypingLabel keeps its
        // glyphCharIndex private with no accessor, and onChar() is the supported way to watch progress - no
        // reflection, and it counts exactly what the player can see appearing.
        final int[] typed = {0};
        A.setTypingListener(new TypingAdapter() {
            @Override
            public void onChar(long ch) {
                super.onChar(ch);
                typed[0]++;
            }

            @Override
            public void end() {
                float delay = 0.09f;
                for (TextraButton button : buttons) {
                    Timer.schedule(new Timer.Task() {
                        @Override
                        public void run() {
                            button.setVisible(true);
                        }
                    }, delay);
                    delay += 0.10f;
                }
            }
        });
        // Round 279: a safety net, because the ONLY thing that reveals a dialog's options is the typing
        // animation reaching its end. Every option button below is created setVisible(false).
        //
        // A player reported a "grey window" over the spawn dungeon during the intro that "doesn't allow me to
        // do anything" - one report, fullscreen the only non-default setting, nobody else able to reproduce it.
        // That symptom IS this dialog with its buttons still invisible: the frame draws over the map, the
        // options never appear, and there is nothing to click or dismiss. TypingLabel advances its typing from
        // act() and fires end() from there, so anything that stops it advancing - a degenerate layout width at
        // an unusual resolution or DPI, a markup token the parser stalls on, a label that never gets laid out -
        // turns a cosmetic glitch into an unrecoverable softlock at the very start of a new game.
        //
        // The cause on that machine is still unknown and may never be reproducible here. This does not pretend
        // to fix it; it makes it survivable, which is the part that does not need a repro. The deadline scales
        // with the text so a legitimately long speech is never cut short - 10 characters per second is far
        // slower than the real typing speed.
        //
        // Round 281 rewrote HOW it decides, because the user's own play-test log fired it once and that line
        // turned out to be a FALSE POSITIVE. activate() loads EVERY entry whose condition passes and each
        // loadDialog() clears the tables and overwrites the last (round 253), so dialog 100 was built three
        // times in a row; the first two instances' labels were left off the stage, and a TypingLabel that
        // never acts never ends. Their buttons were never going to be revealed and never needed to be - they
        // were not on screen. A watchdog that cries wolf is worse than none, so a button counts only while it
        // is still in the live UI tree. getStage() is the test: scene2d propagates setStage(null) down through
        // clearChildren(), and unlike hasParent() it is also right for the scrolling layout, where a detached
        // button keeps its own (equally detached) optionHost as a parent.
        //
        // It no longer waits out the whole deadline either. Two cheap signals, polled twice a second:
        //   - hasEnded() still true after the staggered reveal should have finished. Decisive: the typing DID
        //     end and the reveal never arrived, so there is nothing left to wait for.
        //   - no new character for DIALOG_STALL seconds while the label says it has not ended. That is the
        //     reported symptom - typing that never advances at all - and it is what the deadline used to sit
        //     through.
        // The scaled deadline stays as the backstop for whatever neither signal catches. A genuine freeze now
        // releases in about two seconds instead of twenty-three, and the worst a false positive can do is show
        // the options without their stagger, which is not a bug a player can see.
        float deadline = Math.min(60f, 5f + (text == null ? 0 : text.length()) / 10f);
        // Bounded repeats rather than cancel() from inside run(): Timer.update() walks its task list by
        // index, so a task that removes itself mid-iteration makes it skip the next task for that frame.
        int polls = (int) Math.ceil(deadline / DIALOG_POLL) + 2 + DIALOG_OFFSCREEN_POLLS;
        Timer.schedule(new Timer.Task() {
            private int lastTyped = -1;
            private float quiet = 0f, ended = 0f, waited = 0f;
            private boolean done = false;

            @Override
            public void run() {
                if (done)
                    return;
                // Round 290: the watchdog's SECOND false alarm, found in the user's 09-21 log and again in the
                // agent's new game. A dialog can be built while its map scene is not the one on screen - a quest
                // stage completing on the loot screen after a duel, the spawn cave's intro behind the new game's
                // welcome screen. The map stage does not act then, so the typing cannot advance, and two seconds
                // later this logged "THIS is the softlock" at character 0 and revealed the options early - which
                // is only cosmetic, but it plants a false lead in every bug report. Nothing is stuck while the
                // player is looking at another scene, so the clocks pause until the map is back on screen.
                if (Forge.getCurrentScene() != TileMapScene.instance()) {
                    quiet = 0f;
                    ended = 0f;
                    return;
                }
                waited += DIALOG_POLL;
                int live = 0, hidden = 0;
                for (TextraButton button : buttons) {
                    if (button.getStage() == null)
                        continue; // superseded by a later entry, or the dialog is already closed
                    live++;
                    if (!button.isVisible())
                        hidden++;
                }
                if (live > 0 && hidden == 0)
                    checkViewport(); // round 990: "visible" is not "on screen" when the stage's viewport is stale
                if (live == 0 || hidden == 0) {
                    done = true; // nothing on screen to rescue, or the typing revealed them itself
                    return;
                }
                if (typed[0] != lastTyped) {
                    lastTyped = typed[0];
                    quiet = 0f;
                } else {
                    quiet += DIALOG_POLL;
                }
                ended = A.hasEnded() ? ended + DIALOG_POLL : 0f;
                // end() reveals the options one at a time, so "ended but still hidden" only means anything
                // once that whole stagger has had time to run. Derived from the button count rather than
                // guessed, so it stays correct if the stagger is ever retimed.
                boolean revealFailed = ended > 0.09f + 0.10f * buttons.size + DIALOG_POLL;
                // ...and the stall signal has to stand down once the typing HAS ended, because after that
                // no new character is ever coming and `quiet` would climb for an innocent reason. It would
                // have been the next cry-wolf case: a long option list's stagger outlasts DIALOG_STALL
                // (0.09 + 0.10 x 20 = 2.09s), so a 20-option chooser - the scrolling layout exists for
                // exactly those runtime-built lists - would have tripped the stall check mid-reveal. With
                // the typing ended, revealFailed above is the right signal and already allows for it.
                boolean stalled = quiet >= DIALOG_STALL && !A.hasEnded();
                if (!revealFailed && !stalled && waited < deadline)
                    return;
                done = true;
                System.out.println("[TFR-Dialog] " + (revealFailed
                        ? "the typing animation ended but the options stayed hidden"
                        : stalled ? "the typing animation stopped advancing for " + quiet + "s at character "
                                + typed[0] + " of " + (text == null ? 0 : text.length())
                                : "the typing animation never ended within " + deadline + "s")
                        + " - revealing " + hidden + " of " + live + " live option(s) so the dialog can be "
                        + "answered (dialog " + parentID + ", " + (text == null ? 0 : text.length())
                        + " chars). If you are reading this in a bug report, THIS is the softlock.");
                A.skipToTheEnd();
                for (TextraButton button : buttons)
                    button.setVisible(true);
            }

            // Round 990 (logs-1108b P2-1): the case this watchdog could not see. After a launch at 0x0 the HUD
            // stage, which holds this dialog, kept a 0x0 screen viewport: the typing ran, end() showed the options,
            // and the Window's clip (computed from that viewport) drew none of it and sent every click nowhere.
            // HudScene.enter() and Forge.resize now keep the viewport in step; if it is still wrong here, say so in
            // the log, and fix it - the dialog's layout is in world units, so only the clip and input change.
            private void checkViewport() {
                com.badlogic.gdx.scenes.scene2d.Stage on = null;
                for (TextraButton button : buttons) {
                    if (button.getStage() != null) {
                        on = button.getStage();
                        break;
                    }
                }
                if (on == null || Gdx.graphics == null)
                    return;
                int ww = Gdx.graphics.getWidth(), wh = Gdx.graphics.getHeight();
                if (!StageViewports.isStale(on.getViewport(), ww, wh))
                    return;
                System.out.println("[TFR-Viewport] dialog " + parentID + "'s options are visible but its stage's screen"
                        + " viewport is " + on.getViewport().getScreenWidth() + "x" + on.getViewport().getScreenHeight()
                        + " and the window " + ww + "x" + wh + " - they would draw clipped and take no click; syncing"
                        + " the stages (" + (text == null ? 0 : text.length()) + " chars)");
                StageViewports.sync(ww, wh, "dialog watchdog");
            }
        }, DIALOG_POLL, DIALOG_POLL, polls);
        float width;
        if (sprite != null) {
            if (actor instanceof EnemySprite && !((EnemySprite) actor).hidden) {
                String name = actor.getName();
                TypingLabel label =  Controls.newTypingLabel("[%?BLACKEN]-" + name + "-");
                label.skipToTheEnd();
                D.getTitleTable().add(label).left().expand();
            }
            D.getContentTable().add(new Image(sprite)).width(30).height(30).top();
            width = WIDTH - 30;
        } else {
            width = WIDTH;
        }
        if (dialog.options != null) {
            // Scrollable option list (2026-08-30, user report on the new Card Shop chooser: "The
            // Shop List does not scroll, so it fills the screen and I can't see them all"). This
            // dialog's own TODO below admitted it was only ever designed for "4-5 options"; a
            // category of 40+ shop types runs straight off the screen with the tail unreachable.
            // Deliberately conditional: at or under the threshold the buttons are still added
            // DIRECTLY to the button table exactly as before, so every pre-existing dialog in the
            // game (quest choices, repair prompts, building menus) is byte-identical and carries
            // no regression risk. Only genuinely long lists get wrapped.
            int visibleOptions = 0;
            for (DialogData option : dialog.options)
                if (isConditionOk(option.condition))
                    visibleOptions++;
            boolean scrollOptions = visibleOptions > MAX_UNSCROLLED_OPTIONS;
            Table optionHost = scrollOptions ? new Table() : D.getButtonTable();
            // When the list scrolls, a menu that opted in keeps its LAST option (the Back / Not
            // now escape hatch) OUT of the scroll area, pinned under it - otherwise it sits below
            // the fold and the menu looks like it has no way out, which is exactly what happened
            // on the shop chooser's first playtest.
            DialogData pinned = null;
            if (scrollOptions && dialog.pinLastOption) {
                for (DialogData option : dialog.options)
                    if (isConditionOk(option.condition))
                        pinned = option; // ends up holding the last visible option
            }
            int i = 0;
            for (DialogData option : dialog.options) {
                if (option == pinned)
                    continue; // added after the scroll pane, below
                // Round 185: an option flagged greyOutIfUnavailable is SHOWN when its condition fails -
                // as a disabled button - instead of vanishing. See DialogData.greyOutIfUnavailable.
                boolean unaffordable = !isConditionOk(option.condition);
                if (unaffordable && !option.greyOutIfUnavailable)
                    continue;
                {
                    String name; //Get localized label if present.
                    if (option.locname != null && !option.locname.isEmpty()) name = L.getMessageorUseDefault(option.locname, option.name);
                    else name = option.name;
                    // Slight scale-down (2026-08-14, user report: "Rebuild Arena (250 [gold])"
                    // wrapping with the icon alone on its own line) - shared by every DialogData
                    // option button (shop rebuild/repair, quest choices, etc.), so this is a small
                    // universal buffer against marginal-length labels, not an Arena-specific fix.
                    // Wrap (below) still catches genuinely long/wordy choices same as before.
                    name = "[%88]" + name;
                    TextraButton B;
                    boolean disabled = option.isDisabled || unaffordable;
                    if (disabled) {
                        B = Controls.newTextButton(name);
                        B.setDisabled(true);
                    } else {
                        B = Controls.newTextButton(name, () -> {
                            loadDialog(option);
                            if (blockedGate) {
                                // TODO: Add support for extra dialog actions and maybe animated bounce back..
                                stage.getPlayerSprite().moveBy(0f, -stage.getPlayerSprite().getHeight());
                            }
                        });
                    }
                    B.getTextraLabel().setWrap(true); //We want this to wrap in case it's a wordy choice.
                    TfrButtonIcons.decorate("a map dialog", B, name, WIDTH - 18); // TFR round 1007: the option's icon (Leave, Accept Quest...)
                    forge.adventure.util.TfrPlaceTips.mapOption(B, option.name); // TFR round 999: the restore offer's tip
                    buttons.add(B);
                    B.setVisible(false);
                    optionHost.add(B).width(WIDTH - 10); //The button table also returns a Cell when adding.
                    //TODO: Reducing the space a tiny bit could help. But should be fine as long as there aren't more than 4-5 options.
                    optionHost.row(); //Add a row. Tried to allow a few per row but it was a bit erratic.
                    i++;
                    B.setDisabled(disabled);
                }
            }
            if (scrollOptions && i > 0) {
                // "nobg" so the parchment dialog behind shows through instead of the default
                // dark window texture double-layering (same reasoning as InfoTextScene's).
                ScrollPane optionScroller = new ScrollPane(optionHost, Controls.getSkin(), "nobg");
                optionScroller.setScrollingDisabled(true, false); // vertical only
                optionScroller.setFadeScrollBars(false);          // keep the bar visible as an affordance
                // Capped so the dialog can still show its text and stay on screen; the list
                // scrolls inside that box rather than growing the dialog past the viewport.
                // Round 106: the dialog is laid out on the HUD stage, not the map stage - the map's height made the pane taller than the screen
                float maxHeight = Math.max(80f, forge.adventure.stage.GameHUD.getInstance().getHeight() * 0.45f);
                optionScroller.setScrollY(0f);
                scrollCell = D.getButtonTable().add(optionScroller).width(WIDTH).height(maxHeight);
                scrollCellHeight = maxHeight;
                D.getButtonTable().row();
                // The pinned escape hatch goes BELOW the scroll box, always on screen.
                if (pinned != null) {
                    String pinnedName = pinned.locname != null && !pinned.locname.isEmpty()
                            ? L.getMessage(pinned.locname) : pinned.name;
                    final DialogData pinnedOption = pinned;
                    TextraButton pinnedButton = pinned.isDisabled
                            ? Controls.newTextButton("[%88]" + pinnedName)
                            : Controls.newTextButton("[%88]" + pinnedName, () -> loadDialog(pinnedOption));
                    pinnedButton.getTextraLabel().setWrap(true);
                    TfrButtonIcons.decorate("a map dialog", pinnedButton, pinnedName, WIDTH - 18); // TFR round 1007
                    pinnedButton.setDisabled(pinned.isDisabled);
                    buttons.add(pinnedButton);
                    pinnedButton.setVisible(false);
                    D.getButtonTable().add(pinnedButton).width(WIDTH - 10);
                    i++;
                }
                D.getButtonTable().row();
            }
            // Round 289: upstream's 09.22 shared listener replaces the anonymous one this used to build on
            // every loadDialog(). It reaches the same TypingLabel by walking the dialog's content table
            // instead of closing over the local A, and is created once per MapDialog rather than per load.
            D.addListener(skipClickListener);
            if (i == 0) {
                stage.hideDialog();
                emitDialogFinished();
                return false;
            }
            else{
                // Round 279 (cont.): one line per dialog opened, because the reporter's log for the "grey
                // window" could not confirm anything. It runs from world generation straight to "[Controllers]
                // removed manager for application" - the app exiting - with no exception and not one line
                // about the intro. The dialog that trapped him left no trace at all, so the diagnosis had to
                // come from measuring a screenshot against a working one.
                //
                // With this and the [TFR-Dialog] watchdog line above, the next report answers itself: text
                // and options present, then the watchdog fires = the stalled-typing softlock, and its own
                // line names the signal that caught it and the character the typing stopped at; 0 chars, or
                // no watchdog line at all = something else entirely, and we stop guessing.
                System.out.println("[TFR-Dialog] dialog " + parentID + " shown: "
                        + (text == null ? 0 : text.length()) + " chars, " + buttons.size
                        + " option(s) hidden until the typing ends (deadline " + deadline + "s)");
                // Round 1096 (the 11.23 engine): upstream #12992 adds the text here, last, in a ScrollPane that scrolls
                // when the options leave it too little room; round 313's list fit runs after it on the whole dialog.
                stage.addScrollingText(A, width);
                fitScrolledList(D);
                stage.showDialog();
                return true;
            }
        } else {
            stage.hideDialog();
            return false;
        }
    }

    // Round 313 (a player: "would it be possible to scale the shop selection window whilst playing in windowed mode? i
    // have to drag the screen the see what else is above and can't select them"): the scrolled option list's cell and
    // height, so fitScrolledList() can shrink it. Null when this dialog's options are not scrolled.
    private com.badlogic.gdx.scenes.scene2d.ui.Cell<?> scrollCell;
    private float scrollCellHeight;

    /** Round 313: the list was capped at 45% of the HUD, but the text above it and the pinned Back below come on top,
     *  so a long text or a short window pushed the dialog past the screen's edges. Measure the whole dialog and give
     *  the list only what the HUD has left - never less than 60 (about two buttons, it still scrolls). */
    private void fitScrolledList(com.badlogic.gdx.scenes.scene2d.ui.Dialog D) {
        if (scrollCell == null)
            return;
        float hud = forge.adventure.stage.GameHUD.getInstance().getHeight();
        D.pack();
        float over = D.getPrefHeight() - (hud - 12f);
        if (over > 0f) {
            float fitted = Math.max(60f, scrollCellHeight - over);
            scrollCell.height(fitted);
            D.invalidateHierarchy();
            D.pack();
            System.out.println("[TFR-Dialog] dialog " + parentID + " was " + (int) (over + hud - 12f) + " tall on a "
                    + (int) hud + " HUD - its list shrinks from " + (int) scrollCellHeight + " to " + (int) fitted);
        }
        scrollCell = null;
    }

    protected List<ChangeListener> dialogCompleteList = new ArrayList<>();
    protected List<ChangeListener> questAcceptedList = new ArrayList<>();
    public void addDialogCompleteListener(ChangeListener listener) {
        dialogCompleteList.add(listener);
    }
    public void addQuestAcceptedListener(ChangeListener listener){
        questAcceptedList.add(listener);
    }

    private void emitDialogFinished(){
        if (dialogCompleteList != null && dialogCompleteList.size() > 0) {
            ChangeListener.ChangeEvent evt = new ChangeListener.ChangeEvent();
            for (ChangeListener listener : dialogCompleteList) {
                listener.changed(evt, null);
            }
        }
    }

    private void emitQuestAccepted(){
        if (questAcceptedList != null && questAcceptedList.size() > 0) {
            ChangeListener.ChangeEvent evt = new ChangeListener.ChangeEvent();
            for (ChangeListener listener : questAcceptedList) {
                listener.changed(evt, null);
            }
        }
    }

    void fadeIn() {
        disposeAudio(true);
        GameHUD.getInstance().fadeIn();
    }

    void fadeOut() {
        GameHUD.getInstance().fadeOut();
    }

    /**
     * Round 804: true when this dialog removes its own map object (a deleteMapObject -1 anywhere in its actions, nested
     * options included). An enemy's defeatDialog normally replaces its removal ("Overrides standard death"), so the
     * clear tests skip such an enemy; but a defeatDialog that deletes itself - the gauntlet dungeons' and the Mages'
     * Fort's win counters - still removes the enemy, and it must hold the clear like any other. Round 1101 (follow-up
     * 2): the walk moved to ClearRule, so its test can read a map's dialogs without a stage.
     */
    public boolean removesSelf() {
        return ClearRule.removesSelf(data);
    }

    /**
     * Round 818 (a player trapped in the Svyelunite Temple by allied merfolk who "won't let [me] move without them
     * talking to me"): true when an enemy's dialog can end the encounter - a battleWithActorID, or a deleteMapObject -1,
     * anywhere in it. Any other enemy dialog is talk: MapStage shows it only once per contact (see its talk sets).
     */
    public boolean canFightOrLeave() {
        if (data == null) return false;
        for (DialogData d : data)
            if (canFightOrLeave(d)) return true;
        return false;
    }

    private static boolean canFightOrLeave(DialogData d) {
        if (d == null) return false;
        if (d.action != null)
            for (DialogData.ActionData a : d.action)
                if (a != null && (a.battleWithActorID != 0 || a.deleteMapObject == -1)) return true;
        if (d.options != null)
            for (DialogData o : d.options)
                if (canFightOrLeave(o)) return true;
        return false;
    }

    /**
     * Round 818: true when no action anywhere in this dialog does anything - the temple allies' "(Continue)" greetings,
     * whose only action is an empty {}. An action is empty when every field matches a fresh ActionData's.
     */
    public boolean isChatter() {
        if (data == null) return true;
        for (DialogData d : data)
            if (!isChatter(d)) return false;
        return true;
    }

    private static final DialogData.ActionData EMPTY_ACTION = new DialogData.ActionData();

    private static boolean isChatter(DialogData d) {
        if (d == null) return true;
        if (d.action != null)
            for (DialogData.ActionData a : d.action)
                if (a != null && !isEmptyAction(a)) return false;
        if (d.options != null)
            for (DialogData o : d.options)
                if (!isChatter(o)) return false;
        return true;
    }

    private static boolean isEmptyAction(DialogData.ActionData a) {
        for (java.lang.reflect.Field f : DialogData.ActionData.class.getFields()) {
            if (java.lang.reflect.Modifier.isStatic(f.getModifiers()))
                continue;
            try {
                Object mine = f.get(a), blank = f.get(EMPTY_ACTION);
                if (mine == blank)
                    continue;
                if (mine == null || blank == null)
                    return false;
                if (mine.getClass().isArray() ? !java.util.Arrays.deepEquals(new Object[]{mine}, new Object[]{blank})
                        : !mine.equals(blank))
                    return false;
            } catch (IllegalAccessException e) {
                return false;
            }
        }
        return true;
    }

    public boolean activate() { //Method for actors to show their dialogues.
        boolean dialogShown = false;
        for (DialogData dialog : data) {
            if (isConditionOk(dialog.condition)) {
                if (loadDialog(dialog))
                    dialogShown = true;
            }
        }
        return dialogShown;
    }

    /** Round 711: a quest's or a dialog's reputation reward, for the notice log - it said nothing before. */
    private static void logReputation(String poiId, int delta, forge.adventure.pointofintrest.PointOfInterestChanges changes) {
        if (changes != null)
            GameHUD.getInstance().logReputation(poiId, delta, changes.getMapReputation(), "");
    }

    /** Round 972: where a reward is granted, for its seed - the place's level, or "world" off any place's map (the
     *  place a session last left is not saved, so it must not reach the seed). */
    private static String rewardPlace() {
        String level = Forge.getCurrentScene() instanceof TileMapScene scene ? scene.currentLevelKey() : null;
        return level == null ? "world" : level;
    }

    void setEffects(DialogData.ActionData[] data) {
        if (data == null) return;
        for (DialogData.ActionData E : data) {
            if (E == null){
                continue;
            }
            if (E.removeItem != null&& (!E.removeItem.isEmpty())) { //Removes an item from the player's inventory.
                Current.player().removeItem(E.removeItem);
            }
            if (E.addItem != null&& (!E.addItem.isEmpty())) { //Gives an item to the player.
                Current.player().addItem(E.addItem);
            }
            if (E.addLife != 0) { //Gives (positive or negative) life to the player. Cannot go over max health.
                Current.player().heal(E.addLife);
            }
            if (E.addGold != 0) { //Gives (positive or negative) gold to the player.
                if (E.addGold > 0) Current.player().giveGold(E.addGold);
                else Current.player().takeGold(-E.addGold);
            }
            if (E.grantRingGift != null && !E.grantRingGift.isEmpty()) // round 101: a Ring City hands over part of the starting kit
                Current.player().grantRingGift(E.grantRingGift);
            if (E.addShards != 0) { //Gives (positive or negative) mana shards to the player.
                if (E.addShards > 0) Current.player().addShards(E.addShards);
                else Current.player().takeShards(-E.addShards);
            }
            // Round 332 (the user, after the sphinx's riddles paid 8,000 gold and 250 shards beside a booster: "It gave
            // me a booster, never showed me the Gold or Shards"): a dialog's gold and shards went straight into the
            // purse with no word, while its grantRewards opened a reward screen - so the pack looked like the whole
            // prize. Say what was handed over.
            if (E.addGold > 0 || E.addShards > 0) {
                String got = (E.addGold > 0 ? "[+Gold] " + E.addGold : "")
                        + (E.addGold > 0 && E.addShards > 0 ? " and " : "")
                        + (E.addShards > 0 ? "[+Shards] " + E.addShards : "");
                // Round 367 (the user's screenshot: the gold icon drawn solid black): the plain notification's black
                // tint multiplies into its icons too. Authored markup, as the Ring's gift does - black text, each
                // icon [WHITE] (its own colors) and back to [BLACK].
                forge.adventure.stage.GameHUD.getInstance().addNotification("[BLACK]Received "
                        + got.replace("[+Gold]", "[WHITE][+Gold][BLACK]").replace("[+Shards]", "[WHITE][+Shards][BLACK]") + ".", true);
                System.out.println("[TFR-DialogGrant] dialog " + parentID + " handed over " + got.replace("[+Gold]", "gold")
                        .replace("[+Shards]", "shards"));
            }
            if (E.addWood != 0) { //Gives (positive or negative) wood to the player. (mod: multi-resource costs)
                if (E.addWood > 0) Current.player().addWood(E.addWood);
                else Current.player().takeWood(-E.addWood);
            }
            if (E.addStone != 0) { //Gives (positive or negative) stone to the player. (mod)
                if (E.addStone > 0) Current.player().addStone(E.addStone);
                else Current.player().takeStone(-E.addStone);
            }
            if (E.addMapReputation != 0) {
                if (E.POIReference != null && !E.POIReference.isEmpty()) {
                    if(E.POIReference.contains("$")) {
                        // When this happens, we have a quest with a poi reference that failed to store the target in saved poi tokens
                        if(TileMapScene.instance().rootPoint == null) {
                            // This previously caused an exception because the rootPoint reflects the last POI visited.
                            // If the save file was loaded and the quest is completed, and we don't have the poi token,
                            // getting the changes assumes the root point as where to apply the reputation. In
                            // actuality, we should not, so we basically should do nothing because we are going to just
                            // generate a new poi with the replacement token name if we fix that issue.
                        } else {
                            // In this case, we can follow the previous path to grant reputation to the last place
                            // visited, so the player gets *something* for reputation, however erroneously.
                            stage.getChanges().addMapReputation(E.addMapReputation);
                            logReputation(TileMapScene.instance().rootPoint.getID(), E.addMapReputation, stage.getChanges());
                        }
                    } else {
                        forge.adventure.pointofintrest.PointOfInterestChanges referenced =WorldSave.getCurrentSave().getPointOfInterestChanges(E.POIReference);
                        referenced.addMapReputation(E.addMapReputation);
                        logReputation(E.POIReference, E.addMapReputation, referenced);
                    }
                } else {
                    stage.getChanges().addMapReputation(E.addMapReputation);
                    logReputation(TileMapScene.instance().rootPoint == null ? null : TileMapScene.instance().rootPoint.getID(),
                            E.addMapReputation, stage.getChanges());
                }
            }
            if (E.addColorReputationColor != null && !E.addColorReputationColor.isEmpty() && E.addColorReputationAmount != 0) {
                Current.player().addColorReputationHalfPoints(E.addColorReputationColor, E.addColorReputationAmount * 2);
            }
            if (E.addColorReputationPlayerColors != 0) {
                forge.adventure.util.ColorReputation.addToPlayerColors(
                        E.addColorReputationPlayerColors, "quest reward");
            }
            if (E.deleteMapObject != 0) { //Removes a dummy object from the map.
                if (E.deleteMapObject < 0) stage.deleteObject(parentID);
                else stage.deleteObject(E.deleteMapObject);
            }
            if (E.activateMapObject != 0){
                stage.activateMapObject(E.activateMapObject);
            }
            if (E.triggerDungeonClear) { //Manually fires despawn-on-clear for a dialogue-resolved dungeon (mod addition).
                DungeonRotation.onDungeonClear(TileMapScene.instance().rootPoint);
            }
            if (E.battleWithActorID != 0) { //Starts a battle with the given enemy ID.
                if (E.battleWithActorID < 0) stage.beginDuel(stage.getEnemyByID(parentID));
                else stage.beginDuel(stage.getEnemyByID(E.battleWithActorID));
            }
            if (E.giveBlessing != null) { //Gives a blessing for your next battle.
                Current.player().addBlessing(E.giveBlessing);
            }
            if (E.setColorIdentity != null && !E.setColorIdentity.isEmpty()) { //Sets color identity (use sparingly)
                Current.player().setColorIdentity(E.setColorIdentity);
            }
            if (E.setCharacterFlag != null && !E.setCharacterFlag.key.isEmpty()) { //Set a quest to given value.
                Current.player().setCharacterFlag(E.setCharacterFlag.key, E.setCharacterFlag.val);
            }
            if (E.advanceCharacterFlag != null && !E.advanceCharacterFlag.isEmpty()) { //Increase a given quest flag by 1.
                Current.player().advanceCharacterFlag(E.advanceCharacterFlag);
            }
            if (E.setQuestFlag != null && !E.setQuestFlag.key.isEmpty()) { //Set a quest to given value.
                Current.player().setQuestFlag(E.setQuestFlag.key, E.setQuestFlag.val);
            }
            if (E.advanceQuestFlag != null && !E.advanceQuestFlag.isEmpty()) { //Increase a given quest flag by 1.
                Current.player().advanceQuestFlag(E.advanceQuestFlag);
            }
            if (E.setMapFlag != null && !E.setMapFlag.key.isEmpty()) { //Set a local quest to given value.
                stage.setQuestFlag(E.setMapFlag.key, E.setMapFlag.val);
            }
            if (E.advanceMapFlag != null && !E.advanceMapFlag.isEmpty()) { //Increase a given local quest flag by 1.
                stage.advanceQuestFlag(E.advanceMapFlag);
            }
            if (E.setEffect != null) { //Replace current effects.
                EnemySprite EN = stage.getEnemyByID(parentID);
                // setEffect, not the field: an effect crowns the enemy, and a crowned enemy is
                // floored at Master size (round 186). Safe to call on an already-crowned enemy -
                // the floor is applied at most once, so replacing an effect never grows it again.
                EN.setEffect(E.setEffect);
            }
            if (E.grantRewards != null && E.grantRewards.length > 0) {
                // Round 972 (Fable P2-12): seeded from saved state, so a reload and a second talk grant the same cards
                Array<Reward> ret = SeededRolls.generateRewards(E.grantRewards, "dialog", rewardPlace(), parentID);
                RewardScene.instance().loadRewards(ret, RewardScene.Type.QuestReward, null);
                Forge.switchScene(RewardScene.instance());
            }
            if (E.grantRewardsChoice != null && E.grantRewardsChoice.length > 0) {
               // round 972; round 1129: a pick-one choice is taken on purpose, so a banned card it names is offered as
               // named (the Warden's five keys for "a mox of my choice"), like a shop's stock
               Array<Reward> ret = forge.adventure.data.RewardData.honoringBannedNamedCards("dialog choice",
                       () -> SeededRolls.generateRewards(E.grantRewardsChoice, "dialog choice", rewardPlace(), parentID));
               RewardScene.instance().loadSelectableRewards(ret, RewardScene.Type.RewardChoice, 1, 0f);
               Forge.switchScene(RewardScene.instance());
            }
            if (E.issueQuest != null && (!E.issueQuest.isEmpty())) {
                questAccepted = E.issueQuest;
                emitQuestAccepted();
            }
            if (E.runCommand != null && !E.runCommand.isEmpty()) { //Runs a console command, e.g. teleporting via "teleport to poi \"X\"".
                ConsoleCommandInterpreter.getInstance().command(E.runCommand);
            }
            if (E.refreshShopRewardsTrigger != null && !E.refreshShopRewardsTrigger.isEmpty()) { //Re-applies edition restriction to every shop in the current town (town/shop restoration).
                stage.refreshAllShopRewards(E.refreshShopRewardsTrigger);
            }
            // Card Shop Type chooser (2026-08-30): "<objectId>:<shopName>" - pins the player's
            // explicitly-chosen type onto that one slot. Runs AFTER the cost has been spent by
            // this same action list, so a declined/unaffordable option never reaches it.
            if (E.pinShopType != null && !E.pinShopType.isEmpty()) {
                int split = E.pinShopType.indexOf(':');
                if (split > 0) {
                    try {
                        int objectId = Integer.parseInt(E.pinShopType.substring(0, split));
                        String shopName = E.pinShopType.substring(split + 1);
                        forge.adventure.data.ShopData pinned = stage.setShopType(objectId, shopName);
                        System.out.println("[TFR-ShopChooser] pin object=" + objectId + " type=" + shopName
                                + " -> " + (pinned != null ? "OK" : "UNRESOLVED (no change)"));
                    } catch (NumberFormatException e) {
                        System.err.println("[TFR-ShopChooser] malformed pinShopType payload: " + E.pinShopType);
                    }
                }
            }
        }
    }

    public boolean canShow() {
        if (data == null) return false;
        for (DialogData dialog : data) {
            if (isConditionOk(dialog.condition)) {
                return true;
            }
        }
        return false;
    }

    /** True when this dialogue shows in place of a duel right now, and no branch of it fights or removes its own actor. */
    public boolean isTalkOnly() {
        return canShow() && !anyBranch(data, branch -> anyAction(branch,
                action -> isSelf(action.battleWithActorID, parentID) || isSelf(action.deleteMapObject, parentID)));
    }

    // Engine merge 12.09: upstream #13240 added removesSelf() here too; TFR's (round 1101, ClearRule) above is the one kept.

    /** True when some branch of a map object's dialogue gives loot at no cost and removes the object. Paid stock is a shop, not loot. */
    public static boolean isFreeLoot(String json, int objectID) {
        Array<DialogData> dialogs = JSONStringLoader.parse(Array.class, DialogData.class, json, "[]");
        return anyBranch(dialogs, branch -> anyAction(branch, MapDialog::givesLoot)
                && anyAction(branch, action -> isSelf(action.deleteMapObject, objectID))
                && !anyAction(branch, MapDialog::costsSomething));
    }

    private static boolean givesLoot(DialogData.ActionData action) {
        return action.addItem != null && !action.addItem.isEmpty() || action.addGold > 0 || action.addShards > 0
                || action.grantRewards != null && action.grantRewards.length > 0
                || action.grantRewardsChoice != null && action.grantRewardsChoice.length > 0;
    }

    private static boolean costsSomething(DialogData.ActionData action) {
        return action.addGold < 0 || action.addShards < 0 || action.removeItem != null && !action.removeItem.isEmpty();
    }

    private static boolean anyBranch(Iterable<DialogData> dialogs, Predicate<DialogData> test) {
        if (dialogs == null) return false;
        for (DialogData dialog : dialogs) {
            if (test.test(dialog) || dialog.options != null && anyBranch(Arrays.asList(dialog.options), test))
                return true;
        }
        return false;
    }

    private static boolean anyAction(DialogData dialog, Predicate<DialogData.ActionData> test) {
        if (dialog.action == null) return false;
        for (DialogData.ActionData action : dialog.action) {
            if (action != null && test.test(action))
                return true;
        }
        return false;
    }

    private static boolean isSelf(int actorID, int ownerID) {
        return actorID < 0 || actorID == ownerID;
    }

    public boolean isConditionOk(DialogData.ConditionData[] data) {
        if (data == null) return true;
        AdventurePlayer player = Current.player();
        for (DialogData.ConditionData condition : data) {
            //TODO:Check for card in inventory.
            if (condition.item != null && !condition.item.isEmpty()) { //Check for an item in player's inventory.
                if (!player.hasItem(condition.item)) {
                    if (!condition.not) return false; //Only return on a false.
                } else if (condition.not) return false;
            }
            if (condition.colorIdentity != null && !condition.colorIdentity.isEmpty()) { //Check for player's color ID.
                if (player.getColorIdentity().hasAllColors(ColorSet.fromNames(condition.colorIdentity.toCharArray()).getColor())) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.hasGold != 0) { //Check for at least X gold.
                if (player.getGold() < condition.hasGold) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.hasShards != 0) { //Check for at least X gold.
                if (player.getShards() < condition.hasShards) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.hasLife != 0) { //Check for at least X life..
                if (player.getLife() < condition.hasLife + 1) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.hasMapReputation != Integer.MIN_VALUE){ //Check for at least X reputation.
                if ( stage.getChanges().getMapReputation() < condition.hasMapReputation + 1) {
                    if (!condition.not) return false;
                } else if(condition.not) return false;
            }
            if (condition.hasBlessing != null && !condition.hasBlessing.isEmpty()){ //Check for a named blessing.
                if(!player.hasBlessing(condition.hasBlessing)){
                   if(!condition.not) return false;
                } else if(condition.not) return false;
            }
            if (condition.actorID != 0) { //Check for actor ID.
                if (!stage.lookForID(condition.actorID)) {
                    if (!condition.not) return false; //Same as above.
                } else if (condition.not) return false;
            }
            if (condition.getCharacterFlag != null) {
                String key = condition.getCharacterFlag.key;
                String cond = condition.getCharacterFlag.op;
                int val = condition.getCharacterFlag.val;
                int QF = player.getCharacterFlag(key);
                if (!player.checkCharacterFlag(key)) return false; //If the quest is not ongoing, stop.
                if (!checkFlagCondition(QF, cond, val)) {
                    if (!condition.not) return false;
                } else {
                    if (condition.not) return false;
                }
            }
            if (condition.checkCharacterFlag != null && !condition.checkCharacterFlag.isEmpty()) {
                if (!player.checkCharacterFlag(condition.checkCharacterFlag)) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.getQuestFlag != null) {
                String key = condition.getQuestFlag.key;
                String cond = condition.getQuestFlag.op;
                int val = condition.getQuestFlag.val;
                int QF = player.getQuestFlag(key);
                if (!player.checkQuestFlag(key)) return false; //If the quest is not ongoing, stop.
                if (!checkFlagCondition(QF, cond, val)) {
                    if (!condition.not) return false;
                } else {
                    if (condition.not) return false;
                }
            }
            if (condition.checkQuestFlag != null && !condition.checkQuestFlag.isEmpty()) {
                if (!player.checkQuestFlag(condition.checkQuestFlag)) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
            if (condition.getMapFlag != null) {
                String key = condition.getMapFlag.key;
                String cond = condition.getMapFlag.op;
                int val = condition.getMapFlag.val;
                int QF = stage.getQuestFlag(key);
                if (!stage.checkQuestFlag(key)) return false; //If the quest is not ongoing, stop.
                if (!checkFlagCondition(QF, cond, val)) {
                    if (!condition.not) return false;
                } else {
                    if (condition.not) return false;
                }
            }
            if (condition.checkMapFlag != null && !condition.checkMapFlag.isEmpty()) {
                if (!stage.checkQuestFlag(condition.checkMapFlag)) {
                    if (!condition.not) return false;
                } else if (condition.not) return false;
            }
        }
        return true;
    }

    public static boolean checkFlagCondition(int flag, String condition, int value) {
        if (condition == null) return false;

        String upperCondition = upperCaseMap.get(condition);
        if (upperCondition == null) {
            upperCondition = condition.toUpperCase();
            upperCaseMap.put(condition, upperCondition);
        }

        switch (upperCondition) {
            case "EQUALS":
            case "EQUAL":
            case "=":
                return flag == value;
            case "NOTEQUAL":
            case "!=":
                return flag != value;
            case "LESSTHAN":
            case "<":
                return flag < value;
            case "MORETHAN":
            case ">":
                return flag > value;
            case "LE_THAN":
            case "<=":
                return flag <= value;
            case "ME_THAN":
            case ">=":
                return flag >= value;
            default:
                return false;
        }
    }
}
