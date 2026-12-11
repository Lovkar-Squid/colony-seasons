"""Renders of the supporter looks on the blocks (chunk S2, 0.4.0), with the design's renderer (design/tools: mcmodel.py
+ render_scene.py, Blender headless) reading the mod's own resources/assets. The looks of S2 are PLACEHOLDER recolours
(tools/textures/styles.py); chunk S3 draws the real ones, and this tool renders them again then.

Run:  bash tools/render_styles.sh       (Blender 5.1; BLENDER overrides its path)
Writes docs/screenshots/<date>-s2-look-<look>.png (the close-up scene of tools/render_decor.py, every wall block and
the tree and floor pieces, plus a few spruce leaves, in one look), <date>-s2-look-mantle-night.png and
<date>-s2-looks-sheet.png (all of them side by side, labelled).

The block states get the look the way Styles.apply gives it (style on the wall blocks and the ornament and tinsel
leaves; finish on the stars, the gift pile and the crate; shape on the stars; Mantle's spruce leaves become festival
needles). The renderer tints by block name only, so the leaf colour of a look (client/LeafColors.java) is set per
scene here.
"""
import datetime
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
sys.path.insert(0, HERE)
import render_decor  # noqa: E402  (sets up the paths of the design's renderer)
import driver  # noqa: E402
import mcmodel  # noqa: E402

from PIL import Image, ImageDraw  # noqa: E402

OUT = os.path.join(ROOT, "docs", "screenshots")
DATE = os.environ.get("RENDER_DATE", datetime.date.today().isoformat())
NS = render_decor.NS

STYLED = {"wreath", "garland", "lantern_string", "fairy_lights", "ornament_leaves", "tinsel_leaves"}
FINISHED = {"tree_star", "large_star", "gift_pile", "firework_crate"}
SHAPED = {"tree_star", "large_star"}

# the leaf colours of client/LeafColors.java (ARGB there), read from the source so a render never disagrees with it
with open(os.path.join(ROOT, "src", "me", "lovkar", "seasons", "client", "LeafColors.java"), encoding="utf-8") as _f:
    _src = _f.read()


def _colour(name):
    v = int(re.search(rf"{name}\s*=\s*0x([0-9A-Fa-f]{{8}})", _src).group(1), 16)
    return ((v >> 16) & 255, (v >> 8) & 255, v & 255)


EVERGREEN = mcmodel.TINTS["spruce_leaves"]
MANTLE_NEEDLES = _colour("MANTLE_NEEDLES")

# (file tag, label, style, star): one scene per look of the table
LOOKS = [("classic", "Classic", "classic", "classic"),
         ("palette-1", "palette 1", "palette_1", "shape_1"),
         ("palette-2", "palette 2", "palette_2", "shape_2"),
         ("palette-3", "palette 3", "palette_3", "shape_3"),
         ("palette-4", "palette 4", "palette_4", "classic"),
         ("gold", "Gold, star 2", "gold", "shape_2"),
         ("mantle", "Mantle (signal star)", "mantle", "signal")]


def finish_of(style):
    return style if style in ("gold", "mantle") else "classic"


def styled(state, style, star):
    """A shipped block state in a look, as Styles.apply gives it (the renderer's state strings)."""
    name, props = mcmodel.parse_state(state)
    if name == "minecraft:spruce_leaves":
        return f"{NS}:festival_needles[finish=mantle]" if style == "mantle" else state
    if not name.startswith(NS + ":"):
        return state
    short = name.split(":", 1)[1]
    props = dict(props)
    if short in STYLED:
        props["style"] = style
    if short in FINISHED:
        props["finish"] = finish_of(style)
    if short in SHAPED:
        props["shape"] = "signal" if style == "mantle" else star
    if not props:
        return name
    return name + "[" + ",".join(f"{k}={v}" for k, v in sorted(props.items())) + "]"


