"""Renders of the supporter looks (chunk S3, 0.4.0) with the design's renderer (design/tools: mcmodel.py + render_scene.py,
Blender headless) reading the mod's own resources/assets, to put beside the design pass's pictures.

Run:  bash tools/render_decor.sh supporter [group ...]      (Blender 5.1; BLENDER overrides its path)
Groups (default all but pieces, plaque and face): styles, stars, night, needles, pieces, plaque (S4: the plaque by the small spruce,
        and its board), face (the board alone, no Blender)
Writes docs/renders/supporter/ (RENDER_DATE overrides the date of the file names):
  <date>-s3-tree-<look>.png, <date>-s3-wall-<look>.png     the level-5 tree and the 7-wide wall in each of the seven looks
  <date>-s3-sheet-looks.png                                one row per look: tree, a 1:1 piece of it, the wall
  <date>-s3-star-<large|small>-<shape>.png, <date>-s3-sheet-stars.png    every star shape, large and small
  <date>-s3-tree-<mantle|gold>-night.png                   the Mantle and the Gold tree with their lights on
  <date>-s3-gold-needles.png                               the design's Gold row beside the mod's Gold row (gilded needles)
  <date>-s3-pieces-<classic|gold|mantle>.png               the close-up scene of render_decor.py (wall pieces, tree pieces, gift pile,
                                                           firework crate, a few spruce leaves) in that look

The scenes and cameras are the design pass's (design/supporter/render_supporter.py): the shipped level-5 tree (grand_tree
blueprint) on the snowy plaza patch and the colony wall with the wreath over the door, the garland beside it, the lantern
string and the fairy lights. The states get their look the way Styles.apply gives it (tools/render_styles.py: style on
the wall pieces and the ornament and tinsel leaves; finish on the stars, gifts and crate; shape on the stars; Mantle's
and Gold's spruce leaves become festival needles).
"""
import datetime
import importlib.util
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import render_decor  # noqa: E402  (sets up the paths of the design's renderer)
import driver  # noqa: E402
import mcmodel  # noqa: E402
import render_styles  # noqa: E402
from common import Structure, ground_patch, h01  # noqa: E402

from PIL import Image, ImageDraw  # noqa: E402

# the repo's own tools/voxel.py (the design's tools folder has an older copy of the module under the same name)
_spec = importlib.util.spec_from_file_location("repo_voxel", os.path.join(HERE, "voxel.py"))
voxel = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(voxel)

OUT = os.path.join(ROOT, "docs", "renders", "supporter")
DATE = os.environ.get("RENDER_DATE", datetime.date.today().isoformat())
DESIGN_SUPPORTER = os.environ.get("CS_DESIGN_SUPPORTER", "D:/Claude/colony-seasons/design/supporter")
NS = render_decor.NS
PIECES = os.path.join(ROOT, "resources", "blueprints", "colony_seasons", "colony_seasons", "pieces")
SKY_MANTLE = [0.018, 0.052, 0.046]

# (file tag, label, style, star): the seven looks; the stars are the design's defaults (Gold: North star)
LOOKS = [("classic", "Classic (everyone)", "classic", "classic"),
         ("palette-1", "Waker: Sea green", "palette_1", "classic"),
         ("palette-2", "Waker: Ice blue", "palette_2", "classic"),
         ("palette-3", "Waker: Plum", "palette_3", "classic"),
         ("palette-4", "Waker: Copper", "palette_4", "classic"),
         ("gold", "Colossus: Gold", "gold", "shape_1"),
         ("mantle", "Titan: Mantle", "mantle", "signal")]

CAM_TREE = dict(yaw=35, pitch=26, ortho=25.5, target=[0, 6.9, 0.4], res=[1300, 1400])
CAM_WALL = dict(yaw=26, pitch=11, ortho=9.6, target=[2.85, 1.9, 0.5], res=[1300, 1000])
CAM_LARGE_STAR = dict(yaw=18, pitch=8, ortho=4.6, target=[0, 17.9, 0], res=[700, 700])
CAM_SMALL_STAR = dict(yaw=18, pitch=8, ortho=3.4, target=[0, 12.9, 0], res=[700, 700])
TREE_CROP = (60, 110, 1240, 1400)       # the design sheet's crops of the tree render
DETAIL_CROP = (470, 360, 800, 760)
PLASTER = "minecraft:mushroom_stem[north=true,south=true,east=true,west=true,up=true,down=true]"


