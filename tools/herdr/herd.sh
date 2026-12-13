#!/usr/bin/env bash
# Starts the Skate agent herd as herdr-core terminals (hc, https://github.com/herdrdev/herdr-core).
# Each agent is a named, kept terminal (skate-<domain>) that the herdr phone app and `hc attach` can open.
#
#   tools/herdr/herd.sh [options] [domain ...]
#
# Domains: render assets ecs physics animation audio input gameplay gameui
#          scripting online editor tooling qa vulkan android integrator   (default: all)
#
# Options:
#   --kind claude|copilot|opencode|kiro|agy  Agent CLI to run (default: claude)
#   --worktrees              One git worktree per domain agent (branch agents/<domain>, in ../skate-worktrees/<domain>)
#   --no-lead                Don't start the skate-lead orchestrator
#   --no-builder             Don't start the skate-builder build queue (tools/herdr/builder.sh)
#   --no-auto                Copilot: don't add --autopilot --allow-all; agy: don't add --mode auto
#   -- ARGS...               Extra arguments passed to every agent CLI
set -euo pipefail

ALL_DOMAINS=(render assets ecs physics animation audio input gameplay gameui scripting online editor tooling qa vulkan android integrator)
kind=claude
worktrees=0
lead=1
builder=1
auto=1
domains=()
extra=()

while (($#)); do
  case "$1" in
    --kind) kind="$2"; shift 2 ;;
    --worktrees) worktrees=1; shift ;;
    --no-lead) lead=0; shift ;;
    --no-builder) builder=0; shift ;;
    --no-auto) auto=0; shift ;;
    -h|--help) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    --) shift; extra=("$@"); break ;;
    all) domains=("${ALL_DOMAINS[@]}"); shift ;;
    -*) echo "unknown option: $1" >&2; exit 2 ;;
    *)
      if [[ " ${ALL_DOMAINS[*]} " != *" $1 "* ]]; then
        echo "unknown domain: $1 (valid: ${ALL_DOMAINS[*]})" >&2; exit 2
      fi
      domains+=("$1"); shift ;;
  esac
done
((${#domains[@]})) || domains=("${ALL_DOMAINS[@]}")
case "$kind" in
  claude|copilot|opencode|agy) cli="$kind" ;;
  kiro) cli=kiro-cli ;;
  *) echo "--kind must be claude, copilot, opencode, kiro or agy" >&2; exit 2 ;;
esac

repo="$(git -C "$(dirname "$0")" rev-parse --show-toplevel)"
for bin in hc jq git issues python3 "$cli"; do
  command -v "$bin" >/dev/null || { echo "missing: $bin" >&2; exit 1; }
done
hc server start >/dev/null 2>&1 || true

[[ "$kind" != copilot ]] && "$repo/tools/herdr/sync-agents.sh"
"$repo/tools/herdr/install-hooks.sh" "$repo"

if ((worktrees)); then
  case "$kind" in
    opencode) agent_dir=".opencode/agents" ;;
    claude) agent_dir=".claude/agents" ;;
    kiro) agent_dir=".kiro/agents" ;;
    agy) agent_dir=".agents/agents" ;;
    *) agent_dir=".github/agents" ;;
  esac
  if ! git -C "$repo" ls-tree -r --name-only HEAD -- "$agent_dir" | grep -q .; then
    echo "--worktrees: $agent_dir is not committed; commit it first so worktrees contain the agents." >&2
    exit 1
  fi
fi

running() { [[ "$(hc get "$1" --json 2>/dev/null | jq -r '.state // empty')" == live ]]; }

worktree_path() { # domain -> path, creating the worktree on agents/<domain> if needed
  local d="$1"
  # Same (Windows) drive as the repo: cmd.exe/gradlew.bat can't run from \\wsl$ paths.
  local path="${repo%/*}/$(basename "$repo")-worktrees/$d"
  if [[ ! -e "$path/.git" ]]; then
    if git -C "$repo" show-ref --verify --quiet "refs/heads/agents/$d"; then
      git -C "$repo" worktree add "$path" "agents/$d" >/dev/null
    else
      git -C "$repo" worktree add -b "agents/$d" "$path" >/dev/null
    fi
  fi
  echo "$path"
}

launch() { # name cwd argv...
  local name="$1" cwd="$2"; shift 2
  # --no-parent: the herd must outlive whichever terminal ran this script.
  # env -u: a core started from a shell pointed at a local model server would leak it into Claude Code.
  hc run --bg --keep --no-parent --no-notify --name "$name" --cwd "$cwd" --label herd=skate -- \
    env -u ANTHROPIC_BASE_URL -u ANTHROPIC_AUTH_TOKEN -u ANTHROPIC_API_KEY -u ANTHROPIC_MODEL \
    HERDR_ENV=1 ISSUES_DIR="$repo" "$@" >/dev/null
}

start_agent() { # name cwd
  local name="$1" cwd="$2" args=("$cli")
  case "$kind" in
    claude|copilot|kiro|agy) args+=(--agent "$name") ;;
    opencode) args=(env "OPENCODE_CONFIG_CONTENT={\"default_agent\":\"$name\"}" "$cli") ;;
  esac
  [[ "$kind" == copilot ]] && ((auto)) && args+=(--autopilot --allow-all --max-autopilot-continues 50)
  [[ "$kind" == agy ]] && ((auto)) && args+=(--mode auto)
  args+=("${extra[@]}")
  if launch "$name" "$cwd" "${args[@]}"; then echo "  $name ($kind) in $cwd"; else echo "  $name -> FAILED" >&2; fi
}

if ! command -v graphify >/dev/null; then
  echo "  warning: graphify is not installed (uv tool install graphifyy); agents fall back to grep" >&2
elif [[ ! -f "$repo/graphify-out/graph.json" ]]; then
  echo "  warning: no code graph yet; build it with tools/herdr/graph.sh build (~5 min)" >&2
fi

if ((lead)); then
  if running skate-lead; then echo "  skate-lead already running"; else start_agent skate-lead "$repo"; fi
fi

if ((builder)); then
  if "$repo/tools/herdr/build.sh" ping >/dev/null 2>&1; then
    echo "  skate-builder already running"
  else
    launch skate-builder "$repo" "$repo/tools/herdr/builder.sh" serve && echo "  skate-builder"
  fi
fi

for d in "${domains[@]}"; do
  name="skate-$d"
  if running "$name"; then echo "  $name already running"; continue; fi
  if ((worktrees)); then cwd="$(worktree_path "$d")"; else cwd="$repo"; fi
  start_agent "$name" "$cwd"
done
if ((worktrees)) && command -v graphify >/dev/null; then "$repo/tools/herdr/graph.sh" link; fi

cat <<MSG

Dispatch work through the lead, or directly:
  hc send skate-render "Work on REN-01 (issues show REN-01)."
  hc wait skate-render --timeout 3600
  hc read skate-render --lines 200
Watch: hc ls, hc attach skate-render (ctrl+\\ detaches), or the herdr phone app.
MSG
