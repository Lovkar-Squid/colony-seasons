"""The supporter looks of the decoration blocks (0.4.0, chunk S3): the styled textures, the styled block models and
every blockstate that has a look property (block/StyleProps.java: style, finish, shape).

SOURCE OF THE LOOKS: the design pass, the design folder's supporter/ directory (NOTES.md, make_supporter.py, textures,
models, renders), made on 11 Dec 2026. The palette table below is its hex palettes exactly (NOTES.md: Sea green, Ice blue,
Plum, Copper, Gold, Mantle = palette_1 .. palette_4, gold, mantle). Like the design, the wall decorations and the
ornament and tinsel overlays are the Classic textures (walls.py, tree.py) with every accent colour swapped, by its role,
for the style's colour (ROLE and remap() below); the gold and Mantle tinsel, the Mantle ornaments, the three tree-star
shapes and the signal star are the design's hand-drawn grids (star_shapes.py for the stars). A check against the
design's own PNGs was run when this was written: every texture taken from the design is pixel-identical to it.

Drawn here because the design folder does not have them (listed in docs/supporter-styles.md section 12):
  * gold_leaves: the gilded needles of the Gold tree (the owner's wish of 11 Dec: green needles with gold tips);
  * the Gold gift piles, firework crate (and its straw and rocket paper), which the design keeps as shipped;
  * the festival needles' blockstate and models (the design has the Mantle needle texture only).

Run by make_all.py after walls, tree and floor (it reads their Classic textures and models from resources/assets and
writes the blockstates of the styled blocks again, now with every look in the key). Names: a styled file is the
Classic name with the look inserted before a trailing _lit or _glow (wreath_gold, ornament_leaves_1_mantle_lit,
lantern_string_0_palette_2_glow, tree_star_shape_2_lit, large_star_upper_signal). Classic keeps its old names, and the
items keep the Classic models (an item always places Classic).

Stars: the shape makes the drawing (the Classic star is already in the gold palette of the design's stars, so a Gold
finish changes nothing on the star; Mantle shows the signal star). A state no look gives (the signal star without
Mantle) shows the Classic star.

The festival needles (festival_needles) have a model per finish: Gold's gilded needles (gold_leaves) and Mantle's dark
needles (mantle_leaves), both untinted textures; the Classic finish (never placed) is the tinted spruce-leaf cube.
Under Mantle the ornament and tinsel leaves use mantle_leaves for their base cube too.
"""
import copy
import json
import os

from PIL import Image

from common import (CUTOUT_MIPPED, FACINGS, MODELS, STATES, TEX, blank, block_model, cube, from_grid, hexc, ref, save_tex,
                    write_json)
from floor import crate_side_tex, crate_top_tex, gift, tube_tex
from star_shapes import (GOLD_PAL, SHAPE_1_LARGE, SHAPE_1_SMALL, SHAPE_2_LARGE, SHAPE_2_SMALL, SHAPE_3_LARGE,
                         SHAPE_3_SMALL, SIGNAL_LARGE, SIGNAL_PAL, SIGNAL_SMALL)
from tree import SPRUCE_LEAVES, star_blocks, tinted

STYLES = ("classic", "palette_1", "palette_2", "palette_3", "palette_4", "gold", "mantle")
FINISHES = ("classic", "gold", "mantle")
SHAPES = ("classic", "shape_1", "shape_2", "shape_3", "signal")
LITS = ("false", "true")

# ------------------------------------------------------------------ the palette table (from the design)
# ------------------------------------------------------------------ roles of the shipped colours
# role: (ramp, step). P = bow / red glass / red bauble (0 glint .. 6 deepest), B = wreath berries, S = gold
# (bauble, lantern glass, tinsel, tassel), T = orange lantern glass, L = light dots, F1..F4 = fairy bulbs
# (red, green, blue, yellow), G = evergreen of wreath and garland, and single colours FR (lantern caps),
# WI (lantern wire), SK (fairy socket), FW (fairy wire), CAP (bauble cap).
ROLE = {}
for h, i in (("#ffd9b0", 0), ("#ff9060", 1), ("#f07a5a", 1), ("#e2553f", 1), ("#d8402e", 2), ("#cc3a32", 2),
             ("#b3262c", 3), ("#9a2226", 3), ("#962428", 3), ("#7a1a20", 4), ("#7a1622", 4), ("#5a1420", 5),
             ("#3e0c14", 6)):
    ROLE[h] = ("P", i)
