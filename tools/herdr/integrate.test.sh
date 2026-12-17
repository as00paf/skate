#!/usr/bin/env bash
# Offline tests of integrate.sh (TLG-36, TLG-37, TLG-79, TLG-127) in a throwaway repo with a fake build.sh. Run: tools/herdr/integrate.test.sh
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fails=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }

main="$tmp/skate"
export FAKE_LOG="$tmp/build-calls.log" FAKE_PLAN="$tmp/plan"
git init -q -b master "$main"
git -C "$main" config user.name t; git -C "$main" config user.email t@t
mkdir -p "$main/tools/herdr"
cp "$here/integrate.sh" "$main/tools/herdr/integrate.sh"
# Fake client: logs "<cwd> <args>", then follows the next line of $FAKE_PLAN (75 = still running, 0 passed, 1 failed).
cat > "$main/tools/herdr/build.sh" <<'EOF'
#!/usr/bin/env bash
echo "$PWD $*" >> "$FAKE_LOG"
code="$(head -n1 "$FAKE_PLAN")"; sed -i 1d "$FAKE_PLAN"
case "$1" in full) echo "job J1 submitted" ;; esac
case "$code" in
  75) sleep 0.5; echo "still running: run  tools/herdr/build.sh wait J1" ;;
  0) echo "job J1: passed in 1 s"; echo "tests: 5 run, 0 failures, 0 errors, 0 skipped" ;;
  *) echo "job J1: failed in 1 s"; echo "FAILED a.FooTest > breaks(): boom" ;;
esac
exit "$code"
EOF
chmod +x "$main/tools/herdr/"*.sh
echo base > "$main/base.txt"
git -C "$main" add -A && git -C "$main" commit -qm base
for d in foo bar; do
  git -C "$main" switch -qc "agents/$d" master
  echo "$d" > "$main/$d.txt"; git -C "$main" add -A; git -C "$main" commit -qm "$d"
done
git -C "$main" switch -q master
# integrate.sh refuses a copy that differs from origin/master's (TLG-79): give the repo an origin with this copy.
git init -q --bare "$tmp/origin.git"
git -C "$main" remote add origin "$tmp/origin.git"
git -C "$main" push -q origin master
git -C "$main" worktree add -q -b agents/integrator "$tmp/skate-worktrees/integrator" master

# 1. From the integrator's own worktree: the integration worktree is the shared one, and the suite (FULL=1) runs there.
printf '75\n0\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$tmp/skate-worktrees/integrator" && FULL=1 BASE=master tools/herdr/integrate.sh r1 foo 2>&1)" || code=$?
wt="$tmp/skate-worktrees/integration"
check "run from a worktree uses ../skate-worktrees/integration (TLG-36)" '[[ -d "$wt" && ! -e "$tmp/skate-worktrees/skate-worktrees" ]]'
check "the agent branch is merged" '[[ -f "$wt/foo.txt" ]]'
check "build.sh full runs from the integration worktree" '[[ "$(sed -n 1p "$FAKE_LOG")" == "$wt full --wait-max "* ]]'
check "exit 75 is followed by build.sh wait on the same job" '[[ "$(sed -n 2p "$FAKE_LOG")" == "$wt wait J1 --wait-max "* ]]'
check "the result totals are printed and the exit is the result's" '[[ $code == 0 && "$out" == *"tests: 5 run"* ]]'

# 2. From the main checkout: the same worktree, switched to the new round.
printf '1\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$main" && FULL=1 BASE=master tools/herdr/integrate.sh r2 bar 2>&1)" || code=$?
check "run from the main checkout reuses the same worktree" '[[ "$(git -C "$wt" rev-parse --abbrev-ref HEAD)" == integration/r2 ]]'
check "a failed suite exits 1 and names the failure" '[[ $code == 1 && "$out" == *"FAILED a.FooTest"* ]]'

# 3. Still running past WAIT_MAX: exit 75 with the wait command.
printf '75\n%.0s' {1..20} > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$main" && FULL=1 WAIT_MAX=1 tools/herdr/integrate.sh r2 bar 2>&1)" || code=$?
check "past WAIT_MAX it exits 75 and says how to wait" '[[ $code == 75 && "$out" == *"build.sh wait J1"* ]]'

