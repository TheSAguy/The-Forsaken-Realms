package forge.adventure.stage;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.scenes.scene2d.Actor;
import com.badlogic.gdx.utils.Array;
import forge.adventure.pointofintrest.PointOfInterest;
import forge.adventure.world.World;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Predicate;

/**
 * TFR round 1102 (a player: "In this place the cavern needs to be enter backward"). A place on the world map is entered
 * when the player's collision box - the feet, 10 x 6.4 px - overlaps its entry box (PointOfInterestMapSprite, the whole
 * icon for every entrance up to 32 x 32). The walk itself is stopped by World.collidingTile(), a test of whole 16 px
 * tiles, and a place's icon rarely lines up with the tile grid: a rock, mountain or water tile under the icon, hidden by
 * its art, stopped the feet a few pixels short of the icon, so that side of the entrance could never be entered. In 75
 * agent worlds 61 sides were shut this way, and a few places could not be entered from any side.
 *
 * <p>Here a solid tile under the entry box of a place the player can enter does not stop the player, with two limits
 * that keep every real wall a wall:
 * <ul>
 * <li>the box must line up with the entry box - share its columns or its rows - so the strip of tile beside an icon is
 * a dead end, never a way round it; a box that reaches the icon itself enters the place;</li>
 * <li>the place the player is standing on without entering it - just left (WorldStage.collidingPoint), a dialog
 * declined, or the two seconds after leaving when TileMapScene.leave() sets the player's collision height to 0 - opens
 * its tiles only for moves that bring the feet no closer to its icon's middle: the player backs out or edges away, and
 * cannot cross the icon to the far side of a ridge it sits on.</li>
 * </ul>
 * The entry box keeps its size, so walking past next to an icon still enters nothing. Only the player's world-map walk
 * uses this (WorldStage.isColliding); enemies, spawns, the barrier and the agent walker's plan keep the world's own
 * collision, and the save is untouched.
 */
public final class EntranceFooting {
    /** Entry boxes this far from the player's box are gathered; a tile under one reaches at most 16 px past it. */
    private static final float REACH = 48f;

    /** The tile grid a box walks on: World in the game, a plain grid in the test. */
    public interface Tiles {
        int tileSize();

        /** World tile coordinates, y up (World.isColliding(x, y)). */
        boolean solid(int x, int y);

        /** The barrier is never opened, even under an icon. */
        boolean barrier(int x, int y);
    }

    /**
     * One gathered entry box: the box, whether its place is underfoot, and how far (squared) the player's feet are from
     * the box's middle now.
     */
    static final class Entry {
        final Rectangle box;
        final boolean underfoot;
        final float distNow;
        final PointOfInterest poi;

        Entry(Rectangle box, boolean underfoot, float distNow, PointOfInterest poi) {
            this.box = box;
            this.underfoot = underfoot;
            this.distNow = distNow;
            this.poi = poi;
        }
    }

    /** The feet box's height while the player's collision is on (16 px x 0.4), kept for the zero-height window. */
    private float feetHeight = 6.4f;

    private final Array<Entry> near = new Array<>(false, 8);
    private static final Set<String> LOGGED = new HashSet<>();
    private World tilesWorld;
    private Tiles tiles;

    /**
     * Before the player's move each frame: the entry boxes of the places near the player that it can enter now
     * ({@code enterable}), and which one is underfoot ({@code underfoot}, may be null).
     */
    public void gather(SpriteGroup sprites, Rectangle player, Predicate<PointOfInterest> enterable,
                       PointOfInterestMapSprite underfoot) {
        near.clear();
        if (sprites == null || player == null)
            return;
        if (player.height > 0f)
            feetHeight = player.height;
        // The feet as they are with collision on: right after leaving a place the box is 0 px high and overlaps nothing.
        Rectangle feet = new Rectangle(player.x, player.y, player.width, Math.max(player.height, feetHeight));
        for (Actor actor : sprites.getChildren()) {
            if (!(actor instanceof PointOfInterestMapSprite))
                continue;
            PointOfInterestMapSprite point = (PointOfInterestMapSprite) actor;
            PointOfInterest poi = point.getPointOfInterest();
            Rectangle box = point.getBoundingRect();
            if (poi == null || !poi.getActive() || box == null || box.x > player.x + player.width + REACH
                    || box.x + box.width < player.x - REACH || box.y > player.y + player.height + REACH
                    || box.y + box.height < player.y - REACH)
                continue;
            if (enterable != null && !enterable.test(poi))
                continue;
            boolean standing = point == underfoot || overlapArea(feet, box) > 0f;
            near.add(new Entry(box, standing, dist2(player, box), poi));
        }
    }

