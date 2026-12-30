#!/usr/bin/env bash
# Starts the Skate agent herd inside herdr (https://herdr.dev).
#
#   tools/herdr/herd.sh [options] [domain ...]
#
# Domains: render assets ecs physics animation audio input gameplay gameui
#          scripting online editor tooling cli samples qa vulkan android integrator ux-reviewer   (default: all)
#          gamedev: the CrashBang! game agent (TLG-88), only when named. It runs in the game's own checkout
#          (SKATE_GAMEDEV_DIR, default ../crashbang beside the repo; never a worktree) with the skate CLI of an
#          engine install on its PATH (SKATE_GAMEDEV_DIST, a WSL path; default the main checkout's
#          tools/herdr/build.sh dist install, <dist root>/skate, also when the herd starts in a worktree;
#          a warning when that install is not at master's head)
#          modeler: the 3D modeler of that game (TLG-200), only when named. Like gamedev, but in a git worktree of
#          the game's repo beside it, <game checkout>-worktrees/modeler on branch models (created from main when missing)
#
# Options:
#   --kind copilot|opencode|claude|kiro|agy  Agent CLI to run
#   --worktrees              One git worktree + herdr workspace per domain agent
#                            (branch agents/<domain>) instead of tabs in one workspace
#   --no-worktrees           Domain agents in tabs of the main checkout
#   --builder-only           Start only the skate-builder build queue (no lead, no domains)
#   --no-lead                Don't start the skate-lead orchestrator
#   --no-builder             Don't start the skate-builder build queue (TLG-33; tools/herdr/builder.sh)
#   --no-auto                Copilot: don't add --autopilot --allow-all; agy: don't add --mode auto
#                            (the defaults keep agents from blocking on approval dialogs)
#   --no-start               Create the layout only; don't launch agents
#   --workspace LABEL        herdr workspace label to use/create (default: skate)
#   -- ARGS...               Extra arguments passed to every agent CLI
#                            (e.g. -- --allow-all-tools)
#
# Without --kind / --(no-)worktrees, new agents start like the herd agents already running
# (same kind; in worktrees if the running domain agents are), else as tools/herdr/herd.conf says.
set -euo pipefail

ALL_DOMAINS=(render assets ecs physics animation audio input gameplay gameui scripting online editor tooling cli samples qa vulkan android integrator ux-reviewer)
kind=""
worktrees=""
lead=1
builder_only=0
builder=1
start=1
auto=1
ws_label=skate
domains=()
game_agents=()
extra=()

while (($#)); do
  case "$1" in
    --kind) kind="$2"; shift 2 ;;
    --worktrees) worktrees=1; shift ;;
    --no-worktrees) worktrees=0; shift ;;
    --builder-only) builder_only=1; shift ;;
    --no-lead) lead=0; shift ;;
    --no-builder) builder=0; shift ;;
    --no-start) start=0; shift ;;
    --no-auto) auto=0; shift ;;
    --workspace) ws_label="$2"; shift 2 ;;
    -h|--help) sed -n '2,/^set -euo/{/^#/p}' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    --) shift; extra=("$@"); break ;;
    all) domains=("${ALL_DOMAINS[@]}"); shift ;;
    gamedev|modeler) game_agents+=("$1"); shift ;;
    -*) echo "unknown option: $1" >&2; exit 2 ;;
    *)
      if [[ " ${ALL_DOMAINS[*]} " != *" $1 "* ]]; then
        echo "unknown domain: $1 (valid: ${ALL_DOMAINS[*]} gamedev modeler)" >&2; exit 2
      fi
      domains+=("$1"); shift ;;
  esac
