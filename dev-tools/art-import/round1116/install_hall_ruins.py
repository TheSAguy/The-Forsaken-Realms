"""Round 1116: the ruined town hall, eight ruins -> one plane atlas.

The eight ruins are the user's ChatGPT sheet ("Eight Pixel-Art Ruined Buildings.png", Art inbox folder
"TFR1 Rubble Overlay"), converted with the generator's pixelate/as_drawn.py at --width 32 (uniform grid) into
hall1_32.png .. hall8_32.png, 32 px wide and up to 32 px tall. Each one is placed bottom-centered in its own 32x32 cell
of a 128x64 page (four across, two down, in the sheet's order), so the ruin stands on the hall's own bottom edge.

    python install_hall_ruins.py <converted dir> <plane root>
    e.g. python install_hall_ruins.py C:/CLAUDE/PROJECTS/ART/notes/tfr1_rubble_overlay/convert/uniform \
             "C:/CLAUDE/PROJECTS/TFR1/repo/forge-gui/res/adventure/The Forsaken Realms"

Writes maps/tileset/hall_broken.png/.atlas (region HallBroken, index 0-7, Nearest), read by
TownRestoration.getHallRuinSprite().
"""
import os
import sys

from PIL import Image

CELL = 32
COUNT = 8


def main(src, plane):
    out_dir = os.path.join(plane, "maps", "tileset")
    if not os.path.isdir(out_dir):
        sys.exit("not a plane root (no maps/tileset): " + plane)
    page = Image.new("RGBA", (4 * CELL, 2 * CELL), (0, 0, 0, 0))
    lines = ["hall_broken.png", "size: %d,%d" % page.size, "format: RGBA8888", "filter: Nearest,Nearest",
             "repeat: none"]
    for i in range(COUNT):
        ruin = Image.open(os.path.join(src, "hall%d_32.png" % (i + 1))).convert("RGBA")
        if ruin.width > CELL or ruin.height > CELL:
            sys.exit("hall%d_32.png is %dx%d, larger than one %d px cell" % (i + 1, ruin.width, ruin.height, CELL))
        x, y = (i % 4) * CELL, (i // 4) * CELL
        page.alpha_composite(ruin, (x + (CELL - ruin.width) // 2, y + CELL - ruin.height))
        lines += ["HallBroken", "  xy: %d, %d" % (x, y), "  size: %d, %d" % (CELL, CELL), "  index: %d" % i]
    page.save(os.path.join(out_dir, "hall_broken.png"))
    with open(os.path.join(out_dir, "hall_broken.atlas"), "w", newline="\n") as f:
        f.write("\n".join(lines) + "\n")
    print("%d ruins -> maps/tileset/hall_broken.atlas (HallBroken)" % COUNT)


if __name__ == "__main__":
    if len(sys.argv) != 3:
        sys.exit(__doc__)
    main(sys.argv[1], sys.argv[2])
