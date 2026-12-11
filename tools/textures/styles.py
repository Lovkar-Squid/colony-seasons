"""The supporter looks of the decoration blocks (0.4.0, chunk S2): the styled textures, the styled block models and
every blockstate that has a look property (block/StyleProps.java: style, finish, shape).

PLACEHOLDER LOOKS. Every styled texture written here is an automatic recolour of the Classic texture the other
generators wrote a moment before (PLACEHOLDER below: hue turns for the palettes, colour ramps for Gold and Mantle, a
tint per star shape). They exist so every state of every block has a model and the looks can be told apart in game;
chunk S3 (the design pass) replaces the table and the recolours with drawn looks, keeping the file names. The star
shapes are the Classic drawing tinted, not shapes of their own (S3 draws them).

Run by make_all.py after walls, tree and floor (it reads their Classic textures and models from resources/assets and
writes the blockstates of the styled blocks again, now with every look in the key). Names: a styled file is the
Classic name with the look inserted before a trailing _lit or _glow (wreath_gold, ornament_leaves_1_mantle_lit,
lantern_string_0_palette_2_glow, tree_star_gold_shape_2_lit, large_star_upper_mantle_signal). Classic keeps its old
names, and the items keep the Classic models (an item always places Classic).

Stars: the finish and the shape make the drawing. Real looks are Classic or Gold with each of the four shapes, and
Mantle with the signal star. A state no look gives (the signal star without Mantle, Mantle without the signal star)
shows the nearest real drawing: that finish's classic star, or Mantle's signal star.

The festival needles (festival_needles) have one model for every finish: the game's spruce-leaf texture, tinted by the
client colour handler by finish (client/LeafColors.java), like the base of the ornament leaves.
"""
import colorsys
import copy
import json
import os

from PIL import Image

from common import CUTOUT_MIPPED, FACINGS, MODELS, STATES, TEX, block_model, cube, hexc, ref, save_tex, write_json
from tree import SPRUCE_LEAVES, tinted

STYLES = ("classic", "palette_1", "palette_2", "palette_3", "palette_4", "gold", "mantle")
FINISHES = ("classic", "gold", "mantle")
SHAPES = ("classic", "shape_1", "shape_2", "shape_3", "signal")
LITS = ("false", "true")

# ------------------------------------------------------------------ PLACEHOLDER (chunk S3 replaces this table)
# the palettes turn the hue of the accents (ribbons, berries, baubles, lanterns, bulbs); the needles stay green
PALETTE_TURN = {"palette_1": 28, "palette_2": 200, "palette_3": 275, "palette_4": 325}
# Gold: the accents on a gold ramp (by lightness); the needles stay green
GOLD_RAMP = ("#7a4a12", "#c98a1f", "#f2c94a", "#fff4c2")
# Mantle: dark needles, teal accents, darker cords and caps
MANTLE_NEEDLES = ("#121a18", "#1f2b28", "#2c3d38", "#3f5650")
MANTLE_ACCENT = ("#0f3b37", "#1d6f68", "#2fb3a6", "#7ff5e6")
MANTLE_DARKEN = 0.6
# the stars: a ramp per finish over the drawing's colours (darkest to lightest), then a tint per shape
STAR_RAMP = {"gold": ("#7a4f0c", "#c9901a", "#f5c531", "#ffe58a", "#ffffff"),
             "mantle": ("#0b2a27", "#145c55", "#23a497", "#5fe8d8", "#d9fff9")}
SHAPE_TINT = {"shape_1": ("turn", -20), "shape_2": ("turn", 22), "shape_3": ("silver", 0)}
# the gift pile and the crate: a ramp per finish over each texture's colours
GIFT_RAMP = {"gold": ("#5e3a0c", "#9a6a16", "#d4a02a", "#f2cf5a", "#fff4c2"),
             "mantle": ("#0e1614", "#18231f", "#22302b", "#1d6f68", "#2fb3a6", "#7ff5e6")}
CRATE_RAMP = {"gold": ("#4a2e10", "#8a5a1a", "#c98a1f", "#f2c94a"),
              "mantle": ("#0e1614", "#18231f", "#22302b", "#2c3d38")}
# lightness steps of a ramp of four (accents, and the needles, which are darker)
ACCENT_STEPS = (0.25, 0.42, 0.65)
NEEDLE_STEPS = (0.20, 0.32, 0.48)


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


# ------------------------------------------------------------------ colours
def rgba(p):
    return p if len(p) == 4 else (p[0], p[1], p[2], 255)


def lightness(p):
    return (0.299 * p[0] + 0.587 * p[1] + 0.114 * p[2]) / 255


def hsv(p):
    return colorsys.rgb_to_hsv(p[0] / 255, p[1] / 255, p[2] / 255)


