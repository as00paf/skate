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
# AWAIT_TIMEOUT_MS (default 10800000, 3 h) bounds the wait; HERDR overrides the herdr binary (tests).
# A status line names a task ID (DONE TLG-107:, NEEDS AST:) or, for skate-integrator, a round (DONE 60b-40-qa:).
set -euo pipefail

herdr="${HERDR:-herdr}"
keep=0 await=0
while [[ "${1:-}" == --* ]]; do
  case "$1" in
    --keep) keep=1 ;;
    --await) await=1 ;;
    *) echo "dispatch: unknown option $1" >&2; exit 2 ;;
  esac
  shift
done
usage="usage: dispatch.sh [--await] [--keep] <agent> <prompt>"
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
if ! "$herdr" agent wait "$agent" --until done --until blocked --until idle --timeout "$timeout_ms" >/dev/null; then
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
if [[ -z "$found" ]]; then
  echo "dispatch: $agent is $st but wrote no status line; screen tail:"
  tail -n 15 <<<"$screen"
  exit 4
fi
printf '%s\n' "$found"
