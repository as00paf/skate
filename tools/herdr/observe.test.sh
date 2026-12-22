#!/usr/bin/env bash
# Offline test of observe.py, the herd's way to log a task observation (TLG-160). Works in a temporary workspace; needs
# bash, python3 and the installed task-observer skill, whose new-observation.sh and session-start-scan.sh it runs.
# Run: tools/herdr/observe.test.sh
# check() evals its condition later, so conditions are single-quoted on purpose.
# shellcheck disable=SC2016,SC2034
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
skill="${TASK_OBSERVER_SKILL:-$HOME/.claude/skills/task-observer}"
[[ -f "$skill/scripts/new-observation.sh" ]] || { echo "SKIP the task-observer skill is not installed at $skill" >&2; exit 0; }
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
check() { if eval "$2"; then pass "$1"; else fail "$1"; fi; }

export TASK_OBSERVER_ROOT="$work/ws" TASK_OBSERVER_SKILL="$skill"
log="$work/ws/skill-observations/observation-log"
mkdir -p "$log/archive"
echo 41 >"$log/archive/.id-floor"
observe() { python3 -B "$here/observe.py" "$@"; }
# try <args...>: sets rc, out (stdout) and err
try() { rc=0; out=$(observe "$@" 2>"$work/err") || rc=$?; err=$(<"$work/err"); }
count() { find "$log" -maxdepth 1 -name '[0-9]*.md' | wc -l; }
scan() { bash "$skill/scripts/session-start-scan.sh" "$work/ws"; }

# --- a new entry --------------------------------------------------------------------------------------------------
try merge-raced --title 'A "quoted" merge: raced C:\temp `git`' --area 'herd: merges' --context 'TLG-160, the test' \
  --target tools/herdr/a.sh --target '.github/agents/*.agent.md' --body - <<'EOF'
**Issue:** It raced.

**Principle:** Wait: always.
EOF
entry="$log/0042-merge-raced.md"
check "new: exit 0 and the entry's path on stdout" '[[ $rc == 0 && $out == "$entry" && -f $entry ]]'
cat >"$work/want" <<EOF
---
id: 0042
title: "A \"quoted\" merge: raced C:\\\\temp \`git\`"
status: open
type: internal
skill: []
proposes_skill: []
target_file: ["tools/herdr/a.sh", ".github/agents/*.agent.md"]
siblings_checked: "not checked (herd light mode)"
area: "herd: merges"
date: $(date +%F)
session_context: "TLG-160, the test"
parked_until:
resolved:
resolution:
reference:
commands_verified: "not stated by the logging agent"
---

**Issue:** It raced.

**Principle:** Wait: always.
EOF
check "new: the whole header, id from the file number, values quoted, then the body" 'diff "$work/want" "$entry" >&2'

try --title x --area y
check "missing arguments: exit 2, nothing written" '[[ $rc == 2 && $err == *"slug, --context"* && $(count) == 1 ]]'
try Bad_Slug --title 'Some other finding' --area a --context c
check "a slug the skill refuses: exit 1, nothing written" '[[ $rc == 1 && $err == *kebab-case* && $(count) == 1 ]]'

# --- a near-duplicate ---------------------------------------------------------------------------------------------
before=$(md5sum "$entry")
try git-merge-race --title 'Merge raced a second quoted git merge' --area herd --context 'ECS-1'
check "near-duplicate: exit 3, names the entry and both ways on" \
  '[[ $rc == 3 && -z $out && $err == *"0042 merge-raced: A \"quoted\" merge: raced"* && $err == *--extend* && $err == *--new* ]]'
check "near-duplicate: nothing written" '[[ $(count) == 1 && $(md5sum "$entry") == "$before" ]]'
try merge-raced --title 'Nothing in common here' --area herd --context 'ECS-1'
check "the same slug is a near-duplicate whatever the title" '[[ $rc == 3 ]]'
try shader-catalog --title 'New shader needs a catalog entry (TLG-160)' --area render --context 'REN-1'
check "an unrelated entry is filed; without --body it asks for one" '[[ $rc == 0 && $out == */0043-shader-catalog.md && $err == *"write the body"* ]]'
try git-merge-race --title 'Merge raced a second quoted git merge' --area herd --context 'ECS-1' --new --body - <<<'b'
check "--new files the similar entry anyway" '[[ $rc == 0 && $out == */0044-git-merge-race.md ]]'

