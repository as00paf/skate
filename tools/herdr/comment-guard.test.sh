#!/usr/bin/env bash
# Offline test of comment_rules.py, of the domains comment-scan.sh gives files, and of comment-guard.py, the PreToolUse hook that refuses Edit and Write calls adding
# rule 13 comments (TLG-158), and of its registration in .claude/settings.json. Needs bash, git, python3 and jq.
# Run: tools/herdr/comment-guard.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

if out=$(python3 -I -B - "$here" "$repo" <<'PY'
import re, sys
here, repo = sys.argv[1:]
sys.path.insert(0, here)
from comment_rules import disallowed, forbidden, is_scanned, scan_roots, split_lines
with open(here + "/comment_rules_cases.txt", encoding="utf-8") as f:
    cases = re.split(r"\n(?==== )", f.read().removesuffix("\n"))[1:]
assert len(cases) > 10, cases
roots, bad = scan_roots(repo), 0
for case in cases:
    head, *lines = split_lines(case)
    path, *want = re.fullmatch(r"=== (\S+) scanned=(yes|no) disallowed=(\d+) forbidden=(\d+)", head).groups()
    got = ["yes" if is_scanned(path, roots) else "no", str(len(disallowed(path, lines))), str(len(forbidden(lines)))]
    if got != want:
        bad += 1
        print(f"{path}: want {want}, got {got}")
sys.exit(bad > 0)
PY
); then pass "comment_rules.py answers the shared cases"; else fail "shared cases: $out"; fi

co=$work/co
git init -q "$co"
mkdir -p "$co/tools/herdr" "$work/outside/src/main/kotlin"
cp "$here/comment_rules.py" "$co/tools/herdr/"
echo "include(':engine-runtime', ':engine-desktop')" >"$co/settings.gradle"
main=src/main/kotlin/a
engine=engine-runtime/src/main/kotlin/a

# put <path> <text>
put() { mkdir -p "$(dirname "$co/$1")"; printf '%b' "$2" >"$co/$1"; }
hook() { python3 -I -B "$here/comment-guard.py"; }
# text <printf %b text>: a JSON string that keeps trailing newlines
text() { printf '%b' "$1" | jq -Rs .; }
# write <path> <text>; edit <path> <old> <new> [replace_all]: print the hook's answer
write() {
  jq -n --arg p "$co/$1" --argjson c "$(text "$2")" \
    '{tool_name: "Write", tool_input: {file_path: $p, content: $c}}' | hook
}
edit() {
  jq -n --arg p "$co/$1" --argjson o "$(text "$2")" --argjson n "$(text "$3")" --argjson a "${4:-false}" \
    '{tool_name: "Edit", tool_input: {file_path: $p, old_string: $o, new_string: $n, replace_all: $a}}' | hook
}
# refuses <name> <text the reason must hold> <write|edit> <args...>
refuses() {
  local name=$1 want=$2 out reason
  shift 2
  out=$("$@")
  reason=$(jq -r 'select(.hookSpecificOutput.permissionDecision == "deny") | .hookSpecificOutput.permissionDecisionReason' <<<"$out")
  if [[ $reason == *"$want"* ]]; then pass "refuses: $name"; else fail "refuses: $name (got: ${out:-nothing})"; fi
}
allows() {
  local name=$1 out
  shift
  if out=$("$@" 2>&1) && [[ -z $out ]]; then pass "allows: $name"; else fail "allows: $name (got: $out)"; fi
}

allows "engine KDoc" write $engine/A.kt '/** Radius in metres. */\nclass A\n'
allows "engine KDoc over several lines" write engine-desktop/$main/A.kt '/**\n * Opens the window.\n */\nclass A\n'
refuses "editor KDoc" "line 1: KDoc outside" write $main/A.kt '/** Panel. */\nclass A\n'
refuses "test KDoc" "line 1: KDoc outside" write src/test/kotlin/A.kt '/** Case. */\nclass A\n'
refuses "a line comment in the editor" "line 1: comment" write $main/A.kt '// why\nclass A\n'
refuses "a line comment in the engine" "line 1: comment" write $engine/A.kt '// why\nclass A\n'
refuses "a block comment in the engine" "line 1: comment" write $engine/A.kt '/* why */\nclass A\n'
refuses "a line comment in a test" "line 2: comment" write src/test/kotlin/A.kt 'class A {\n    // given\n}\n'
refuses "a line comment in tools" "line 1: comment" write tools/cli/src/main/kotlin/A.kt '// why\nclass A\n'
refuses "a line comment in a root build script" "line 1: comment" write build.gradle.kts '// why\n'
refuses "a task ID in engine KDoc" "line 1: task ID" write $engine/A.kt '/** Added by REN-12. */\nclass A\n'
refuses "a banner" "line 1: banner" write $main/A.kt '// ---- helpers ----\nclass A\n'
refuses "commented-out code" "line 1: commented-out code" write $main/A.kt '// val x = 1\nclass A\n'
allows "a raw-string fixture" write src/test/kotlin/A.kt 'val s = """\n// REN-12\n/** x */\n"""\n'

refuses "a KDoc path that opens a nested comment" "nested /*" write $engine/A.kt '/** Reads shaders/*.glsl files. */\nclass A\n'
refuses "a nested opener inside a KDoc block" "line 2: nested /*" write $engine/A.kt '/**\n * Reads shaders/*.glsl files.\n */\nclass A\n'
allows "a balanced glob in a KDoc" write $engine/A.kt '/** Compiles `Code/**/*.kt`. */\nclass A\n'
allows "a glob in a string" write $engine/A.kt 'val g = "shaders/*.glsl"\n'

