"""Draws a preview of the Decorator's Style tab (0.4.0 S1) for a few owner tiers, without a game client.

It is a layout preview, not an in-game capture: it reads the real layout (resources/.../gui/decorator_style.xml), the real
lang lines (en_us.json) and the real rule table (StyleRules.TABLE), draws MineColonies' own textures (the paper, the button,
the lock) and the vanilla font (ascii.png from the Minecraft assets jar), and builds the rows the way
client/DecoratorStyleWindow.entries does. What BlockUI draws on its own (the scrollbar, the check mark's unifont glyph)
is approximated. The look in game still wants one look by the owner (release/VERIFY.md, S6).

Writes docs/screenshots/<date>-s1-style-<state>.png and a sheet of all of them.

Run: bash tools/render_style_tab.sh   (it sets MINECOLONIES_JAR and SEASONS_LIBS from tools/rigpaths.sh)
"""
import io
import json
import os
import re
import sys
import zipfile
import xml.etree.ElementTree as ET

from PIL import Image, ImageDraw

import paths

SCALE = 5            # screen pixels per GUI pixel: the tab's 0.8 text scale lands on whole pixels (4 per font pixel)
DATE = os.environ.get("RENDER_DATE", "2026-12-11")
BLACK = (0, 0, 0)
GREY = (0x70, 0x70, 0x70)          # DecoratorStyleWindow.GREY: a row that cannot be taken, the notes
DARK_GOLD = (0x8A, 0x64, 0x00)     # DecoratorStyleWindow.DARK_GOLD: the owner's name in the plaque preview
DARK_GREEN = (0x00, 0xAA, 0x00)    # ChatFormatting.DARK_GREEN: the chosen row while in force
LIGHT_GREY = (0xAA, 0xAA, 0xAA)    # ChatFormatting.GRAY: the chosen row while not in force
DARK_RED = (0xAA, 0x00, 0x00)      # ChatFormatting.DARK_RED: supporter looks off
CHECK = "✔"
# the check mark is a unifont glyph in game; drawn here from this 8 x 8 bitmap
CHECK_BITS = ["........", "......#.", ".....##.", "#...##..", "##.##...", ".###....", "..#.....", "........"]

LAYOUT = paths.res("assets", "colony_seasons", "gui", "decorator_style.xml")
LANG = paths.res("assets", "colony_seasons", "lang", "en_us.json")
RULES = os.path.join(paths.ROOT, "src", "me", "lovkar", "seasons", "styles", "StyleRules.java")
ROW = re.compile(r'\bnew Row\("([a-z_]+)",\s*"([a-z0-9_]+)",\s*(\d+)\)')
CLASSIC = {"style": "classic", "star": "classic", "emblem": "none"}
LISTED = ["style", "star", "emblem"]


def pair(text):
    a, b = text.split()
    return int(a.rstrip("%")), int(b.rstrip("%"))


class Font:
    """The vanilla default font's ascii page: 8 x 8 cells, advance = glyph width + 1, a space 4."""

    def __init__(self, jar):
        with zipfile.ZipFile(jar) as z:
            sheet = Image.open(io.BytesIO(z.read("assets/minecraft/textures/font/ascii.png"))).convert("RGBA")
            providers = json.loads(z.read("assets/minecraft/font/include/default.json"))["providers"]
        rows = next(p for p in providers if p.get("file") == "minecraft:font/ascii.png")["chars"]
        self.glyphs = {}
        for r, line in enumerate(rows):
            for c, ch in enumerate(line):
                if ch == "\x00":
                    continue
                cell = sheet.crop((c * 8, r * 8, c * 8 + 8, r * 8 + 8))
                alpha = cell.getchannel("A")
                width = 0
                for x in range(8):
                    if any(alpha.getpixel((x, y)) for y in range(8)):
                        width = x + 1
                self.glyphs[ch] = (alpha, width + 1)
        check = Image.new("L", (8, 8), 0)
        for y, line in enumerate(CHECK_BITS):
            for x, bit in enumerate(line):
                if bit == "#":
                    check.putpixel((x, y), 255)
        self.glyphs[CHECK] = (check, 8)

    def advance(self, ch):
        if ch == " ":
            return 4
        return self.glyphs.get(ch, self.glyphs["?"])[1]

    def width(self, text):
        return sum(self.advance(ch) for ch in text)

    def draw(self, img, x, y, runs, scale):
        """Runs of (text, colour) from GUI position (x, y) at a text scale; returns the end x in GUI pixels."""
        px = SCALE * scale
        at = x * SCALE
        for text, colour in runs:
            for ch in text:
                if ch != " ":
                    alpha = self.glyphs.get(ch, self.glyphs["?"])[0]
                    big = alpha.resize((round(8 * px), round(8 * px)), Image.NEAREST)
                    img.paste(Image.new("RGBA", big.size, colour + (255,)), (round(at), round(y * SCALE)), big)
                at += self.advance(ch) * px
        return at / SCALE

    def wrap(self, text, units):
        """Greedy word wrap at a width in font units."""
        lines, line = [], ""
        for word in text.split(" "):
            trial = word if not line else line + " " + word
            if self.width(trial) <= units or not line:
                line = trial
            else:
                lines.append(line)
                line = word
        if line:
            lines.append(line)
        return lines