for h, i in (("#f26a52", 0), ("#c4302c", 1), ("#6a1420", 2)):
    ROLE[h] = ("B", i)
for h, i in (("#fff4c2", 0), ("#fff1a0", 0), ("#fff0a0", 0), ("#f2c94a", 1), ("#efbe46", 1), ("#e9b83a", 1),
             ("#c98a1f", 2), ("#b07e1e", 2), ("#a8701c", 2), ("#7a4a12", 3)):
    ROLE[h] = ("S", i)
for h, i in (("#ffc27a", 0), ("#ea7e2c", 1), ("#a4501a", 2)):
    ROLE[h] = ("T", i)
ROLE["#fff1a8"] = ("L", 0)
ROLE["#f0a43a"] = ("L", 1)
for k, trip in (("F1", ("#ffb0a0", "#e8443a", "#a82a28")), ("F2", ("#b8ffc8", "#3ec060", "#24843e")),
                ("F3", ("#b8dcff", "#3a86f0", "#2458a8")), ("F4", ("#fff6c0", "#f6cc3a", "#b88a1e"))):
    for i, h in enumerate(trip):
        ROLE[h] = (k, i)
for h, i in (("#6ea444", 0), ("#3a7a3a", 1), ("#22502f", 2), ("#173326", 3)):
    ROLE[h] = ("G", i)
for k, h in (("FR", "#3a2418"), ("WI", "#3a2a1e"), ("SK", "#26201c"), ("FW", "#55504a"), ("CAP", "#3b3a36")):
    ROLE[h] = (k, 0)