def scene(lit, style, star):
    blocks = render_decor.closeup(lit)
    # a few spruce leaves beside the tree pieces (Mantle's festival needles)
    for (x, y, z) in [(12, 0, 3), (12, 1, 3), (13, 0, 3), (12, 0, 4)]:
        blocks[(x, y, z)] = "minecraft:spruce_leaves[persistent=true]"
    return {pos: styled(st, style, star) for pos, st in blocks.items()}


def render(jobs):
    """driver.render_jobs, with the leaf tint of each job's look set while its scene is written."""
    os.makedirs(driver.SCRATCH, exist_ok=True)
    out_jobs = []
    saved = dict(mcmodel.TINTS)
    try:
        for j in jobs:
            leaf = MANTLE_NEEDLES if j["style"] == "mantle" else EVERGREEN
            mcmodel.TINTS.update({"ornament_leaves": leaf, "tinsel_leaves": leaf, "festival_needles": MANTLE_NEEDLES})
            qpath = os.path.join(driver.SCRATCH, f"scene_{os.path.basename(j['out'])}.json")
            print("scene", j["out"], "quads", mcmodel.write_scene(j["blocks"], qpath, night=j.get("night")))
            jj = {k: v for k, v in j.items() if k not in ("blocks", "night", "style")}
            jj["scene"] = qpath
            out_jobs.append(jj)
    finally:
        mcmodel.TINTS.clear()
        mcmodel.TINTS.update(saved)
    jp = os.path.join(driver.SCRATCH, "jobs-styles.json")
    with open(jp, "w") as f:
        json.dump(out_jobs, f)
    r = subprocess.run([driver.BLENDER, "--background", "--factory-startup", "--python",
                        os.path.join(os.path.dirname(driver.__file__), "render_scene.py"), "--", jp],
                       capture_output=True, text=True)
    print("\n".join([l for l in r.stdout.splitlines() if "RENDERED" in l or "rror" in l][-20:]))
    if r.returncode != 0:
        print(r.stdout[-3000:], r.stderr[-3000:])
        sys.exit("Blender failed")


def job(tag, style, star, night=False):
    return dict(blocks=scene(night, style, star), style=style, out=os.path.join(OUT, f"{DATE}-s2-look-{tag}.png"),
                bg=render_decor.SKY_NIGHT if night else render_decor.SKY_DAY, samples=32 if night else 24,
                night=render_decor.emission if night else None, **render_decor.CLOSE)


def sheet(jobs):
    cw = 480
    ch = round(cw * 640 / 1000)
    gap, label, cols = 10, 30, 2
    rows = (len(jobs) + cols - 1) // cols
    W = gap + cols * (cw + gap)
    H = gap + 44 + rows * (ch + label + gap)
    out = Image.new("RGB", (W, H), (236, 236, 232))
    d = ImageDraw.Draw(out)
    d.text((gap, gap), "Supporter looks on the blocks (S2): PLACEHOLDER recolours, S3 draws them",
           fill=(34, 34, 34), font=render_decor.font(22))
    for i, (j, title) in enumerate(jobs):
        x = gap + (i % cols) * (cw + gap)
        y = gap + 44 + (i // cols) * (ch + label + gap)
        out.paste(Image.open(j["out"]).convert("RGB").resize((cw, ch), Image.LANCZOS), (x, y))
        d.text((x, y + ch + 4), title, fill=(34, 34, 34), font=render_decor.font(19))
    path = os.path.join(OUT, f"{DATE}-s2-looks-sheet.png")
    out.save(path, optimize=True)
    return path


def main():
    os.makedirs(OUT, exist_ok=True)
    jobs = [(job(tag, style, star), label) for tag, label, style, star in LOOKS]
    jobs.append((job("mantle-night", "mantle", "signal", night=True), "Mantle at night"))
    render([j for j, _ in jobs])
    for j, _ in jobs:
        render_decor.shrink(j["out"])
    render_decor.shrink(sheet(jobs))
    for j, _ in jobs:
        print(os.path.basename(j["out"]), Image.open(j["out"]).size, os.path.getsize(j["out"]) // 1024, "KB")


if __name__ == "__main__":
    main()