def tex(jar, path):
    with zipfile.ZipFile(jar) as z:
        return Image.open(io.BytesIO(z.read(path))).convert("RGBA")


def source(attr):
    ns, path = attr.split(":", 1)
    return f"assets/{ns}/{path}"


def tr(lang, key, *args):
    text = lang.get(key, key)
    for i, arg in enumerate(args, 1):
        text = text.replace(f"%{i}$s", arg)
    for arg in args:
        text = text.replace("%s", arg, 1)
    return text


def rules():
    with open(RULES, encoding="utf-8") as f:
        return [(p, i, int(r)) for p, i, r in ROW.findall(f.read())]


def tab_for(table, looks_on, rank, choice, owner):
    """DecoratorStyleModule.tab: the rows for the owner's rank and the look in force (StyleRules.effective)."""
    rank = rank if looks_on else 0
    need = {(p, i): r for p, i, r in table}

    def unlocked(part, value):
        return (part, value) in need and rank >= need[(part, value)]

    parts = {}
    for part in LISTED:
        rows = [(i, r, unlocked(part, i)) for p, i, r in table if p == part]
        shown = choice[part] if looks_on and unlocked(part, choice[part]) else CLASSIC[part]
        parts[part] = {"chosen": choice[part], "effective": shown, "rows": rows}
    return {"looks_on": looks_on, "owner": owner, "parts": parts, "plaque_chosen": choice["plaque"],
            "plaque_effective": looks_on and choice["plaque"] and unlocked("plaque", "on"), "plaque_unlocked": unlocked("plaque", "on")}


def entries(lang, tab):
    """DecoratorStyleWindow.entries: (kind, runs, rank, unlocked, clickable) per row."""
    out = []

    def head(key):
        out.append(("HEAD", [(tr(lang, key), BLACK)], 0, True, False))

    def note(text, colour=GREY):
        out.append(("NOTE", [(text, colour)], 0, True, False))

    def option(part, value, rank, unlocked, chosen, shown):
        name = tr(lang, f"com.colony_seasons.style.{part}.{value}")
        clickable = tab["looks_on"] and unlocked and not chosen
        plain = BLACK if clickable else GREY
        if chosen:
            runs = [(CHECK + " " + name, DARK_GREEN if shown else LIGHT_GREY)]
        elif shown:
            runs = [(tr(lang, "com.colony_seasons.gui.style.shown", name), plain)]
        else:
            runs = [(name, plain)]
        out.append(("OPTION", runs, rank, unlocked, clickable))

    def options(part):
        p = tab["parts"][part]
        for value, rank, unlocked in p["rows"]:
            option(part, value, rank, unlocked, value == p["chosen"], value == p["effective"])

    head("com.colony_seasons.gui.style.group.style")
    options("style")
    head("com.colony_seasons.gui.style.group.star")
    if tab["parts"]["style"]["effective"] == "mantle":
        note(tr(lang, "com.colony_seasons.gui.style.signal"))
    else:
        options("star")
    head("com.colony_seasons.gui.style.group.emblem")
    options("emblem")
    head("com.colony_seasons.gui.style.group.plaque")
    option("plaque", "on", 3, tab["plaque_unlocked"], tab["plaque_chosen"], tab["plaque_effective"])
    option("plaque", "off", 3, tab["plaque_unlocked"], not tab["plaque_chosen"], not tab["plaque_effective"])
    if tab["owner"]:
        note(tr(lang, "com.colony_seasons.gui.style.plaque.preview"))
        note(tr(lang, "com.colony_seasons.plaque.line1"))
        note(tab["owner"], DARK_GOLD)
    return out