done
if ((builder_only)); then
  ((${#domains[@]} == 0 && ${#game_agents[@]} == 0)) || { echo "--builder-only takes no domains" >&2; exit 2; }
  ((builder)) || { echo "--builder-only and --no-builder contradict each other" >&2; exit 2; }
  lead=0
fi
((${#domains[@]} || builder_only || ${#game_agents[@]})) || domains=("${ALL_DOMAINS[@]}")
valid_kind() { [[ "$1" == copilot || "$1" == opencode || "$1" == claude || "$1" == kiro || "$1" == agy ]]; }
[[ -z "$kind" ]] || valid_kind "$kind" || { echo "--kind must be copilot, opencode, claude, kiro or agy" >&2; exit 2; }

for bin in herdr jq git issues python3; do
  command -v "$bin" >/dev/null || { echo "missing required command: $bin" >&2; exit 1; }
done
herdr status server >/dev/null 2>&1 || { echo "herdr server is not running (run 'herdr' first)" >&2; exit 1; }

repo="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)"
# The main checkout (the first entry of git worktree list), also when this script runs from a worktree.
main_repo="$(git -C "$repo" worktree list --porcelain | sed -n '1s/^worktree //p')"
main_repo="${main_repo:-$repo}"
worktree_root="${repo%/*}/$(basename "$repo")-worktrees"

# Kind and worktree mode for agents this run starts: flags, then the running herd, then herd.conf.
kind_from="--kind"
worktrees_from="flag"
if ((builder_only)); then
  kind_from="unused"; worktrees_from="unused"
elif [[ -z "$kind" || -z "$worktrees" ]]; then
  running="$(herdr agent list 2>/dev/null | jq -c '[.result.agents[]? | select(.name | startswith("skate-"))]' 2>/dev/null || echo '[]')"
  if [[ -z "$kind" ]]; then
    kinds="$(jq -r '[.[].agent | if . == "kiro-cli" then "kiro" else . end] | unique | join(" ")' <<<"$running")"
    if [[ "$kinds" == *" "* ]]; then
      echo "running herd agents use several kinds ($kinds); pass --kind" >&2; exit 2
    elif [[ -n "$kinds" ]]; then
      kind="$kinds"; kind_from="running herd"
      valid_kind "$kind" || { echo "running herd agents are '$kind', which herd.sh cannot start; pass --kind" >&2; exit 2; }
    fi
  fi
  if [[ -z "$worktrees" ]]; then
    in_wt="$(jq -r --arg r "$worktree_root/" '[.[] | select(.name != "skate-lead" and .name != "skate-gamedev" and .name != "skate-modeler") | (.cwd | startswith($r))] | unique | join(" ")' <<<"$running")"
    case "$in_wt" in
      true) worktrees=1; worktrees_from="running herd" ;;
      false) worktrees=0; worktrees_from="running herd" ;;
      "") ;;
      *) echo "running domain agents are partly in worktrees, partly in the main checkout; pass --worktrees or --no-worktrees" >&2; exit 2 ;;
    esac
  fi
  conf="$repo/tools/herdr/herd.conf"
  if [[ -f "$conf" ]]; then
    while IFS='=' read -r key value; do
      value="${value%$'\r'}"
      case "$key" in
        kind) [[ -n "$kind" ]] || { kind="$value"; kind_from="herd.conf"; } ;;
        worktrees) [[ -n "$worktrees" ]] || { worktrees="$value"; worktrees_from="herd.conf"; } ;;
      esac
    done < <(grep -E '^[a-z]+=' "$conf")
  fi
  [[ -n "$kind" ]] || { kind=copilot; kind_from="default"; }
  [[ -n "$worktrees" ]] || { worktrees=0; worktrees_from="default"; }
  valid_kind "$kind" || { echo "herd.conf: kind must be copilot, opencode, claude, kiro or agy (got '$kind')" >&2; exit 2; }
  [[ "$worktrees" == 0 || "$worktrees" == 1 ]] || { echo "herd.conf: worktrees must be 0 or 1 (got '$worktrees')" >&2; exit 2; }
fi

# Map kind to the actual CLI binary name.
case "$kind" in
  kiro) cli=kiro-cli ;;
  *)    cli="$kind" ;;
esac
if ((!builder_only)); then
  command -v "$cli" >/dev/null || { echo "missing required command: $cli" >&2; exit 1; }
  [[ "$kind" != copilot ]] && "$repo/tools/herdr/sync-agents.sh"
fi
# Rule 13 pre-commit hook (comment patterns) for the main checkout and every worktree.
"$repo/tools/herdr/install-hooks.sh" "$repo"

if ((worktrees && !builder_only)); then
  # Worktrees only contain committed files, so the agent definitions must be committed.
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

agent_running() { herdr agent get "$1" >/dev/null 2>&1; }

