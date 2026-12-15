#!/usr/bin/env bash
# Builds the Mixamo swim clips (ANI-52, GPL-29) into assets/Animations/Swim/Mixamo/*.skanim.
#
#     tools/scripts/mixamo_swim.sh [download folder, default ~/mixamo/swim]
#
# The FBX files are Mixamo downloads ("FBX Binary", "Without Skin", 30 fps, not "In Place"). They are never
# committed (Mixamo terms): this copies them into build/mixamo/swim (git-ignored) and runs
# MixamoSwimBuildTest through the build queue, which writes the clips and build/mixamo/swim/summary.txt.
# The test fails when it wrote a clip: commit the new .skanim files. The file names it needs are
# MixamoSwimClips.SPECS' sources.
set -euo pipefail
src="${1:-$HOME/mixamo/swim}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
dest="$root/build/mixamo/swim"
[ -d "$src" ] || { echo "no folder: $src" >&2; exit 1; }
rm -rf "$dest"
mkdir -p "$dest"
# Only regular .fbx files, copied by name (no links, nothing else).
find "$src" -maxdepth 1 -type f -name '*.fbx' -print0 | while IFS= read -r -d '' f; do
  cp -- "$f" "$dest/"
done
cd "$root"
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.assets.defaults.clips.MixamoSwimBuildTest" --rerun
