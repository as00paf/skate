#!/usr/bin/env bash
# Offline test of dispatch.sh (TLG-80): a fake herdr plays the agent's states and screen, so no herd is needed.
# Run: tools/herdr/dispatch.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

cat >"$work/herdr" <<'FAKE'
#!/usr/bin/env bash
# Fake herdr: state in $FAKE_DIR/state, screen in $FAKE_DIR/screen, calls logged. `agent prompt` with a task
# prompt switches to $FAKE_DIR/final after the run and appends $FAKE_DIR/reply to the screen. With
# $FAKE_DIR/wait_times_out, the final wait (--until done) fails as a herdr timeout does. $FAKE_DIR/footer is drawn
# under the screen; $FAKE_DIR/background holds how many more waits for working time out before the background run
# ends: the footer then clears, and $FAKE_DIR/later (when there) is what the woken agent writes.
d=$FAKE_DIR
echo "$*" >>"$d/calls.log"
case "$1 $2" in
  "agent list") jq -Rn '{result: {agents: [inputs | split(" ") | {name: .[0], agent_status: .[1]}]}}' <"$d/agents" ;;
  "agent get") echo "{\"agent_status\":\"$(cat "$d/state")\"}" ;;
  "agent prompt")
    if [[ $4 == /clear ]]; then echo idle >"$d/state"
    else printf '> %s\n' "$4" >>"$d/screen"; cat "$d/reply" >>"$d/screen"; cat "$d/final" >"$d/state"; fi ;;
  "agent send-keys") exit 0 ;;
  "agent wait")
    if [[ -e $d/background && $* == *"until working --until blocked"* ]]; then
      n=$(cat "$d/background")
      (( n > 0 )) && { echo $((n - 1)) >"$d/background"; exit 1; }
      rm "$d/background"; echo '  ⏵⏵ auto mode on (shift+tab to cycle)' >"$d/footer"
      [[ -e $d/later ]] || exit 1
      cat "$d/later" >>"$d/screen"; [[ ! -e $d/later_state ]] || cp "$d/later_state" "$d/state"; exit 0
    fi
    [[ -e $d/wait_never_working && $* == *"until working"* ]] && exit 1
    [[ -e $d/wait_times_out && $* == *"until done"* ]] && exit 1; exit 0 ;;
  "agent read") cat "$d/screen"; [[ ! -e $d/footer ]] || cat "$d/footer" ;;
  *) echo "unexpected: $*" >&2; exit 9 ;;
esac
FAKE
chmod +x "$work/herdr"
export HERDR="$work/herdr" FAKE_DIR="$work" DISPATCH_PAUSE=0

# Master check (TLG-155): a fake issues prints $FAKE_DIR/show (empty: no such task); a small repo stands in for
# the checkout. The TLG-64 replay: dep GUI-35 done, but its commit only on agents/gameui, and with it the file
# the task's Do names; TLG-75 merged into master.
cat >"$work/issues" <<'FAKE'
#!/usr/bin/env bash
echo "issues $*" >>"$FAKE_DIR/calls.log"
[[ -s $FAKE_DIR/show ]] || { echo "issues: $2: no such task" >&2; exit 1; }
cat "$FAKE_DIR/show"
FAKE
chmod +x "$work/issues"
export ISSUES="$work/issues" DISPATCH_REPO="$work/repo"
: >"$work/show"
(
  set -e
  g() { git -C "$work/repo" -c user.name=t -c user.email=t@t -c commit.gpgsign=false "$@" >/dev/null 2>&1; }
  git init -q -b master "$work/repo"
  mkdir -p "$work/repo/engine-runtime/ui" "$work/repo/docs"
  echo a >"$work/repo/docs/samples.md"; echo r >"$work/repo/engine-runtime/README.md"; g add -A; g commit -m "SMP-1: samples doc"
  g checkout -b agents/gameui
  echo b >"$work/repo/engine-runtime/ui/HintPanel.kt"; g add -A; g commit -m "GUI-35: hint panel widget"
  g checkout master; g checkout -b agents/tooling
  echo c >"$work/repo/docs/controls.md"; g add -A; g commit -m "TLG-75: control lines from bindings"
  g checkout master; g merge --no-ff agents/tooling -m "Merge agents/tooling"
)

fail=0 gate_failures=""
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi; }

