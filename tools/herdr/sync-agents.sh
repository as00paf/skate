#!/usr/bin/env bash
# Generates OpenCode agents (.opencode/agents/<name>.md), Claude Code agents
# (.claude/agents/<name>.md), and Kiro agents (.kiro/agents/<name>.md) from the
# Copilot CLI agent definitions (.github/agents/<name>.agent.md), which are the
# source of truth. Also mirrors .github/skills into .claude/skills and
# .kiro/skills.
set -euo pipefail

repo="$(git -C "$(dirname "${BASH_SOURCE[0]}")" rev-parse --show-toplevel)"
src="$repo/.github/agents"
oc_dst="$repo/.opencode/agents"
cl_dst="$repo/.claude/agents"
ki_dst="$repo/.kiro/agents"
ag_dst="$repo/.agents/agents"
mkdir -p "$oc_dst" "$cl_dst" "$ki_dst" "$ag_dst"

# TLG-22: every agent states the question rule (GameEngine.md rule 11: only skate-lead asks the human) and loads
# the task-observer skill at session start. Refuse to generate agents that lost either.
missing=()
for f in "$src"/*.agent.md; do
  grep -q 'rule 11' "$f" || missing+=("$(basename "$f"): no question rule (GameEngine.md rule 11)")
  grep -q '^## Code navigation: graphify' "$f" || missing+=("$(basename "$f"): no '## Code navigation: graphify' section")
  grep -q '`issues' "$f" || missing+=("$(basename "$f"): no use of the issues task tracker (GameEngine.md rule 7)")
  grep -Eq '^## (Session start: task-observer|Task observations \(light mode\))' "$f" || missing+=("$(basename "$f"): no task-observer section ('## Session start: task-observer' or '## Task observations (light mode)')")
  # TLG-37: every build goes through skate-builder (docs/design/TLG-33.md). The Build & test section (the whole file
  # when it has none, as skate-lead) may name gradlew only in a "never" sentence, and the section must use build.sh.
  build="$(awk '/^## / {on = ($0 ~ /^## Build & test/)} on' "$f")"
  if [[ -n "$build" ]]; then
    grep -q 'tools/herdr/build.sh' <<<"$build" || missing+=("$(basename "$f"): '## Build & test' does not use tools/herdr/build.sh")
  else
    build="$(cat "$f")"
  fi
  while IFS= read -r line; do
    missing+=("$(basename "$f"): runs Gradle directly instead of tools/herdr/build.sh: ${line:0:120}")
  done < <(grep -i 'gradlew' <<<"$build" | grep -iv 'never' || true)
  # TLG-104, TLG-164: a domain agent (one that reports DONE with its tests) runs build.sh check (tests, lint and guards in
  # one job) before DONE and reports its parts there.
  if grep -q '`DONE <TASK-ID>:.*(tests:' "$f"; then
    grep -q 'build.sh check' <<<"$build" || missing+=("$(basename "$f"): '## Build & test' does not run build.sh check before DONE")
    for part in lint guards check; do
      grep -q "\`DONE <TASK-ID>:.*; $part:" "$f" || missing+=("$(basename "$f"): the DONE line does not report $part")
    done
  fi
  # TLG-139: after TLG-106 a package's tests may sit under any of the three test roots, so an agent that owns paths
  # names all of them.
  if grep -q '^## Owned paths' "$f"; then
    for root in src/test/kotlin engine-runtime/src/test/kotlin engine-desktop/src/test/kotlin; do
      grep -q "\`$root\`" "$f" || missing+=("$(basename "$f"): '## Owned paths' does not name the test root $root")
    done
  fi
done
if ((${#missing[@]})); then
  printf 'sync-agents: %s\n' "${missing[@]}" >&2
  exit 1
fi

count=0
for f in "$src"/*.agent.md; do
  name="$(basename "$f" .agent.md)"
  description="$(sed -n 's/^description: //p' "$f" | head -n1)"
  description="${description#\"}"; description="${description%\"}"
  note="<!-- Generated from .github/agents/${name}.agent.md by tools/herdr/sync-agents.sh. Do not edit. -->"
  # Strip the Copilot front matter (first --- ... --- block).
  body="$(awk 'BEGIN{n=0} n<2 && /^---[[:space:]]*$/ {n++; next} n>=2' "$f")"
  {
    echo "---"
    echo "description: \"${description//\"/\\\"}\""
    echo "mode: all"
    echo "---"
    echo "$note"
    echo "$body"
  } > "$oc_dst/$name.md"
  {
    echo "---"
    echo "name: $name"
    echo "description: \"${description//\"/\\\"}\""
    echo "---"
    echo "$note"
    echo "$body"
  } > "$cl_dst/$name.md"
  {
    echo "---"
    echo "name: $name"
    echo "description: \"${description//\"/\\\"}\""
    echo 'tools: ["read", "write", "shell", "web"]'
    echo "---"
    echo "$note"
    echo "$body"
  } > "$ki_dst/$name.md"
  # Antigravity CLI (agy --agent <name>): a main agent with the full tool set.
  {
    echo "---"
    echo "name: $name"
    echo "description: \"${description//\"/\\\"}\""
    echo "mainAgent: true"
    echo "subagent: false"
    echo "tools: [read_file, edit_file, write_file, run_command, manage_task, search_web]"
    echo "---"
    echo "$note"
    echo "$body"
  } > "$ag_dst/$name.md"
  count=$((count + 1))
done
echo "synced $count agents into ${oc_dst#"$repo"/}, ${cl_dst#"$repo"/}, ${ki_dst#"$repo"/} and ${ag_dst#"$repo"/}"

rm -rf "$repo/.claude/skills"
cp -r "$repo/.github/skills" "$repo/.claude/skills"
echo "synced skills into .claude/skills"

rm -rf "$repo/.kiro/skills"
cp -r "$repo/.github/skills" "$repo/.kiro/skills"
echo "synced skills into .kiro/skills"

rm -rf "$repo/.agents/skills"
cp -r "$repo/.github/skills" "$repo/.agents/skills"
echo "synced skills into .agents/skills"
