#!/usr/bin/env bash
# Offline test of hooks/pre-commit and install-hooks.sh in a throwaway repo (bash, git, python3).
# Run: tools/herdr/pre-commit.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

repo=$work/repo
git init -q -b master "$repo"
git -C "$repo" config user.email t@t
git -C "$repo" config user.name t
git -C "$repo" config core.autocrlf false
mkdir -p "$repo/tools/herdr/hooks" "$repo/src/main/kotlin"
echo "include(':engine-runtime')" >"$repo/settings.gradle"
printf '%s\n' 'package a' '// one' '// two' '// three' 'fun legacy() = 1' >"$repo/src/main/kotlin/Legacy.kt"
cp "$here/comment_rules.py" "$here/install-hooks.sh" "$repo/tools/herdr/"
cp "$here/hooks/pre-commit" "$repo/tools/herdr/hooks/"
cat >"$repo/src/Old.kt" <<'EOF'
package a

// REN-12: legacy task comment, committed before the hook
fun old() = 1

fun other() = 2
EOF
git -C "$repo" add -A
git -C "$repo" commit -q --no-verify -m init
git -C "$repo" worktree add -q -b agents/x "$work/wt"

"$repo/tools/herdr/install-hooks.sh" "$repo" >/dev/null
"$repo/tools/herdr/install-hooks.sh" "$repo" >/dev/null
[[ "$(git -C "$repo" config --get-all core.hooksPath)" == tools/herdr/hooks ]] && pass "install sets core.hooksPath once" ||
  fail "install: core.hooksPath is '$(git -C "$repo" config --get-all core.hooksPath)'"
[[ "$(git -C "$work/wt" config --get core.hooksPath)" == tools/herdr/hooks ]] && pass "worktree sees core.hooksPath" ||
  fail "worktree core.hooksPath"

# try <name> <expect: pass|reject> <checkout> <file> <content> [grep pattern the rejection must print]
try() {
  local name=$1 expect=$2 dir=$3 file=$4 content=$5 pattern=${6:-}
  mkdir -p "$(dirname "$dir/$file")"
  printf '%s\n' "$content" >"$dir/$file"
  git -C "$dir" add -A
  local out rc=0
  out=$(git -C "$dir" commit -q -m "$name" 2>&1) || rc=$?
  if [[ $expect == pass ]]; then
    ((rc == 0)) && pass "$name" || fail "$name: rejected: $out"
  else
    if ((rc == 0)); then
      fail "$name: commit was accepted"
      return
    fi
    if [[ $out != *"rule 13"* || ( -n $pattern && $out != *"$pattern"* ) ]]; then
      fail "$name: message lacks 'rule 13'${pattern:+ or '$pattern'}: $out"
    else
      pass "$name"
    fi
    git -C "$dir" reset -q --hard HEAD
  fi
}

try "comments in a file the guard does not scan" pass "$repo" src/Clean.kt 'package a

/** Radius in metres; Bullet expects half extents. */
fun r() = 1
// Native order: the shape must outlive the body.
val x = 2 // trailing note'

try "task ID comment" reject "$repo" src/A.kt 'package a
// Fixes GPL-40e regression
fun a() = 1' "src/A.kt:2: task ID or design section"

try "design section in KDoc" reject "$repo" src/B.kt 'package a
/**
 * Follows the note, §4.2.
 */
fun b() = 1' "src/B.kt:3: task ID or design section"

try "banner" reject "$repo" src/C.kt 'package a
// ---------- helpers ----------
fun c() = 1' "src/C.kt:2: banner"

try "commented-out code" reject "$repo" src/D.kt 'package a
fun d(): Int {
    // val y = compute()
    return 1
}' "src/D.kt:3: commented-out code"

try "script file (.kts)" reject "$repo" scripts/E.kts '// ======' "scripts/E.kts:1: banner"

try "comment-like text in a raw string fixture" pass "$repo" src/Fixture.kt 'package a
val src = """
    // val y = compute()
    // REN-12 in the fixture
"""'

try "task ID outside Kotlin" pass "$repo" docs/notes.md 'REN-12 notes // ---'

try "unchanged context with an old task comment" pass "$repo" src/Old.kt 'package a

// REN-12: legacy task comment, committed before the hook
fun old() = 1

fun other() = 3'

try "removing an old task comment" pass "$repo" src/Old.kt 'package a

fun old() = 1

fun other() = 3'

main=src/main/kotlin
engine=engine-runtime/src/main/kotlin
try "engine KDoc" pass "$repo" $engine/K.kt 'package a
/** Radius in metres. */
fun k() = 1'

try "engine line comment" reject "$repo" $engine/L.kt 'package a
// Native order matters.
fun l() = 1' "$engine/L.kt:2: comment"

