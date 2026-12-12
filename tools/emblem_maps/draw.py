"""The tier emblems' point maps, drawn dense (0.4.0, the owner's answer of 12 Dec 2026: "denser").

The design pass's maps (emblem_colossus.png and emblem_crown.png in the main checkout's design/supporter folder) lit
every other cell, so at night the marks read as loose dots. These grids keep the same shapes and sizes (Colossus 17 x 22
cells, Titan 21 x 17, half a block a cell) and close the lines: every outline is continuous, the crown's band is solid
with white jewels, and the head gets brows and a nose. One letter is one spark; the colours are the design's.

  python tools/emblem_maps/draw.py           (needs Pillow; writes the two PNGs next to this file)
  python tools/emblems.py --write            (turns them into the rows of festival/Emblems.java)
"""
import pathlib

HERE = pathlib.Path(__file__).resolve().parent

PURPLE = (0xA4, 0x6C, 0xF0)
WHITE = (0xFF, 0xFF, 0xFF)
GOLD = (0xF7, 0xD0, 0x55)

COLOSSUS = (
    "......ppppp......",
    "....pp..p..pp....",
    "...p....p....p...",
    "..p.....p.....p..",
    ".p......p......p.",
    "ppppppppppppppppp",
    "p...............p",
    "p...............p",
    "p...............p",
    "p.pppp.....pppp.p",
    "p...............p",
    "p..www.....www..p",
    "p.......p.......p",
    "p.......p.......p",
    "p......ppp......p",
    "p...............p",
    ".p.............p.",
    ".p....ppppp....p.",
    "..p...........p..",
    "...p.........p...",
    "....pp.....pp....",
    "......ppppp......",
)

CROWN = (
    "w.........w.........w",
    "..........g..........",
    "g.........g.........g",
    "gg.......g.g.......gg",
    "g.g.....g...g.....g.g",
    "g..g...g.....g...g..g",
    "g...g.g.......g.g...g",
    "g....g.........g....g",
    "g...................g",
    "g...................g",
    "g...................g",
    "g...................g",
    "ggggggggggggggggggggg",
    "ggggggggggwgggggggggg",
    "ggggwggggwwwggggwgggg",
    "ggggggggggwgggggggggg",
    "ggggggggggggggggggggg",
)

COLOURS = {"p": PURPLE, "w": WHITE, "g": GOLD}


def write(grid, name):
    from PIL import Image
    width = len(grid[0])
    assert all(len(row) == width for row in grid), name
    image = Image.new("RGBA", (width, len(grid)), (0, 0, 0, 0))
    for y, row in enumerate(grid):
        for x, c in enumerate(row):
            if c != ".":
                image.putpixel((x, y), COLOURS[c] + (255,))
    out = HERE / name
    image.save(out)
    lit = sum(c != "." for row in grid for c in row)
    print(f"{out.name}: {width} x {len(grid)} cells, {lit} points")


if __name__ == "__main__":
    write(COLOSSUS, "emblem_colossus.png")
    write(CROWN, "emblem_crown.png")
