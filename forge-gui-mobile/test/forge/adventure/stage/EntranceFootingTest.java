package forge.adventure.stage;

import com.badlogic.gdx.math.Rectangle;
import com.badlogic.gdx.utils.Array;
import org.testng.AssertJUnit;
import org.testng.annotations.Test;

/**
 * TFR round 1102: a solid tile hidden under a place's icon no longer stops the player short of the icon. The grid is
 * agent save slot 47's ground round CaveWGen01 (lake under the icon), with the icon's bottom edge 3 px inside the
 * solid row - the shape of DjinnPalace1 (slots 17 and 44), which the stock game cannot enter from any side. The feet
 * box is CharacterSprite's: x + 4, 10 x 6.4 on a 16 px actor. Each walk moves 1 px a step and, when the grid refuses
 * it, slides in 0.2 px steps as GameStage.adjustMovement() does, so a wall stops the feet within 0.2 px of it.
 */
public class EntranceFootingTest {
    private static final int TS = 16;
    /** Tiles x 344-350, y 667 (top row) down to 661. '#' solid, '.' open. */
    private static final String[] ROWS = {
            "#######",
            "#######",
            "#######",
            "..#####",
            "....###",
            "#......",
            ".......",
    };
    private static final int X0 = 344, Y_TOP = 667;
    private static final Rectangle ICON = new Rectangle(5545f, 10627f, 32f, 32f);

    private static final EntranceFooting.Tiles GRID = new EntranceFooting.Tiles() {
        @Override
        public int tileSize() {
            return TS;
        }

        @Override
        public boolean solid(int x, int y) {
            int col = x - X0, row = Y_TOP - y;
            if (row < 0 || row >= ROWS.length || col < 0 || col >= ROWS[row].length())
                return false; // open ground round the sample
            return ROWS[row].charAt(col) == '#';
        }

        @Override
        public boolean barrier(int x, int y) {
            return false;
        }
    };

    /** Entry boxes the player can enter, none of them underfoot. */
    private static Array<EntranceFooting.Entry> boxes(Rectangle... r) {
        Array<EntranceFooting.Entry> a = new Array<>();
        for (Rectangle b : r)
            a.add(new EntranceFooting.Entry(b, false, 0f, null));
        return a;
    }

    /** The place just left, with the player's feet at {@code feet} now. */
    private static Array<EntranceFooting.Entry> underfoot(Rectangle b, Rectangle feet) {
        Array<EntranceFooting.Entry> a = new Array<>();
        a.add(new EntranceFooting.Entry(b, true, EntranceFooting.dist2(feet, b), null));
        return a;
    }

    /** Walks the feet box from (x, y) by (dx, dy) per step, at most n steps; true when it overlaps the icon. */
    private static boolean walkEnters(float x, float y, float dx, float dy, int n, Array<EntranceFooting.Entry> open) {
        Rectangle feet = new Rectangle(x, y, 10f, 6.4f);
        for (int i = 0; i < n; i++) {
            if (feet.overlaps(ICON))
                return true;
            float step = 1f;
            Rectangle next = new Rectangle(feet.x + dx, feet.y + dy, feet.width, feet.height);
            while (step > 0f && EntranceFooting.blocks(GRID, next, open)) {
                step = Math.max(0f, step - 0.2f); // GameStage.adjustMovement's slide
                next.setPosition(feet.x + dx * step, feet.y + dy * step);
            }
            if (step <= 0f)
                return false;
            feet.set(next);
        }
        return feet.overlaps(ICON);
    }

    @Test
    public void fromTheSouthTheHiddenRockStopsTheFeetWithoutTheRound() {
        // The cave mouth faces south; the player walks north into it under its middle.
        AssertJUnit.assertFalse("stock collision: stopped short of the icon",
                walkEnters(5552f, 10580f, 0f, 1f, 200, boxes()));
        AssertJUnit.assertTrue("round 1102: walking into the icon enters it",
                walkEnters(5552f, 10580f, 0f, 1f, 200, boxes(ICON)));
    }

    @Test
    public void fromTheWestAlongTheIconsLowerHalf() {
        AssertJUnit.assertFalse(walkEnters(5500f, 10626f, 1f, 0f, 200, boxes()));
        AssertJUnit.assertTrue(walkEnters(5500f, 10626f, 1f, 0f, 200, boxes(ICON)));
    }