# 4. TLG-127: by default no build (the integrator runs GPU classes and guards, CI the units); SKIP_TESTS=1 beats FULL=1.
: > "$FAKE_LOG"
code=0; out="$(cd "$main" && tools/herdr/integrate.sh r2 bar 2>&1)" || code=$?
check "by default it merges and runs no build, not even build.sh full (TLG-127)" \
  '[[ $code == 0 && ! -s "$FAKE_LOG" && "$out" == *"no tests run (FULL=1 runs build.sh full)"* ]]'
code=0; (cd "$main" && FULL=1 SKIP_TESTS=1 tools/herdr/integrate.sh r2 bar 2>&1 >/dev/null) || code=$?
check "SKIP_TESTS=1 runs no build, even with FULL=1" '[[ $code == 0 && ! -s "$FAKE_LOG" ]]'

# 5. TLG-79: only a round name creates the branch from BASE and stops; no merge, no build.
: > "$FAKE_LOG"
code=0; out="$(cd "$main" && BASE=master tools/herdr/integrate.sh r0 2>&1)" || code=$?
check "a round name alone creates integration/r0 from BASE" \
  '[[ $code == 0 && "$(git -C "$wt" rev-parse --abbrev-ref HEAD)" == integration/r0 && "$(git -C "$main" rev-parse integration/r0)" == "$(git -C "$main" rev-parse master)" ]]'
check "a round name alone merges nothing and runs no build" '[[ ! -s "$FAKE_LOG" && "$out" == *"no domains merged"* ]]'
code=0; (cd "$main" && tools/herdr/integrate.sh r2 >/dev/null 2>&1) || code=$?
check "a round name alone switches to an existing round" '[[ $code == 0 && "$(git -C "$wt" rev-parse --abbrev-ref HEAD)" == integration/r2 ]]'

# 6. TLG-79: <domain>=<sha> merges that commit, not the branch tip.
git -C "$main" switch -qc agents/baz master
echo one > "$main/baz1.txt"; git -C "$main" add -A; git -C "$main" commit -qm baz1
first="$(git -C "$main" rev-parse HEAD)"
echo two > "$main/baz2.txt"; git -C "$main" add -A; git -C "$main" commit -qm baz2
git -C "$main" switch -q master
code=0; (cd "$main" && BASE=master SKIP_TESTS=1 tools/herdr/integrate.sh r3 "baz=${first:0:10}" >/dev/null 2>&1) || code=$?
check "baz=<sha> merges that commit only" '[[ $code == 0 && -f "$wt/baz1.txt" && ! -e "$wt/baz2.txt" ]]'
check "the merge message names the domain and the full sha" \
  '[[ "$(git -C "$wt" log -1 --format=%s)" == "Merge agents/baz at $first" && "$(git -C "$wt" rev-parse HEAD^2)" == "$first" ]]'
before="$(git -C "$wt" rev-parse HEAD)"
code=0; out="$(cd "$main" && SKIP_TESTS=1 tools/herdr/integrate.sh r3 "baz=$(git -C "$main" rev-parse agents/foo)" 2>&1)" || code=$?
check "a sha that is not on agents/<domain> is refused before any merge" \
  '[[ $code == 2 && "$out" == *"is not on agents/baz"* && "$(git -C "$wt" rev-parse HEAD)" == "$before" ]]'
code=0; out="$(cd "$main" && SKIP_TESTS=1 tools/herdr/integrate.sh r3 "baz=nope" 2>&1)" || code=$?
check "a sha that is not a commit is refused" '[[ $code == 2 && "$out" == *"is not a commit"* ]]'

# 7. TLG-79: a copy that differs from origin/master's integrate.sh refuses to run.
echo "# local edit" >> "$tmp/skate-worktrees/integrator/tools/herdr/integrate.sh"
: > "$FAKE_LOG"
code=0; out="$(cd "$tmp/skate-worktrees/integrator" && SKIP_TESTS=1 tools/herdr/integrate.sh r4 foo 2>&1)" || code=$?
check "a stale copy is refused and touches no branch" \
  '[[ $code == 2 && "$out" == *"stale integrate.sh"* ]] && ! git -C "$main" show-ref --quiet refs/heads/integration/r4'
git -C "$tmp/skate-worktrees/integrator" checkout -q -- tools/herdr/integrate.sh
git -C "$main" remote remove origin
code=0; out="$(cd "$main" && SKIP_TESTS=1 tools/herdr/integrate.sh r4 2>&1)" || code=$?
check "no origin/master copy to compare with is refused too" '[[ $code == 2 && "$out" == *"stale integrate.sh"* ]]'

((fails == 0)) && echo "integrate.test.sh: all passed" || { echo "integrate.test.sh: $fails failed"; exit 1; }