    /** World.collidingTile() for the player, with the tiles under a gathered entry box open as the class says. */
    public boolean collidingTile(World world, Rectangle box) {
        if (near.isEmpty())
            return world.collidingTile(box);
        if (tiles == null || tilesWorld != world) {
            tilesWorld = world;
            tiles = worldTiles(world);
        }
        int opened = openedCorner(tiles, box, near);
        if (opened >= 0)
            logOpened(near.get(opened).poi);
        return opened == BLOCKED;
    }

    static final int BLOCKED = -2, CLEAR = -1;

    /**
     * The four corner tiles of {@code box}, as World.collidingTile() reads them. Returns BLOCKED when a corner is solid
     * and no entry opens it, else the index into {@code entries} of an entry that opened a solid corner, else CLEAR.
     */
    static int openedCorner(Tiles tiles, Rectangle box, Array<Entry> entries) {
        int ts = tiles.tileSize();
        int xLeft = (int) box.x / ts, yBottom = (int) box.y / ts;
        int xRight = (int) ((box.x + box.width) / ts), yTop = (int) ((box.y + box.height) / ts);
        int opened = CLEAR;
        int[][] corners = {{xLeft, yBottom}, {xLeft, yTop}, {xRight, yTop}, {xRight, yBottom}};
        for (int[] c : corners) {
            if (!tiles.solid(c[0], c[1]))
                continue;
            int by = tiles.barrier(c[0], c[1]) ? CLEAR : opener(c[0], c[1], ts, box, entries);
            if (by < 0)
                return BLOCKED;
            opened = by;
        }
        return opened;
    }

    /** Pure form for the test: is {@code box} stopped by the grid, with the gathered entries' rules applied? */
    static boolean blocks(Tiles tiles, Rectangle box, Array<Entry> entries) {
        return openedCorner(tiles, box, entries) == BLOCKED;
    }

    /** The entry that opens solid tile (tx, ty) for {@code box}, or CLEAR when none does. */
    private static int opener(int tx, int ty, int ts, Rectangle box, Array<Entry> entries) {
        float x0 = tx * ts, y0 = ty * ts;
        for (int i = 0; i < entries.size; i++) {
            Entry e = entries.get(i);
            Rectangle b = e.box;
            if (!(x0 < b.x + b.width && x0 + ts > b.x && y0 < b.y + b.height && y0 + ts > b.y))
                continue; // the tile is not under this entry box
            boolean columns = box.x < b.x + b.width && box.x + box.width > b.x;
            boolean rows = box.y < b.y + b.height && box.y + box.height > b.y;
            if (!columns && !rows)
                continue; // diagonal to the icon: the strip beside it never leads round it
            if (e.underfoot && dist2(box, b) < e.distNow - 0.001f)
                continue; // the place underfoot: back out or edge away, never toward its middle and across it
            return i;
        }
        return CLEAR;
    }

    /** Squared distance between the two boxes' middles. */
    static float dist2(Rectangle a, Rectangle b) {
        float dx = a.x + a.width / 2f - (b.x + b.width / 2f), dy = a.y + a.height / 2f - (b.y + b.height / 2f);
        return dx * dx + dy * dy;
    }

    static float overlapArea(Rectangle a, Rectangle b) {
        float w = Math.min(a.x + a.width, b.x + b.width) - Math.max(a.x, b.x);
        float h = Math.min(a.y + a.height, b.y + b.height) - Math.max(a.y, b.y);
        return w > 0f && h > 0f ? w * h : 0f;
    }

    private void logOpened(PointOfInterest poi) {
        if (poi != null && LOGGED.add(poi.getID())) // once per place per launch, not per frame
            System.out.println("[TFR-EntranceFooting] " + poi.getDisplayName() + " ("
                    + (poi.getData() == null ? "?" : poi.getData().name) + "): a solid tile under its icon let the"
                    + " player walk onto it (round 1102)");
    }

    private static Tiles worldTiles(World world) {
        return new Tiles() {
            @Override
            public int tileSize() {
                return world.getTileSize();
            }

            @Override
            public boolean solid(int x, int y) {
                return world.isColliding(x, y);
            }

            @Override
            public boolean barrier(int x, int y) {
                return world.isBarrierTile(x, y);
            }
        };
    }
}