reset() { # $1 start state, $2 final state, $3 reply text
  : >"$work/calls.log"; rm -f "$work/wait_times_out" "$work/wait_never_working" \
    "$work/footer" "$work/background" "$work/later" "$work/later_state"
  echo "$1" >"$work/state"; echo "$2" >"$work/final"; printf '%b' "$3" >"$work/reply"
  # Older scrollback: a previous task's status lines and an older echo of the same prompt.
  printf '> Work on **TLG-80** now\n● DONE TLG-1: old task\n' >"$work/screen"
}
run() { set +e; out=$("$here/dispatch.sh" "$@" 2>&1); code=$?; set -e; [[ $out != *"gate failed"* ]] || gate_failures+="$* "; }

reset done done 'working...\nNEEDS AST: a loader hook\n● DONE TLG-80: await works (tests: x)\n'
run --await skate-x "Work on **TLG-80** now"
check "done: exit 0" '[[ $code == 0 ]]'
check "done: prints new status lines" '[[ $out == *"NEEDS AST: a loader hook"* && $out == *"DONE TLG-80: await works (tests: x)"* ]]'
check "done: never older scrollback" '[[ $out != *"TLG-1"* ]]'
check "done: cleared first" 'grep -q "agent prompt skate-x /clear" "$work/calls.log"'
check "done: waits for working, then done/blocked" 'grep -q "until working" "$work/calls.log" && grep -q "until done --until blocked" "$work/calls.log"'

reset idle done 'I did things but forgot the line\n'
run --await skate-x "Work on **TLG-80** now"
check "no status line: exit 4, old line not reported" '[[ $code == 4 && $out != *"DONE TLG-1"* ]]'

reset idle done 'Tests run in the background.\n✻ Crunched for 53s · 1 shell still running\n'
echo '  ⏵⏵ auto mode on · 2 shells, 1 monitor · ↓ to manage' >"$work/footer"; echo 2 >"$work/background"
echo '● DONE TLG-80: reported after its run' >"$work/later"
run --await skate-x "Work on **TLG-80** now"
check "own background run: the first --await prints the later status line, exit 0" \
  '[[ $code == 0 && $out == *"DONE TLG-80: reported after its run"* ]]'

reset idle done 'Waiting for my run.\n✻ Crunched for 53s · 1 shell still running\n'; echo 1 >"$work/background"
echo '● DONE TLG-80: no footer' >"$work/later"
run --await skate-x "Work on **TLG-80** now"
check "own background run seen without a footer: exit 0" '[[ $code == 0 && $out == *"DONE TLG-80: no footer"* ]]'

reset idle done 'Waiting for my run.\n✻ Crunched for 53s · 1 shell still running\n'
echo '  ⏵⏵ auto mode on · 1 shell · ↓ to manage' >"$work/footer"; echo 1 >"$work/background"
run --await skate-x "Work on **TLG-80** now"
check "background run ended, agent never reported: exit 4 in spite of the old still-running line" \
  '[[ $code == 4 && $out == *"wrote no status line"* && ! -e $work/background ]]'

reset idle done 'Waiting for my run.\n'
echo '  ⏵⏵ auto mode on · 1 monitor · ↓ to manage' >"$work/footer"; echo 0 >"$work/background"
echo 'Allow this command?' >"$work/later"; echo blocked >"$work/later_state"
run --await skate-x "Work on **TLG-80** now"
check "blocked after its background run: exit 3" '[[ $code == 3 && $out == *"Allow this command?"* ]]'

reset idle done 'Waiting for my run.\n'
echo '  ⏵⏵ auto mode on · 1 shell · ↓ to manage' >"$work/footer"; echo 100000 >"$work/background"
AWAIT_TIMEOUT_MS=1000 run --await skate-x "Work on **TLG-80** now"
check "background run outlasts the wait: exit 5" '[[ $code == 5 && $out == *"still waits for its own background run"* ]]'

reset idle done 'Ran 3 shell commands\n'
echo '  ⏵⏵ auto mode on (shift+tab to cycle)' >"$work/footer"
run --await skate-x "Work on **TLG-80** now"
check "nothing running: exit 4 at once" '[[ $code == 4 ]] && ! grep -q "until working --until blocked" "$work/calls.log"'

reset idle blocked 'Allow this command?\n'
run --await skate-x "Work on **TLG-80** now"
check "blocked: exit 3 with screen" '[[ $code == 3 && $out == *"Allow this command?"* ]]'

reset working done ''
run --await skate-x "Work on **TLG-80** now"
check "working agent refused" '[[ $code == 2 ]] && ! grep -q "agent prompt" "$work/calls.log"'

