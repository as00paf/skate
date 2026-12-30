#!/usr/bin/env bash
# Offline test of the herd setup (TLG-22): the SessionStart hook (session-start.sh), the question-rule /
# task-observer guard in sync-agents.sh, and how herd.sh picks kind and worktree mode (TLG-83, stub herdr). Needs bash, git and jq. Run: tools/herdr/herd-setup.test.sh
# check() evals its condition later, so conditions are single-quoted on purpose and the variables they read
# (ctx, err) look unused to shellcheck.
# shellcheck disable=SC2016,SC2034
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
check() { if eval "$2"; then pass "$1"; else fail "$1"; fi; }

# The lead path: a fixed project dir outside ../skate-worktrees, so the test also passes when run from a worktree.
hook() { env -u HERDR_ENV CLAUDE_PROJECT_DIR=/lead-checkout "$@" bash "$here/session-start.sh"; }
context() { jq -er '.hookSpecificOutput | select(.hookEventName == "SessionStart") | .additionalContext' <<<"$1"; }

# --- session-start.sh ---------------------------------------------------------------------------------------------
check "hook is silent outside herdr" '[[ -z "$(hook TASK_OBSERVER_ROOT="$work/none")" ]]'

out=$(hook HERDR_ENV=1 TASK_OBSERVER_ROOT="$work/none")
check "hook prints valid SessionStart JSON in herdr" 'context "$out" >/dev/null'
ctx=$(context "$out")
check "hook names task-observer and the shared workspace" '[[ $ctx == *task-observer* && $ctx == *"$work/none"* ]]'
check "hook states the question rule" '[[ $ctx == *"rule 11"* && $ctx == *"only skate-lead asks the human"* ]]'
check "no observations: no review reminder" '[[ $ctx != *"review is due"* ]]'

obs="$work/obs"
mkdir -p "$obs/skill-observations/observation-log"
printf -- '---\nstatus: open\n---\n' >"$obs/skill-observations/observation-log/a.md"
printf -- '---\nstatus: open\n---\n' >"$obs/skill-observations/observation-log/b.md"
printf -- '---\nstatus: resolved\n---\n' >"$obs/skill-observations/observation-log/c.md"
review() { # last-review-date contents -> additionalContext
  if [[ -n "$1" ]]; then printf '%s\r\n' "$1" >"$obs/skill-observations/last-review-date.txt"; else rm -f "$obs/skill-observations/last-review-date.txt"; fi
  context "$(hook HERDR_ENV=1 TASK_OBSERVER_ROOT="$obs")"
}
ctx=$(review "")
check "counts only open observations" '[[ $ctx == *"2 open observations; last review: never."* ]]'
printf -- '---\nstatus: "open"\n---\n' >"$obs/skill-observations/observation-log/d.md"
printf -- "---\r\nstatus: 'open' # note\r\n---\r\n" >"$obs/skill-observations/observation-log/e.md"
printf -- '---\nstatus: "actioned"\n---\nstatus: open\n' >"$obs/skill-observations/observation-log/f.md"
check "counts quoted open statuses, and only in the frontmatter" '[[ $(review "") == *" 4 open observations;"* ]]'
check "no staging manifest: no count of it" '[[ $(review "") != *PENDING.md* ]]'
mkdir -p "$obs/skill-updates"
manifest() { printf '%s\n' "$@" >"$obs/skill-updates/PENDING.md"; review ""; }
check "staged entries: those without an installed heading count" \
  '[[ $(manifest "# Staged, not installed" "Installed 2026-12-22: x" "## 2026-12-13 review" "- a" "## 2026-12-13: installed" "## 2026-12-16 one" "## 2026-12-16 two, not installed" "## 2026-12-20 three (installed 2026-12-21)") == *" 2 entries of $obs/skill-updates/PENDING.md are not installed"* ]]'