def from_hsv(h, s, v, a):
    r, g, b = colorsys.hsv_to_rgb(h % 1.0, max(0.0, min(1.0, s)), max(0.0, min(1.0, v)))
    return (round(r * 255), round(g * 255), round(b * 255), a)


def step(p, steps):
    l = lightness(p)
    i = 0
    while i < len(steps) and l >= steps[i]:
        i += 1
    return i


def is_needle(p):
    h, s, v = hsv(p)
    return s > 0.15 and 70 / 360 <= h <= 170 / 360


def is_accent(p):
    h, s, v = hsv(p)
    return s > 0.22


def recolour_pixel(p, style, needles):
    """One opaque pixel of a wall decoration or a leaf overlay in a style (needles: green pixels are needles)."""
    if style == "classic":
        return p
    needle = needles and is_needle(p)
    if needle:
        if style == "mantle":
            return hexc(MANTLE_NEEDLES[step(p, NEEDLE_STEPS)])
        return p
    if is_accent(p):
        if style in PALETTE_TURN:
            h, s, v = hsv(p)
            return from_hsv(h + PALETTE_TURN[style] / 360, s, v, p[3])
        ramp = GOLD_RAMP if style == "gold" else MANTLE_ACCENT
        c = hexc(ramp[step(p, ACCENT_STEPS)])
        return (c[0], c[1], c[2], p[3])
    if style == "mantle":
        return (round(p[0] * MANTLE_DARKEN), round(p[1] * MANTLE_DARKEN), round(p[2] * MANTLE_DARKEN), p[3])
    return p


def recolour(img, style, needles):
    out = img.copy()
    for y in range(out.size[1]):
        for x in range(out.size[0]):
            p = rgba(out.getpixel((x, y)))
            if p[3]:
                out.putpixel((x, y), recolour_pixel(p, style, needles))
    return out


