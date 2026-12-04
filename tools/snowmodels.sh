#!/usr/bin/env bash
# The snowed-over ground without a game client (chunk SN1), in a plain JVM with Minecraft's, NeoForge's and Domum
# Ornamentum's own model classes (tools/snowmodels/, see Headless.java there):
#   bash tools/snowmodels.sh          SnowModelsTest: quads in, quads out through SnowedModel, and SnowRules on little worlds
#                                     with the real tags. Part of tools/checks.sh; needs the built jar (tools/build.sh).
#   bash tools/snowmodels.sh scene    the pictures docs/screenshots/<date>-sn1-*.png: a small village drawn from the very
#                                     faces the wrapped models hand out (SnowScene; a drawing, not the game)
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/.."
. tools/rigpaths.sh
repo="$(pwd -W)"
version="$(sed -n 's/^version="\([^"]*\)".*/\1/p' resources/META-INF/neoforge.mods.toml | head -1)"
jar="$repo/colony_seasons-$version.jar"
[ -f "$jar" ] || { echo "no $jar (run bash tools/build.sh first)"; exit 1; }
out="$repo/tools/out/snowmodels"
rm -rf "$out"
mkdir -p "$out"

# the build's jars, Domum Ornamentum and MineColonies of the pack, and what Minecraft itself links against (the libraries of
# the test server). Where both folders have a library, the one that fits the other is named here.
cp="$out;$repo/stubs;$jar"
cp="$cp;$(ls "$SEASONS_LIBS"/neoforge-*-client.jar | head -1)"
for lib in "$SEASONS_LIBS"/*.jar; do
  case "$(basename "$lib")" in voyager*|minecolonies*|structurize*|blockui*|domum*|exposure*|mctradepost*|neoforge-*-client.jar|log4j-*) ;; *) cp="$cp;$lib" ;; esac
done
for lib in "$RIG_DIR"/basemods/*.jar; do cp="$cp;$lib"; done
while IFS= read -r lib; do
  case "$lib" in */net/minecraft/*|*/net/neoforged/neoforge/*|*/guava-*|*/gson-*|*/commons-lang*|*/jsr305-*|*installertools*|*jarsplitter*|*AutoRenaming*|*binarypatcher*|*srgutils*) ;; *) cp="$cp;$lib" ;; esac
done < <(find "$RUN_RIG_DIR/rig/libraries" -name '*.jar' | sort)

"$JDK_BIN/javac.exe" -encoding UTF-8 -nowarn -proc:none -XDignore.symbol.file -cp "$cp" -d "$out" \
  tools/snowmodels/OpenQuads.java tools/snowmodels/me/lovkar/seasons/client/*.java 2>&1 | { grep -v '^Note:' || true; }
"$JDK_BIN/java.exe" -Xshare:off -cp "$cp" OpenQuads "$out"
main=SnowModelsTest
args=()
if [ "${1:-}" = "scene" ]; then main=SnowScene; args=("${2:-$repo/docs/screenshots}" "$(date +%F)"); fi
rc=0
# run from the output folder: the game's logger writes a logs/ folder where it stands
(cd "$out" && "$JDK_BIN/java.exe" -Xshare:off -Djava.awt.headless=true -cp "$cp" "me.lovkar.seasons.client.$main" "${args[@]}") > "$out/run.log" 2>&1 || rc=$?
# the game's own start-up lines say nothing about this mod
grep -v -E 'StatusConsoleListener|MappedRegistry' "$out/run.log" || true
exit "$rc"