put $main/Old.kt 'package a\n// one\n// two\nfun old() = 1\nfun other() = 1\n'
mkdir -p "$co/config"
echo "$main/Old.kt 9" >"$co/config/comment-baseline.txt"
refuses "a new comment in a file under its baseline" "line 4: comment: // three" edit $main/Old.kt '// two' '// two\n// three'
refuses "a Write adding one comment" "line 1: comment: // zero" write $main/Old.kt '// zero\n// one\n// two\nfun old() = 1\n'
refuses "a plain comment turned into a task comment" "task ID" edit $main/Old.kt '// two' '// two, see GPL-4'
refuses "replace_all adding comments" "line 4: comment" edit $main/Old.kt 'fun' '// f\nfun' true
allows "code beside old comments" edit $main/Old.kt 'old() = 1' 'old() = 2'
allows "deleting a comment" edit $main/Old.kt '// one\n' ''
allows "deleting every comment" write $main/Old.kt 'package a\nfun old() = 1\n'
allows "moving a comment" edit $main/Old.kt '// two\nfun old() = 1' 'fun old() = 1\n// two'
allows "old_string that is not in the file" edit $main/Old.kt 'missing' '// x'
allows "an ambiguous old_string" edit $main/Old.kt 'fun' '// x\nfun'
refuses "Edit creating a file" "line 1: comment" edit $main/New.kt '' '// x\nclass New'
put $main/Crlf.kt 'package a\r\n// one\r\nfun c() = 1\r\n'
refuses "a comment in a CRLF file" "line 3: comment: // two" edit $main/Crlf.kt '// one\nfun' '// one\n// two\nfun'
allows "code in a CRLF file" edit $main/Crlf.kt '// one\nfun c' '// one\nfun d'

allows "a template script the guard does not scan" write src/main/resources/templates/a.kts '// shown to users\n'
allows "a build folder" write tools/cli/build/A.kt '// generated\n'
allows "another language" write $main/A.java '// java\n'
allows "a file outside any repository" write ../outside/$main/A.kt '// x\n'
git init -q "$work/outside"
allows "a file in another repository" write ../outside/$main/A.kt '// x\n'
out=$(jq -n --arg d "$co" --arg p "$main/A.kt" '{tool_name: "Write", cwd: $d, tool_input: {file_path: $p, content: "// x"}}' | hook)
[[ $out == *deny* ]] && pass "refuses: a relative path from the call's folder" || fail "relative path (got: $out)"

out=$(write $main/A.kt '// x\n')
if [[ $out == *"KDoc on public API in engine-runtime/engine-desktop"* && $out == *"commit message"* ]]; then
  pass "the reason names what is allowed and where the why goes"
else
  fail "reason: $out"
fi

rm "$co/settings.gradle"
allows "a checkout whose modules cannot be read" write $main/A.kt '// x\n'
for input in 'not json' '[]' '{}' '{"tool_name": "Edit", "tool_input": null}' \
  '{"tool_name": "Write", "tool_input": {"file_path": 3}}' '{"tool_name": "Write", "tool_input": {"file_path": "/x/A.kt"}}'; do
  if out=$(printf '%s' "$input" | hook 2>&1) && [[ -z $out ]]; then
    pass "allows: input $input"
  else
    fail "allows: input $input (got: $out)"
  fi
done

scan=$work/scan
git init -q "$scan"
mkdir -p "$scan/tools/herdr"
cp "$here/comment_rules.py" "$here/comment-scan.sh" "$scan/tools/herdr/"
echo "include(':engine-runtime')" >"$scan/settings.gradle"
owned() { # prefix file...: the scan lists exactly these files (relative to the engine package) for the domain
  local prefix=$1 want got; shift
  want=$(printf '%s\n' "$@" | sort)
  got=$(cd "$scan" && bash tools/herdr/comment-scan.sh "$prefix" | sed -n 's|.*/skate/engine/||p' | sort)
  if [[ "$got" == "$want" ]]; then pass "comment-scan.sh: $prefix owns its files"; else fail "comment-scan.sh $prefix: want $want, got $got"; fi
}
ecs=(project/ProjectRuntime.kt settings/GraphicsSettings.kt utils/NativeLauncher.kt utils/GameJarLocatorTest.kt utils/JPackageLauncherTest.kt)
ast=(assets/AssetsManager.kt utils/AssetsPacker.kt utils/ExportedItemsTest.kt utils/PackedGuidsTest.kt)
ani=(assets/loaders/AnimationLoaderInPlaceTest.kt utils/SkeletonMath.kt)
for f in "${ecs[@]}" "${ast[@]}" "${ani[@]}" assets/prefab/PrefabsGenerator.kt utils/ShaderConst.kt launcher/GameMain.kt modules/GameModule.kt unmapped/New.kt; do
  mkdir -p "$scan/engine-runtime/src/main/kotlin/com/pafoid/skate/engine/${f%/*}"
  echo "// why" >"$scan/engine-runtime/src/main/kotlin/com/pafoid/skate/engine/$f"
done
owned ECS "${ecs[@]}"
owned AST "${ast[@]}"
owned ANI "${ani[@]}"
owned GPL assets/prefab/PrefabsGenerator.kt
owned REN utils/ShaderConst.kt
owned TLG launcher/GameMain.kt
owned SCR modules/GameModule.kt
owned '??' unmapped/New.kt
owned QA

for tool in Edit Write; do
  if jq -e --arg t "$tool" '.hooks.PreToolUse[] | select(.matcher | split("|") | index($t)) | .hooks[]
            | select(.command | contains("tools/herdr/comment-guard.py"))' "$repo/.claude/settings.json" >/dev/null; then
    pass "settings.json registers the hook for $tool"
  else
    fail "settings.json registers the hook for $tool"
  fi
done

if ((fails)); then echo "$fails failed" >&2; exit 1; fi
echo "all passed"