    @Test
    public void everyColumnUnderTheIconEntersFromTheSouth() {
        // Any part of the icon's bottom edge, from the feet box just overlapping its left edge to the last column whose
        // feet stay clear of the rock tile (348, 663) below the icon's right side - in plain view, it still blocks.
        for (float x = ICON.x - 9.5f; x + 10f < 348 * TS; x += 1f)
            AssertJUnit.assertTrue("feet at x " + x, walkEnters(x, 10580f, 0f, 1f, 200, boxes(ICON)));
    }

    @Test
    public void walkingPastBelowTheIconEntersNothing() {
        // A walk west to east just under the icon: the feet never overlap it, so nothing is entered.
        Rectangle feet = new Rectangle(5480f, ICON.y - 6.5f, 10f, 6.4f);
        for (int i = 0; i < 160; i++) {
            AssertJUnit.assertFalse("x " + feet.x, feet.overlaps(ICON));
            feet.x += 1f;
        }
    }

    @Test
    public void aSolidTileAwayFromTheIconStillBlocks() {
        // Tile (344, 662) is rock with no icon over it: still solid.
        Rectangle feet = new Rectangle(344 * TS + 2f, 662 * TS + 2f, 10f, 6.4f);
        AssertJUnit.assertTrue(EntranceFooting.blocks(GRID, feet, boxes(ICON)));
        // And the mountain north of the icon, past its top: solid.
        Rectangle north = new Rectangle(5550f, 667 * TS + 2f, 10f, 6.4f);
        AssertJUnit.assertTrue(EntranceFooting.blocks(GRID, north, boxes(ICON)));
    }

    /** A ridge two tiles thick, east to west, under a 32 x 32 icon whose tiles are rows 101-103; open above and below. */
    private static final EntranceFooting.Tiles RIDGE = new EntranceFooting.Tiles() {
        @Override
        public int tileSize() {
            return TS;
        }

        @Override
        public boolean solid(int x, int y) {
            return y == 101 || y == 102;
        }

        @Override
        public boolean barrier(int x, int y) {
            return false;
        }
    };
    private static final Rectangle RIDGE_ICON = new Rectangle(100 * TS + 12f, 101 * TS + 3f, 32f, 32f);

    @Test
    public void aStripBesideTheIconNeverLeadsRoundIt() {
        // The icon starts 12 px into its first tile column, leaving a strip a feet box fits in. Walking north up that
        // strip, left of the icon and below it, the box lines up with neither its columns nor its rows: the ridge holds.
        Rectangle feet = new Rectangle(100 * TS + 1f, 100 * TS + 2f, 10f, 6.4f);
        for (int i = 0; i < 80; i++) {
            Rectangle next = new Rectangle(feet.x, feet.y + 1f, 10f, 6.4f);
            if (EntranceFooting.blocks(RIDGE, next, boxes(RIDGE_ICON)))
                break;
            feet.set(next);
        }
        AssertJUnit.assertFalse(feet.overlaps(RIDGE_ICON));
        AssertJUnit.assertTrue("stopped at the ridge's first row", feet.y + feet.height < 101 * TS);
    }

    @Test
    public void fromTheSouthThroughTheRidgeIntoTheIcon() {
        // Walking north under the icon's middle enters it inside the ridge's first row.
        Rectangle feet = new Rectangle(RIDGE_ICON.x + 11f, 100 * TS + 2f, 10f, 6.4f);
        for (int i = 0; i < 40 && !feet.overlaps(RIDGE_ICON); i++) {
            Rectangle next = new Rectangle(feet.x, feet.y + 1f, 10f, 6.4f);
            AssertJUnit.assertFalse("step " + i, EntranceFooting.blocks(RIDGE, next, boxes(RIDGE_ICON)));
            feet.set(next);
        }
        AssertJUnit.assertTrue(feet.overlaps(RIDGE_ICON));
        AssertJUnit.assertTrue("stock: the ridge stops it", EntranceFooting.blocks(RIDGE,
                new Rectangle(feet.x, 101 * TS - 3f, 10f, 6.4f), boxes()));
    }

