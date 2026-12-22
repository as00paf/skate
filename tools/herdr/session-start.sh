#!/usr/bin/env bash
# Claude Code SessionStart hook for herdr agent sessions (TLG-22, registered in .claude/settings.json).
#
# Inside a herdr pane (HERDR_ENV=1) it injects the task-observer activation as additionalContext, with the shared
# workspace and the log's review state, so every herd session loads task-observer before its first tool call.
# Outside herdr (the human's own sessions) it prints nothing.
#
#   TASK_OBSERVER_ROOT  workspace root shared by the whole herd (default: ~/.claude); the log is
#                       $TASK_OBSERVER_ROOT/skill-observations/
set -u

[[ "${HERDR_ENV:-}" == 1 ]] || exit 0

root="${TASK_OBSERVER_ROOT:-$HOME/.claude}"

# Domain agents run in ../skate-worktrees/<domain> and use the light mode of their agent file (human, 2026-12-13):
# no skill load, no scan at session start. Only skate-lead (the main checkout) gets the full activation.
case "${CLAUDE_PROJECT_DIR:-$PWD}" in
  */skate-worktrees/*)
    msg="herdr domain agent session: task-observer runs in light mode (see 'Task observations (light mode)' in your agent file): do not load the skill or scan the log at session start; log an observation only with tools/herdr/observe.py when one arises. Questions for the human follow GameEngine.md rule 11: only skate-lead asks the human."
    printf '{"hookSpecificOutput":{"hookEventName":"SessionStart","additionalContext":"%s"}}\n' "$msg"
    exit 0 ;;
esac
d="$root/skill-observations"
# The lead cut the scan's output with tail/head/grep at five session starts. The hook runs it once into a
# file, so the session reads the whole output with its file-read tool instead of a pipe it can cut.
scan_out="$root/skill-observations/session-start-scan.txt"
scan="${TASK_OBSERVER_SKILL:-$HOME/.claude/skills/task-observer}/scripts/session-start-scan.sh"
scan_note=""
if [[ -f "$scan" && -d "$root/skill-observations" ]] && bash "$scan" "$root" > "$scan_out" 2>&1; then
  scan_note=" The hook already ran the Session Start scan (step 2) into $scan_out: read that file whole with your file-read tool, never through tail, head or grep, and do not run the scan again."
fi
msg="herdr agent session: before the first tool call, and before reading files or planning, make one batched call that lists the task-observer workspace ($root) and invokes the task-observer skill, then run its Session Start Protocol.$scan_note The workspace is shared by the whole herd; never anchor it in this checkout or worktree. Log observations only with tools/herdr/observe.py. Questions for the human follow GameEngine.md rule 11: only skate-lead asks the human."

# Count files whose status field reads open, quoted or not, not every file (resolved ones stay a day).
open=0
if [[ -d "$d/observation-log" ]]; then
  open=$(find "$d/observation-log" -maxdepth 1 -name '*.md' -exec env LC_ALL=C awk '
    FNR == 1 { if (!/^(\357\273\277)?---[[:space:]]*$/) nextfile; next }
    /^---[[:space:]]*$/ { nextfile }
    /^status:[[:space:]]*["\047]?open["\047]?[[:space:]]*(#.*)?$/ { print FILENAME; nextfile }' {} + 2>/dev/null | wc -l | tr -d ' ')
fi
# Each "## " heading of the staging manifest is an entry. A later "## <date>: installed" heading settles that date's
# entries, and a heading that says "installed" itself is settled too.
pending="$root/skill-updates/PENDING.md"
if [[ -f "$pending" ]]; then
  staged=$(awk '
    !/^## / { next }
    { day = match($0, /[0-9][0-9][0-9][0-9]-[0-9][0-9]-[0-9][0-9]/) ? substr($0, RSTART, RLENGTH) : "" }
    tolower($0) ~ /installed/ && tolower($0) !~ /not( yet)? installed/ {
      if ($0 ~ /^## [0-9-]+:[[:space:]]*[Ii]nstalled/) waiting[day] = 0
      next
    }
    { waiting[day]++ }
    END { for (day in waiting) n += waiting[day]; print n + 0 }' "$pending")
  msg="$msg $staged entries of $pending are not installed (counted by its headings: read it whole before you report them)."
fi
last=$(tr -d '\r' 2>/dev/null < "$d/last-review-date.txt")
last=${last:-never}
if [[ "$open" -gt 0 ]]; then
  msg="$msg $open open observations; last review: $last."
  cutoff=$(date -d '7 days ago' +%F 2>/dev/null || date -v-7d +%F)
  if [[ "$last" == never || "$(printf '%s\n%s\n' "$last" "$cutoff" | sort | head -1)" == "$last" ]]; then
    msg="$msg The review is due: tell skate-lead in your status line; the lead offers it to the human."
  fi
fi

# JSON string: escape backslashes and quotes, drop control characters.
msg=$(printf '%s' "$msg" | sed 's/\\/\\\\/g; s/"/\\"/g' | tr -d '\000-\037')
printf '{"hookSpecificOutput":{"hookEventName":"SessionStart","additionalContext":"%s"}}\n' "$msg"