def piece(name):
    st, _ = voxel.load_blueprint(os.path.join(PIECES, name + ".blueprint"))
    st = st.rotated_180()
    ax, ay, az = st.anchor
    return [((x - ax, y - ay + 1, z - az), b) for (x, y, z), b in st.blocks.items() if not b.startswith("structurize:")]


def look_state(state, lit, style, star):
    L = "true" if lit else "false"
    state = state.replace("lit=false", f"lit={L}").replace("lit=true", f"lit={L}")
    out = render_styles.styled(state, style, star)
    return out


def tree_scene(style, star, lit=False, name="grand_tree"):
    s = Structure("tree")
    ground_patch(s, r=8, plaza=6.6)
    blocks = dict(s.blocks)
    for p, b in piece(name):
        blocks[p] = look_state(b, lit, style, star)
    blocks[(0, 1, 0)] = "minecraft:spruce_log[axis=y]"          # the `tree` cell: the trunk's foot
    return blocks


def wall_scene(style, star, lit=False):
    """The design's colony wall (design/src/walls.py) made 7 wide: door in the middle, wreath above it, the garland
    beside the wreath, the lantern string (left) and the fairy lights (right) under the eave."""
    s = Structure("wall")
    for x in range(-1, 8):
        for z in range(-1, 4):
            s.set(x, -2, z, "minecraft:dirt")
            s.set(x, -1, z, "minecraft:grass_block")
            if z >= 1:
                s.set(x, 0, z, "minecraft:snow[layers=%d]" % (2 if h01(x, 0, z, 3) < 0.3 else 1))
    for x in range(0, 7):
        k = h01(x, 0, 0, 2)
        s.set(x, 0, 0, "minecraft:stone_bricks" if k < 0.6 else "minecraft:cobblestone")
        s.set(x, 3, 0, "minecraft:stripped_spruce_log[axis=x]")
        for y in (1, 2):
            s.set(x, y, 0, PLASTER)
    for x in (0, 6):
        for y in (0, 1, 2):
            s.set(x, y, 0, "minecraft:spruce_log[axis=y]")
    s.set(3, 0, 0, "minecraft:oak_door[facing=north,half=lower,hinge=left,open=false]")
    s.set(3, 1, 0, "minecraft:oak_door[facing=north,half=upper,hinge=left,open=false]")
    s.set(3, 0, 1, None)
    s.set(3, -1, 1, "minecraft:dirt_path")
    s.set(3, -1, 2, "minecraft:dirt_path")
    s.set(3, 0, 2, None)
    for x in range(-1, 8):
        s.set(x, 4, 1, "minecraft:dark_oak_stairs[facing=north,half=bottom]")
        s.set(x, 4, 0, "minecraft:dark_oak_planks")
        s.set(x, 5, 0, "minecraft:dark_oak_stairs[facing=north,half=bottom]")
    blocks = dict(s.blocks)
    L = "true" if lit else "false"
    deco = {(3, 2, 1): f"{NS}:wreath[facing=south]"}
    for x in (0, 1, 2, 4, 5, 6):
        deco[(x, 2, 1)] = f"{NS}:garland[facing=south]"
    for x in (0, 1, 2):
        deco[(x, 3, 1)] = f"{NS}:lantern_string[facing=south,lit={L},variant={x % 3}]"
    for x in (4, 5, 6):
        deco[(x, 3, 1)] = f"{NS}:fairy_lights[facing=south,lit={L}]"
    for p, b in deco.items():
        blocks[p] = look_state(b, lit, style, star)
    return blocks


def job(name, blocks, cam, night=False, bg=None):
    return dict(blocks=blocks, out=os.path.join(OUT, f"{DATE}-s3-{name}.png"),
                bg=bg or (render_decor.SKY_NIGHT if night else render_decor.SKY_DAY), samples=32 if night else 24,
                night=render_decor.emission if night else None, **cam)


