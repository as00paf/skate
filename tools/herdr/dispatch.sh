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
# AWAIT_TIMEOUT_MS (default 3600000) bounds the wait; HERDR overrides the herdr binary (tests).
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

status() { "$herdr" agent get "$agent" 2>/dev/null | grep -oE '"agent_status":"[a-z]+"' | head -1 | cut -d'"' -f4; }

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

"$herdr" agent prompt "$agent" "$prompt" >/dev/null
echo "dispatched to $agent$( (( keep )) && echo ' (same session)' || echo ' (fresh context)')"
(( await )) || exit 0

# Prints the transcript on stdin after the last echo of the prompt (its first 60 characters). When the prompt has
# scrolled out of the window, the whole window is newer than it.
after_prompt() {
  local anchor="${prompt%%$'\n'*}"
  awk -v anchor="${anchor:0:60}" 'index($0, anchor) { n = 0; next } { lines[++n] = $0 } END { for (i = 1; i <= n; i++) print lines[i] }'
}
# Keeps the DONE/BLOCKED/NEEDS lines, without the bullet the agent's UI draws in front of a reply.
status_lines() {
  awk '{ line = $0; sub(/^[[:space:]]*((●|⏺|•|\*|>|-)[[:space:]]+)?/, "", line)
         if (line ~ /^(DONE|BLOCKED|NEEDS) [A-Z]+(-[0-9]+[a-z]?)?:/) print line }'
}

# The state still reads idle/done for a moment after the prompt: wait for working first, so the final wait
# cannot return on the state left by the previous task. A turn that ends within the minute is caught below.
"$herdr" agent wait "$agent" --until working --timeout "${START_TIMEOUT_MS:-60000}" >/dev/null 2>&1 || true
"$herdr" agent wait "$agent" --until done --until blocked --until idle --timeout "${AWAIT_TIMEOUT_MS:-3600000}" >/dev/null \
  || { echo "dispatch: waiting for $agent failed or timed out" >&2; exit 1; }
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