# ------------------------------------------------------------------ the palettes (hand-picked ramps)
SILVER = ["#f4f8f8", "#c8d4d4", "#8c9c9e", "#4e5a5e"]
RAMPS = {
    # Waker: Sea green, the Waker tier colour, with silver
    "palette_1": dict(
        P=["#d8fff0", "#6fe0b4", "#2fbf8c", "#1f9470", "#146a52", "#0c4a3a", "#06281f"],
        S=SILVER, T=["#eafff6", "#a8ecd4", "#5aa890"], L=["#effff7", "#8fdcbc"],
        F1=["#c8ffe6", "#2fbf8c", "#146a52"], F2=["#ffffff", "#dfeeea", "#9cb0ac"],
        F3=["#c8f4ff", "#3cb8d8", "#1e6e8c"], F4=["#eafff6", "#a8ecd4", "#5aa890"]),
    # Waker: Ice blue, frost white and silver
    "palette_2": dict(
        P=["#f4fcff", "#a6e0ff", "#5cb6ee", "#3a8ed0", "#2766a6", "#174276", "#0c2448"],
        S=SILVER, T=["#ffffff", "#dcecf6", "#98b4c8"], L=["#f6fbff", "#a8d4f0"],
        F1=["#e0f6ff", "#5cb6ee", "#2766a6"], F2=["#ffffff", "#e4eef4", "#a0b4c4"],
        F3=["#a8c8ff", "#3a64d8", "#1e3a8a"], F4=["#f4f8f8", "#c8d4d4", "#7c8c90"]),
    # Waker: Plum, with rose gold and lilac
    "palette_3": dict(
        P=["#ffe0f4", "#e08ccc", "#b84a9e", "#94327e", "#6c2260", "#481640", "#2a0c26"],
        S=["#ffe8dc", "#eeb4a0", "#c07c6a", "#74443a"], T=["#f0dcff", "#bc94e8", "#7452aa"],
        L=["#fff2f8", "#e8a8cc"],
        F1=["#ffc8ec", "#b84a9e", "#6c2260"], F2=["#ecd8ff", "#a47ee0", "#5a3e96"],
        F3=["#ffe0d0", "#e8a088", "#a0604e"], F4=["#ffffff", "#f0e4ee", "#b4a0b0"]),
    # Waker: Copper, with cream, amber and one verdigris bulb
    "palette_4": dict(
        P=["#ffe6cc", "#f4a66c", "#d2733c", "#b0582a", "#84401e", "#5a2a14", "#331608"],
        S=["#fff6e0", "#ecd6a4", "#b8a06a", "#6e5a34"], T=["#ffe2a0", "#f2ac38", "#a86c16"],
        L=["#fff4d8", "#f2b468"],
        F1=["#ffd8b8", "#d2733c", "#84401e"], F2=["#ffeab0", "#f2ac38", "#a86c16"],
        F3=["#fffaf0", "#ecd6a4", "#a8905a"], F4=["#c8f0e0", "#4cb496", "#24705e"]),
}
# Colossus gold: one set per piece (the bow is purple velvet, the Colossus colour; baubles are gold)
GOLD_LEAF = ["#f8dc6c", "#dca634", "#a8701c", "#6a4210"]
PURPLE = ["#f0dcff", "#b98ae8", "#8c56d0", "#6f3cae", "#52288a", "#361a60", "#1e0e38"]
YGOLD = ["#fff6c4", "#f7d055", "#f0bc40", "#e3a52a", "#b27418", "#6e4310", "#4a2a08"]   # yellow gold, P-shaped
WGOLD = ["#fffbe8", "#f2e6b4", "#cdb070", "#7e6630"]                                   # white gold, S-shaped
GOLD_GROUPS = {
    "wreath": dict(G=GOLD_LEAF, P=PURPLE, B=["#ffffff", "#e6e2ee", "#9a92aa"]),
    "garland": dict(G=GOLD_LEAF, P=PURPLE),
    "lantern": dict(P=["#fffbea", "#fffbea", "#ffe8a0", "#e0b448", "#e0b448", "#e0b448", "#e0b448"],
                    S=["#fff6c4", "#f7d055", "#c98a1f", "#7a4a12"], T=["#fff0dc", "#f0cc94", "#b89058"],
                    FR=["#d8a030"], WI=["#8a5a14"]),
    "fairy": dict(F1=["#fffdf0", "#ffeeb0", "#d0a850"], F2=["#fff6c4", "#f7d055", "#b27418"],
                  F3=["#fffdf0", "#ffeeb0", "#d0a850"], F4=["#fff6c4", "#f7d055", "#b27418"],
                  SK=["#6e4310"], FW=["#b27418"]),
    "ornament": dict(P=YGOLD, S=WGOLD, L=["#fffbe8", "#f0bc40"], CAP=["#b27418"]),
    "tinsel": dict(P=["#ffffff", "#fffdf4", "#e8dcc0", "#e8dcc0", "#a8946a", "#6e5a34", "#4a3a20"],
                   L=["#fffbe8", "#f0bc40"], CAP=["#b27418"]),
}
# Titan: Mantle (house style: near black, deep teal, glow green, terminal teal, light mint, badge mint)
INK = ["#2c7860", "#14463a", "#0a2a22", "#040e0c"]
MINT = ["#d4eece", "#b8ffd9", "#7ee2ba", "#3fd1a8", "#1f8a6c", "#0e4a3a", "#062a22"]
TITAN_GROUPS = {
    "wreath": dict(G=INK, P=MINT, B=["#d4eece", "#3fd1a8", "#0e4a3a"]),
    "garland": dict(G=INK, P=MINT),
    "lantern": dict(P=["#d4eece", "#d4eece", "#7ee2ba", "#1f8a6c", "#1f8a6c", "#1f8a6c", "#1f8a6c"],
                    S=["#b8ffd9", "#3fd1a8", "#14705a", "#0a3226"], T=["#e6fff2", "#56dcb4", "#0e5a48"],
                    FR=["#040e0c"], WI=["#0a2a22"]),
    "fairy": dict(F1=["#d4eece", "#7ee2ba", "#1f8a6c"], F2=["#b8ffd9", "#3fd1a8", "#0e5a48"],
                  F3=["#ffffff", "#d4eece", "#7ea89a"], F4=["#b8ffd9", "#56dcb4", "#14705a"],
                  SK=["#040e0c"], FW=["#0a2a22"]),
}

GROUPS = {
    "wreath": ["wreath"], "garland": ["garland"],
    "lantern": ["lantern_string_%d%s" % (i, g) for i in range(3) for g in ("", "_glow")],
    "fairy": ["fairy_lights"],
    "ornament": ["ornament_leaves_%d%s" % (i, g) for i in range(3) for g in ("", "_glow")],
    "tinsel": ["tinsel_leaves", "tinsel_leaves_glow"],
}



