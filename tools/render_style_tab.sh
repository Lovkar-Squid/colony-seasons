#!/usr/bin/env bash
# Draws docs/screenshots/<date>-s1-style-*.png, a layout preview of the Decorator's Style tab for a few owner tiers
# (tools/render_style_tab.py: the real layout, lang lines, rule table and MineColonies textures, no game client).
cd "$(dirname "${BASH_SOURCE[0]}")/.." || exit 1
. tools/rigpaths.sh
python tools/render_style_tab.py "$@"
