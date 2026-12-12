"""The tier emblems of the New Year fireworks: PNG point maps -> the Java rows of festival/Emblems.java.

Each emblem is a small PNG in which every lit pixel is one spark (the design's maps: 1 px = 1 spark, a transparent
pixel is empty). The tool crops the map to its lit pixels, gives each distinct colour a letter (a to d, in reading
order of first sight) and prints the Java `String[]` rows and the palette. `--write` puts them between the
GENERATED markers of Emblems.java; `--check` (run by tools/checks.sh) holds the rows in Emblems.java to the limits
of the build plan (section 6): at most 24x24 cells, at most 220 lit points, at most 4 colours, rectangular rows, only
the letters a to d and '.'.

  python tools/emblems.py --preview <folder>   (a picture of each mark as the player sees it, head-on; needs Pillow)
  python -I tools/emblems.py --check
  python tools/emblems.py --print  [colossus=<png> titan=<png>]   (needs Pillow, so no -I)
  python tools/emblems.py --write  [colossus=<png> titan=<png>]

Without arguments the PNGs are the dense maps in tools/emblem_maps/ (emblem_colossus.png for Colossus,
emblem_crown.png for Titan), drawn by tools/emblem_maps/draw.py after the owner asked for denser marks (12 Dec 2026).
The design pass's sparse maps are in the sibling checkout of the main repo
(../colony-seasons/design/supporter/textures/fireworks/), with a second Titan candidate, emblem_signal.png: pass
titan=<that file> to use it instead.
"""
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
JAVA = ROOT / "src" / "me" / "lovkar" / "seasons" / "festival" / "Emblems.java"
DESIGN = ROOT.parent / "colony-seasons" / "design" / "supporter" / "textures" / "fireworks"
MAPS = ROOT / "tools" / "emblem_maps"
DEFAULT = {"colossus": MAPS / "emblem_colossus.png", "titan": MAPS / "emblem_crown.png"}

MAX_SIDE = 24
MAX_POINTS = 220
MAX_COLOURS = 4
LETTERS = "abcd"
BEGIN = "// BEGIN GENERATED (tools/emblems.py)"
END = "// END GENERATED"


def convert(png):
    """A PNG -> (rows, palette): the lit pixels cropped to their box, one letter per colour."""
    from PIL import Image
    image = Image.open(png).convert("RGBA")
    lit = {}
    for y in range(image.height):
        for x in range(image.width):
            r, g, b, a = image.getpixel((x, y))
            if a >= 128:
                lit[(x, y)] = (r, g, b)
    if not lit:
        raise SystemExit(f"{png}: no lit pixel")
    x0 = min(x for x, _ in lit)
    x1 = max(x for x, _ in lit)
    y0 = min(y for _, y in lit)
    y1 = max(y for _, y in lit)
    palette = []
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            colour = lit.get((x, y))
            if colour is not None and colour not in palette:
                palette.append(colour)
    if len(palette) > MAX_COLOURS:
        raise SystemExit(f"{png}: {len(palette)} colours, at most {MAX_COLOURS}")
    rows = []
    for y in range(y0, y1 + 1):
        rows.append("".join("." if (x, y) not in lit else LETTERS[palette.index(lit[(x, y)])] for x in range(x0, x1 + 1)))
    return rows, palette


def java_block(maps):
    out = [BEGIN]
    for name, (rows, palette) in maps.items():
        up = name.upper()
        out.append(f"    static final String[] {up}_ROWS = {{")
        for row in rows:
            out.append(f'            "{row}",')
        out.append("    };")
        colours = ", ".join("0x%02X%02X%02X" % c for c in palette)
        out.append(f"    static final int[] {up}_PALETTE = {{{colours}}};")
    out.append("    " + END)
    return "\n".join(out)


def problems(name, rows, palette_size):
    """Every way these rows break the limits (an empty list: fine)."""
    found = []
    if not rows:
        return [f"{name}: no rows"]
    if len(rows) > MAX_SIDE:
        found.append(f"{name}: {len(rows)} rows, at most {MAX_SIDE}")
    if any(len(r) != len(rows[0]) for r in rows):
        found.append(f"{name}: the rows are not all as long as the first")
    if len(rows[0]) > MAX_SIDE:
        found.append(f"{name}: {len(rows[0])} columns, at most {MAX_SIDE}")
    text = "".join(rows)
    if re.search(r"[^.a-d]", text):
        found.append(f"{name}: a character that is not '.' or a to d")
    points = sum(1 for c in text if c != ".")
    if points == 0 or points > MAX_POINTS:
        found.append(f"{name}: {points} lit points, between 1 and {MAX_POINTS}")
    used = {c for c in text if c != "."}
    if used and LETTERS.index(max(used)) >= palette_size:
        found.append(f"{name}: a letter beyond the {palette_size}-colour palette")
    if palette_size > MAX_COLOURS:
        found.append(f"{name}: {palette_size} colours, at most {MAX_COLOURS}")
    return found