def rank_map(img, ramp):
    """Every colour of the texture onto a ramp, in order of lightness (darkest colour to the ramp's first)."""
    colours = sorted({rgba(img.getpixel((x, y)))[:3] for y in range(img.size[1]) for x in range(img.size[0])
                      if rgba(img.getpixel((x, y)))[3]}, key=lambda c: (lightness(c), c))
    n = len(colours)
    to = {c: hexc(ramp[min(len(ramp) - 1, i * len(ramp) // max(1, n))]) for i, c in enumerate(colours)}
    out = img.copy()
    for y in range(out.size[1]):
        for x in range(out.size[0]):
            p = rgba(out.getpixel((x, y)))
            if p[3]:
                c = to[p[:3]]
                out.putpixel((x, y), (c[0], c[1], c[2], p[3]))
    return out


def shape_tint(img, shape):
    if shape not in SHAPE_TINT:
        return img
    kind, turn = SHAPE_TINT[shape]
    out = img.copy()
    for y in range(out.size[1]):
        for x in range(out.size[0]):
            p = rgba(out.getpixel((x, y)))
            if p[3]:
                h, s, v = hsv(p)
                out.putpixel((x, y), from_hsv(h + turn / 360, s, v, p[3]) if kind == "turn" else from_hsv(h, s * 0.12, v * 1.05, p[3]))
    return out


# ------------------------------------------------------------------ files
def load_tex(name):
    with Image.open(os.path.join(TEX, name + ".png")) as im:
        return im.convert("RGBA")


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
def wall_block(name, texes, models, model_for, extra_for_style, needles):
    """A wall decoration: every texture and model in every style, and its blockstate over facing x style x extra.
    model_for(props) -> the Classic model name of a state; extra_for_style: the other property combinations."""
    for style in STYLES[1:]:
        for t in texes:
            save_tex(recolour(load_tex(t), style, needles), named(t, style))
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
    wall_block("wreath", ["wreath"], ["wreath"], lambda p: "wreath", [{}], True)
    wall_block("garland", ["garland"], ["garland"], lambda p: "garland", [{}], True)
    lantern_tex = [f"lantern_string_{v}{g}" for v in "012" for g in ("", "_glow")]
    wall_block("lantern_string", lantern_tex, [f"lantern_string_{v}{l}" for v in "012" for l in ("", "_lit")],
               lambda p: f"lantern_string_{p['variant']}" + ("_lit" if p["lit"] == "true" else ""),
               [{"variant": v, "lit": lit} for v in "012" for lit in LITS], False)
    wall_block("fairy_lights", ["fairy_lights"], ["fairy_lights", "fairy_lights_lit"],
               lambda p: "fairy_lights" + ("_lit" if p["lit"] == "true" else ""), [{"lit": lit} for lit in LITS], False)


def leaves():
    for style in STYLES[1:]:
        for t in [f"ornament_leaves_{i}{g}" for i in range(3) for g in ("", "_glow")] + ["tinsel_leaves", "tinsel_leaves_glow"]:
            save_tex(recolour(load_tex(t), style, False), named(t, style))
        for i in range(3):
            for lit in ("", "_lit"):
                styled_model(f"ornament_leaves_{i}{lit}", style, [f"ornament_leaves_{i}", f"ornament_leaves_{i}_glow"])
        for lit in ("", "_lit"):
            styled_model(f"tinsel_leaves{lit}", style, ["tinsel_leaves", "tinsel_leaves_glow"])
    # the random pick depends on the position only, so a block keeps its layout when it is lit or restyled
    write_json(STATES, "ornament_leaves", {"variants": {
        key({"lit": lit, "style": style}): [{"model": ref(named(f"ornament_leaves_{i}" + ("_lit" if lit == "true" else ""), suffix(style)))}
                                            for i in range(3)]
        for style in STYLES for lit in LITS}})
    write_json(STATES, "tinsel_leaves", {"variants": {
        key({"lit": lit, "style": style}): {"model": ref(named("tinsel_leaves" + ("_lit" if lit == "true" else ""), suffix(style)))}
        for style in STYLES for lit in LITS}})


def star_look(finish, shape):
    """The drawing a star state shows (see the module comment)."""
    if finish == "mantle":
        return "mantle", "signal"
    if shape == "signal":
        return finish, "classic"
    return finish, shape


STAR_LOOKS = [(f, s) for f in ("classic", "gold") for s in SHAPES[:4]] + [("mantle", "signal")]


def star_tex(img, finish, shape):
    out = img if finish == "classic" else rank_map(img, STAR_RAMP[finish])
    return out if finish == "mantle" else shape_tint(out, shape)


def stars():
    for finish, shape in STAR_LOOKS[1:]:
        sfx = suffix(finish, shape)
        save_tex(star_tex(load_tex("tree_star"), finish, shape), named("tree_star", sfx))
        save_tex(star_tex(load_tex("large_star"), finish, shape), named("large_star", sfx))
        for lit in ("", "_lit"):
            styled_model(f"tree_star{lit}", sfx, ["tree_star"])
            for half in ("lower", "upper"):
                styled_model(f"large_star_{half}{lit}", sfx, ["large_star"])
    tree, large = {}, {}
    for finish in FINISHES:
        for shape in SHAPES:
            sfx = suffix(*star_look(finish, shape))
            for lit in LITS:
                l = "_lit" if lit == "true" else ""
                tree[key({"finish": finish, "lit": lit, "shape": shape})] = {"model": ref(named(f"tree_star{l}", sfx))}
                for half in ("lower", "upper"):
                    large[key({"finish": finish, "half": half, "lit": lit, "shape": shape})] = {
                        "model": ref(named(f"large_star_{half}{l}", sfx))}
    write_json(STATES, "tree_star", {"variants": tree})
    write_json(STATES, "large_star", {"variants": large})


def floor():
    gifts = ["gift_red", "gift_green", "gift_blue"]
    crate = ["firework_crate_side", "firework_crate_top", "firework_tube"]
    for finish in FINISHES[1:]:
        for t in gifts:
            save_tex(rank_map(load_tex(t), GIFT_RAMP[finish]), named(t, finish))
        styled_model("gift_pile", finish, gifts)
        save_tex(rank_map(load_tex("firework_crate_side"), CRATE_RAMP[finish]), named("firework_crate_side", finish))
        save_tex(rank_map(load_tex("firework_crate_top"), CRATE_RAMP[finish]), named("firework_crate_top", finish))
        save_tex(rank_map(load_tex("firework_tube"), GIFT_RAMP[finish]), named("firework_tube", finish))
        styled_model("firework_crate", finish, crate)
    gift_variants = {}
    for finish in FINISHES:
        for props, rot in facing_keys([{"finish": finish}]):
            entry = {"model": ref(named("gift_pile", suffix(finish)))}
            if rot:
                entry["y"] = rot
            gift_variants[key(props)] = entry
    write_json(STATES, "gift_pile", {"variants": gift_variants})
    write_json(STATES, "firework_crate", {"variants": {
        key({"finish": finish}): {"model": ref(named("firework_crate", suffix(finish)))} for finish in FINISHES}})


def festival_needles():
    """One tinted spruce-leaf cube for every finish: the client colour handler gives each finish its colour."""
    block_model("festival_needles", {"leaves": SPRUCE_LEAVES, "particle": SPRUCE_LEAVES}, [tinted(cube("#leaves"))],
                CUTOUT_MIPPED, ao=True)
    write_json(STATES, "festival_needles", {"variants": {
        key({"finish": finish}): {"model": ref("festival_needles")} for finish in FINISHES}})


def generate():
    walls()
    leaves()
    stars()
    floor()
    festival_needles()
