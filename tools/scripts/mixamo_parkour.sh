#!/usr/bin/env bash
# Builds the Mixamo parkour clips (ANI-51) into assets/Animations/Parkour/Mixamo/*.skanim.
#
#     tools/scripts/mixamo_parkour.sh [download folder, default ~/mixamo/parkour]
#
# The FBX files are Mixamo downloads ("FBX Binary", "Without Skin", 30 fps, not "In Place"). They are never
# committed (Mixamo terms): this copies them into build/mixamo/parkour (git-ignored) and runs
# MixamoParkourBuildTest through the build queue, which writes the clips and build/mixamo/parkour/summary.txt.
# The test fails when it wrote a clip: commit the new .skanim files. The file names it needs are
# MixamoParkourClips.SPECS' sources.
set -euo pipefail
src="${1:-$HOME/mixamo/parkour}"
root="$(cd "$(dirname "$0")/../.." && pwd)"
dest="$root/build/mixamo/parkour"
[ -d "$src" ] || { echo "no folder: $src" >&2; exit 1; }
rm -rf "$dest"
mkdir -p "$dest"
# Only regular .fbx files, copied by name (no links, nothing else).
find "$src" -maxdepth 1 -type f -name '*.fbx' -print0 | while IFS= read -r -d '' f; do
  cp -- "$f" "$dest/"
done
cd "$root"
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.assets.defaults.clips.MixamoParkourBuildTest" --rerun
