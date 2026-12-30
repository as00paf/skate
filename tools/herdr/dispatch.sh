#!/usr/bin/env bash
# Sends a task to a herd agent with a fresh context (human, 2026-12-13: save tokens between tasks).
#
#   tools/herdr/dispatch.sh [--await] <agent> "<prompt>"         e.g. dispatch.sh --await skate-render "Work on **REN-90** ..."
#   tools/herdr/dispatch.sh [--await] --keep <agent> "..."       same session (a follow-up on the task just reported)
#
# Refuses a working or blocked agent: read its screen first. Clears the session with /clear, waits for the
# agent to be idle again, then sends the prompt. The prompt must stand on its own: the agent remembers nothing.
#
# --await (TLG-80) then blocks until the agent is done or blocked and prints the DONE/BLOCKED/NEEDS lines it wrote
# after this prompt (never older scrollback). Run it with run_in_background. Exit codes:
#   0 done, status lines printed     3 blocked (a dialog or a question): read its screen
#   4 done without a status line (the screen tail is printed)     2 refused     1 /clear or wait failed
#   5 still working when AWAIT_TIMEOUT_MS ran out (TLG-107): not a failure, wait on it again
# An agent that ends its turn without a status line while its own background shell or monitor runs is not finished
# (TLG-181): the wait goes on until it reports, and exits 4 only when nothing is left running.
# AWAIT_TIMEOUT_MS (default 10800000, 3 h) bounds the wait; HERDR overrides the herdr binary (tests).
# A status line names a task ID (DONE TLG-107:, NEEDS AST:) or, for skate-integrator, a round (DONE 60b-40-qa:).
#
# Landing gate (TLG-184, dispatch_gate.py): once the branch `landing` exists, a new task is refused (exit 2, with what to
# do) while the agent has work that is not on landing or master, while 8 finished tasks of the herd wait to land, or
# while 6 coding agents work. --keep passes, uncommitted or paused work included; so do skate-integrator,
# skate-ux-reviewer, skate-gamedev, skate-modeler, and skate-qa when the prompt's first line says "review". --lost-work passes for a P0
# task that brings lost work back. A gate that fails itself only warns. A new task's prompt also tells the agent to start
# from landing.
#
# Master check (TLG-155): before sending, the task in the prompt (the first **XXX-N**) is read with `issues show`.
# A warning is printed (never a refusal) when a dep is not done, when a dep has a task commit (subject `DEP:` or
# a slice `DEPa:`) on a local branch that master does not hold (the branch is named), or when the task's Do or the
# prompt names a repo path that master lacks (the branch that has it is named); landing, once it
# exists, stands for master. It runs during /clear and waits at most CHECK_TIMEOUT (default 10 s) after it; --no-check
# skips it. ISSUES overrides the issues binary, DISPATCH_REPO the checkout (tests).
set -euo pipefail

herdr="${HERDR:-herdr}"
keep=0 await=0 check=1 lost=""
while [[ "${1:-}" == --* ]]; do
  case "$1" in
    --keep) keep=1 ;;
    --await) await=1 ;;
    --no-check) check=0 ;;
    --lost-work) lost=--lost-work ;;
    *) echo "dispatch: unknown option $1" >&2; exit 2 ;;
  esac
  shift
done
usage="usage: dispatch.sh [--await] [--keep] [--no-check] [--lost-work] <agent> <prompt>"
agent="${1:?$usage}"
prompt="${2:?$usage}"
pause="${DISPATCH_PAUSE:-1}"

# Empty when the agent is not running (|| true: under pipefail a grep miss would end the script silently).
status() { { "$herdr" agent get "$agent" 2>/dev/null | grep -oE '"agent_status":"[a-z]+"' | head -1 | cut -d'"' -f4; } || true; }

st="$(status)"
case "$st" in
  idle|done) ;;
  "") echo "dispatch: $agent is not running (start it with tools/herdr/herd.sh)" >&2; exit 2 ;;
  *) echo "dispatch: $agent is $st; read its screen before dispatching" >&2; exit 2 ;;
esac

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
repo="${DISPATCH_REPO:-$(cd "$here/../.." && pwd)}"
base=master
! git -C "$repo" show-ref --verify --quiet refs/heads/landing || base=landing

