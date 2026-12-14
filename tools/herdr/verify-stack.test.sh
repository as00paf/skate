#!/usr/bin/env bash
# Offline tests of verify-stack.sh (TLG-81) in a throwaway repo with a fake build.sh. Run: tools/herdr/verify-stack.test.sh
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
cp "$here/verify-stack.sh" "$main/tools/herdr/verify-stack.sh"
# Fake client: logs "<cwd> <part file> <args>" (the part file names the checked-out part), then follows the next line
# of $FAKE_PLAN (75 = still running, 0 passed, 1 failed, 70 host failure); an empty plan passes.
cat > "$main/tools/herdr/build.sh" <<'EOF'
#!/usr/bin/env bash
echo "$PWD $(cat part.txt) $*" >> "$FAKE_LOG"
code="$(head -n1 "$FAKE_PLAN")"; sed -i 1d "$FAKE_PLAN"; code="${code:-0}"
[[ "$1" == wait ]] || echo "job J$(wc -l < "$FAKE_LOG") submitted"
case "$code" in
  75) sleep 0.4; echo "still running: run  tools/herdr/build.sh wait J1" ;;
  0) echo "job: passed in 1 s" ;;
  *) echo "job: failed in 1 s"; echo "FAILED a.FooTest > breaks(): boom" ;;
esac
exit "$code"
EOF
chmod +x "$main/tools/herdr/"*.sh
echo base > "$main/part.txt"
git -C "$main" add -A && git -C "$main" commit -qm base
git -C "$main" switch -qc stack/p1 master
echo p1 > "$main/part.txt"; git -C "$main" commit -qam p1
git -C "$main" switch -qc stack/p2
echo p2 > "$main/part.txt"; git -C "$main" commit -qam p2
git -C "$main" switch -q master
wt="$tmp/skate-worktrees/verify-stack"
run() { code=0; out="$(cd "$main" && "$@" 2>&1)" || code=$?; }

# 1. Every part, bottom first: compile then the guards, each on its own checkout in the verify worktree.
: > "$FAKE_PLAN"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1 stack/p2
check "all parts pass: exit 0 and a summary" '[[ $code == 0 && "$out" == *"stack verified: 2 part(s)"* ]]'
check "builds run in ../skate-worktrees/verify-stack on a detached HEAD" \
  '[[ "$(cut -d" " -f1 "$FAKE_LOG" | sort -u)" == "$wt" ]] && ! git -C "$wt" symbolic-ref -q HEAD >/dev/null'
check "part 1 compiles, then runs the default guards, then part 2" \
  '[[ "$(cut -d" " -f2- "$FAKE_LOG")" == "p1 compile --wait-max "*"
p1 test --tests com.pafoid.skate.architecture.* --tests *CoverageTest --wait-max "*"
p2 compile --wait-max "*"
p2 test --tests com.pafoid.skate.architecture.* --tests *CoverageTest --wait-max "* ]]'

# 2. The first failing part stops the run and is named; later parts are not built.
printf '0\n1\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1 stack/p2
check "a failing guard run exits 1 and names the part and the step" \
  '[[ $code == 1 && "$out" == *"FAILED part 1/2 '"'"'stack/p1'"'"'"*": guards"* && "$out" == *"FAILED a.FooTest"* ]]'
check "no part after the failing one is built" '[[ $(wc -l < "$FAKE_LOG") == 2 ]] && ! grep -q " p2 " "$FAKE_LOG"'
printf '0\n0\n1\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1 stack/p2
check "a compile failure in part 2 is named as such" '[[ $code == 1 && "$out" == *"FAILED part 2/2 '"'"'stack/p2'"'"'"*": compile"* ]]'

# 3. Exit 75 is followed by build.sh wait on the same job; past WAIT_MAX it stops with a resume command.
printf '75\n0\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1
check "exit 75 is followed by build.sh wait on the job" '[[ $code == 0 && "$(sed -n 2p "$FAKE_LOG")" == "$wt p1 wait J1 --wait-max "* ]]'
{ printf '0\n0\n'; printf '75\n%.0s' {1..20}; } > "$FAKE_PLAN"; : > "$FAKE_LOG"
run env WAIT_MAX=1 tools/herdr/verify-stack.sh stack/p1 stack/p2
check "past WAIT_MAX it exits 75 with the wait and the resume from the running part" \
  '[[ $code == 75 && "$out" == *"build.sh wait J3"* && "$out" == *"verify-stack.sh stack/p2"* && "$out" != *"verify-stack.sh stack/p1 "* ]]'

# 4. A build host failure is passed through, not reported as the part's failure.
printf '70\n' > "$FAKE_PLAN"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1
check "exit 70 passes through" '[[ $code == 70 && "$out" == *"STOPPED part 1/1"* && "$out" != *FAILED\ part* ]]'

# 5. GUARDS overrides the patterns.
: > "$FAKE_PLAN"; : > "$FAKE_LOG"
run env GUARDS="a.B c.*" tools/herdr/verify-stack.sh stack/p1
check "GUARDS replaces the default patterns" '[[ $code == 0 && "$(sed -n 2p "$FAKE_LOG")" == "$wt p1 test --tests a.B --tests c.* --wait-max "* ]]'
run env GUARDS="" tools/herdr/verify-stack.sh stack/p1
check "an empty GUARDS is refused" '[[ $code == 2 ]]'

# 6. Bad arguments change nothing; parts out of order only warn.
: > "$FAKE_LOG"
before="$(git -C "$wt" rev-parse HEAD)"
run tools/herdr/verify-stack.sh stack/p1 nope
check "a part that is not a commit is refused before any checkout or build" \
  '[[ $code == 2 && "$out" == *"bad part '"'"'nope'"'"'"* && ! -s "$FAKE_LOG" && "$(git -C "$wt" rev-parse HEAD)" == "$before" ]]'
run tools/herdr/verify-stack.sh stack/p2 stack/p1
check "parts out of stack order warn but are still verified" '[[ $code == 0 && "$out" == *"warning: '"'"'stack/p2'"'"' is not an ancestor"* ]]'
run tools/herdr/verify-stack.sh
check "no part prints the usage and exits 2" '[[ $code == 2 && "$out" == *"verify-stack.sh <part>"* ]]'

# 7. Uncommitted changes in the verify worktree are never overwritten.
echo junk > "$wt/junk.txt"; : > "$FAKE_LOG"
run tools/herdr/verify-stack.sh stack/p1
check "a dirty verify worktree is refused" '[[ $code == 2 && "$out" == *"uncommitted changes"* && ! -s "$FAKE_LOG" ]]'
rm "$wt/junk.txt"

# 8. From another worktree the verify worktree is still the main checkout's sibling.
git -C "$main" worktree add -q -b agents/integrator "$tmp/skate-worktrees/integrator" master
: > "$FAKE_LOG"
code=0; out="$(cd "$tmp/skate-worktrees/integrator" && tools/herdr/verify-stack.sh stack/p1 2>&1)" || code=$?
check "run from a worktree uses ../skate-worktrees/verify-stack" \
  '[[ $code == 0 && "$(cut -d" " -f1 "$FAKE_LOG" | sort -u)" == "$wt" && ! -e "$tmp/skate-worktrees/skate-worktrees" ]]'

((fails == 0)) && echo "verify-stack.test.sh: all passed" || { echo "verify-stack.test.sh: $fails failed"; exit 1; }
