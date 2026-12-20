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
# $FAKE_DIR/wait_times_out, the final wait (--until done) fails as a herdr timeout does.
d=$FAKE_DIR
echo "$*" >>"$d/calls.log"
case "$1 $2" in
  "agent get") echo "{\"agent_status\":\"$(cat "$d/state")\"}" ;;
  "agent prompt")
    if [[ $4 == /clear ]]; then echo idle >"$d/state"
    else printf '> %s\n' "$4" >>"$d/screen"; cat "$d/reply" >>"$d/screen"; cat "$d/final" >"$d/state"; fi ;;
  "agent send-keys") exit 0 ;;
  "agent wait") [[ -e $d/wait_never_working && $* == *"until working"* ]] && exit 1
    [[ -e $d/wait_times_out && $* == *"until done"* ]] && exit 1; exit 0 ;;
  "agent read") cat "$d/screen" ;;
  *) echo "unexpected: $*" >&2; exit 9 ;;
esac
FAKE
chmod +x "$work/herdr"
export HERDR="$work/herdr" FAKE_DIR="$work" DISPATCH_PAUSE=0

fail=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi; }

reset() { # $1 start state, $2 final state, $3 reply text
  : >"$work/calls.log"; rm -f "$work/wait_times_out" "$work/wait_never_working"
  echo "$1" >"$work/state"; echo "$2" >"$work/final"; printf '%b' "$3" >"$work/reply"
  # Older scrollback: a previous task's status lines and an older echo of the same prompt.
  printf '> Work on **TLG-80** now\n● DONE TLG-1: old task\n' >"$work/screen"
}
run() { set +e; out=$("$here/dispatch.sh" "$@" 2>&1); code=$?; set -e; }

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

exit $fail