check "staged entries: all installed reads 0" '[[ $(manifest "## 2026-12-13 review" "## 2026-12-13: installed") == *" 0 entries of "* ]]'
check "both sessions name observe.py as the way to log" \
  '[[ $(review "") == *tools/herdr/observe.py* && $(context "$(env HERDR_ENV=1 CLAUDE_PROJECT_DIR=/x/skate-worktrees/qa bash "$here/session-start.sh")") == *tools/herdr/observe.py* ]]'
check "never reviewed: reminder fires" '[[ $ctx == *"review is due"* ]]'
check "reviewed 30 days ago: reminder fires" '[[ $(review "$(date -d "30 days ago" +%F)") == *"review is due"* ]]'
check "reviewed 2 days ago: reminder stays silent" '[[ $(review "$(date -d "2 days ago" +%F)") != *"review is due"* ]]'

odd="$work/we\"ird\\path"
mkdir -p "$odd"
check "quotes and backslashes in the path keep the JSON valid" 'context "$(hook HERDR_ENV=1 TASK_OBSERVER_ROOT="$odd")" | grep -qF "$odd"'

check "settings.json registers the hook" \
  'jq -e ".hooks.SessionStart[].hooks[] | select(.command | contains(\"tools/herdr/session-start.sh\"))" "$repo/.claude/settings.json" >/dev/null'

# --- sync-agents.sh guard -----------------------------------------------------------------------------------------
fake="$work/repo"
mkdir -p "$fake/tools/herdr" "$fake/.github"
cp "$here/sync-agents.sh" "$fake/tools/herdr/"
cp -r "$repo/.github/agents" "$repo/.github/skills" "$fake/.github/"
git -C "$fake" init -q

