"""The supporter plaque (0.4.0, chunk S4, docs/supporter-styles.md section 4): a small standing board on a short post,
placed by the Decorator beside the festival tree of a Titan colony. Block only: no item, no loot table.

The design pass (design/supporter/) has a plaque of its own, but it is an off-white board with brown text, wider than a
block, with two posts in the neighbouring cells. The owner's decision reads "in gold and white", and the renderer draws
the two lines on the board like a sign: white and gold text needs a dark board. So this is the plan's fallback (section
4): a dark-wood board with a gold frame, 14 x 10 px, on a 2 px post, drawn here as a grid of whole pixels like every other
texture of the mod, with the frame's gold from the design's plaque palette. It is listed in section 12 of the plan.

One 16 x 16 texture (supporter_plaque):
  rows 0-9, columns 1-14   the board's face: gold frame, a 12 x 8 field of dark wood, a rivet in each corner
  rows 10-11               the gold edge strip (the board's four narrow sides)
  rows 12-15               the post's wood
The text is not in the texture: the block entity renderer (client/SupporterPlaqueRenderer) draws it on the field.
"""
from common import (CUTOUT, FACINGS, STATES, block_model, from_grid, ref, round_floats, save_tex, write_json)

# the gold of the design's plaque palette (design/supporter/make_supporter.py PLAQUE_PAL) and four dark-wood tones
PAL = {
    "o": "#6e4310", "d": "#b27418", "m": "#e3a52a", "l": "#f7d055", "h": "#fff6c4",
    "a": "#2b1e16", "b": "#33241a", "c": "#3b2a1f", "e": "#241810",
    "p": "#3a2a1e", "q": "#2e2118",
}
TEXTURE = [
    ".hllllllllllllh.",
    ".mabababababacd.",
    ".mbcbcbcbcbcbad.",
    ".maebaebaebaecd.",
    ".mbcbcbcbcbcbad.",
    ".mabababababacd.",
    ".mbcbcbcbcbcbad.",
    ".maebaebaebaecd.",
    ".mbcbcbcbcbcbad.",
    ".hddddddddddddh.",
    "mmmmmmmmmmmmmmmm",
    "dddddddddddddddd",
    "pqpqpqpqpqpqpqpq",
    "qpqpqpqpqpqpqpqp",
    "pqpqpqpqpqpqpqpq",
    "qpqpqpqpqpqpqpqp",
]

NAME = "supporter_plaque"


def elements():
    """Facing north: the text side is the north face. Post 2 x 6 x 2 px, board 14 x 10 x 1 px standing on it."""
    t = "#tex"
    post = {"from": [7, 0, 7], "to": [9, 6, 9], "faces": {
        **{f: {"uv": [0, 12, 2, 16], "texture": t} for f in ("north", "south", "east", "west")},
        "up": {"uv": [0, 12, 2, 14], "texture": t}}}
    board = {"from": [1, 6, 7.5], "to": [15, 16, 8.5], "faces": {
        "north": {"uv": [1, 0, 15, 10], "texture": t},
        "south": {"uv": [1, 0, 15, 10], "texture": t},
        # the narrow sides read from the gold edge strip (rows 10-11)
        "east": {"uv": [0, 10, 1, 11], "texture": t},
        "west": {"uv": [0, 10, 1, 11], "texture": t},
        "up": {"uv": [1, 10, 15, 11], "texture": t},
        "down": {"uv": [1, 10, 15, 11], "texture": t}}}
    return [post, board]


def generate():
    save_tex(from_grid(TEXTURE, PAL), NAME)
    els = round_floats(elements())
    block_model(NAME, {"tex": ref(NAME), "particle": ref(NAME)}, els, render_type=CUTOUT)
    # one model, turned to the four facings (facing north = the model as drawn: the text on its north face)
    variants = {}
    for facing, rot in FACINGS:
        entry = {"model": ref(NAME)}
        if rot:
            entry["y"] = rot
        variants[f"facing={facing}"] = entry
    write_json(STATES, NAME, {"variants": variants})
    return len(els)
