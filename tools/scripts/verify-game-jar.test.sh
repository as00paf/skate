#!/usr/bin/env bash
# Offline test of verify-game-jar.sh --diff on two small fixture jars (bash, python3; unzip optional).
# Run: tools/scripts/verify-game-jar.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
expect() { if grep -qxF -- "$2" <<<"$out"; then pass "$1"; else fail "$1: no line '$2' in:"; echo "$out" >&2; fi; }

# Writes a jar at $1 holding the entries $2.. (each with 1000 bytes of content; a name ending in / is a folder).
make_jar() {
  python3 - "$@" <<'EOF'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_STORED) as z:
    for name in sys.argv[2:]:
        z.writestr(name, b"" if name.endswith("/") else b"x" * 1000)
EOF
}

make_jar "$work/before.jar" MainKt.class META-INF/MANIFEST.MF \
  com/pafoid/skate/editor/ com/pafoid/skate/editor/A.class com/pafoid/skate/editor/ui/B.class \
  com/pafoid/skate/game/GameMainKt.class imgui/ImGui.class imgui/flag/F.class shaders/basic.glsl
make_jar "$work/after.jar" META-INF/MANIFEST.MF \
  com/pafoid/skate/engine/launcher/GameMainKt.class shaders/basic.glsl

out=$("$here/verify-game-jar.sh" --diff "$work/before.jar" "$work/after.jar") && code=0 || code=$?
[ "$code" -eq 0 ] && pass "a difference exits 0" || fail "a difference exits 0 (got $code)"
expect "removed entry listed" "- com/pafoid/skate/editor/ui/B.class"
expect "removed folder entry listed" "- com/pafoid/skate/editor/"
expect "added entry listed" "+ com/pafoid/skate/engine/launcher/GameMainKt.class"
if grep -qE '^[-+] (META-INF/MANIFEST.MF|shaders/basic.glsl)$' <<<"$out"; then fail "kept entries are not listed"; else pass "kept entries are not listed"; fi
expect "skate classes grouped by package" "-       3  com/pafoid/skate/editor/"
expect "launcher package counted" "+       1  com/pafoid/skate/engine/"
expect "old launcher package counted" "-       1  com/pafoid/skate/game/"
expect "libraries grouped two levels deep" "-       1  imgui/flag/"
expect "top-level file counted as root" "-       1  (root)"
expect "entry totals" "entries: 9 -> 3"
expect "uncompressed totals" "uncompressed: 0.0 -> 0.0 MB"
expect "diff totals" "7 removed, 1 added"
# Removed lines come before added lines, and the per-folder counts after both.
first_plus=$(grep -n '^+ ' <<<"$out" | head -1 | cut -d: -f1)
last_minus=$(grep -n '^- [^ ]' <<<"$out" | grep -v '^[0-9]*:- *[0-9]' | tail -1 | cut -d: -f1)
[ "$last_minus" -lt "$first_plus" ] && pass "removed before added" || fail "removed before added"

out=$("$here/verify-game-jar.sh" --diff "$work/after.jar" "$work/after.jar")
expect "identical jars" "0 removed, 0 added"
if grep -qE '^[-+] ' <<<"$out"; then fail "identical jars list nothing"; else pass "identical jars list nothing"; fi

# Sizes in MB (10^6 bytes), one decimal uncompressed, none on disk.
python3 - "$work/big.jar" <<'EOF'
import sys, zipfile
with zipfile.ZipFile(sys.argv[1], "w", zipfile.ZIP_STORED) as z:
    z.writestr("big.bin", b"\0" * 2_500_000)
EOF
out=$("$here/verify-game-jar.sh" --diff "$work/after.jar" "$work/big.jar")
expect "uncompressed MB" "uncompressed: 0.0 -> 2.5 MB"
expect "on-disk MB" "on disk: 0 -> 3 MB"

for args in "--diff" "--diff $work/before.jar" "--diff $work/before.jar $work/after.jar extra" "--bogus"; do
  # shellcheck disable=SC2086
  "$here/verify-game-jar.sh" $args >/dev/null 2>&1 && code=0 || code=$?
  [ "$code" -eq 2 ] && pass "usage error exits 2: $args" || fail "usage error exits 2: $args (got $code)"
done
"$here/verify-game-jar.sh" --diff "$work/missing.jar" "$work/after.jar" >/dev/null 2>&1 && code=0 || code=$?
[ "$code" -eq 2 ] && pass "missing jar exits 2" || fail "missing jar exits 2 (got $code)"
echo "not a zip" >"$work/bad.jar"
err=$("$here/verify-game-jar.sh" --diff "$work/bad.jar" "$work/after.jar" 2>&1 >/dev/null) && code=0 || code=$?
[ "$code" -eq 2 ] && grep -q 'not a jar' <<<"$err" && pass "unreadable jar exits 2" || fail "unreadable jar exits 2 (got $code: $err)"

if [ "$fails" -gt 0 ]; then echo "$fails failed"; exit 1; fi
echo "all passed"