if (( ! keep )) && [[ $base == landing ]]; then
  code=0
  why="$("$herdr" agent list 2>/dev/null | DISPATCH_REPO="$repo" python3 -B "$here/dispatch_gate.py" "$agent" "$prompt" ${lost:+"$lost"} 2>&1)" || code=$?
  if (( code == 2 )); then
    echo "dispatch: refused: $why" >&2
    exit 2
  elif (( code )); then
    echo "dispatch: warning: the landing gate failed, nothing was checked: $(tail -n 1 <<<"$why")" >&2
  fi
  case "$agent" in
    skate-lead | skate-integrator | skate-ux-reviewer | skate-gamedev | skate-modeler) ;;
    *) prompt+=" Start from landing, not master: git merge landing first (Bash timeout 600000)." ;;
  esac
fi

# Prints the master check's warnings for the task named in the prompt (see the header), against $base. Every git
# query covers local branches only: on /mnt/c, --all (remote refs included) takes 5-18 s.
master_check() (
  set +e +o pipefail
  id="$(grep -oE '\*\*[A-Z]+-[0-9]+[a-z]?\*\*' <<<"$prompt" | head -1 | tr -d '*')"
  [[ -n "$id" ]] || id="$(grep -oE '\b[A-Z]{2,}-[0-9]+[a-z]?\b' <<<"$prompt" | head -1)"
  [[ -n "$id" ]] || exit 0
  id="${id%%[a-z]}"
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  # Under WSL, Linux git reads a /mnt/c repo's loose objects over 9p (5-10 s for the log below at load);
  # Windows git.exe takes under a second. It needs the shared git dir as a Windows path (a worktree's .git file
  # names a Linux path). DISPATCH_GIT forces one.
  g() { git -C "$repo" "$@"; }
  if [[ "${DISPATCH_GIT:-}" != git && "$repo" == /mnt/* ]] && command -v git.exe >/dev/null && command -v wslpath >/dev/null; then
    gd="$(wslpath -w "$(git -C "$repo" rev-parse --path-format=absolute --git-common-dir)" 2>/dev/null)"
    [[ -n "$gd" ]] && git.exe --git-dir="$gd" rev-parse -q --verify master >/dev/null 2>&1 && g() { git.exe --git-dir="$gd" "$@"; }
  fi
  # The queries run in parallel: off-master commits with the branch that reaches them, master's top level (a
  # token is a repo path only when its first segment is there), the local branches, and the task itself.
  g log --source --branches --not master "$base" --format='%h %S %s' >"$tmp/log" 2>/dev/null &
  g ls-tree --name-only "$base" >"$tmp/top" 2>/dev/null &
  g for-each-ref --format='%(refname)' refs/heads >"$tmp/refs" 2>/dev/null &
  show="$(cd "$repo" && "${ISSUES:-issues}" show "$id" 2>/dev/null)"
  wait
  [[ -n "$show" ]] || exit 0

  deps="$(sed -nE 's/^[[:space:]]*- Deps: //p' <<<"$show" | head -1 | tr ',' '\n' | sed -E 's/^ +//')"
  while read -r dep st; do
    [[ -n "$dep" ]] || continue
    st="${st//[()]/}"
    [[ -z "$st" || "$st" == done ]] || echo "dispatch: warning: $id dep $dep is $st"
    read -r sha ref subject < <(awk -v d="$dep" '$3 ~ ("^" d "[a-z]*:$")' "$tmp/log" | head -1)
    [[ -z "$sha" ]] || echo "dispatch: warning: $id dep $dep: its commit $sha ($subject) is on ${ref#refs/heads/}, not on $base" \
      | cut -c1-240
  done <<<"$deps"

  # Repo paths named by the task's Do or the prompt: dir/file tokens without globs or placeholders.
  { sed -nE 's/^[[:space:]]*- Do: //p' <<<"$show"; printf '%s\n' "$prompt"; } \
    | grep -oE '[A-Za-z0-9_.@-]+(/[A-Za-z0-9_.@-]+)+' | sed -E 's,[.:/]+$,,' | sort -u \
    | while read -r path; do grep -qxF "${path%%/*}" "$tmp/top" && echo "$path"; done >"$tmp/paths"
  [[ -s "$tmp/paths" ]] || exit 0
  # One cat-file for master, then one for every local branch and path master lacks. A missing object prints
  # '<input> missing' whatever the format: the asked line is pasted after each answer.
  sed "s,^,$base:," "$tmp/paths" | g cat-file --batch-check='%(objectname)' 2>/dev/null \
    | paste -d' ' - "$tmp/paths" | awk '$(NF-1) == "missing" { print $NF }' >"$tmp/missing"
  [[ -s "$tmp/missing" ]] || exit 0
  grep -vxF "refs/heads/$base" "$tmp/refs" | while read -r ref; do sed "s,^,$ref:," "$tmp/missing"; done >"$tmp/ask"
  g cat-file --batch-check='%(objectname)' <"$tmp/ask" 2>/dev/null | paste -d' ' - "$tmp/ask" \
    | awk '$(NF-1) != "missing" { print $NF }' >"$tmp/found"
  while read -r path; do
    ref="$(awk -v p=":$path" 'substr($0, length($0) - length(p) + 1) == p { print substr($0, 1, length($0) - length(p)); exit }' "$tmp/found")"
    echo "dispatch: warning: $id names $path, which $base lacks ($( [[ -n "$ref" ]] && echo "on ${ref#refs/heads/}" || echo "a new file?"))"
  done <"$tmp/missing"
)

check_out=""
if (( check )); then
  check_out="$(mktemp)"
  master_check >"$check_out" 2>/dev/null &
  check_pid=$!
  trap 'rm -f "$check_out"' EXIT
fi
# Prints the check's warnings before the prompt goes out, waiting at most CHECK_TIMEOUT seconds for it.
report_check() {
  [[ -n "$check_out" ]] || return 0
  local waited=0
  while kill -0 "$check_pid" 2>/dev/null && (( waited < ${CHECK_TIMEOUT:-10} * 10 )); do sleep 0.1; waited=$((waited + 1)); done
  if kill -0 "$check_pid" 2>/dev/null; then
    kill "$check_pid" 2>/dev/null || true
    echo "dispatch: master check skipped (still running after ${CHECK_TIMEOUT:-10} s)" >&2
  else
    cat "$check_out" >&2
  fi
  rm -f "$check_out"
}

if (( ! keep )); then
  "$herdr" agent prompt "$agent" "/clear" >/dev/null
  for _ in $(seq 1 30); do
    sleep "$pause"
    st="$(status)"
    [[ "$st" == idle || "$st" == done ]] && break
  done
  [[ "$st" == idle || "$st" == done ]] || { echo "dispatch: $agent did not come back idle after /clear ($st)" >&2; exit 1; }
  sleep "$((pause * 2))"
fi

# Without --await nobody waits for the result, so the agent pushes its status line to the lead (an idle or busy
# Copilot lead receives it as a new message). NOTIFY_LEAD=0 turns this off.
if (( ! await )) && [[ "${NOTIFY_LEAD:-1}" != 0 && "$agent" != skate-lead ]]; then
  prompt+=" When you finish: commit first, then end your reply with the status line (include the commit sha), then run: herdr agent prompt skate-lead \"<your final DONE/BLOCKED/NEEDS line>\" (one short line, so the lead hears back without polling)."
fi

report_check
"$herdr" agent prompt "$agent" "$prompt" >/dev/null
# Copilot CLI sometimes leaves a prompt typed in its box without submitting it (right after /clear, or when sent
# from a background shell): an agent that never starts working gets one Enter.
if ! "$herdr" agent wait "$agent" --until working --timeout "${SUBMIT_TIMEOUT_MS:-8000}" >/dev/null 2>&1; then
  st="$(status)"
  if [[ "$st" == idle || "$st" == done ]]; then
    "$herdr" agent send-keys "$agent" enter >/dev/null
    echo "dispatch: $agent did not start; pressed Enter to submit the prompt"
  fi
fi
echo "dispatched to $agent$( (( keep )) && echo ' (same session)' || echo ' (fresh context)')"
(( await )) || exit 0

# Prints the transcript on stdin after the last echo of the prompt (its first 60 characters). When the prompt has
# scrolled out of the window, the whole window is newer than it.
after_prompt() {
  local anchor="${prompt%%$'\n'*}"
  awk -v anchor="${anchor:0:60}" 'index($0, anchor) { n = 0; next } { lines[++n] = $0 } END { for (i = 1; i <= n; i++) print lines[i] }'
}
# Keeps the DONE/BLOCKED/NEEDS lines, without the indent or bullet the agent's UI draws in front of a reply.
# The ID is a task (TLG-107, GPL-40c), a prefix (NEEDS AST) or an integration round (60b-40-qa).
status_lines() {
  awk '{ line = $0; sub(/^[[:space:]]*((●|⏺|•|\*|>|-)[[:space:]]+)?/, "", line)
         if (line ~ /^(DONE|BLOCKED|NEEDS) ([A-Z]+(-[0-9]+[a-z]?)?|[0-9a-z]+(-[0-9a-z]+)*):/) print line }'
}

# The state still reads idle/done for a moment after the prompt: wait for working first, so the final wait
# cannot return on the state left by the previous task. A turn that ends within the minute is caught below.
"$herdr" agent wait "$agent" --until working --timeout "${START_TIMEOUT_MS:-60000}" >/dev/null 2>&1 || true
timeout_ms="${AWAIT_TIMEOUT_MS:-10800000}"
poll_ms="${BACKGROUND_POLL_MS:-60000}"
# True while the agent's own background shells or monitors run ("auto mode on · 2 shells, 1 monitor · ↓ to manage").
# The footer is live; the "1 shell still running" line above it stays on screen after the shell ends, so it counts
# only when no footer is drawn.
background_running() {
  local tail footer
  tail="$("$herdr" agent read "$agent" --source visible 2>/dev/null | grep -v '^[[:space:]]*$' | tail -n 8 || true)"
  footer="$(tail -n 3 <<<"$tail" | grep -E '⏵⏵|⏸|↓ to manage|shift\+tab' || true)"
  if [[ -n "$footer" ]]; then grep -qE '(^|[^0-9])[1-9][0-9]* (shell|monitor)s?([^a-z]|$)' <<<"$footer"
  else grep -qE '[1-9][0-9]* (shell|monitor)s? still running' <<<"$tail"; fi
}

started=$SECONDS announced=0 settle=0
while :; do
  left=$((timeout_ms - (SECONDS - started) * 1000))
  if (( left <= 0 )); then
    echo "dispatch: $agent still waits for its own background run after $((timeout_ms / 60000)) min (not a failure); wait again:" \
      "herdr agent wait $agent --until working, then --until done --until blocked, then read its status lines"
    exit 5
  fi
  if ! "$herdr" agent wait "$agent" --until done --until blocked --until idle --timeout "$left" >/dev/null; then
    st="$(status)"
    # A long task outlasting the wait is not a failure (TLG-107): say so, with a distinct code.
    if [[ "$st" == working ]]; then
      echo "dispatch: $agent still working after $((timeout_ms / 60000)) min (not a failure); wait again:" \
        "herdr agent wait $agent --until done --until blocked, then read its status lines"
      exit 5
    fi
    [[ "$st" == done || "$st" == idle || "$st" == blocked ]] \
      || { echo "dispatch: waiting for $agent failed (status: ${st:-not running})" >&2; exit 1; }
  fi
  st="$(status)"
  if [[ "$st" == blocked ]]; then
    echo "dispatch: $agent is blocked (a dialog or question); read its screen:"
    "$herdr" agent read "$agent" --source visible 2>/dev/null | tail -n 15
    exit 3
  fi
  screen="$("$herdr" agent read "$agent" --source recent-unwrapped --lines "${AWAIT_LINES:-400}" 2>/dev/null | after_prompt || true)"
  found="$(status_lines <<<"$screen")"
  if [[ -n "$found" ]]; then
    printf '%s\n' "$found"
    exit 0
  fi
  if background_running; then
    (( announced )) || echo "dispatch: $agent ended its turn with its own background run going; still waiting" >&2
    announced=1 settle=1 wait_ms=$(( left < poll_ms ? left : poll_ms ))
  elif (( settle )); then
    # The run has just ended: the agent needs a moment to wake up and report.
    settle=0 wait_ms="${SETTLE_MS:-15000}"
  else
    echo "dispatch: $agent is $st but wrote no status line; screen tail:"
    tail -n 15 <<<"$screen"
    exit 4
  fi
  "$herdr" agent wait "$agent" --until working --until blocked --timeout "$wait_ms" >/dev/null 2>&1 || sleep "$pause"
done