reset done done 'BLOCKED TLG-80: needs design\n'
run --await --keep skate-x "Work on **TLG-80** now"
check "--keep skips /clear and reports BLOCKED line" '[[ $code == 0 && $out == *"BLOCKED TLG-80: needs design"* ]] && ! grep -q /clear "$work/calls.log"'

reset idle done '  DONE TLG-80: indented by the UI (tests: x)\n'
run --await skate-x "Work on **TLG-80** now"
check "indented status line: exit 0, line printed" '[[ $code == 0 && $out == *"DONE TLG-80: indented by the UI"* ]]'

reset idle done '● DONE 60b-40-qa: round merged, PR #215\n  NEEDS QA: a flaky test\n'
run --await skate-integrator "Integrate round 60b-40"
check "round name (skate-integrator): exit 0, lines printed" \
  '[[ $code == 0 && $out == *"DONE 60b-40-qa: round merged"* && $out == *"NEEDS QA: a flaky test"* ]]'

reset idle done 'DONE: no ID\nDONE TLG-80 no colon\n'
run --await skate-x "Work on **TLG-80** now"
check "malformed lines are not status lines: exit 4" '[[ $code == 4 ]]'

reset idle working 'still compiling...\n'
touch "$work/wait_times_out"
AWAIT_TIMEOUT_MS=120000 run --await skate-x "Work on **TLG-80** now"
check "timeout while working: exit 5 with a still-working line" \
  '[[ $code == 5 && $out == *"skate-x still working after 2 min (not a failure)"* ]]'
check "timeout while working: no status lines, no failure text" '[[ $out != *"DONE"* && $out != *"failed"* ]]'

reset idle done ''
touch "$work/wait_times_out"; echo "" >"$work/final"
run --await skate-x "Work on **TLG-80** now"
check "wait failed and agent gone: exit 1" '[[ $code == 1 && $out == *"failed (status: not running)"* ]]'

reset "" done ''
run --await skate-x "Work on **TLG-80** now"
check "agent not running: exit 2 with a message" '[[ $code == 2 && $out == *"skate-x is not running"* ]]'

reset idle done 'DONE TLG-80: x\n'
run --await skate-x "Work on **TLG-80** now"
check "default timeout is 3 h" 'grep -q "until idle --timeout 10800000" "$work/calls.log"'

reset idle done 'DONE TLG-80: x\n'
run skate-x "Work on **TLG-80** now"
check "without --await: no wait for completion" '[[ $code == 0 ]] && ! grep -q "until done" "$work/calls.log"'
check "without --await: agent told to prompt the lead" 'grep -q "herdr agent prompt skate-lead" "$work/calls.log"'
check "--await: no lead instruction" '! { reset idle done "DONE TLG-80: x\n"; run --await skate-x "Work on **TLG-80** now"; grep -q "prompt skate-lead" "$work/calls.log"; }'

reset idle done 'DONE TLG-80: submitted\n'
touch "$work/wait_never_working"
run skate-x "Work on **TLG-80** now"
check "prompt left unsubmitted: Enter pressed once" '[[ $code == 0 && $(grep -c "send-keys skate-x enter" "$work/calls.log") == 1 ]]'

reset idle done 'DONE TLG-80: fine\n'
run skate-x "Work on **TLG-80** now"
check "prompt submitted normally: no Enter" '! grep -q send-keys "$work/calls.log"'

