package forge.adventure.character;

import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.scenes.scene2d.utils.ChangeListener;
import forge.adventure.pointofintrest.PointOfInterestChanges;
import forge.adventure.stage.MapStage;
import forge.adventure.util.AdventureQuestController;
import forge.adventure.util.MapDialog;
import forge.adventure.util.TownRestoration;

/**
 * QuestActor
 * Specialized actor to handle Quest interactions
 */
public class QuestActor extends DialogActor {
    private final String POI_ID;
    private final PointOfInterestChanges changes;
    private final String questOrigin;
    private final ChangeListener dialogFinishedListener;

    public QuestActor(String POI_ID, PointOfInterestChanges changes, String questOrigin, MapStage stage, int id) {
        super(null, stage, id);
        this.POI_ID = POI_ID;
        this.changes = changes;
        this.questOrigin = questOrigin;

        this.dialogFinishedListener = new ChangeListener() {
            @Override
            public void changed(ChangeEvent changeEvent, Actor actor) {
                removeFromMap();
                dialog = null;
            }
        };
    }

    private boolean isDestroyed() {
        return TownRestoration.isWastelandTown() && !TownRestoration.isTownRestored(stage);
    }

    // Round 1116: MapStage adds the Job Board with setVisible(false), so a draw() here never ran - the RubbleOverlay it
    // drew was never seen. The ruined town hall is its own visible actor beside the board (HallRuinActor), added on the
    // board's first act(), once the board is placed and in the sprite group. act() runs for invisible actors too.
    private boolean hallRuinChecked;

    @Override
    public void act(float delta) {
        super.act(delta);
        if (!hallRuinChecked && getParent() != null) {
            hallRuinChecked = true;
            HallRuinActor ruin = HallRuinActor.create(this, stage, objectId);
            if (ruin != null)
                getParent().addActor(ruin);
        }
    }

    @Override
    public void onPlayerCollide() {
        if (isDestroyed()) {
            MapDialog restoreDialog = TownRestoration.buildRestoreTownDialog(stage, objectId);
            restoreDialog.addDialogCompleteListener(new ChangeListener() {
                @Override
                public void changed(ChangeEvent changeEvent, Actor actor) {
                    // Fires whether the player picked "Restore town" or "Not now" - check
                    // whether the flag actually got set rather than assuming success.
                    if (TownRestoration.isTownRestored(stage)) {
                        TownRestoration.recolorTerrainForTesting();
                        // Round 760: the town's specialty is chosen first, then out to the world map (round 351).
                        if (!forge.adventure.util.TownSpecialties.offerAfterRestore(stage, () -> TownRestoration.showRebuiltLayout(stage)))
                            TownRestoration.showRebuiltLayout(stage); // round 351
                    }
                }
            });
            if (restoreDialog.activate())
                stage.showDialog();
            return;
        }
        // Restored wasteland towns get the Job Board menu before the quest offer - but ONLY while
        // there's a Capitol upgrade to offer; once the Capitol exists (or you're inside it) the
        // board goes straight to quests (user feedback 2026-08-08 late). Mod-gated; stock towns
        // keep the direct-to-quest behavior always.
        if (TownRestoration.isWastelandTown() && TownRestoration.isTownRestored(stage)
                && (TownRestoration.shouldShowJobBoardMenu() || forge.adventure.util.TownSpecialties.offeredAtJobBoard())) { // round 760
            TownRestoration.openJobBoardMenu(stage, this::showQuestBoard);
            return;
        }
        showQuestBoard();
    }

    private void showQuestBoard() {
        questData = AdventureQuestController.instance().getQuestNPCResponse(POI_ID, changes, questOrigin);

        dialog = new MapDialog(questData.offerDialog, stage, objectId, questData);

        dialog.addDialogCompleteListener(dialogFinishedListener);

        if (dialog != null) {
            if (dialog.activate()){
                stage.resetPosition();
                stage.showDialog();
            }
        }
    }
}