ws_id="$(herdr workspace list | jq -r --arg l "$ws_label" '[.result.workspaces[] | select(.label == $l)][0].workspace_id // empty')"
fresh_root=""
fresh_tab=""
if [[ -z "$ws_id" ]]; then
  created="$(herdr workspace create --cwd "$repo" --label "$ws_label" --no-focus)"
  ws_id="$(jq -r '.result.workspace.workspace_id' <<<"$created")"
  fresh_root="$(jq -r '.result.root_pane.pane_id' <<<"$created")"
  fresh_tab="$(jq -r '.result.tab.tab_id' <<<"$created")"
  echo "created workspace $ws_label ($ws_id)"
fi

new_tab_pane() { # label cwd -> pane id
  herdr tab create --workspace "$ws_id" --cwd "$2" --label "$1" --no-focus | jq -r '.result.root_pane.pane_id'
}

worktree_pane() { # domain -> pane id (root pane of the worktree workspace)
  local d="$1" out wsid
  # Keep worktrees on the same (Windows) drive as the repo: cmd.exe/gradlew.bat can't run from \\wsl$ paths.
  local path="$worktree_root/$d"
  if ! out="$(herdr worktree create --cwd "$repo" --branch "agents/$d" --path "$path" --label "skate-$d" --no-focus 2>/dev/null)"; then
    out="$(herdr worktree open --cwd "$repo" --branch "agents/$d" --label "skate-$d" --no-focus)"
  fi
  wsid="$(jq -r '.result.workspace.workspace_id' <<<"$out")"
  # Copilot shows a blocking "trust this folder" prompt for unknown directories.
  if [[ "$kind" == copilot ]] && ! grep -qF "\"$path\"" "$HOME/.copilot/config.json" 2>/dev/null; then
    echo "  warning: $path is not in ~/.copilot/config.json trustedFolders; the agent may block on a trust prompt" >&2
  fi
  if [[ "$kind" == agy ]] && ! grep -qF "\"$path\"" "$HOME/.gemini/antigravity-cli/settings.json" 2>/dev/null; then
    echo "  warning: $path is not in ~/.gemini/antigravity-cli/settings.json trustedWorkspaces; agy may ask to trust it" >&2
  fi
  herdr pane list --workspace "$wsid" | jq -r '.result.panes[0].pane_id'
}

start_agent() { # name pane
  local name="$1" pane="$2" i
  ((start)) || { echo "  $name -> $pane (layout only)"; return; }
  local args=(agent start "$name" --kind "$cli" --pane "$pane" --timeout 120000 --)
  if [[ "$kind" == claude ]]; then
    # Panes inherit the herdr server's environment; if it was started from a shell pointed at a
    # local model server (e.g. LM Studio), Claude Code would send its requests there instead.
    herdr pane run "$pane" "unset ANTHROPIC_BASE_URL ANTHROPIC_AUTH_TOKEN ANTHROPIC_API_KEY ANTHROPIC_MODEL" >/dev/null
  fi
  # Agents in worktrees must read the lead's live task tracker, not their branch's copy of .issues/.
  herdr pane run "$pane" "export ISSUES_DIR='$repo'" >/dev/null
  herdr pane run "$pane" "export PATH='$main_repo/tools/herdr/shims':\"\$PATH\"" >/dev/null
  if [[ "$kind" == copilot || "$kind" == claude || "$kind" == kiro || "$kind" == agy ]]; then
    args+=(--agent "$name")
  else
    # OpenCode's TUI has no --agent flag: select the primary agent through inline config,
    # and use a private server so the shared background service doesn't ignore that env.
    args+=(--standalone)
    herdr pane run "$pane" "export OPENCODE_CONFIG_CONTENT='{\"default_agent\":\"$name\"}'" >/dev/null
  fi
  if [[ "$kind" == copilot ]] && ((auto)); then
    args+=(--autopilot --allow-all --max-autopilot-continues 50)
  fi
  if [[ "$kind" == agy ]] && ((auto)); then
    args+=(--mode auto)
  fi
  args+=("${extra[@]}")
  for i in 1 2 3 4 5 6 7 8 9 10; do # a fresh shell is busy until its first prompt
    if herdr "${args[@]}" >/dev/null 2>/tmp/herd-$name.err; then
      echo "  $name -> $pane ($kind)"; return
    fi
    grep -q agent_pane_busy /tmp/herd-$name.err || break # only retry while the shell starts
    sleep 2
  done
  echo "  $name -> FAILED: $(cat /tmp/herd-$name.err)" >&2
  if grep -q agent_pane_busy /tmp/herd-$name.err; then
    local fg
    fg="$(herdr pane process-info --pane "$pane" | jq -r '[.result.process_info.foreground_processes[].cmdline] | join(" | ")')"
    echo "    pane $pane is running: $fg" >&2
    echo "    Your shell startup may be waiting for input; guard it with [[ \$HERDR_ENV == 1 ]] or answer it in the pane, then re-run." >&2
  fi
}