    @Test
    public void afterLeavingThePlaceThePlayerBacksOutButCannotCrossTheRidge() {
        // Put back where it entered: feet just over the icon's bottom edge, inside ridge row 101.
        Rectangle feet = new Rectangle(RIDGE_ICON.x + 11f, RIDGE_ICON.y - 6.4f + 1f, 10f, 6.4f);
        AssertJUnit.assertTrue(feet.overlaps(RIDGE_ICON));
        Array<EntranceFooting.Entry> left = underfoot(RIDGE_ICON, feet);
        AssertJUnit.assertTrue("north, deeper into the icon: blocked",
                EntranceFooting.blocks(RIDGE, new Rectangle(feet.x, feet.y + 1f, 10f, 6.4f), left));
        AssertJUnit.assertFalse("east, from right under the middle, edging away: allowed",
                EntranceFooting.blocks(RIDGE, new Rectangle(feet.x + 1f, feet.y, 10f, 6.4f), left));
        Rectangle offCenter = new Rectangle(feet.x - 6f, feet.y, 10f, 6.4f); // left of the icon's middle
        AssertJUnit.assertTrue("east from left of the middle, toward it: blocked", EntranceFooting.blocks(RIDGE,
                new Rectangle(offCenter.x + 1f, offCenter.y, 10f, 6.4f), underfoot(RIDGE_ICON, offCenter)));
        AssertJUnit.assertFalse("south, backing out: allowed",
                EntranceFooting.blocks(RIDGE, new Rectangle(feet.x, feet.y - 1f, 10f, 6.4f), left));
        // A full walk north from there never gets past the ridge.
        Rectangle walk = new Rectangle(feet);
        for (int i = 0; i < 80; i++) {
            Rectangle next = new Rectangle(walk.x, walk.y + 1f, 10f, 6.4f);
            if (EntranceFooting.blocks(RIDGE, next, underfoot(RIDGE_ICON, walk)))
                break;
            walk.set(next);
        }
        AssertJUnit.assertTrue("still south of the ridge's top row", walk.y + walk.height < 103 * TS);
    }

    @Test
    public void slidingAlongTheEdgeNeverCrossesTheIcon() {
        // A ridge running north-south under the icon: columns 101-102 solid, open west and east. Left at the icon's
        // bottom-left after leaving, the player slides east along its bottom edge: it stops before the middle.
        EntranceFooting.Tiles ns = new EntranceFooting.Tiles() {
            @Override
            public int tileSize() {
                return TS;
            }

            @Override
            public boolean solid(int x, int y) {
                return x == 101 || x == 102;
            }

            @Override
            public boolean barrier(int x, int y) {
                return false;
            }
        };
        Rectangle feet = new Rectangle(RIDGE_ICON.x - 4f, RIDGE_ICON.y - 5f, 10f, 6.4f);
        float startX = feet.x;
        for (int i = 0; i < 80; i++) {
            Rectangle next = new Rectangle(feet.x + 1f, feet.y, 10f, 6.4f);
            if (EntranceFooting.blocks(ns, next, underfoot(RIDGE_ICON, feet)))
                break;
            feet.set(next);
        }
        AssertJUnit.assertTrue("moved " + (feet.x - startX) + " px, still west of the icon's middle",
                feet.x + feet.width / 2f <= RIDGE_ICON.x + RIDGE_ICON.width / 2f);
        AssertJUnit.assertTrue("still west of the ridge's east edge", feet.x + feet.width < 103 * TS);
    }

    @Test
    public void theZeroHeightBoxAfterLeavingIsStillHeld() {
        // TileMapScene.leave() zeroes the player's collision height for ~2 s. A 0 px box overlaps nothing, but the place
        // is still underfoot (the gather measures the feet at their normal height) and still only lets it back out.
        Rectangle flat = new Rectangle(RIDGE_ICON.x + 11f, RIDGE_ICON.y - 3f, 10f, 0f);
        Array<EntranceFooting.Entry> held = underfoot(RIDGE_ICON, flat);
        AssertJUnit.assertTrue(EntranceFooting.blocks(RIDGE, new Rectangle(flat.x, flat.y + 1f, 10f, 0f), held));
        AssertJUnit.assertFalse(EntranceFooting.blocks(RIDGE, new Rectangle(flat.x, flat.y - 1f, 10f, 0f), held));
    }

    @Test
    public void theBarrierStaysShutUnderAnIcon() {
        EntranceFooting.Tiles walled = new EntranceFooting.Tiles() {
            @Override
            public int tileSize() {
                return TS;
            }

            @Override
            public boolean solid(int x, int y) {
                return true;
            }

            @Override
            public boolean barrier(int x, int y) {
                return true;
            }
        };
        AssertJUnit.assertTrue(EntranceFooting.blocks(walled, new Rectangle(5550f, 10630f, 10f, 6.4f), boxes(ICON)));
    }
}