def read_java():
    """The rows and palette sizes in Emblems.java's generated block."""
    text = JAVA.read_text(encoding="utf-8")
    start, stop = text.find(BEGIN), text.find(END)
    if start < 0 or stop < 0:
        raise SystemExit(f"{JAVA}: the GENERATED markers are missing")
    block = text[start:stop]
    result = {}
    for name in ("COLOSSUS", "TITAN"):
        rows = re.search(name + r"_ROWS = \{(.*?)\};", block, re.S)
        palette = re.search(name + r"_PALETTE = \{(.*?)\};", block)
        if not rows or not palette:
            raise SystemExit(f"{JAVA}: {name}_ROWS or {name}_PALETTE is missing from the generated block")
        result[name.lower()] = (re.findall(r'"([^"]*)"', rows.group(1)),
                                [c for c in palette.group(1).split(",") if c.strip()])
    return result


def check():
    bad = []
    for name, (rows, palette) in read_java().items():
        bad += problems(name, rows, len(palette))
    for line in bad:
        print("FAIL " + line)
    if not bad:
        print("emblems: OK")
    return 1 if bad else 0


def preview(folder):
    """One PNG per emblem: the points of Emblems.java's rows on a night sky, as the head-on view of the particles (a layout
    preview, not an in-game capture: the real dust particles are soft squares that face the camera)."""
    from PIL import Image, ImageChops, ImageDraw, ImageFilter
    folder = pathlib.Path(folder)
    folder.mkdir(parents=True, exist_ok=True)
    text = JAVA.read_text(encoding="utf-8")
    for name, (rows, palette) in read_java().items():
        colours = []
        for entry in re.search(name.upper() + r"_PALETTE = \{(.*?)\};", text).group(1).split(","):
            value = int(entry.strip(), 16)
            colours.append(((value >> 16) & 255, (value >> 8) & 255, value & 255))
        step = 40                                   # pixels per cell; the mod draws a cell as half a block
        width, height = len(rows[0]) * step + 2 * step, len(rows) * step + 2 * step
        sky = Image.new("RGB", (width, height), (10, 14, 32))
        glow = Image.new("RGB", (width, height), (0, 0, 0))
        draw = ImageDraw.Draw(glow)
        crisp = ImageDraw.Draw(sky)
        for y, row in enumerate(rows):
            for x, letter in enumerate(row):
                if letter == ".":
                    continue
                cx, cy = step + x * step + step // 2, step + y * step + step // 2
                colour = colours[LETTERS.index(letter)]
                draw.ellipse((cx - 14, cy - 14, cx + 14, cy + 14), fill=tuple(c // 2 for c in colour))
                crisp.rectangle((cx - 7, cy - 7, cx + 7, cy + 7), fill=colour)
        glow = glow.filter(ImageFilter.GaussianBlur(9))
        out = ImageChops.add(sky, glow)
        out.save(folder / f"emblem-{name}.png")
        print(f"{name}: {len(rows[0])}x{len(rows)} cells -> {folder / ('emblem-' + name + '.png')}")


def main(argv):
    mode = argv[0] if argv else "--check"
    if mode == "--check":
        return check()
    if mode == "--preview":
        if len(argv) != 2:
            raise SystemExit("usage: emblems.py --preview <folder>")
        preview(argv[1])
        return 0
    sources = dict(DEFAULT)
    for arg in argv[1:]:
        key, _, value = arg.partition("=")
        if key not in sources or not value:
            raise SystemExit("arguments: colossus=<png> titan=<png>")
        sources[key] = pathlib.Path(value)
    maps = {}
    for name, png in sources.items():
        if not png.exists():
            raise SystemExit(f"{png}: not found (give {name}=<png>)")
        rows, palette = convert(png)
        bad = problems(name, rows, len(palette))
        if bad:
            raise SystemExit("\n".join(bad))
        maps[name] = (rows, palette)
    block = java_block(maps)
    if mode == "--print":
        print(block)
        return 0
    if mode == "--write":
        text = JAVA.read_text(encoding="utf-8")
        start, stop = text.find(BEGIN), text.find(END)
        if start < 0 or stop < 0:
            raise SystemExit(f"{JAVA}: the GENERATED markers are missing")
        text = text[:start] + block + text[stop + len(END):]
        JAVA.write_text(text, encoding="utf-8", newline="\n")
        return 0
    raise SystemExit("usage: emblems.py --check | --print | --write [colossus=<png>] [titan=<png>]")


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))