TIERS = {0: "", 1: "Waker", 2: "Colossus", 3: "Titan"}


def render(font, mc, lang, layout, tab, scroll_to_end):
    root = layout.getroot()
    w, h = pair(root.get("size"))
    img = Image.new("RGBA", (w * SCALE, h * SCALE), (0, 0, 0, 0))
    by_id = {e.get("id"): e for e in root.iter() if e.get("id")}
    for e in root:
        if e.tag == "image":
            pic = tex(mc, source(e.get("source")))
            iw, ih = pair(e.get("size"))
            img.alpha_composite(pic.resize((iw * SCALE, ih * SCALE), Image.NEAREST), (0, 0))
    title = by_id["title"]
    tx, ty = pair(title.get("pos"))
    tw, th = pair(title.get("size"))
    text = tr(lang, title.get("label")[2:-1])
    font.draw(img, tx + (tw - font.width(text)) / 2, ty + (th - 8) / 2, [(text, BLACK)], 1)

    status = by_id["status"]
    sx, sy = pair(status.get("pos"))
    sw, _ = pair(status.get("size"))
    scale = float(status.get("textscale", "1"))
    if not tab["looks_on"]:
        for n, line in enumerate(font.wrap(tr(lang, "com.colony_seasons.gui.style.looks_off"), sw / scale)):
            font.draw(img, sx, sy + n * 9 * scale, [(line, DARK_RED)], scale)

    lst = by_id["rows"]
    lx, ly = pair(lst.get("pos"))
    lw, lh = pair(lst.get("size"))
    box = lst.find("box")
    row_h = pair(box.get("size"))[1]
    rows = entries(lang, tab)
    visible = lh // row_h
    first = max(0, len(rows) - visible) if scroll_to_end else 0
    panes = {e.get("id"): e for e in box}
    button = tex(mc, source(panes["rowButton"].get("source")))
    lock = tex(mc, source(panes["rowLock"].get("source")))
    for n, (kind, runs, rank, unlocked, clickable) in enumerate(rows[first:first + visible]):
        y0 = ly + n * row_h
        if kind != "OPTION":
            hx, hy = pair(panes["rowHead"].get("pos"))
            font.draw(img, lx + hx, y0 + hy, runs, float(panes["rowHead"].get("textscale", "1")))
            continue
        bx, by = pair(panes["rowButton"].get("pos"))
        bw, bh = pair(panes["rowButton"].get("size"))
        img.alpha_composite(button.resize((bw * SCALE, bh * SCALE), Image.NEAREST), ((lx + bx) * SCALE, (y0 + by) * SCALE))
        bs = float(panes["rowButton"].get("textscale", "1"))
        label = sum(font.width(t) for t, _ in runs) * bs
        font.draw(img, lx + bx + (bw - label) / 2, y0 + by + (bh - 8 * bs) / 2, runs, bs)
        if not unlocked:
            kx, ky = pair(panes["rowLock"].get("pos"))
            kw, kh = pair(panes["rowLock"].get("size"))
            img.alpha_composite(lock.resize((kw * SCALE, kh * SCALE), Image.NEAREST), ((lx + kx) * SCALE, (y0 + ky) * SCALE))
            rx, ry = pair(panes["rowTier"].get("pos"))
            font.draw(img, lx + rx, y0 + ry, [(TIERS[rank], BLACK)], float(panes["rowTier"].get("textscale", "1")))
    if len(rows) > visible:
        # BlockUI's scrollbar, roughly: a black track in the list's last 8 px and a light grey bar
        draw = ImageDraw.Draw(img)
        x0 = (lx + lw - 6) * SCALE
        draw.rectangle([x0, ly * SCALE, x0 + 4 * SCALE - 1, (ly + lh) * SCALE - 1], fill=(0, 0, 0, 255))
        bar = lh * visible / len(rows)
        top = ly + (lh - bar) * (first / (len(rows) - visible))
        draw.rectangle([x0, round(top * SCALE), x0 + 4 * SCALE - 1, round((top + bar) * SCALE) - 1], fill=(0xC0, 0xC0, 0xC0, 255))

    footer = by_id["footer"]
    fx, fy = pair(footer.get("pos"))
    fw, _ = pair(footer.get("size"))
    scale = float(footer.get("textscale", "1"))
    for n, line in enumerate(font.wrap(tr(lang, "com.colony_seasons.gui.style.footer"), fw / scale)):
        font.draw(img, fx, fy + n * 9 * scale, [(line, BLACK)], scale)
    return img


