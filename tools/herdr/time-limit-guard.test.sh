#!/usr/bin/env bash
# Offline test of time-limit-guard.py, the PreToolUse hook that refuses build.sh wrapped in timeout and git merges under
# the short tool limit (TLG-157), and of its registration in .claude/settings.json. Needs bash, python3 and jq.
# Run: tools/herdr/time-limit-guard.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

# run <command> [<extra tool_input JSON>]
run() {
  local extra=${2:-}
  jq -n --arg c "$1" --argjson e "${extra:-{\}}" '{tool_name: "Bash", tool_input: ({command: $c} + $e)}' |
    python3 -I -B "$here/time-limit-guard.py"
}
# refuses build|merge <name> <command> [<extra>]
refuses() {
  local out reason want
  out=$(run "$3" "${4:-}")
  reason=$(jq -r 'select(.hookSpecificOutput.permissionDecision == "deny") | .hookSpecificOutput.permissionDecisionReason' <<<"$out")
  [[ $1 == build ]] && want="never wrap tools/herdr/build.sh" || want="a git merge in these worktrees"
  if [[ $reason == *"$want"* ]]; then pass "refuses: $2"; else fail "refuses: $2 (got: ${out:-nothing})"; fi
}
allows() {
  local out
  if out=$(run "$2" "${3:-}") && [[ -z $out ]]; then pass "allows: $1"; else fail "allows: $1 (got: $out)"; fi
}
long='{"timeout": 600000}'
background='{"run_in_background": true}'

# Recorded commands (observations 0179, 0200, 0222, 0223, 0226, 0241 and the session logs).
refuses build "recorded: timeout 590 compile" 'timeout 590 tools/herdr/build.sh compile'
refuses build "recorded: timeout 5 compile to submit without waiting" \
  'tools/herdr/build.sh cancel 20261221-195255-render-2467 2>&1 | tail -2; timeout 5 tools/herdr/build.sh compile --wait-max 1 2>&1 | tail -3'
refuses build "recorded: after cd, piped, with the long tool timeout" \
  'cd /mnt/c/workspace/kotlin/skate-worktrees/samples && timeout 590 tools/herdr/build.sh test --module tools:cli --tests "com.pafoid.skate.cli.FallingBlocksMenuTest" 2>&1 | tail -30' "$long"
refuses build "recorded: in the background" \
  'cd /mnt/c/workspace/kotlin/skate-worktrees/cli; timeout 590 tools/herdr/build.sh test --module tools:mcp 2>&1 | tail -5' "$background"
refuses build "recorded: around build.sh wait" 'timeout 560 tools/herdr/build.sh wait 20261217-212314-cli-84c9 2>&1 | tail -8'
refuses build "recorded: after a heredoc" $'cat > a.kt <<\'EOF\'\nval s = "it\'s"\nEOF\ntimeout 590 tools/herdr/build.sh test --tests "a.B"'
# Recorded merges (observations 0124, 0189, 0190 and the session logs).
refuses merge "recorded: two merges in one call" 'git merge master; git merge 43e68026d'
refuses merge "recorded: merge behind other commands" \
  'git fetch -q 2>/dev/null; git log --oneline -1 master; git merge master --no-edit 2>&1 | tail -3; issues show AND-17'
refuses merge "recorded: quoted message" \
  "cd /mnt/c/x; git merge master -q -m \"Merge branch 'master' into agents/android\" 2>&1 | tail -3"

refuses build "timeout options" 'timeout -k 5 --signal=INT --foreground 590s ./tools/herdr/build.sh gpu --tests a.B'
refuses build "absolute paths" '/usr/bin/timeout 590 /mnt/c/workspace/kotlin/skate/tools/herdr/build.sh full'
refuses build "bash as the interpreter" 'timeout 590 bash tools/herdr/build.sh full'
refuses build "bash -c" "timeout 590 bash -c 'cd x && tools/herdr/build.sh full'"
refuses build "assignment and env" 'A=1 env B=2 timeout 590 tools/herdr/build.sh full'
refuses build "command substitution in quotes" 'echo "result: $(timeout 590 tools/herdr/build.sh compile)"'
refuses build "backticks" 'x=`timeout 590 tools/herdr/build.sh compile`'
refuses build "line continuation" $'timeout 590 \\\n  tools/herdr/build.sh compile'
refuses build "ping first, then a build" 'timeout 20 tools/herdr/build.sh ping && timeout 590 tools/herdr/build.sh full'
refuses merge "git -C" 'git -C ../render merge origin/master'
refuses merge "other global options" 'git -c merge.renames=false --no-pager merge origin/master'
refuses merge "tool timeout too short" 'git merge origin/master' '{"timeout": 590000}'
refuses merge "run_in_background false" 'git merge origin/master' '{"run_in_background": false}'
refuses merge "in an if" 'if ! git merge --no-ff agents/x; then git status; fi'
refuses merge "on its own line after a comment" $'# don\'t wait\ngit fetch\ngit merge origin/master'
refuses merge "in a subshell" '(cd ../render && git merge master)'
refuses merge "under the shell timeout" 'timeout 590 git merge master'