tlg64_show='- [ ] **TLG-64** `P2` Brief instructions in every template'"'"'s game UI
  - Do: every template shows engine-runtime/ui/HintPanel.kt hints; see docs/samples.md and tools/herdr/** (agents/gameui).
  - Done when: every template shows instructions on Play.
  - Deps: GUI-35 (done), TLG-75 (done)'

reset idle done 'DONE TLG-64: x\n'; printf '%s\n' "$tlg64_show" >"$work/show"
run skate-samples "Work on **TLG-64** (instructions), see GUI-35."
check "TLG-64 replay: warns that dep GUI-35 is only on agents/gameui" \
  '[[ $code == 0 && $out == *"warning: TLG-64 dep GUI-35: its commit "*" (GUI-35: hint panel widget) is on agents/gameui, not on master"* ]]'
check "TLG-64 replay: warns that the Do names a file master lacks, and where it is" \
  '[[ $out == *"warning: TLG-64 names engine-runtime/ui/HintPanel.kt, which master lacks (on agents/gameui)"* ]]'
check "TLG-64 replay: no warning for the merged dep, master paths, globs or branch names" \
  '[[ $out != *TLG-75* && $out != *docs/samples.md* && $out != *tools/herdr* && $out != *"names agents/"* ]]'
check "TLG-64 replay: warnings come before the prompt is sent, and it is still sent" \
  '[[ $out == *"warning"*"dispatched to skate-samples"* ]] && grep -q "agent prompt skate-samples Work on" "$work/calls.log"'
check "TLG-64 replay: reads the task named in bold, not a later ID" 'grep -q "issues show TLG-64$" "$work/calls.log"'

reset idle done 'DONE TLG-64: x\n'; printf '%s\n' "$tlg64_show" >"$work/show"
run --no-check skate-samples "Work on **TLG-64** now"
check "--no-check: no warning, tracker not read" '[[ $code == 0 && $out != *warning* ]] && ! grep -q "issues show" "$work/calls.log"'

reset idle done 'DONE TLG-9: x\n'
printf '%s\n' '- [ ] **TLG-9** `P2` Fine task' '  - Do: edit docs/samples.md and docs/new-guide.md.' '  - Deps: TLG-75 (done), GUI-36 (doing)' >"$work/show"
run skate-x "Work on **TLG-9b** (slice b)"
check "slice ID: reads the task; a not-done dep warns; a new file is flagged as such" \
  '[[ $out == *"TLG-9 dep GUI-36 is doing"* && $out == *"names docs/new-guide.md, which master lacks (a new file?)"* ]] && grep -q "issues show TLG-9$" "$work/calls.log"'
check "slice ID: no warning for the merged dep or a master path" '[[ $out != *TLG-75* && $out != *"names docs/samples.md"* ]]'

reset idle done 'DONE 60b-40-qa: x\n'; printf '%s\n' "$tlg64_show" >"$work/show"
run skate-integrator "Integrate round 60b-40"
check "no task ID in the prompt: no check" '[[ $code == 0 && $out != *warning* ]] && ! grep -q "issues show" "$work/calls.log"'

reset idle done 'DONE TLG-80: x\n'; : >"$work/show"
run skate-x "Work on **TLG-80** now"
check "unknown task: no warning, still sent" '[[ $code == 0 && $out != *warning* && $out == *"dispatched to skate-x"* ]]'

reset idle done 'DONE TLG-64: x\n'; printf '%s\n' "$tlg64_show" >"$work/show"
start=$(date +%s%N); run --keep skate-samples "Work on **TLG-64** now"; ms=$(( ($(date +%s%N) - start) / 1000000 ))
check "master check stays fast (${ms} ms, under 2 s with --keep)" '(( ms < 2000 ))'

# Landing gate (TLG-184): a repo with landing, one branch per agent. unland <domain> <subject> commits work of its own.
export DISPATCH_REPO="$work/skate" SKATE_LANDING_HOME="$work/landing"
g() { git -C "$DISPATCH_REPO" -c user.name=t -c user.email=t@t -c commit.gpgsign=false "$@" >/dev/null 2>&1; }
unland() {
  g switch "agents/$1" || g switch -c "agents/$1" master
  mkdir -p "$(dirname "$DISPATCH_REPO/${3:-$1.txt}")"; echo "$2" >>"$DISPATCH_REPO/${3:-$1.txt}"; g add -A; g commit -m "$2"; g switch master
}
new_repo() {
  rm -rf "$DISPATCH_REPO" "$SKATE_LANDING_HOME"; git init -q -b master "$DISPATCH_REPO"
  echo base >"$DISPATCH_REPO/base.txt"; g add -A; g commit -m base; g branch landing; g branch agents/x
  reset idle done 'DONE TLG-80: x\n'; : >"$work/agents"; : >"$work/show"
}
refused() { [[ $code == 2 && $out == *"$1"* ]] && ! grep -q "agent prompt" "$work/calls.log"; }

new_repo; unland x "REN-1: finished"
run skate-x "Work on **REN-2** (it builds on REN-1)"
check "unlanded work: refused before /clear, names the task and the way out" \
  'refused "work that is not on landing: REN-1" && [[ $out == *"land.sh "* && $out == *"--keep skate-x"* ]]'
echo paused >"$DISPATCH_REPO/uncommitted.txt"
run --keep skate-x "Go on with **REN-1**"
check "--keep passes" '[[ $code == 0 ]]'
run skate-x "Work on **REN-1**, slice 2"
check "the same task goes on; told to start from landing" \
  '[[ $code == 0 ]] && grep -q "slice 2 Start from landing, not master" "$work/calls.log"'
reset idle done 'DONE TLG-80: x\n'; printf '%s\n' '- [ ] **REN-3** `P1` x' >"$work/show"
run --lost-work skate-x "Work on **REN-3**"
check "--lost-work refused for a P1" 'refused "for a P0 task"'
printf '%s\n' '- [ ] **REN-3** `P0` x' >"$work/show"
run --lost-work skate-x "Work on **REN-3**"
check "--lost-work passes for a P0" '[[ $code == 0 ]]'

# As agents/render: its commit is on landing under another hash; then a merge and nothing else of its own.
g switch landing; g commit --allow-empty -m other; g cherry-pick agents/x; g switch master
g switch agents/x; g merge --no-ff -m "Merge landing" landing; g switch master
reset idle done 'DONE TLG-80: x\n'
run skate-x "Work on **REN-2**"
check "work landed under another hash, and merge commits: passes" '[[ $code == 0 ]]'
unland x "REN-4: one"; unland x "REN-4: two"
g switch landing; g merge --squash agents/x; g commit -m squashed; g switch master
run skate-x "Work on **REN-5**"
check "work landed squashed: passes" '[[ $code == 0 ]]'
unland x "REN-6: design note" docs/design/REN-6.md
run skate-x "Work on **REN-5**"
check "a design note waits for approval, not to land: passes" '[[ $code == 0 ]]'

new_repo; unland x "REN-1: finished"
g switch landing
g merge --no-ff -m "Land REN-1" -m "Landed-From: agents/x
Landed-Commit: $(git -C "$DISPATCH_REPO" rev-parse agents/x)
Landed-Task: REN-1" agents/x
g revert -m 1 --no-commit HEAD; g commit -m "Revert REN-1" -m "Reverted-Landing: $(git -C "$DISPATCH_REPO" rev-parse HEAD)"; g switch master
run skate-x "Work on **REN-2**"
check "a reverted landing: refused, says how to bring it back" 'refused "landing of REN-1 was reverted" && [[ $out == *"git revert"* ]]'
run skate-x "Work on **REN-1**: fix it and land it again"
check "a reverted landing: its fix passes" '[[ $code == 0 ]]'

new_repo
for n in 1 2 3 4; do unland a "REN-$n: x"; unland b "AUD-$n: x"; done
run skate-x "Work on **GUI-1**"
check "8 finished tasks wait to land: refused for anyone, lists them" 'refused "8 finished tasks wait to land" && [[ $out == *"skate-b: AUD-1, AUD-2"* ]]'
run skate-integrator "Look after landing"
check "8 waiting: the integrator passes, and is not told to merge" '[[ $code == 0 ]] && ! grep -q "Start from landing" "$work/calls.log"'
reset idle done 'DONE CB-1: x\n'
run skate-modeler "Work on **CB-1**"
check "8 waiting: the modeler passes, and is not told to merge" '[[ $code == 0 ]] && ! grep -q "Start from landing" "$work/calls.log"'
echo "skate-a working" >"$work/agents"; reset idle done 'DONE TLG-80: x\n'
run skate-x "Work on **GUI-1**"
check "commits of a working agent are not finished: passes" '[[ $code == 0 ]]'

new_repo
printf 'skate-%s working\n' lead integrator gamedev modeler ux-reviewer a b c d e >"$work/agents"; echo "skate-f idle" >>"$work/agents"
run skate-x "Work on **GUI-1**"
check "five coding agents work: a sixth passes" '[[ $code == 0 ]]'
echo "skate-qa blocked" >>"$work/agents"; reset idle done 'DONE TLG-80: x\n'
run skate-x "Work on **GUI-1**"
check "six work: a seventh is refused" 'refused "6 coding agents work already" && [[ $out == *"skate-a, skate-b"* ]]'
printf 'skate-%s working\n' a b c d e f >"$work/agents"
run skate-qa "Review the diff of **GUI-1**"
check "six work: a QA review passes" '[[ $code == 0 ]]'
printf 'skate-%s working\n' a b c d e qa >"$work/agents"; reset idle done 'DONE TLG-80: x\n'
run skate-x "Work on **GUI-1**"
check "a QA agent that reviews is no coding agent" '[[ $code == 0 ]]'

check "the gate itself never failed above" '[[ -z $gate_failures ]]'
new_repo; unland x "REN-1: finished"
sed -i 's/"agent list") .*/"agent list") echo broken ;;/' "$work/herdr"
run --no-check skate-x "Work on **REN-2**"
check "a gate that fails itself warns and lets the prompt through" '[[ $code == 0 && $out == *"landing gate failed"* ]]'

exit $fail