# ------------------------------------------------------------------ hand-drawn: Colossus gold
GOLD_TINSEL_PAL = {"a": "#6e4310", "f": "#fff6c4", "c": "#f0bc40", "d": "#c98a1f", "g": "#7a4a12",
                   "b": "#fffbe8", "e": "#f0bc40",
                   "w": "#ffffff", "i": "#fff6c4", "h": "#f7d055", "m": "#e3a52a", "j": "#b27418", "o": "#6e4310"}
GOLD_TINSEL = [
    "........a.......",
    "..bb...cdd..bb..",
    "..ee..cfddd.ee..",
    "......cdddg.....",
    "......dddgg.....",
    "hh.....ggg....hh",
    "whh..........hhw",
    "jwhh........hhwj",
    "ojihhh....hhhijo",
    ".ojjihhhwhhijjo.",
    "..oojjiiiijjoo..",
    "i...oojjjjoo...i",
    ".h............h.",
    "..i..........i..",
    "...h.i....i.h...",
    "................",
]
# gilded needle tips: a bright pixel over a darker one, hand-placed per ornament texture (empty spots only)
GILD = {
    0: [(8, 2), (14, 5), (1, 10), (7, 12), (12, 15), (5, 15)],
    1: [(5, 2), (0, 6), (14, 8), (6, 11), (11, 14), (3, 15)],
    2: [(5, 1), (9, 2), (2, 7), (13, 7), (5, 14), (12, 10)],
}

# ------------------------------------------------------------------ hand-drawn: Titan (Mantle)
MANTLE_PAL = {"k": "#040e0c", "c": "#0a2a22", "r": "#3fd1a8", "R": "#7ee2ba", "w": "#d4eece",
              "m": "#b8ffd9", "n": "#3fd1a8", "e": "#d4eece", "E": "#7ee2ba",
              "h": "#3fd1a8", "i": "#b8ffd9", "j": "#0e5a48"}
TITAN_ORN = {
    0: [
        "................",
        "...cc...........",
        "..RRrr.....mm...",
        ".Rkkkkr....nn...",
        ".Rkwwkr.........",
        ".rkwwkr.........",
        ".rkkkkr.........",
        "..rrrr..........",
        "...........c....",
        "..........RRr...",
        "...mm....Rkwkr..",
        "...nn....rkkkr..",
        "..........rrr...",
        "................",
        "..............mm",
        "..............nn",
    ],
    1: [
        "................",
        "..........cc....",
        "..mm.....RRrr...",
        "..nn....Rkkkkr..",
        "........Rkwwkr..",
        "........rkwwkr..",
        "........rkkkkr..",
        ".........rrrr...",
        "....c...........",
        "...RRr..........",
        "..Rkkkr.........",
        "..Rkwkr......mm.",
        "..rkkkr......nn.",
        "...rrr..mm......",
        "........nn......",
        "................",
    ],
    2: [
        "................",
        ".mm.............",
        ".nn.........mm..",
        "............nn..",
        "................",
        "................",
        "....kkkkkkkk....",
        "....keekkeek....",
        "....kEEkkEEk....",
        "....kkkkkkkk....",
        "................",
        "..mm.........mm.",
        "..nn.........nn.",
        ".........mm.....",
        ".........nn.....",
        "................",
    ],
}
TITAN_TINSEL = [
    "........c.......",
    "..mm..RRrr..mm..",
    "..nn.Rkkkkr.nn..",
    ".....Rkwwkr.....",
    ".....rkwwkr.....",
    "hh....rrrr....hh",
    "ihh..........hhi",
    "jihh........hhij",
    ".jihhh....hhhij.",
    "..jjihhhhhhijj..",
    "....jjiiiijj....",
    "......jjjj......",
    "................",
    "................",
    "................",
    "................",
]



