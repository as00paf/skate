#!/usr/bin/env bash
# TLG-10 acceptance check: change game code, build it the way the editor is started, export a project, and check the
# exported skate-game.jar contains the change. Run from WSL/Git Bash (uses gradlew.bat via cmd.exe when available).
#
# --diff BEFORE AFTER (TLG-97): compare two jars' entry lists instead, and build nothing. Prints every removed (-) and
# added (+) entry, the counts per folder, then entries, uncompressed and on-disk sizes before and after (MB = 10^6
# bytes). Exit 0 whatever the difference; 2 on bad arguments or an unreadable jar. Test: verify-game-jar.test.sh
set -euo pipefail

list_jar() { if command -v unzip >/dev/null 2>&1; then unzip -Z1 "$1"; else python3 -c 'import sys,zipfile; print("\n".join(zipfile.ZipFile(sys.argv[1]).namelist()))' "$1"; fi; }

# Prints "<entries> <uncompressed bytes>" for a jar.
jar_totals() {
  python3 -c 'import sys,zipfile; i=zipfile.ZipFile(sys.argv[1]).infolist(); print(len(i), sum(e.file_size for e in i))' "$1"
}

jar_diff() {
  local before=$1 after=$2 f ta tb
  for f in "$before" "$after"; do [ -f "$f" ] || { echo "verify-game-jar: no such jar: $f" >&2; exit 2; }; done
  ta=$(jar_totals "$before" 2>/dev/null) || { echo "verify-game-jar: not a jar: $before" >&2; exit 2; }
  tb=$(jar_totals "$after" 2>/dev/null) || { echo "verify-game-jar: not a jar: $after" >&2; exit 2; }
  read -r -a ta <<<"$ta"; read -r -a tb <<<"$tb"
  local a b
  a=$(list_jar "$before" | LC_ALL=C sort -u); b=$(list_jar "$after" | LC_ALL=C sort -u)
  local removed added
  removed=$(LC_ALL=C comm -23 <(printf '%s\n' "$a") <(printf '%s\n' "$b") | sed '/^$/d')
  added=$(LC_ALL=C comm -13 <(printf '%s\n' "$a") <(printf '%s\n' "$b") | sed '/^$/d')
  [ -z "$removed" ] || sed 's/^/- /' <<<"$removed"
  [ -z "$added" ] || sed 's/^/+ /' <<<"$added"
  # Per folder: the entry's directory cut to four levels under com/pafoid/skate/ (the package), two elsewhere (the
  # library or resource folder); a top-level file counts as "(root)".
  folders() { awk -v s="$1" 'NF { n = split($0, p, "/"); k = ($0 ~ /^com\/pafoid\/skate\//) ? 4 : 2; d = ""
      for (i = 1; i < n && i <= k; i++) d = d p[i] "/"; if (d == "") d = "(root)"; c[d]++ }
    END { for (d in c) printf "%s %7d  %s\n", s, c[d], d }'; }
  { folders - <<<"$removed"; folders + <<<"$added"; } | LC_ALL=C sort -k1,1 -k2,2nr -k3
  mb() { awk -v b="$1" -v p="$2" 'BEGIN { printf "%.*f", p, b / 1e6 }'; }
  local da db
  da=$(wc -c <"$before"); db=$(wc -c <"$after")
  echo "entries: ${ta[0]} -> ${tb[0]}"
  echo "uncompressed: $(mb "${ta[1]}" 1) -> $(mb "${tb[1]}" 1) MB"
  echo "on disk: $(mb "$da" 0) -> $(mb "$db" 0) MB"
  echo "$(grep -c . <<<"$removed" || true) removed, $(grep -c . <<<"$added" || true) added"
}