STATES = [
    # (name, caption, looks on, owner rank, the colony's choice, scrolled to the list's end)
    ("nobody", "Owner supports nothing: only Classic, the rest locked",
     True, 0, {"style": "classic", "star": "classic", "emblem": "none", "plaque": True}, False),
    ("colossus", "Colossus owner chose Gold and star shape 1",
     True, 2, {"style": "gold", "star": "shape_1", "emblem": "colossus", "plaque": True}, False),
    ("titan-mantle", "Titan owner, Mantle and the plaque (list scrolled down)",
     True, 3, {"style": "mantle", "star": "shape_2", "emblem": "titan", "plaque": True}, True),
    ("waker-dropped", "Owner chose Gold, is a Waker now: Classic in use",
     True, 1, {"style": "gold", "star": "shape_1", "emblem": "colossus", "plaque": True}, False),
    ("looks-off", "Server has supporterLooks = false",
     False, 3, {"style": "palette_2", "star": "classic", "emblem": "none", "plaque": True}, False),
]


def main():
    mc_jar = os.environ.get("MINECOLONIES_JAR", "")
    if not mc_jar or not os.path.exists(mc_jar):
        mc_jar = paths.lib("minecolonies-*.jar")
    font = Font(paths.lib(os.environ.get("MC_ASSETS_JAR", "client-*-extra.jar")))
    with open(LANG, encoding="utf-8") as f:
        lang = json.load(f)
    layout = ET.parse(LAYOUT)
    table = rules()
    if not table:
        print("no rows read from StyleRules.java")
        return 1
    out_dir = os.path.join(paths.ROOT, "docs", "screenshots")
    os.makedirs(out_dir, exist_ok=True)
    panels = []
    for name, caption, looks_on, rank, choice, end in STATES:
        img = render(font, mc_jar, lang, layout, tab_for(table, looks_on, rank, choice, "Colony_Owner"), end)
        path = os.path.join(out_dir, f"{DATE}-s1-style-{name}.png")
        img.save(path)
        panels.append((img, caption))
        print(f"  {os.path.relpath(path, paths.ROOT)}")
    # one sheet: the panels at half size with their captions
    gap, cap = 40, 60
    pw, ph = panels[0][0].width // 2, panels[0][0].height // 2
    sheet = Image.new("RGBA", (len(panels) * (pw + gap) + gap, ph + cap + 2 * gap), (0x2B, 0x2B, 0x2B, 255))
    for n, (img, caption) in enumerate(panels):
        x = gap + n * (pw + gap)
        sheet.alpha_composite(img.resize((pw, ph), Image.LANCZOS), (x, gap))
        for k, line in enumerate(font.wrap(caption, pw / (SCALE * 0.6))[:2]):
            font.draw(sheet, x / SCALE, (gap + ph + 6 + k * 28) / SCALE, [(line, (0xE0, 0xE0, 0xE0))], 0.6)
    path = os.path.join(out_dir, f"{DATE}-s1-style-sheet.png")
    sheet.save(path)
    print(f"  {os.path.relpath(path, paths.ROOT)}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