# ------------------------------------------------------------------ the needles (festival_needles)
# The 16 x 16 layout of the game's spruce-leaf texture (its alpha and its six grey levels, a lightest to f darkest),
# the layout the design's Mantle needles use. Mantle's six tones are the design's; Gold's four greens are hand-picked
# close to what the game's spruce-leaf tint (#619961) gives on the six greys, so a gilded needle cube sits next to the
# tinted spruce leaves of the ornament blocks without a visible seam, but none of them is a tinted or raw spruce-leaf
# pixel (owner, 20 Nov: no copied Mojang pixels; tools/check_models.py checks it). Four greens and the two gold tones
# are the pipeline's 4-6 colours. The gilded tips are drawn here (the design left the plain needles green): a bright
# pixel over a darker one, the way the design gilds the ornament blocks, at sixteen hand-placed spots.
NEEDLE_GRID = [
    "c.cec.ab.c.b..ca",
    "db.c.bb.fcf.bada",
    "b.fcf.b.caccec.a",
    "..cac..adadac.b.",
    ".adadaceca.fcf.b",
    "...a.b.c.b.cac..",
    ".f..b.fcf.adada.",
    "cec...cac...a...",
    ".c.b.adada.f...b",
    "fcf.b..a..cec.b.",
    "cac...f..b.c.b..",
    "dada.cecb.fcf.ba",
    ".a..b.c.b.cac..f",
    "c..b.fcf.adadace",
    ".b...cac.f.a.b.c",
    "f.bfadadcec.b.fc",
]
MANTLE_NEEDLE_PAL = {"a": "#18493c", "b": "#154236", "c": "#10362c", "d": "#0a241e", "e": "#081f1a", "f": "#04120f"}
GOLD_NEEDLE_PAL = {"a": "#3c5d3a", "b": "#3c5d3a", "c": "#335136", "d": "#223521", "e": "#223521", "f": "#1a2a1b"}
# Sixteen tips, one in each 4 x 4 block of the texture but the bottom-left one, which has no needle two pixels tall; its
# tip sits just above it, at (1, 11) beside (2, 10) (the owner, 12 Dec: "a little more gold" than the eight tips of the
# first look): 32 of the 160 needle pixels, the 20 percent ceiling of tools/check_models.py, the rest green.
GILD_TIPS = ((3, 1), (11, 2), (12, 6), (7, 6), (2, 10), (11, 10), (6, 13), (15, 14),
             (6, 1), (13, 1), (1, 6), (9, 4), (6, 10), (15, 11), (9, 13), (1, 11))   # tip pixel; the pixel below is the shade
TIP, TIP_SHADE = "#f7d055", "#b27418"


def mantle_leaves():
    return from_grid(NEEDLE_GRID, MANTLE_NEEDLE_PAL)


def gold_leaves():
    img = from_grid(NEEDLE_GRID, GOLD_NEEDLE_PAL)
    for x, y in GILD_TIPS:
        assert img.getpixel((x, y))[3] and img.getpixel((x, y + 1))[3], (x, y)
        img.putpixel((x, y), hexc(TIP))
        img.putpixel((x, y + 1), hexc(TIP_SHADE))
    return img


# ------------------------------------------------------------------ gifts and crate (Gold; drawn here)
# The design keeps the gift pile and the firework crate as shipped; the brief asks for gilded ones. The same drawings
# (floor.py gift(), crate_side_tex() ...) in gold: yellow gold, white gold and the purple velvet of the Gold bow.
GOLD_GIFTS = {
    "gift_red": (("#6e4310", "#e3a52a", "#f7d055"), ("#7e6630", "#f2e6b4", "#fffbe8")),      # yellow gold, white gold ribbon
    "gift_green": (("#7e6630", "#cdb070", "#f2e6b4"), ("#6e4310", "#e3a52a", "#fff6c4")),    # white gold, yellow gold ribbon
    "gift_blue": (("#4a2a08", "#b27418", "#e3a52a"), ("#52288a", "#b98ae8", "#f0dcff")),     # bronze, purple velvet ribbon
}
GOLD_WOOD = {"F": "#4a2a08", "p": "#b27418", "P": "#e3a52a", "s": "#6e4310",
             "Y": "#fff6c4", "y": "#f7d055", "R": "#8c56d0", "r": "#52288a"}
GOLD_STRAW = {"F": "#4a2a08", "a": "#f0bc40", "b": "#f7d055", "c": "#e3a52a"}
GOLD_TUBES = (("#fffbe8", "#cdb070", "#8c56d0", "#4a2a08"), ("#f7d055", "#e3a52a", "#fffbe8", "#6e4310"),
              ("#f2e6b4", "#cdb070", "#b98ae8", "#4a2a08"), ("#e3a52a", "#b27418", "#fff6c4", "#4a2a08"))
# Mantle keeps the Classic gift pile and crate (the design: "Gifts, the firework crate ... stay as shipped").

# ------------------------------------------------------------------ names
def suffix(*parts):
    """The look's part of a file name: its parts that are not classic ('' for all classic)."""
    return "_".join(p for p in parts if p != "classic")