if ((builder_only)); then
  echo "workspace $ws_label ($ws_id), builder only"
else
  echo "workspace $ws_label ($ws_id), kind=$kind ($kind_from), worktrees=$worktrees ($worktrees_from)"
fi

# Shared code graph (graphify): agents read it before grepping; worktrees link to the main checkout's copy.
if ! command -v graphify >/dev/null; then
  echo "  warning: graphify is not installed (uv tool install graphifyy); agents fall back to grep" >&2
elif [[ ! -f "$repo/graphify-out/graph.json" ]]; then
  echo "  warning: no code graph yet; build it with tools/herdr/graph.sh build (~5 min)" >&2
fi

if ((lead)); then
  if agent_running skate-lead; then
    echo "  skate-lead already running"
  else
    if [[ -n "$fresh_root" ]]; then
      pane="$fresh_root"; fresh_root=""; herdr tab rename "$fresh_tab" lead >/dev/null
    else
      pane="$(new_tab_pane lead "$repo")"
    fi
    herdr pane rename "$pane" lead >/dev/null 2>&1 || true
    start_agent skate-lead "$pane"
  fi
fi

# Every agent builds through this one queue (TLG-33): tools/herdr/build.sh never runs Gradle itself.
if ((builder && start)); then
  if "$repo/tools/herdr/build.sh" ping >/dev/null 2>&1; then
    echo "  skate-builder already running"
  else
    if [[ -n "$fresh_root" ]]; then
      pane="$fresh_root"; fresh_root=""; herdr tab rename "$fresh_tab" builder >/dev/null
    else
      pane="$(new_tab_pane builder "$repo")"
    fi
    herdr pane rename "$pane" builder >/dev/null 2>&1 || true
    herdr pane run "$pane" "'$repo/tools/herdr/builder.sh' serve" >/dev/null
    echo "  skate-builder -> $pane"
  fi
fi

for d in "${domains[@]}"; do
  name="skate-$d"
  if agent_running "$name"; then echo "  $name already running"; continue; fi
  if ((worktrees)); then
    pane="$(worktree_pane "$d")"
  elif [[ -n "$fresh_root" ]]; then
    pane="$fresh_root"; fresh_root=""; herdr tab rename "$fresh_tab" "$d" >/dev/null
  else
    pane="$(new_tab_pane "$d" "$repo")"
  fi
  herdr pane rename "$pane" "$d" >/dev/null 2>&1 || true
  start_agent "$name" "$pane"
done
# The game agents (gamedev TLG-88, modeler TLG-200) work as engine users: in the game's repo, with an engine install.
game_dist=""
find_game_dist() { # sets game_dist, the engine install of the game agents; warns when it is missing or not at master
  local dist_root local_app master_head dist_head dist_commit
  game_dist="${SKATE_GAMEDEV_DIST:-}"
  if [[ -z "$game_dist" ]]; then
    dist_root="${SKATE_BUILDER_DIST:-}"
    if [[ -z "$dist_root" ]] && local_app="$(cmd.exe /c 'echo %LOCALAPPDATA%' 2>/dev/null | tr -d '\r')" && [[ -n "$local_app" ]]; then
      dist_root="$(wslpath -u "$local_app")/skate-builder/dist"
    fi
    # TLG-147: the main checkout's install (the lead rebuilds it from master), even when the herd starts in a worktree.
    game_dist="${dist_root:-$HOME/.skate-builder/spool/dist}/$(basename "$main_repo")"
  fi
  if [[ ! -f "$game_dist/bin/skate.bat" ]]; then
    echo "  warning: no engine install at $game_dist; run tools/herdr/build.sh dist in $main_repo (or set SKATE_GAMEDEV_DIST)" >&2
  elif master_head="$(git -C "$main_repo" rev-parse -q --verify master 2>/dev/null)"; then
    dist_head="$(jq -r '.head // empty' "$game_dist/dist.json" 2>/dev/null || true)"
    # dist.json holds a short head (TLG-163), so compare the commit it names.
    dist_commit="$(git -C "$main_repo" rev-parse -q --verify "${dist_head:-none}^{commit}" 2>/dev/null || true)"
    if [[ "$dist_commit" != "$master_head" ]]; then
      echo "  warning: the engine install at $game_dist is at ${dist_head:-an unknown head}, not master (${master_head:0:9}); run tools/herdr/build.sh dist in $main_repo on master" >&2
    fi
  fi
}