allows "plain build.sh" 'tools/herdr/build.sh test --tests "com.pafoid.skate.cli.*"'
allows "plain build.sh with the long timeout" 'tools/herdr/build.sh full 2>&1 | tail -5' "$long"
allows "timeout 20 build.sh ping" 'timeout 20 tools/herdr/build.sh ping; echo "exit $?"'
allows "timeout build.sh status" 'timeout 20 tools/herdr/build.sh status'
allows "timeout build.sh log" 'timeout 20 tools/herdr/build.sh log 20261217-1 --failed'
allows "timeout on another command, then build.sh" 'timeout 20 gh pr view; tools/herdr/build.sh compile'
allows "another project's build.sh" 'timeout 60 third_party/lib/build.sh all'
allows "reading build.sh under timeout" 'timeout 5 grep -n wait tools/herdr/build.sh'
allows "merge with the long timeout" 'git merge origin/master' "$long"
allows "merge in the background" 'git -C ../render merge origin/master' "$background"
for option in --abort --continue --quit; do allows "git merge $option" "git merge $option"; done
allows "git merge-base" 'git merge-base --is-ancestor master HEAD'
allows "git merge-tree" 'git merge-tree --write-tree master HEAD'
allows "git log --merges and a branch named merge" 'git log --merges -3; git checkout merge'

allows "commit message" 'git commit -m "TLG-157: refuse timeout 590 tools/herdr/build.sh and git merge; git merge master"'
allows "commit message in a heredoc substitution" \
  $'git commit -m "$(cat <<\'EOF\'\nDon\'t run:\ntimeout 590 tools/herdr/build.sh full\ngit merge master\nEOF\n)"'
allows "echo" 'echo timeout 590 tools/herdr/build.sh full; echo "git merge master"'
allows "grep" "grep -rnE 'timeout [0-9]+ tools/herdr/build.sh|git merge' docs | head"
allows "comment" $'ls # git merge master; timeout 5 tools/herdr/build.sh full\n'
allows "heredoc file" $'cat > note.md <<EOF\ngit merge master\ntimeout 590 tools/herdr/build.sh compile\nEOF\nls'
allows "tab-stripped heredoc" $'cat <<-EOF\n\tgit merge master\n\tEOF\nls'
allows "here-string" 'cat <<<"git merge master"'
allows "herdr prompt text" 'tools/herdr/dispatch.sh skate-tooling "Fix it; git merge master; timeout 5 tools/herdr/build.sh full"'
allows "unbalanced quotes" 'git merge "master'
allows "unterminated heredoc" $'cat <<EOF\ngit merge master'
allows "timeout that is no number" 'git merge master' '{"timeout": "soon"}'
for input in 'not json' '[]' '{}' '{"tool_input": null}' '{"tool_input": {"command": 3}}'; do
  if out=$(printf '%s' "$input" | python3 -I -B "$here/time-limit-guard.py" 2>&1) && [[ -z $out ]]; then
    pass "allows: input $input"
  else
    fail "allows: input $input (got: $out)"
  fi
done

out=$(run 'timeout 590 tools/herdr/build.sh full')
if [[ $out == *600000* && $out == *run_in_background* && $out == *"exit 75"* && $out == *"build.sh wait <id>"* ]]; then
  pass "the build reason names the allowed ways"
else
  fail "build reason: $out"
fi
out=$(run 'git merge master')
if [[ $out == *600000* && $out == *run_in_background* ]]; then
  pass "the merge reason names the allowed ways"
else
  fail "merge reason: $out"
fi

if jq -e '.hooks.PreToolUse[] | select(.matcher | split("|") | index("Bash")) | .hooks[]
          | select(.command | contains("tools/herdr/time-limit-guard.py"))' "$repo/.claude/settings.json" >/dev/null; then
  pass "settings.json registers the hook for Bash"
else
  fail "settings.json registers the hook for Bash"
fi

if ((fails)); then echo "$fails failed" >&2; exit 1; fi
echo "all passed"