def named(base, sfx):
    """A Classic file name with a look inserted before a trailing _lit or _glow."""
    if not sfx:
        return base
    for tail in ("_lit", "_glow"):
        if base.endswith(tail):
            return f"{base[:-len(tail)]}_{sfx}{tail}"
    return f"{base}_{sfx}"


def key(props):
    return ",".join(f"{k}={props[k]}" for k in sorted(props))


# ------------------------------------------------------------------ the design's recolour
def hexs(c):
    return "#%02x%02x%02x" % c[:3]


def ramps_for(style, group):
    """The ramps of a style for a group of pieces (see the tables above); {} where the style leaves the group as is."""
    if style in RAMPS:
        r = dict(RAMPS[style])
        r.setdefault("B", [r["P"][1], r["P"][2], r["P"][5]])     # wreath berries follow the bow
        return r
    if style == "gold":
        return GOLD_GROUPS.get(group, {})
    if style == "mantle":
        return TITAN_GROUPS.get(group, {})
    return {}


def remap(img, ramps):
    """Swaps every Classic accent colour for the style's colour of the same role; every other colour stays."""
    out = img.copy()
    px = out.load()
    for y in range(out.height):
        for x in range(out.width):
            c = px[x, y]
            if c[3] == 0:
                continue
            role = ROLE.get(hexs(c))
            if role and role[0] in ramps:
                ramp = ramps[role[0]]
                px[x, y] = hexc(ramp[min(role[1], len(ramp) - 1)])[:3] + (c[3],)
    return out


def gild(img, which):
    """Gilded needle tips on an ornament texture: only where the texture is empty (the needles below show through)."""
    for x, y in GILD[which]:
        if img.getpixel((x, y))[3] == 0:
            img.putpixel((x, y), hexc(TIP))
            if y + 1 < 16 and img.getpixel((x, y + 1))[3] == 0:
                img.putpixel((x, y + 1), hexc(TIP_SHADE))
    return img


def glow_of(img, skip=(), rows=16):
    """The shining part of an overlay texture: its first `rows` rows without the colours in `skip` (the caps)."""
    g = blank()
    for y in range(rows):
        for x in range(16):
            p = img.getpixel((x, y))
            if p[3] and hexs(p) not in skip:
                g.putpixel((x, y), p)
    return g


def load_tex(name):
    with Image.open(os.path.join(TEX, name + ".png")) as im:
        return im.convert("RGBA")


_TEXTURES = {}


def textures_of(style):
    """{Classic texture name: the style's image} of every wall decoration and leaf overlay the style changes."""
    if style in _TEXTURES:
        return _TEXTURES[style]
    out = {}
    for group, names in GROUPS.items():
        if (style == "mantle" and group in ("ornament", "tinsel")) or (style == "gold" and group == "tinsel"):
            continue                                         # hand-drawn below
        for n in names:
            out[n] = remap(load_tex(n), ramps_for(style, group))
    if style == "gold":
        for i in range(3):
            out[f"ornament_leaves_{i}"] = gild(out[f"ornament_leaves_{i}"], i)
        t = from_grid(GOLD_TINSEL, GOLD_TINSEL_PAL)
        out["tinsel_leaves"] = t
        g = blank()                                          # glow: the bauble and the two light dots, as shipped
        for y in range(5):
            for x in range(16):
                p = t.getpixel((x, y))
                if p[3] and (x, y) != (8, 0):
                    g.putpixel((x, y), p)
        out["tinsel_leaves_glow"] = g
    if style == "mantle":
        for i in range(3):
            o = from_grid(TITAN_ORN[i], MANTLE_PAL)
            out[f"ornament_leaves_{i}"] = o
            out[f"ornament_leaves_{i}_glow"] = glow_of(o, skip=("#0a2a22",))   # caps do not glow
        t = from_grid(TITAN_TINSEL, MANTLE_PAL)
        out["tinsel_leaves"] = t
        out["tinsel_leaves_glow"] = glow_of(t, skip=("#0a2a22",), rows=5)
    _TEXTURES[style] = out
    return out


# ------------------------------------------------------------------ files
def load_model(name):
    with open(os.path.join(MODELS, name + ".json"), encoding="utf-8") as f:
        return json.load(f)


