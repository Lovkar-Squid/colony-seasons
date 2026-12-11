#!/usr/bin/env bash
# Renders the supporter looks on the blocks (tools/render_styles.py, chunk S2) with the rig's paths and Blender.
#   bash tools/render_styles.sh       writes docs/screenshots/<date>-s2-look-*.png and <date>-s2-looks-sheet.png
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
. tools/rigpaths.sh
export BLENDER="${BLENDER:-C:/Program Files/Blender Foundation/Blender 5.1/blender.exe}"
python tools/render_styles.py "$@"
