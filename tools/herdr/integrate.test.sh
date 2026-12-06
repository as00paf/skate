#!/usr/bin/env bash
# Offline tests of integrate.sh (TLG-36, TLG-37) in a throwaway repo with a fake build.sh. Run: tools/herdr/integrate.test.sh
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
git -C "$main" worktree add -q -b agents/integrator "$tmp/skate-worktrees/integrator" master

# 1. From the integrator's own worktree: the integration worktree is the shared one, and the suite runs there.
printf '75\n0\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$tmp/skate-worktrees/integrator" && BASE=master tools/herdr/integrate.sh r1 foo 2>&1)" || code=$?
wt="$tmp/skate-worktrees/integration"
check "run from a worktree uses ../skate-worktrees/integration (TLG-36)" '[[ -d "$wt" && ! -e "$tmp/skate-worktrees/skate-worktrees" ]]'
check "the agent branch is merged" '[[ -f "$wt/foo.txt" ]]'
check "build.sh full runs from the integration worktree" '[[ "$(sed -n 1p "$FAKE_LOG")" == "$wt full --wait-max "* ]]'
check "exit 75 is followed by build.sh wait on the same job" '[[ "$(sed -n 2p "$FAKE_LOG")" == "$wt wait J1 --wait-max "* ]]'
check "the result totals are printed and the exit is the result's" '[[ $code == 0 && "$out" == *"tests: 5 run"* ]]'

# 2. From the main checkout: the same worktree, switched to the new round.
printf '1\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$main" && BASE=master tools/herdr/integrate.sh r2 bar 2>&1)" || code=$?
check "run from the main checkout reuses the same worktree" '[[ "$(git -C "$wt" rev-parse --abbrev-ref HEAD)" == integration/r2 ]]'
check "a failed suite exits 1 and names the failure" '[[ $code == 1 && "$out" == *"FAILED a.FooTest"* ]]'

# 3. Still running past WAIT_MAX: exit 75 with the wait command.
printf '75\n%.0s' {1..20} > "$FAKE_PLAN"; : > "$FAKE_LOG"
code=0; out="$(cd "$main" && WAIT_MAX=1 tools/herdr/integrate.sh r2 bar 2>&1)" || code=$?
check "past WAIT_MAX it exits 75 and says how to wait" '[[ $code == 75 && "$out" == *"build.sh wait J1"* ]]'

# 4. SKIP_TESTS: no build.
: > "$FAKE_LOG"
code=0; (cd "$main" && SKIP_TESTS=1 tools/herdr/integrate.sh r2 bar 2>&1 >/dev/null) || code=$?
check "SKIP_TESTS=1 runs no build" '[[ $code == 0 && ! -s "$FAKE_LOG" ]]'

((fails == 0)) && echo "integrate.test.sh: all passed" || { echo "integrate.test.sh: $fails failed"; exit 1; }