def styled_model(base, sfx, textures):
    """The Classic model `base` again as named(base, sfx), its textures of `textures` swapped for their styled ones."""
    model = copy.deepcopy(load_model(base))
    for slot, value in list(model.get("textures", {}).items()):
        for t in textures:
            if value == ref(t):
                model["textures"][slot] = ref(named(t, sfx))
    name = named(base, sfx)
    write_json(MODELS, name, model)
    return name


def own_leaves(model_name, tex):
    """A leaf model whose base cube shows our own needle texture instead of the tinted spruce leaves: untinted."""
    model = load_model(model_name)
    model["textures"]["leaves"] = ref(tex)
    model["textures"]["particle"] = ref(tex)
    for el in model["elements"]:
        for face in el["faces"].values():
            face.pop("tintindex", None)
    write_json(MODELS, model_name, model)


def facing_keys(extra):
    """Variant keys over the four facings and the given property combinations (classic combinations first, so a
    renderer that names no look picks Classic)."""
    out = []
    for combo in extra:
        for f, rot in FACINGS:
            props = dict(combo, facing=f)
            out.append((props, rot))
    return out


# ------------------------------------------------------------------ the blocks
def wall_block(name, texes, models, model_for, extra_for_style):
    """A wall decoration: every texture and model in every style, and its blockstate over facing x style x extra.
    model_for(props) -> the Classic model name of a state; extra_for_style: the other property combinations."""
    for style in STYLES[1:]:
        for t in texes:
            save_tex(textures_of(style)[t], named(t, style))
        for m in models:
            styled_model(m, style, texes)
    variants = {}
    for style in STYLES:
        for props, rot in facing_keys([dict(c, style=style) for c in extra_for_style]):
            entry = {"model": ref(named(model_for(props), suffix(style)))}
            if rot:
                entry["y"] = rot
            variants[key(props)] = entry
    write_json(STATES, name, {"variants": variants})


def walls():
    wall_block("wreath", ["wreath"], ["wreath"], lambda p: "wreath", [{}])
    wall_block("garland", ["garland"], ["garland"], lambda p: "garland", [{}])
    lantern_tex = [f"lantern_string_{v}{g}" for v in "012" for g in ("", "_glow")]
    wall_block("lantern_string", lantern_tex, [f"lantern_string_{v}{l}" for v in "012" for l in ("", "_lit")],
               lambda p: f"lantern_string_{p['variant']}" + ("_lit" if p["lit"] == "true" else ""),
               [{"variant": v, "lit": lit} for v in "012" for lit in LITS])
    wall_block("fairy_lights", ["fairy_lights"], ["fairy_lights", "fairy_lights_lit"],
               lambda p: "fairy_lights" + ("_lit" if p["lit"] == "true" else ""), [{"lit": lit} for lit in LITS])


def leaves():
    """The ornament and tinsel leaves in every style. Under Mantle their base cube is Mantle's own needle texture
    (untinted); in every other style it stays the tinted spruce leaf."""
    save_tex(mantle_leaves(), "mantle_leaves")
    for style in STYLES[1:]:
        for t in [f"ornament_leaves_{i}{g}" for i in range(3) for g in ("", "_glow")] + ["tinsel_leaves", "tinsel_leaves_glow"]:
            save_tex(textures_of(style)[t], named(t, style))
        for i in range(3):
            for lit in ("", "_lit"):
                name = styled_model(f"ornament_leaves_{i}{lit}", style, [f"ornament_leaves_{i}", f"ornament_leaves_{i}_glow"])
                if style == "mantle":
                    own_leaves(name, "mantle_leaves")
        for lit in ("", "_lit"):
            name = styled_model(f"tinsel_leaves{lit}", style, ["tinsel_leaves", "tinsel_leaves_glow"])
            if style == "mantle":
                own_leaves(name, "mantle_leaves")
    # the random pick depends on the position only, so a block keeps its layout when it is lit or restyled
    write_json(STATES, "ornament_leaves", {"variants": {
        key({"lit": lit, "style": style}): [{"model": ref(named(f"ornament_leaves_{i}" + ("_lit" if lit == "true" else ""), suffix(style)))}
                                            for i in range(3)]
        for style in STYLES for lit in LITS}})
    write_json(STATES, "tinsel_leaves", {"variants": {
        key({"lit": lit, "style": style}): {"model": ref(named("tinsel_leaves" + ("_lit" if lit == "true" else ""), suffix(style)))}
        for style in STYLES for lit in LITS}})


