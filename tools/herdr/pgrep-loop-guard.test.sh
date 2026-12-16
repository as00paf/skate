#!/usr/bin/env bash
# Offline test of pgrep-loop-guard.py, the PreToolUse hook that refuses pgrep -f wait loops (TLG-101), and of its
# registration in .claude/settings.json. Needs bash, python3 and jq. Run: tools/herdr/pgrep-loop-guard.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

run() { jq -n --arg c "$1" '{tool_name: "Bash", tool_input: {command: $c}}' | python3 -I -B "$here/pgrep-loop-guard.py"; }
denied() { [[ $(jq -r '.hookSpecificOutput.permissionDecision' <<<"$1" 2>/dev/null) == deny ]]; }
refuses() {
  local out; out=$(run "$2")
  if denied "$out"; then pass "refuses: $1"; else fail "refuses: $1 (got: ${out:-nothing})"; fi
}
allows() {
  local out; out=$(run "$2")
  if [[ -z $out ]]; then pass "allows: $1"; else fail "allows: $1 (got: $out)"; fi
}

# The two recorded commands (skate-qa, 2026-12-15; skate-integrator, round 60b-35).
refuses "skate-qa's git merge wait" \
  'until ! pgrep -f "git merge" >/dev/null; do sleep 3; done; cat /tmp/x/tasks/b5dn2cet7.output; git log --oneline -1; git status --short | head'
refuses "skate-integrator's build.sh gpu wait" \
  'until ! pgrep -f "build.sh gpu" >/dev/null; do sleep 15; done; cat /tmp/x/tasks/bwhwihlid.output | tail -12'
refuses "while loop" 'while pgrep -f "git status --short" >/dev/null; do sleep 3; done; git merge --no-ff agents/x'
refuses "pgrep -af" "until ! pgrep -af 'integrate.sh 60b-35'; do sleep 15; done"
refuses "pgrep --full" "until ! pgrep --full 'integrate.sh 60b-35'; do sleep 15; done"
refuses "option after the pattern" 'until ! pgrep -f "git merge master --no-edit" -P 670583 >/dev/null; do sleep 3; done'
refuses "pgrep behind &&" 'until [ -s "$f" ] && ! pgrep -f "build.sh test --module tools:cli" >/dev/null; do sleep 5; done'
refuses "pgrep in a command substitution" 'until ! kill -0 $(pgrep -f "integrate.sh 60b-31" | head -1) 2>/dev/null; do sleep 10; done'
refuses "pgrep by path" 'until ! /usr/bin/pgrep -f "git merge"; do sleep 2; done'
refuses "one escaped, one not" "until ! pgrep -f '[g]it merge' && ! pgrep -f 'git reset -q --hard'; do sleep 5; done"
out=$(run 'until ! pgrep -f "git merge" >/dev/null; do sleep 3; done')
reason=$(jq -r '.hookSpecificOutput.permissionDecisionReason' <<<"$out")
if [[ $reason == *"build.sh wait"* && $reason == *MERGE_HEAD* && $reason == *"[g]it merge"* && $reason == *"'git merge'"* ]]; then
  pass "the reason names the pattern and the ways to wait on state"
else
  fail "reason: $reason"
fi

allows "bracket-escaped pattern" "until ! pgrep -f '[g]it merge' >/dev/null; do sleep 3; done; git status --short"
allows "one-off pgrep -f without a loop" 'pgrep -af "git merge"; git status --short'
allows "build.sh wait" 'tools/herdr/build.sh wait 20261215-004200'
allows "loop on plain pgrep (name match)" 'while pgrep gradle >/dev/null; do sleep 5; done'
allows "loop on state" 'until ! git rev-parse -q --verify MERGE_HEAD >/dev/null; do sleep 3; done'
allows "pgrep and until only inside a quoted string" \
  "python3 -c 'if \"pgrep\" in cmd and (\"until\" in cmd or \"while\" in cmd): print(cmd)' f.jsonl"
allows "grep for the text" "grep -rhoE 'until ! pgrep -f [^;]*' ~/.claude/projects"
allows "unbalanced quotes" 'until ! pgrep -f "git merge; do sleep 3; done'
if out=$(printf 'not json' | python3 -I -B "$here/pgrep-loop-guard.py") && [[ -z $out ]]; then
  pass "allows: input that is not JSON"
else
  fail "allows: input that is not JSON"
fi

if jq -e '.hooks.PreToolUse[] | select(.matcher | split("|") | index("Bash")) | .hooks[]
          | select(.command | contains("tools/herdr/pgrep-loop-guard.py"))' "$repo/.claude/settings.json" >/dev/null; then
  pass "settings.json registers the hook for Bash"
else
  fail "settings.json registers the hook for Bash"
fi

if ((fails)); then echo "$fails failed" >&2; exit 1; fi
echo "all passed"
