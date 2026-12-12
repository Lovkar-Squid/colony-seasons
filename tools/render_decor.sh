#!/usr/bin/env bash
# Renders the decoration blocks for the look check (tools/render_decor.py) with the rig's paths and Blender.
#   bash tools/render_decor.sh [name ...]     (names: wreath-day, closeup-night, square-night, sheet, ...)
#   bash tools/render_decor.sh supporter [group ...]   the supporter looks (tools/render_supporter.py: docs/renders/supporter/;
#                                                      groups: styles, stars, night, needles)
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
. tools/rigpaths.sh
export BLENDER="${BLENDER:-C:/Program Files/Blender Foundation/Blender 5.1/blender.exe}"
if [ "${1:-}" = "supporter" ]; then
    shift
    python tools/render_supporter.py "$@"
else
    python tools/render_decor.py "$@"
fi
