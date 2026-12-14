#!/usr/bin/env bash
# Sends a task to a herd agent with a fresh context (human, 2026-12-13: save tokens between tasks).
#
#   tools/herdr/dispatch.sh <agent> "<prompt>"     e.g. dispatch.sh skate-render "Work on **REN-90** ..."
#   tools/herdr/dispatch.sh --keep <agent> "..."   same session (a follow-up on the task just reported)
#
# Refuses a working or blocked agent: read its screen first. Clears the session with /clear, waits for the
# agent to be idle again, then sends the prompt. The prompt must stand on its own: the agent remembers nothing.
set -euo pipefail

keep=0
if [[ "${1:-}" == "--keep" ]]; then keep=1; shift; fi
agent="${1:?usage: dispatch.sh [--keep] <agent> <prompt>}"
prompt="${2:?usage: dispatch.sh [--keep] <agent> <prompt>}"

status() { herdr agent get "$agent" 2>/dev/null | grep -oE '"agent_status":"[a-z]+"' | head -1 | cut -d'"' -f4; }

st="$(status)"
case "$st" in
  idle|done) ;;
  "") echo "dispatch: $agent is not running (start it with tools/herdr/herd.sh)" >&2; exit 2 ;;
  *) echo "dispatch: $agent is $st; read its screen before dispatching" >&2; exit 2 ;;
esac

if (( ! keep )); then
  herdr agent prompt "$agent" "/clear" >/dev/null
  for _ in $(seq 1 30); do
    sleep 1
    st="$(status)"
    [[ "$st" == idle || "$st" == done ]] && break
  done
  [[ "$st" == idle || "$st" == done ]] || { echo "dispatch: $agent did not come back idle after /clear ($st)" >&2; exit 1; }
  sleep 2
fi

herdr agent prompt "$agent" "$prompt" >/dev/null
echo "dispatched to $agent$( (( keep )) && echo ' (same session)' || echo ' (fresh context)')"