def render(jobs):
    """driver.render_jobs; the leaf tints stay at the defaults (every Mantle and Gold needle is its own texture)."""
    os.makedirs(OUT, exist_ok=True)
    driver.render_jobs(jobs)
    for j in jobs:
        if os.path.exists(j["out"]):
            render_decor.shrink(j["out"], limit=900 * 1024)


def rimg(name):
    return Image.open(os.path.join(OUT, f"{DATE}-s3-{name}.png")).convert("RGB")


INK = (34, 34, 34)
PAPER = (236, 236, 232)


def sheet_looks():
    row_h, gap, label_w = 470, 14, 360
    trees = [rimg(f"tree-{tag}").crop(TREE_CROP) for tag, *_ in LOOKS]
    details = [rimg(f"tree-{tag}").crop(DETAIL_CROP) for tag, *_ in LOOKS]
    walls = [rimg(f"wall-{tag}") for tag, *_ in LOOKS]
    tw = round(trees[0].width * row_h / trees[0].height)
    ww = round(walls[0].width * row_h / walls[0].height)
    dw = round(details[0].width * row_h / details[0].height)
    top = 70
    W = gap * 5 + label_w + tw + dw + ww
    H = top + len(LOOKS) * (row_h + gap) + gap
    out = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(out)
    d.text((gap, 14), "Supporter looks, as built in the mod (S3): the level-5 tree, a 1:1 piece of it, the wall",
           fill=INK, font=render_decor.font(30))
    y = top
    for (tag, label, style, star), tr, dt, wl in zip(LOOKS, trees, details, walls):
        d.line([(gap, y - gap // 2), (W - gap, y - gap // 2)], fill=(200, 200, 194), width=2)
        tier, _, name = label.partition(": ")
        if not name:
            tier, name = "Everyone", "Classic red"
        d.text((gap, y + 170), tier, fill=(90, 90, 90), font=render_decor.font(26))
        d.text((gap, y + 206), name, fill=INK, font=render_decor.font(34))
        out.paste(tr.resize((tw, row_h), Image.LANCZOS), (gap * 2 + label_w, y))
        out.paste(dt.resize((dw, row_h), Image.NEAREST), (gap * 3 + label_w + tw, y))
        out.paste(wl.resize((ww, row_h), Image.LANCZOS), (gap * 4 + label_w + tw + dw, y))
        y += row_h + gap
    path = os.path.join(OUT, f"{DATE}-s3-sheet-looks.png")
    out.save(path, optimize=True)
    render_decor.shrink(path, limit=900 * 1024)
    return path


STARS = [("classic", "Classic star", "classic", "classic"), ("shape_1", "North star", "gold", "shape_1"),
         ("shape_2", "Snow crystal", "gold", "shape_2"), ("shape_3", "Sunburst", "gold", "shape_3"),
         ("signal", "Signal star (Mantle)", "mantle", "signal")]


def star_jobs():
    jobs = []
    for tag, label, style, star in STARS:
        jobs.append(job(f"star-large-{tag}", tree_scene(style, star), CAM_LARGE_STAR))
        jobs.append(job(f"star-small-{tag}", tree_scene(style, star, name="village_spruce_full"), CAM_SMALL_STAR))
    return jobs


def sheet_stars():
    cell, gap, label_h, row_lab = 400, 14, 64, 190
    top = 70
    W = row_lab + gap + len(STARS) * (cell + gap) + gap
    H = top + label_h + 2 * (cell + gap) + gap
    out = Image.new("RGB", (W, H), PAPER)
    d = ImageDraw.Draw(out)
    d.text((gap, 14), "Tree star shapes as built in the mod (S3): the small star (levels 3-4) and the large one (level 5)",
           fill=INK, font=render_decor.font(30))
    for i, (tag, label, style, star) in enumerate(STARS):
        x = row_lab + gap + i * (cell + gap)
        f = render_decor.font(24)
        d.text((x + (cell - d.textlength(label, font=f)) / 2, top + 14), label, fill=INK, font=f)
        for r, size in enumerate(("large", "small")):
            out.paste(rimg(f"star-{size}-{tag}").resize((cell, cell), Image.LANCZOS), (x, top + label_h + r * (cell + gap)))
    for r, lab in enumerate(("Large star", "Small star")):
        d.text((gap, top + label_h + r * (cell + gap) + cell // 2 - 14), lab, fill=INK, font=render_decor.font(26))
    path = os.path.join(OUT, f"{DATE}-s3-sheet-stars.png")
    out.save(path, optimize=True)
    render_decor.shrink(path, limit=900 * 1024)
    return path


def design_row(index, count=7):
    """One row of the design pass's sheet-styles.png (label column cut off): tree, 1:1 piece, wall."""
    im = Image.open(os.path.join(DESIGN_SUPPORTER, "sheet-styles.png")).convert("RGB")
    gap, top, row_h = 14, 96, 470
    y = top + index * (row_h + gap)
    return im.crop((gap + 360 + gap, y, im.width, y + row_h))


def gold_needles_compare():
    """The design's Gold row (green needles, gilded ornaments only) above the mod's Gold row (gold-tipped needles too)."""
    design = design_row(5)
    row_h, gap = 470, 14
    tree, detail, wall = (rimg("tree-gold").crop(TREE_CROP), rimg("tree-gold").crop(DETAIL_CROP), rimg("wall-gold"))
    tw, dw, ww = (round(i.width * row_h / i.height) for i in (tree, detail, wall))
    ours = Image.new("RGB", (gap + tw + gap + dw + gap + ww + gap, row_h), PAPER)
    ours.paste(tree.resize((tw, row_h), Image.LANCZOS), (gap, 0))
    ours.paste(detail.resize((dw, row_h), Image.NEAREST), (gap * 2 + tw, 0))
    ours.paste(wall.resize((ww, row_h), Image.LANCZOS), (gap * 3 + tw + dw, 0))
    W = max(design.width, ours.width)
    out = Image.new("RGB", (W, 60 + design.height + 60 + ours.height + gap), PAPER)
    d = ImageDraw.Draw(out)
    f = render_decor.font(26)
    d.text((gap, 14), "The design's Gold row: plain needles stay green", fill=INK, font=f)
    out.paste(design, (0, 56))
    d.text((gap, 56 + design.height + 14), "As built (owner, 11 Dec): Gold also gilds the plain needles with gold tips", fill=INK, font=f)
    out.paste(ours, (0, 56 + design.height + 56))
    path = os.path.join(OUT, f"{DATE}-s3-gold-needles.png")
    out.save(path, optimize=True)
    render_decor.shrink(path, limit=900 * 1024)
    return path


CAM_PLAQUE = dict(yaw=-28, pitch=18, ortho=3.4, target=[0.4, 0.9, 3.6], res=[1100, 900])
PLAQUE_NAME = "Sample_Name"      # made up: the repository holds no supporter's name
PLAQUE_LONG_NAME = "Long_Sample_Name"   # made up too: 16 characters, the longest an account name has


def plaque_scene():
    """The small spruce at a marker and the plaque one cell beyond it, facing the way the marker does (south)."""
    s = Structure("plaque")
    ground_patch(s, r=8, plaza=6.6)
    blocks = dict(s.blocks)
    for p, b in piece("village_spruce_full"):
        blocks[p] = look_state(b, False, "classic", "classic")
    blocks[(0, 1, 0)] = "minecraft:spruce_log[axis=y]"
    blocks[(0, 1, 4)] = f"{NS}:supporter_plaque[facing=south]"
    return blocks


def plaque_face():
    """The plaque's board as client/SupporterPlaqueRenderer lays it out, on the mod's own texture: the vanilla font
    (ascii.png from the Minecraft assets jar, as tools/render_style_tab.py reads it), line 1 from the lang file in white,
    the name in gold, each scaled by the renderer's own fit() to its 66-unit width and centred 11 px up the block. Two
    made-up names: a short one and one of the longest 16 characters, scaled down to fit. A layout preview, not an in-game
    capture: the game also shades the text by the block's light."""
    import json
    import paths
    import render_style_tab
    font = render_style_tab.Font(paths.lib(os.environ.get("MC_ASSETS_JAR", "client-*-extra.jar")))
    with open(os.path.join(ROOT, "resources", "assets", NS, "lang", "en_us.json"), encoding="utf-8") as f:
        line1 = json.load(f)["com.colony_seasons.plaque.line1"]
    # the renderer's numbers (SupporterPlaqueRenderer): 96 text units a block, so 6 a texture pixel
    field, gap, name_max, line1_max = 66.0, 3.0, 2.4, 1.0
    unit = 6                                       # screen pixels per text unit
    tpx = 6 * unit                                 # screen pixels per texture pixel

    def fit(width, most):
        return most if width <= 0 else max(0.3, min(most, field / width))

    def draw(img, text, scale, top, cx, colour):
        x = cx - font.width(text) * scale * unit / 2.0
        size = max(1, round(8 * scale * unit))
        for ch in text:
            if ch != " ":
                alpha = font.glyphs.get(ch, font.glyphs["?"])[0].resize((size, size), Image.NEAREST)
                img.paste(Image.new("RGBA", alpha.size, colour + (255,)), (round(x), round(top)), alpha)
            x += font.advance(ch) * scale * unit

    tex = Image.open(os.path.join(ROOT, "resources", "assets", NS, "textures", "block", "supporter_plaque.png")).convert("RGBA")
    boards = []
    for name in (PLAQUE_NAME, PLAQUE_LONG_NAME):
        board = tex.crop((1, 0, 15, 10)).resize((14 * tpx, 10 * tpx), Image.NEAREST)
        s1 = fit(font.width(line1), line1_max)
        s2 = fit(font.width(name), name_max)
        total = 8 * s1 + gap + 8 * s2
        cx, cy = 7 * tpx, 5 * tpx                  # the board's middle across; 11 px up the block is 5 px down the board
        top = cy - total / 2.0 * unit
        draw(board, line1, s1, top, cx, (0xF4, 0xF1, 0xEA))
        draw(board, name, s2, top + (8 * s1 + gap) * unit, cx, (0xF0, 0xC0, 0x30))
        boards.append(board)
    out = Image.new("RGB", (sum(b.width for b in boards) + 40 * (len(boards) + 1), boards[0].height + 80), PAPER)
    x = 40
    for b in boards:
        out.paste(b.convert("RGB"), (x, 40))
        x += b.width + 40
    path = os.path.join(OUT, f"{DATE}-s4-plaque-face.png")
    out.save(path, optimize=True)
    return path


def main():
    groups = sys.argv[1:] or ["styles", "stars", "night", "needles"]
    os.makedirs(OUT, exist_ok=True)
    jobs = []
    if "styles" in groups or "needles" in groups:
        for tag, label, style, star in LOOKS:
            jobs.append(job(f"tree-{tag}", tree_scene(style, star), CAM_TREE))
            jobs.append(job(f"wall-{tag}", wall_scene(style, star), CAM_WALL))
    if "stars" in groups:
        jobs += star_jobs()
    if "pieces" in groups:
        for tag, label, style, star in ((l[0], l[1], l[2], l[3]) for l in LOOKS if l[0] in ("classic", "gold", "mantle")):
            j = {k: v for k, v in render_styles.job(tag, style, star).items() if k != "style"}
            jobs.append(dict(j, out=os.path.join(OUT, f"{DATE}-s3-pieces-{tag}.png")))
    if "night" in groups:
        jobs.append(job("tree-mantle-night", tree_scene("mantle", "signal", lit=True), CAM_TREE, night=True, bg=SKY_MANTLE))
        jobs.append(job("tree-gold-night", tree_scene("gold", "shape_1", lit=True), CAM_TREE, night=True))
    if "plaque" in groups:
        jobs.append(dict(job("plaque", plaque_scene(), CAM_PLAQUE), out=os.path.join(OUT, f"{DATE}-s4-plaque.png")))
    if jobs:
        render(jobs)
    if "plaque" in groups or "face" in groups:
        print(plaque_face())
    if "styles" in groups:
        print(sheet_looks())
    if "stars" in groups:
        print(sheet_stars())
    if ("needles" in groups or "styles" in groups) and os.path.exists(os.path.join(OUT, f"{DATE}-s3-tree-gold.png")):
        print(gold_needles_compare())
    for name in sorted(os.listdir(OUT)):
        p = os.path.join(OUT, name)
        print(f"{name}: {Image.open(p).size}, {os.path.getsize(p) // 1024} KB")


if __name__ == "__main__":
    main()