check "sync succeeds on the repo's agent sources" '"$fake/tools/herdr/sync-agents.sh" >/dev/null'
lacking=()
for f in "$fake"/.claude/agents/*.md "$fake"/.opencode/agents/*.md; do
  if ! grep -q 'rule 11' "$f" || ! grep -Eq '^## (Session start: task-observer|Task observations \(light mode\))' "$f"; then lacking+=("${f#"$fake"/}"); fi
done
check "every generated agent has the question rule and task-observer" '((${#lacking[@]} == 0))'
((${#lacking[@]} == 0)) || printf '     lacking: %s\n' "${lacking[@]}" >&2
check "every light-mode agent logs with observe.py, never with the skill's script" \
  '[[ -z $(grep -LE "observe.py <short-slug>|\`observe <short-slug>|^## Session start: task-observer" "$fake"/.claude/agents/*.md) ]] && ! grep -lq new-observation.sh "$fake"/.claude/agents/*.md'
check "every source agent is generated for Claude and OpenCode" \
  '[[ $(ls "$fake/.github/agents" | wc -l) -eq $(ls "$fake/.claude/agents" | wc -l) && $(ls "$fake/.github/agents" | wc -l) -eq $(ls "$fake/.opencode/agents" | wc -l) ]]'

sed -i 's/rule 11/rule eleven/g' "$fake/.github/agents/skate-render.agent.md"
sed -i 's/^## Task observations (light mode)/## Observations/' "$fake/.github/agents/skate-audio.agent.md"
rm "$fake/.claude/agents/skate-render.md"
if err=$("$fake/tools/herdr/sync-agents.sh" 2>&1 >/dev/null); then fail "sync must refuse sources without the rule"; else pass "sync refuses sources without the rule"; fi
check "the error names each broken file" '[[ $err == *"skate-render.agent.md: no question rule"* && $err == *"skate-audio.agent.md: no task-observer section"* ]]'
check "a refused sync generates nothing" '[[ ! -e "$fake/.claude/agents/skate-render.md" ]]'

# --- herd.sh: kind and worktree mode for agents it starts implicitly --------------------------------------------
# A stub herdr records every call; herd.sh runs in a scratch repo whose helper scripts are no-ops.
herd="$work/herd/skate"
stub="$work/herdr-stub"
mkdir -p "$herd/tools/herdr" "$herd/.claude/agents" "$herd/.github/agents" "$stub/bin" "$work/home"
cp "$here/herd.sh" "$herd/tools/herdr/"
# Its own herd.conf: the shipped one is a setting the human changes. Both values differ from herd.sh's built-in defaults.
printf 'kind=claude\nworktrees=1\n' >"$herd/tools/herdr/herd.conf"
for s in sync-agents.sh install-hooks.sh build.sh graph.sh; do printf '#!/usr/bin/env bash\nexit 0\n' >"$herd/tools/herdr/$s"; done
touch "$herd/.claude/agents/skate-render.md" "$herd/.github/agents/skate-render.agent.md"
git -C "$herd" init -q
git -C "$herd" add -A
git -C "$herd" -c user.name=t -c user.email=t@t commit -qm init
for b in claude copilot opencode issues; do printf '#!/usr/bin/env bash\nexit 0\n' >"$stub/bin/$b"; done
cat >"$stub/bin/herdr" <<'STUB'
#!/usr/bin/env bash
echo "$*" >>"$HERDR_STUB/calls"
case "$1 $2" in
  "status server") ;;
  "agent list") cat "$HERDR_STUB/agents.json" ;;
  "agent get") jq -e --arg n "$3" '.result.agents[] | select(.name == $n)' "$HERDR_STUB/agents.json" >/dev/null ;;
  "workspace list") echo '{"result":{"workspaces":[{"label":"skate","workspace_id":"w1"}]}}' ;;
  "worktree create") echo '{"result":{"workspace":{"workspace_id":"wt"}}}' ;;
  "pane list") echo '{"result":{"panes":[{"pane_id":"wt:p1"}]}}' ;;
  "tab create") echo '{"result":{"root_pane":{"pane_id":"tab:p1"}}}' ;;
esac
STUB
chmod +x "$stub/bin/"* "$herd/tools/herdr/"*.sh
wt="$work/herd/skate-worktrees"
agent_json() { # kind:cwd:name ... -> herdr agent list JSON
  local a out=()
  for a in "$@"; do IFS=: read -r k c n <<<"$a"; out+=("{\"agent\":\"$k\",\"cwd\":\"$c\",\"name\":\"$n\"}"); done
  local IFS=,
  echo "{\"result\":{\"agents\":[${out[*]}]}}"
}
run_herd() { # agents-json args... -> herd.sh output; calls in $stub/calls
  echo "$1" >"$stub/agents.json"
  : >"$stub/calls"
  shift
  env HOME="$work/home" HERDR_STUB="$stub" PATH="$stub/bin:$PATH" bash "$herd/tools/herdr/herd.sh" --no-builder "$@" 2>&1
}
started() { grep "^agent start $1 " "$stub/calls" || true; }

herd_up=$(agent_json "claude:$herd:skate-lead" "claude:$wt/render:skate-render" "claude:$wt/ecs:skate-ecs")
out=$(run_herd "$herd_up" render ecs qa)
check "bare herd.sh: the missing agent starts with the running herd's kind" '[[ $(started skate-qa) == *"--kind claude "* ]]'
check "bare herd.sh: the missing agent gets its own worktree" 'grep -q "^worktree create .*--branch agents/qa --path $wt/qa " "$stub/calls"'
check "bare herd.sh: no tab in the main checkout" '! grep -q "^tab create" "$stub/calls"'
check "bare herd.sh: running agents are left alone" '[[ -z $(started skate-render) && -z $(started skate-ecs) ]]'
check "herd.sh says where kind and mode came from" '[[ $out == *"kind=claude (running herd), worktrees=1 (running herd)"* ]]'

out=$(run_herd "$(agent_json)" --no-lead qa)
check "no herd running: herd.conf decides" '[[ $out == *"kind=claude (herd.conf), worktrees=1 (herd.conf)"* && $(started skate-qa) == *"--kind claude "* ]]'
check "the shipped herd.conf sets a kind and worktree mode herd.sh accepts" \
  'grep -Eqx "kind=(copilot|opencode|claude|kiro|agy)" "$here/herd.conf" && grep -Eqx "worktrees=[01]" "$here/herd.conf"'
check "no herd running: still a worktree" 'grep -q "^worktree create .*--branch agents/qa " "$stub/calls"'

out=$(run_herd "$herd_up" --kind copilot --no-worktrees qa)
check "flags beat the running herd" '[[ $(started skate-qa) == *"--kind copilot "* ]] && grep -q "^tab create .*--cwd $herd --label qa" "$stub/calls"'

if out=$(run_herd "$(agent_json "claude:$wt/render:skate-render" "copilot:$wt/ecs:skate-ecs")" qa); then
  fail "a herd of mixed kinds must need --kind"
else
  check "a herd of mixed kinds needs --kind" '[[ $out == *"pass --kind"* ]] && ! grep -q "^agent start" "$stub/calls"'
fi
if out=$(run_herd "$(agent_json "claude:$wt/render:skate-render" "claude:$herd:skate-ecs")" qa); then
  fail "a herd half in worktrees must need --(no-)worktrees"
else
  check "a herd half in worktrees needs --(no-)worktrees" '[[ $out == *"--no-worktrees"* ]]'
fi

# --- herd.sh ux-reviewer (TLG-142): a domain without a task prefix, started like the others -------------------------
out=$(run_herd "$herd_up" ux-reviewer)
check "ux-reviewer: herd.sh starts skate-ux-reviewer with the running herd's kind" '[[ $(started skate-ux-reviewer) == *"--kind claude "* && $(started skate-ux-reviewer) == *"--agent skate-ux-reviewer"* ]]'
check "ux-reviewer: in its own worktree, branch agents/ux-reviewer" 'grep -q "^worktree create .*--branch agents/ux-reviewer --path $wt/ux-reviewer " "$stub/calls"'
out=$(run_herd "$herd_up" --no-lead)
check "ux-reviewer: part of the default herd" '[[ -n $(started skate-ux-reviewer) ]]'
check "ux-reviewer: its agent source and the approved skill exist" \
  '[[ -f "$repo/.github/agents/skate-ux-reviewer.agent.md" && -f "$repo/.github/skills/nielsen-usability-heuristics/SKILL.md" && -f "$repo/.github/skills/nielsen-usability-heuristics/LICENSE" ]]'
check "ux-reviewer: the installed skill is the approved upstream blob, unchanged" \
  '[[ $(git -C "$repo" hash-object "$repo/.github/skills/nielsen-usability-heuristics/SKILL.md") == f8d1bb489d8c23e9576b6e9ac9b3d2eff1dff896 ]]'

# --- herd.sh gamedev (TLG-88): the game agent runs in the game's checkout, never a worktree --------------------------
game="$work/herd/crashbang"
git init -q "$game"
echo "skate-gamedev for claude" >"$herd/.claude/agents/skate-gamedev.md"
mkdir -p "$work/dist/bin" && touch "$work/dist/bin/skate.bat"
run_game() { SKATE_GAMEDEV_DIST="$work/dist" run_herd "$@"; }
out=$(run_game "$herd_up" gamedev)
check "gamedev: a tab in the game checkout, no worktree" \
  'grep -q "^tab create .*--cwd $game --label gamedev" "$stub/calls" && ! grep -q "^worktree" "$stub/calls"'
check "gamedev: starts with the running herd's kind, beside worktree agents" '[[ $(started skate-gamedev) == *"--kind claude "* ]]'
check "gamedev: no domain agent is started with it" '[[ -z $(started skate-qa) ]]'
check "gamedev: the install and the skate shims are on its PATH" \
  'grep -q "^pane run tab:p1 export SKATE_DIST=.$work/dist. PATH=.$herd/tools/herdr/gamedev-bin." "$stub/calls"'
check "gamedev: its agent file is copied into the game checkout and kept out of its git" \
  '[[ -f "$game/.claude/agents/skate-gamedev.md" ]] && grep -qxF /.claude/agents/skate-gamedev.md "$game/.git/info/exclude" && [[ -z $(git -C "$game" status --porcelain) ]]'
out=$(run_game "$herd_up" gamedev)
check "gamedev: a second start adds no second exclude line" '[[ $(grep -c skate-gamedev "$game/.git/info/exclude") == 1 ]]'
out=$(run_game "$(agent_json "claude:$herd:skate-lead" "claude:$wt/render:skate-render" "claude:$game:skate-gamedev")" qa)
check "gamedev outside the worktrees does not make the herd 'partly in worktrees'" \
  '[[ $out == *"worktrees=1 (running herd)"* && $(started skate-qa) == *"--kind claude "* ]]'
out=$(SKATE_GAMEDEV_DIR="$work/nowhere" run_herd "$herd_up" gamedev) || true
check "gamedev: no game checkout, no agent" '[[ $out == *"no game checkout at $work/nowhere"* && -z $(started skate-gamedev) ]]'

# --- herd.sh modeler (TLG-200): like gamedev, in a worktree of the game's repo on branch models ----------------------
models="$game-worktrees/modeler"
echo "skate-modeler for claude" >"$herd/.claude/agents/skate-modeler.md"
out=$(run_game "$herd_up" modeler) || true
check "modeler: no branch main to start from, no agent" '[[ $out == *"skate-modeler -> FAILED"* && -z $(started skate-modeler) ]]'
git -C "$game" -c user.name=t -c user.email=t@t commit -q --allow-empty -m init
git -C "$game" branch -M main
git -C "$game" switch -q -c other
git -C "$game" -c user.name=t -c user.email=t@t commit -q --allow-empty -m "not on main"
out=$(run_game "$herd_up" modeler)
check "modeler: a clean start creates its worktree on branch models, from main" \
  '[[ $(git -C "$models" symbolic-ref --short HEAD) == models && $(git -C "$models" rev-parse HEAD) == $(git -C "$game" rev-parse main) ]]'
check "modeler: a tab in that worktree, the herd's kind, its own agent, no gamedev" \
  'grep -q "^tab create .*--cwd $models --label modeler" "$stub/calls" && [[ $(started skate-modeler) == *"--kind claude "*"--agent skate-modeler"* && -z $(started skate-gamedev) ]]'
check "modeler: the install and the skate shims are on its PATH" \
  'grep -q "^pane run tab:p1 export SKATE_DIST=.$work/dist. PATH=.$herd/tools/herdr/gamedev-bin." "$stub/calls"'
check "modeler: its agent file is copied into the worktree and kept out of its git" \
  '[[ -f "$models/.claude/agents/skate-modeler.md" && -z $(git -C "$models" status --porcelain) ]]'
git -C "$models" -c user.name=t -c user.email=t@t commit -q --allow-empty -m "a model"
models_head=$(git -C "$models" rev-parse HEAD)
out=$(run_game "$herd_up" modeler)
check "modeler: an existing worktree is used as it is" '[[ -n $(started skate-modeler) && $(git -C "$models" rev-parse HEAD) == "$models_head" ]]'
git -C "$game" worktree remove --force "$models"
out=$(run_game "$herd_up" modeler)
check "modeler: a removed worktree comes back with the commits of branch models" '[[ -n $(started skate-modeler) && $(git -C "$models" rev-parse HEAD) == "$models_head" ]]'
modeler_up=$(agent_json "claude:$herd:skate-lead" "claude:$wt/render:skate-render" "claude:$models:skate-modeler")
out=$(run_game "$modeler_up" modeler)
check "modeler: a second run says it is running and starts nothing" \
  '[[ $out == *"skate-modeler already running"* && -z $(started skate-modeler) ]] && ! grep -q "^tab create" "$stub/calls"'
out=$(run_game "$modeler_up" qa)
check "modeler outside the worktrees does not make the herd 'partly in worktrees'" \
  '[[ $out == *"worktrees=1 (running herd)"* && -n $(started skate-qa) ]]'

# TLG-147: started from a worktree, gamedev still uses the main checkout: its dist (<dist root>/skate, not .../qa), its shims
# and the game checkout beside it.
git -C "$herd" rev-parse -q --verify master >/dev/null || git -C "$herd" branch master
git -C "$herd" worktree add -q -b agents/qa "$wt/qa"
chmod +x "$wt/qa/tools/herdr/"*.sh
cp "$herd/.claude/agents/skate-gamedev.md" "$wt/qa/.claude/agents/"
dist_root="$work/dist-root"
mkdir -p "$dist_root/skate/bin" "$dist_root/qa/bin" && touch "$dist_root/skate/bin/skate.bat" "$dist_root/qa/bin/skate.bat"
run_wt_game() { # agents-json -> herd.sh gamedev from the qa worktree, no SKATE_GAMEDEV_DIST
  echo "$1" >"$stub/agents.json"
  : >"$stub/calls"
  env -u SKATE_GAMEDEV_DIST -u SKATE_GAMEDEV_DIR HOME="$work/home" HERDR_STUB="$stub" PATH="$stub/bin:$PATH" SKATE_BUILDER_DIST="$dist_root" \
    bash "$wt/qa/tools/herdr/herd.sh" --no-builder gamedev 2>&1
}
old_head=$(git -C "$herd" rev-parse --short master)
git -C "$herd" checkout -q master
git -C "$herd" -c user.name=t -c user.email=t@t commit -q --no-verify --allow-empty -m "master moves on"
echo "{\"head\": \"$(git -C "$herd" rev-parse --short master)\"}" >"$dist_root/skate/dist.json" # short, as builder.py writes it
out=$(run_wt_game "$herd_up")
check "gamedev from a worktree: the game beside and the dist and shims of the main checkout, not the worktree" \
  'grep -q "^tab create .*--cwd $game --label gamedev" "$stub/calls" && grep -q "^pane run tab:p1 export SKATE_DIST=.$dist_root/skate. PATH=.$herd/tools/herdr/gamedev-bin." "$stub/calls" && ! grep -q "$dist_root/qa" "$stub/calls"'
check "gamedev: a dist at master's head gives no warning" '[[ $out != *"not master"* && $out != *"no engine install"* ]]'
echo "{\"head\": \"$old_head\"}" >"$dist_root/skate/dist.json"
out=$(run_wt_game "$herd_up")
check "gamedev: a dist at an older master commit is warned about" '[[ $out == *"engine install at $dist_root/skate is at $old_head, not master"* ]]'
echo '{"head": "0123456789abcdef"}' >"$dist_root/skate/dist.json"
out=$(run_wt_game "$herd_up")
check "gamedev: a dist at a commit the repo does not have is warned about" '[[ $out == *"engine install at $dist_root/skate is at 0123456789abcdef, not master"* ]]'
rm "$dist_root/skate/dist.json"
out=$(run_wt_game "$herd_up")
check "gamedev: a dist without dist.json is warned about" '[[ $out == *"is at an unknown head, not master"* ]]'
rm -r "$dist_root/skate"
out=$(run_wt_game "$herd_up")
check "gamedev: no main dist names the main checkout to build it in" '[[ $out == *"no engine install at $dist_root/skate; run tools/herdr/build.sh dist in $herd "* ]]'

printf '#!/usr/bin/env bash\nexit 1\n' >"$herd/tools/herdr/build.sh" # ping: builder down
echo "$(agent_json "claude:$wt/render:skate-render" "copilot:$herd:skate-ecs")" >"$stub/agents.json"
: >"$stub/calls"
out=$(env HOME="$work/home" HERDR_STUB="$stub" PATH="$stub/bin:$PATH" bash "$herd/tools/herdr/herd.sh" --builder-only 2>&1) || true
check "--builder-only starts the builder, even beside a mixed herd" 'grep -q "^pane run tab:p1 .*builder.sh. serve" "$stub/calls"'
check "--builder-only starts no agent and no worktree" '! grep -Eq "^(agent start|worktree create)" "$stub/calls" && [[ $out != *"skate-lead"* ]]'

if ((fails)); then echo "$fails check(s) failed" >&2; exit 1; fi
echo "all herd setup checks passed"