# ------------------------------------------------------------------ the stars
STAR_DRAWINGS = {"shape_1": (SHAPE_1_SMALL, SHAPE_1_LARGE, GOLD_PAL), "shape_2": (SHAPE_2_SMALL, SHAPE_2_LARGE, GOLD_PAL),
                 "shape_3": (SHAPE_3_SMALL, SHAPE_3_LARGE, GOLD_PAL), "signal": (SIGNAL_SMALL, SIGNAL_LARGE, SIGNAL_PAL)}


def star_drawing(finish, shape):
    """The drawing a star state shows. The Classic star is already in the gold palette of the design's Gold stars, so
    the finish does not change the drawing, only Mantle does (the signal star); the three shapes are gold in every
    finish but Mantle. The signal star outside Mantle (no look gives it) shows the Classic star."""
    if finish == "mantle":
        return "signal"
    return "classic" if shape == "signal" else shape


def stars():
    for shape, (small, large, pal) in STAR_DRAWINGS.items():
        sfx = "_" + shape
        save_tex(from_grid(small, pal), "tree_star" + sfx)
        save_tex(from_grid(large, pal, size=32), "large_star" + sfx)
        star_blocks(sfx, from_grid(small, pal), from_grid(large, pal, size=32))
    tree, large = {}, {}
    for finish in FINISHES:
        for shape in SHAPES:
            look = star_drawing(finish, shape)
            sfx = "" if look == "classic" else "_" + look
            for lit in LITS:
                l = "_lit" if lit == "true" else ""
                tree[key({"finish": finish, "lit": lit, "shape": shape})] = {"model": ref(f"tree_star{sfx}{l}")}
                for half in ("lower", "upper"):
                    large[key({"finish": finish, "half": half, "lit": lit, "shape": shape})] = {
                        "model": ref(f"large_star_{half}{sfx}{l}")}
    write_json(STATES, "tree_star", {"variants": tree})
    write_json(STATES, "large_star", {"variants": large})


# ------------------------------------------------------------------ gifts, crate, needles
def floor():
    gifts = ["gift_red", "gift_green", "gift_blue"]
    for t in gifts:
        paper, ribbon = GOLD_GIFTS[t]
        save_tex(gift(paper, ribbon), named(t, "gold"))
    styled_model("gift_pile", "gold", gifts)
    save_tex(crate_side_tex(GOLD_WOOD), "firework_crate_side_gold")
    save_tex(crate_top_tex(GOLD_STRAW), "firework_crate_top_gold")
    save_tex(tube_tex(GOLD_TUBES), "firework_tube_gold")
    styled_model("firework_crate", "gold", ["firework_crate_side", "firework_crate_top", "firework_tube"])
    # Mantle shows the Classic pile and crate
    gift_variants = {}
    for finish in FINISHES:
        for props, rot in facing_keys([{"finish": finish}]):
            entry = {"model": ref(named("gift_pile", suffix("gold" if finish == "gold" else "classic")))}
            if rot:
                entry["y"] = rot
            gift_variants[key(props)] = entry
    write_json(STATES, "gift_pile", {"variants": gift_variants})
    write_json(STATES, "firework_crate", {"variants": {
        key({"finish": finish}): {"model": ref(named("firework_crate", suffix("gold" if finish == "gold" else "classic")))}
        for finish in FINISHES}})


def festival_needles():
    """The tree's needles: Classic is the tinted spruce-leaf cube (never placed: a Classic finish is the game's own
    spruce leaves), Gold the gilded needle texture, Mantle the dark one; both own textures are untinted."""
    block_model("festival_needles", {"leaves": SPRUCE_LEAVES, "particle": SPRUCE_LEAVES}, [tinted(cube("#leaves"))],
                CUTOUT_MIPPED, ao=True)
    save_tex(gold_leaves(), "gold_leaves")
    for finish, tex in (("gold", "gold_leaves"), ("mantle", "mantle_leaves")):
        block_model(f"festival_needles_{finish}", {"leaves": ref(tex), "particle": ref(tex)}, [cube("#leaves")],
                    CUTOUT_MIPPED, ao=True)
    write_json(STATES, "festival_needles", {"variants": {
        key({"finish": finish}): {"model": ref("festival_needles" + ("" if finish == "classic" else "_" + finish))}
        for finish in FINISHES}})


def generate():
    walls()
    leaves()
    stars()
    floor()
    festival_needles()
