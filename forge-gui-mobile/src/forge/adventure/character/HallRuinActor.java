package forge.adventure.character;

import com.badlogic.gdx.graphics.g2d.Batch;
import com.badlogic.gdx.graphics.g2d.TextureRegion;
import com.badlogic.gdx.maps.MapLayer;
import com.badlogic.gdx.maps.tiled.TiledMap;
import com.badlogic.gdx.maps.tiled.TiledMapTileLayer;
import com.badlogic.gdx.scenes.scene2d.Actor;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.scene.TileMapScene;
import forge.adventure.stage.MapStage;
import forge.adventure.util.RubbleOverlay;
import forge.adventure.util.TownRestoration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Round 1116 (the user's eight ruined town halls): the town hall of a ruined town, drawn as a ruin.
 *
 * The four ruin layouts (wasteland_ruin, wasteland_town, orazca, player_town) bake an intact town hall into the map's
 * tiles - two Walls cells and the two Overlay cells above them - right over the Job Board's quest object. The Job Board
 * itself is a QuestActor that MapStage adds with setVisible(false) (it is only the collision box), so its own draw() never
 * ran and the old RubbleOverlay there was never seen: a ruined town showed the intact hall.
 *
 * This actor sits beside the Job Board in the same y-sorted sprite group. While the town is a ruin it hides the four
 * baked hall cells and draws one of the HallBroken ruins on the hall's footprint (TownRestoration.getHallRuinSprite(),
 * one per town, kept across visits); once the town is restored - even while this map is open - it puts the cells back
 * and draws nothing. With no ruin art it leaves the hall in place and draws the RubbleOverlay wash over its lower half,
 * the old stand-in. The cells' collision is read once at map load, so hiding them never opens a wall.
 *
 * It is not in MapStage's actor list, so it removes itself once its Job Board leaves the stage (a new map loading).
 */
public class HallRuinActor extends Actor {
    private static final Set<String> LOGGED = new HashSet<>();

    private final QuestActor board;
    private final int objectId;
    private final List<TiledMapTileLayer> layers = new ArrayList<>();
    private final List<int[]> cells = new ArrayList<>();
    private final List<TiledMapTileLayer.Cell> originals = new ArrayList<>();
    private final float hallX, hallY, hallWidth;
    private boolean hidden;

    private HallRuinActor(QuestActor board, int objectId, float hallX, float hallY, float hallWidth) {
        this.board = board;
        this.objectId = objectId;
        this.hallX = hallX;
        this.hallY = hallY;
        this.hallWidth = hallWidth;
        setBounds(hallX, hallY, hallWidth, hallWidth);
    }

    /**
     * The hall ruin for this Job Board, or null when the map has no baked hall above it (any layout that is not a ruin
     * layout, or a ruin layout authored differently).
     */
    static HallRuinActor create(QuestActor board, MapStage stage, int objectId) {
        if (!TownRestoration.isWastelandTownTemplate())
            return null;
        TiledMap map = stage.tiledMap;
        if (map == null)
            return null;
        MapLayer wallsLayer = map.getLayers().get("Walls");
        if (!(wallsLayer instanceof TiledMapTileLayer))
            return null;
        TiledMapTileLayer walls = (TiledMapTileLayer) wallsLayer;
        float tw = walls.getTileWidth(), th = walls.getTileHeight();
        // The Job Board box spans the hall's bottom row (34x16 on a 32-wide hall): the hall's left column is the one left
        // of the box's center, its Walls row is the box's own row (see MapStage.findOverheadTiles() on gdx rows).
        int col = Math.round((board.getX() + board.getWidth() / 2f) / tw) - 1;
        int row = Math.round(board.getY() / th);
        if (walls.getCell(col, row) == null || walls.getCell(col + 1, row) == null) {
            log("no-hall", "[TFR-Rubble] " + townName() + ": no baked town hall above the Job Board (cells " + col + "," + row
                    + ") - no hall ruin here");
            return null;
        }
        HallRuinActor actor = new HallRuinActor(board, objectId, col * tw, row * th, 2 * tw);
        for (String name : new String[]{"Walls", "Overlay"}) {
            MapLayer layer = map.getLayers().get(name);
            if (!(layer instanceof TiledMapTileLayer))
                continue;
            TiledMapTileLayer tiles = (TiledMapTileLayer) layer;
            for (int dr = 0; dr <= 1; dr++) {
                for (int dc = 0; dc <= 1; dc++) {
                    TiledMapTileLayer.Cell cell = tiles.getCell(col + dc, row + dr);
                    if (cell == null)
                        continue;
                    actor.layers.add(tiles);
                    actor.cells.add(new int[]{col + dc, row + dr});
                    actor.originals.add(cell);
                }
            }
        }
        return actor;
    }

    @Override
    public void act(float delta) {
        super.act(delta);
        if (board.getStage() == null)
            remove(); // the map is being replaced; each visit loads its TiledMap fresh, so the hidden cells go with it
    }

    @Override
    public void draw(Batch batch, float parentAlpha) {
        TextureRegion ruin = TownRestoration.getHallRuinSprite(objectId); // null once the town is restored
        boolean ruined = TownRestoration.isCurrentTownRuined();
        setHidden(ruin != null);
        if (ruin != null) {
            float w = ruin.getRegionWidth(), h = ruin.getRegionHeight();
            float x = hallX + (hallWidth - w) / 2f;
            batch.draw(ruin, x, hallY, w, h);
            log("ruin", "[TFR-Rubble] " + townName() + ": town hall drawn as a ruin (" + (int) w + "x" + (int) h + " at "
                    + (int) x + "," + (int) hallY + "), " + cells.size() + " baked hall cells hidden");
        } else if (ruined) {
            RubbleOverlay.draw(batch, board.getX(), board.getY(), board.getWidth(), board.getHeight(), parentAlpha);
            log("wash", "[TFR-Rubble] " + townName() + ": no HallBroken art - the rubble wash over the intact hall (fallback)");
        }
    }

    private void setHidden(boolean hide) {
        if (hide == hidden)
            return;
        hidden = hide;
        for (int i = 0; i < cells.size(); i++)
            layers.get(i).setCell(cells.get(i)[0], cells.get(i)[1], hide ? null : originals.get(i));
        if (!hide)
            log("shown", "[TFR-Rubble] " + townName() + ": the town is restored - the intact town hall is shown again");
    }

    private static String townName() {
        PointOfInterest point = TileMapScene.instance().rootPoint;
        return point == null ? "?" : point.getDisplayName();
    }

    // Once per town and event, so the draw loop never floods the log.
    private static void log(String what, String line) {
        PointOfInterest point = TileMapScene.instance().rootPoint;
        if (LOGGED.add(what + "|" + (point == null ? "" : point.getID())))
            System.out.println(line);
    }
}