# --- extending ----------------------------------------------------------------------------------------------------
today=$(date +%F)
try git-merge-race --title 'Merge raced again' --area herd --context 'ECS-1: "second" case' --extend 42 --body - <<<'More detail.'
check "extend: exit 0, same file, no new entry" '[[ $rc == 0 && $out == "$entry" && $(count) == 3 ]]'
check "extend: session_context holds both instances" \
  'grep -qxF "session_context: \"TLG-160, the test; $today: ECS-1: \\\"second\\\" case\"" "$entry"'
check "extend: the instance ends the body, the first body stays" \
  '[[ $(tail -n 5 "$entry") == "**Principle:** Wait: always."$'"'\n\n'"'"**Seen again $today:** Merge raced again (ECS-1: \"second\" case)"$'"'\n\n'"'"More detail." ]]'
check "extend: the rest of the header is unchanged" \
  '[[ $(sed -n "1,/^\*\*Issue/p" "$entry" | grep -v ^session_context) == "$(sed -n "1,/^\*\*Issue/p" "$work/want" | grep -v ^session_context)" ]]'
printf -- '---\r\nid: 0050\r\ntitle: hand written\r\nstatus: "open"\r\nsession_context: bare text\r\n---\r\n\r\nBody.\r\n' >"$log/0050-by-hand.md"
try --extend 50 --context 'again'
check "extend: a quoted open status, a bare value and CRLF" \
  '[[ $rc == 0 ]] && grep -qF "session_context: \"bare text; $today: again\"" "$log/0050-by-hand.md" && [[ $(grep -c $'"'\r'"'\$ "$log/0050-by-hand.md") == $(wc -l <"$log/0050-by-hand.md") ]]'
try --extend 77 --context 'again'
check "extend: an unknown number fails" '[[ $rc == 1 && $err == *"0 entries numbered 0077"* ]]'

# --- which entries are compared -----------------------------------------------------------------------------------
printf -- '---\nid: 0051\ntitle: "Texture atlas bleeds at mip borders"\nstatus: "actioned"\nresolved: %s\n---\nbody\n' "$today" >"$log/0051-atlas-bleed.md"
try --extend 51 --context 'again'
check "extend: a resolved entry is refused" '[[ $rc == 1 && $err == *"not open"* ]]'
printf -- '---\nid: 0052\ntitle: "Unrelated words"\nstatus: open\n---\ntitle: "Texture atlas bleeds at mip borders"\n' >"$log/0052-other.md"
try mip-bleed --title 'Texture atlas bleeds at mip borders' --area render --context c --body - <<<'b'
check "resolved entries and body text are not compared" '[[ $rc == 0 && $out == */0053-mip-bleed.md ]]'

# --- two agents at the same moment --------------------------------------------------------------------------------
n=$(count)
for i in 1 2 3 4 5 6; do
  observe "audio-pops-$i" --title 'Audio pops when streaming voices restart' --area audio --context "run $i" --body /dev/null >"$work/par.$i" 2>&1 &
done
wait
check "six agents log one finding at once: one entry, five refused" \
  '[[ $(count) == $((n + 1)) && $(grep -l "similar entries are open" "$work"/par.* | wc -l) == 5 ]]'
for i in 1 2 3 4; do observe --extend 42 --context "parallel $i" >/dev/null & done
wait
check "four agents extend one entry at once: every instance is kept" '[[ $(grep -c "Seen again .* parallel" "$entry") == 4 ]]'
check "no draft left behind" '[[ -z $(find "$log" -name "*.tmp") ]]'

# --- the skill's own scan -----------------------------------------------------------------------------------------
report=$(scan)
check "the skill's session-start scan parses every header and suspects none" \
  '[[ $report == *"files: $(count)  parsed: $(count)  suspect (awk, a floor): 0 "* && $report == *"finding lines above the entries (NOTE / LOST ENTRIES / GAP): 0"* ]]'

out=$(TASK_OBSERVER_ROOT="$work/ws" "$here/gamedev-bin/observe" --help)
check "the game agent's observe runs the same script" '[[ $out == *"--extend"* ]]'

if ((fails)); then echo "$fails check(s) failed" >&2; exit 1; fi
echo "all observe checks passed"