try "task ID in engine KDoc" reject "$repo" $engine/K.kt 'package a
/** Radius in metres, see PHY-3. */
fun k() = 1' "$engine/K.kt:2: task ID or design section"

try "editor KDoc" reject "$repo" $main/E.kt 'package a
/** Panel. */
fun e() = 1' "$main/E.kt:2: KDoc outside"

try "test KDoc" reject "$repo" src/test/kotlin/T.kt '/** Case. */
class T' "src/test/kotlin/T.kt:1: KDoc outside"

try "raw-string fixture in a scanned test" pass "$repo" src/test/kotlin/F.kt 'val src = """
// a comment in the fixture
"""'

try "new comment in a file with old ones" reject "$repo" $main/Legacy.kt 'package a
// one
// two
// three
// four
fun legacy() = 1' "Legacy.kt:5: comment: // four"

try "moving a comment" pass "$repo" $main/Legacy.kt 'package a
// three
// one
// two
fun legacy() = 1'

try "deleting a comment" pass "$repo" $main/Legacy.kt 'package a
// one
// two
fun legacy() = 1'

try "a comment put back under the old count" reject "$repo" $main/Legacy.kt 'package a
// one
// two
// new
fun legacy() = 1' "Legacy.kt:4: comment: // new"

git -C "$repo" mv $main/Legacy.kt $main/Moved.kt
try "renaming a file and adding a comment" reject "$repo" $main/Moved.kt 'package a
// one
// two
// new
fun legacy() = 1' "Moved.kt:4: comment: // new"
git -C "$repo" mv $main/Legacy.kt $main/Moved.kt
try "renaming a file with its comments" pass "$repo" $main/Moved.kt 'package a
// one
// two
fun legacy() = 2'

git -C "$repo" checkout -q "$(git -C "$repo" rev-list --max-parents=0 HEAD)" -- src/Old.kt
git -C "$repo" commit -q --no-verify -m "restore legacy comment"
git -C "$repo" mv src/Old.kt src/Renamed.kt
rc=0; out=$(git -C "$repo" commit -q -m rename 2>&1) || rc=$?
((rc == 0)) && pass "renaming a file with old comments" || fail "rename rejected: $out"

try "worktree commit is checked too" reject "$work/wt" src/W.kt 'package a
// TODO(QA-7) later
fun w() = 1' "src/W.kt:2"

# merge_commit <name> <expect: pass|reject> [pattern]: commits the merge in progress in the worktree.
merge_commit() {
  local name=$1 expect=$2 pattern=${3:-} out rc=0
  out=$(git -C "$work/wt" commit -q --no-edit 2>&1) || rc=$?
  if [[ $expect == pass ]]; then
    ((rc == 0)) && pass "$name" || fail "$name: rejected: $out"
  elif ((rc == 0)); then
    fail "$name: merge commit was accepted"
  elif [[ $out != *"rule 13"* || $out != *"$pattern"* ]]; then
    fail "$name: message lacks 'rule 13' or '$pattern': $out"
  else
    pass "$name"
  fi
}

printf 'package a\n\n// PHY-9: master already has this\nfun m() = 1\n' >"$repo/src/M.kt"
git -C "$repo" add -A
git -C "$repo" commit -q --no-verify -m "master: offending line"
git -C "$work/wt" merge -q --no-ff --no-commit master >/dev/null 2>&1 || true
merge_commit "merge bringing in master's existing offending line" pass

printf 'package a\n\nfun s() = 1\n' >"$repo/src/S.kt"
git -C "$repo" add -A
git -C "$repo" commit -q --no-verify -m "master: S"
printf 'package a\n\nfun s() = 2\n' >"$work/wt/src/S.kt"
git -C "$work/wt" add -A
git -C "$work/wt" commit -q -m "branch: S"
git -C "$work/wt" merge -q master >/dev/null 2>&1 && fail "conflict merge did not conflict"
printf 'package a\n\n// Resolved per AND-13\nfun s() = 3\n' >"$work/wt/src/S.kt"
git -C "$work/wt" add -A
merge_commit "merge resolution adding an offending line" reject "src/S.kt:3: task ID or design section"
git -C "$work/wt" merge --abort

git -C "$work/wt" reset -q --hard HEAD~1
printf 'package a\n// base\nfun u() = 1\n\nfun v() = 1\n' >"$repo/$main/U.kt"
git -C "$repo" add -A
git -C "$repo" commit -q --no-verify -m "master: U"
git -C "$work/wt" merge -q --no-edit master >/dev/null 2>&1 && pass "git merge of master's comments" ||
  fail "merge of master refused"
printf 'package a\n// base\nfun u() = 1\n\nfun v() = 1\n// master\n' >"$repo/$main/U.kt"
git -C "$repo" commit -q --no-verify -am "master: comment in U"
printf '// branch\npackage a\n// base\nfun u() = 1\n\nfun v() = 1\n' >"$work/wt/$main/U.kt"
git -C "$work/wt" commit -q --no-verify -am "branch: comment in U"
git -C "$work/wt" merge -q --no-ff --no-commit master >/dev/null 2>&1 || true
[[ $(grep -c '^//' "$work/wt/$main/U.kt") == 3 ]] || fail "the merge did not combine both sides"
printf '// resolution\n' >>"$work/wt/$main/U.kt"
git -C "$work/wt" add -A
merge_commit "merge adding its own comment" reject "U.kt:8: comment: // resolution"
sed -i '$d' "$work/wt/$main/U.kt"
git -C "$work/wt" add -A
merge_commit "merge keeping each parent's comments" pass

# amend <name> <expect: pass|reject> <content> [git commit option...]: amends the worktree's commit with this U.kt.
amend() {
  local name=$1 expect=$2 out rc=0
  printf '%s\n' "$3" >"$work/wt/$main/U.kt"
  shift 3
  git -C "$work/wt" add -A
  out=$(git -C "$work/wt" commit -q --no-edit "${@:---amend}" 2>&1) || rc=$?
  if [[ $expect == pass ]]; then
    ((rc == 0)) && pass "$name" || fail "$name: rejected: $out"
  else
    ((rc != 0)) && [[ $out == *"rule 13"* ]] && pass "$name" || fail "$name: accepted, or another error: $out"
    git -C "$work/wt" reset -q --hard HEAD
  fi
}
amend "amending a merge without a new comment" pass '// branch
package a
// base
fun u() = 2

fun v() = 1
// master'
try "deleting comments before an amend" pass "$work/wt" $main/U.kt 'package a
fun u() = 2'
amend "an amend that puts back a comment its commit deleted" pass '// branch
package a
// base
fun u() = 3'
amend "an abbreviated --amend" pass '// branch
package a
// base
fun u() = 4
// master' --am
amend "an amend adding a comment" reject '// branch
package a
// base
// new
fun u() = 4
// master'
try "a commit after the amend" pass "$work/wt" $main/U.kt 'package a
fun u() = 5'
amend "a commit, not an amend, that puts a comment back" reject '// branch
package a
fun u() = 5' -m --

# A git whose first $FAIL_DIFFS diffs fail as during a repack. The hook runs by itself: git commit would put its own
# folder first on the PATH.
mkdir "$work/bin"
cat >"$work/bin/git" <<EOF
#!/usr/bin/env bash
if [[ " \$* " == *" diff "* ]]; then
  echo x >>"$work/diffs"
  if ((\$(wc -l <"$work/diffs") <= FAIL_DIFFS)); then echo "fatal: unable to read tree 78d3699" >&2; exit 128; fi
fi
exec "$(git --exec-path)/git" "\$@"
EOF
chmod +x "$work/bin/git"
# during_repack <failing diffs> <content of the staged file>: sets rc and out
during_repack() {
  rm -f "$work/diffs"
  printf '%s\n' "$2" >"$repo/src/Repack.kt"
  git -C "$repo" add -A
  rc=0
  out=$(cd "$repo" && FAIL_DIFFS=$1 PATH="$work/bin:$PATH" tools/herdr/hooks/pre-commit 2>&1) || rc=$?
}
during_repack 1 'class R'
((rc == 0)) && [[ $out == *"repack"*"trying once more"* && $(wc -l <"$work/diffs") == 2 ]] &&
  pass "an unreadable object is read again" || fail "retry after 'unable to read': rc $rc: $out"
during_repack 1 '// GPL-1 x'
((rc == 1)) && [[ $out == *"rule 13"* ]] && pass "the retry still checks the comments" || fail "check after a retry: rc $rc: $out"
during_repack 2 'class R'
((rc == 1)) && [[ $out == *"repack"* && $out != *Traceback* && $(wc -l <"$work/diffs") == 2 ]] &&
  pass "a second failure refuses the commit without a traceback" || fail "two failures: rc $rc: $out"
git -C "$repo" reset -q --hard HEAD

git init -q -b master "$work/new"
cp -r "$repo/tools" "$repo/settings.gradle" "$work/new/"
git -C "$work/new" config user.email t@t
git -C "$work/new" config user.name t
git -C "$work/new" config core.hooksPath tools/herdr/hooks
try "first commit of a repository" pass "$work/new" $engine/A.kt '/** KDoc. */
class A'
printf 'class A\n// x\n' >"$work/new/$engine/A.kt"
git -C "$work/new" add -A
rc=0; out=$(git -C "$work/new" commit -q --amend --no-edit 2>&1) || rc=$?
((rc != 0)) && [[ $out == *"$engine/A.kt:2: comment"* ]] && pass "amending the first commit of a repository" ||
  fail "amending the first commit: $out"

echo
if ((fails)); then echo "$fails failure(s)" >&2; exit 1; fi
echo "all pre-commit tests passed"