if [ "${1:-}" = "--diff" ]; then
  [ $# -eq 3 ] || { echo "usage: verify-game-jar.sh [--diff BEFORE AFTER]" >&2; exit 2; }
  jar_diff "$2" "$3"
  exit 0
fi
[ $# -eq 0 ] || { echo "usage: verify-game-jar.sh [--diff BEFORE AFTER]" >&2; exit 2; }

cd "$(dirname "$0")/../.."
if command -v cmd.exe >/dev/null 2>&1 && [ -f gradlew.bat ]; then gradle() { cmd.exe /c gradlew.bat "$@"; }; else gradle() { ./gradlew "$@"; }; fi

token="probe$(date +%s%N)"
probe=engine-runtime/src/main/kotlin/com/pafoid/skate/engine/launcher/GameJarProbe.kt
trap 'rm -f "$probe"' EXIT
cat > "$probe" <<KT
package com.pafoid.skate.engine.launcher

/** Temporary marker written by tools/scripts/verify-game-jar.sh; never commit. */
object GameJarProbe { const val TOKEN = "$token" }
KT
echo "1/4 game code changed (GameJarProbe.TOKEN = $token)"

# gradlew run: the editor launch must schedule gameJar (dry run, so no editor window opens)
plan=$(gradle run --dry-run)
grep -q ':gameJar' <<<"$plan" || { echo "FAIL: gradlew run does not build gameJar"; exit 1; }
# IntelliJ (PAFSK8): Make = :classes, then the before-launch Gradle task gameJar
gradle -q classes
gradle -q gameJar
echo "2/4 built like the editor launch (gradlew run schedules gameJar; IntelliJ: classes + gameJar)"

# Both physics backends' natives must ship in the game jar (PHY-17: Bullet and Jolt)
jar=build/libs/skate-game.jar
entries=$(list_jar "$jar")
for native in native/windows/x86_64/bulletjme.dll windows/x86-64/com/github/stephengold/joltjni.dll; do
  grep -qx "$native" <<<"$entries" || { echo "FAIL: $jar is missing $native"; exit 1; }
done
# PHY-20: Bullet must be the release build; its debug build carries a "Debug_" build-type marker and a .pdb path
jar_entry() { if command -v unzip >/dev/null 2>&1; then unzip -p "$1" "$2"; else python3 -c 'import sys,zipfile; sys.stdout.buffer.write(zipfile.ZipFile(sys.argv[1]).read(sys.argv[2]))' "$1" "$2"; fi; }
if jar_entry "$jar" native/windows/x86_64/bulletjme.dll | grep -a -q 'Debug_'; then
  echo "FAIL: $jar ships the debug Bullet native (use the SpRelease classifier)"; exit 1
fi
echo "3/4 game jar ships the Bullet (release) and Jolt physics natives"
# AST-30: one game jar per platform, each with its own natives (LWJGL, Bullet, Jolt) and no Windows binaries
check_platform() {
  local pjar=$1; shift
  [ -f "$pjar" ] || { echo "FAIL: $pjar was not built"; exit 1; }
  local pentries; pentries=$(list_jar "$pjar")
  for native in "$@"; do grep -qx "$native" <<<"$pentries" || { echo "FAIL: $pjar is missing $native"; exit 1; }; done
  if grep -q '\.dll$' <<<"$pentries"; then echo "FAIL: $pjar ships Windows .dll files"; exit 1; fi
  grep -q '^com/pafoid/skate/engine/launcher/GameMainKt.class$' <<<"$pentries" || { echo "FAIL: $pjar has no game classes"; exit 1; }
}
check_platform build/libs/skate-game-linux.jar \
  native/linux/x86_64/libbulletjme.so linux/x86-64/com/github/stephengold/libjoltjni.so \
  linux/x64/org/lwjgl/glfw/libglfw.so linux/x64/org/lwjgl/opengl/liblwjgl_opengl.so linux/x64/org/lwjgl/liblwjgl.so
check_platform build/libs/skate-game-macos.jar \
  native/osx/x86_64/libbulletjme.dylib native/osx/arm64/libbulletjme.dylib \
  osx/x86-64/com/github/stephengold/libjoltjni.dylib osx/aarch64/com/github/stephengold/libjoltjni.dylib \
  macos/x64/org/lwjgl/glfw/libglfw.dylib macos/arm64/org/lwjgl/glfw/libglfw.dylib macos/arm64/org/lwjgl/liblwjgl.dylib
echo "   Linux and macOS game jars ship their own Bullet, Jolt and LWJGL natives (no .dll)"
# AST-34: JTS (OSM city generator) is editor-only and must not reach the game jar
if grep -q '^org/locationtech/jts/' <<<"$entries"; then echo "FAIL: $jar contains org/locationtech/jts/ (editor-only)"; exit 1; fi
echo "   game jar has no editor-only JTS classes"
# TLG-91: the game jar is the engine modules only: no editor or template classes, no ImGui
for prefix in com/pafoid/skate/editor/ com/pafoid/skate/templates/ imgui/; do
  if grep -q "^$prefix" <<<"$entries"; then echo "FAIL: $jar contains $prefix (editor only)"; exit 1; fi
done
echo "   game jar has no editor, template or ImGui classes"
# AST-27: every engine shader in the repo's assets/Shaders (basic and internal) ships in the jar under /shaders/
for shader in assets/Shaders/*.glsl; do
  grep -qx "shaders/$(basename "$shader")" <<<"$entries" || { echo "FAIL: $jar is missing shaders/$(basename "$shader")"; exit 1; }
done
echo "   game jar ships all $(ls assets/Shaders/*.glsl | wc -l) engine shaders"

# A real ProjectExporter export must ship the jar containing the new token
gradle -q :test --tests "com.pafoid.skate.build.GameJarBuildTest" "-Pskate.gameJarToken=$token"
echo "4/4 export contains the change: OK"