models_worktree() { # game checkout, worktree path: creates the worktree on branch models when missing
  local from=(-b models "$2" main)
  [[ ! -e "$2/.git" ]] || return 0
  ! git -C "$1" show-ref --verify --quiet refs/heads/models || from=("$2" models)
  git -C "$1" worktree add --quiet "${from[@]}"
}

start_game_agent() { # gamedev|modeler
  local label="$1" name="skate-$1" dir="${SKATE_GAMEDEV_DIR:-${main_repo%/*}/crashbang}" src_def exclude pane
  if agent_running "$name"; then echo "  $name already running"; return; fi
  if ! git -C "$dir" rev-parse --is-inside-work-tree >/dev/null 2>&1; then
    echo "  $name -> FAILED: no game checkout at $dir (clone it there or set SKATE_GAMEDEV_DIR)" >&2; return
  fi
  dir="$(cd "$dir" && pwd)"
  if [[ "$label" == modeler ]]; then
    if ! models_worktree "$dir" "$dir-worktrees/modeler"; then
      echo "  $name -> FAILED: no worktree on branch models at $dir-worktrees/modeler (git's message is above)" >&2; return
    fi
    dir="$dir-worktrees/modeler"
  fi
  [[ -n "$game_dist" ]] || find_game_dist
  # The agent definition for this kind, copied into the game checkout (where the CLI looks) and kept out of its git.
  case "$kind" in
    opencode) src_def=".opencode/agents/$name.md" ;;
    claude) src_def=".claude/agents/$name.md" ;;
    kiro) src_def=".kiro/agents/$name.md" ;;
    agy) src_def=".agents/agents/$name.md" ;;
    *) src_def=".github/agents/$name.agent.md" ;;
  esac
  mkdir -p "$dir/$(dirname "$src_def")"
  cp "$repo/$src_def" "$dir/$src_def"
  exclude="$(git -C "$dir" rev-parse --git-path info/exclude)"
  [[ "$exclude" == /* ]] || exclude="$dir/$exclude"
  mkdir -p "$(dirname "$exclude")"
  grep -qxF "/$src_def" "$exclude" 2>/dev/null || echo "/$src_def" >>"$exclude"
  # Claude Code asks once whether to trust a new folder (it loads the kit's agents, skills and .mcp.json); only the
  # human answers that, in the agent's pane.
  if [[ "$kind" == claude ]] && ! jq -e --arg p "$dir" \
      '[.projects // {} | to_entries[] | select(.value.hasTrustDialogAccepted == true) | .key
        | select(. == $p or ($p | startswith(. + "/")))] | length > 0' "$HOME/.claude.json" >/dev/null 2>&1; then
    echo "  warning: Claude Code does not trust $dir yet; $name waits at its trust prompt until the human answers it in the $label pane" >&2
  fi
  pane="$(new_tab_pane "$label" "$dir")"
  herdr pane rename "$pane" "$label" >/dev/null 2>&1 || true
  if ((start)); then
    herdr pane run "$pane" "export SKATE_DIST='$game_dist' PATH='$main_repo/tools/herdr/gamedev-bin':\"\$PATH\"" >/dev/null
  fi
  start_agent "$name" "$pane"
}
for a in "${game_agents[@]}"; do start_game_agent "$a"; done

if ((worktrees && ${#domains[@]})) && command -v graphify >/dev/null; then "$repo/tools/herdr/graph.sh" link; fi

((builder_only)) && exit 0
cat <<MSG

Dispatch work through the lead, or directly:
  herdr agent prompt skate-lead "Plan the next round from issues ready and dispatch ready P0 tasks."
  herdr agent prompt skate-render "Work on REN-01 (issues show REN-01)." --wait
  herdr agent read skate-render --source recent-unwrapped --lines 120
MSG
