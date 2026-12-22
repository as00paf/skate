#!/usr/bin/env bash
# Offline tests of the sync-agents.sh guards (TLG-37: Build & test must use tools/herdr/build.sh, never gradlew) in a
# throwaway repo built from a real agent file. Run: tools/herdr/sync-agents.test.sh
set -euo pipefail

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
src="$(git -C "$here" rev-parse --show-toplevel)/.github/agents/skate-tooling.agent.md"
tmp="$(mktemp -d)"; trap 'rm -rf "$tmp"' EXIT
fails=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fails=$((fails + 1)); fi; }

repo="$tmp/skate"
git init -q "$repo"
mkdir -p "$repo/tools/herdr" "$repo/.github/agents" "$repo/.github/skills/x"
cp "$here/sync-agents.sh" "$repo/tools/herdr/"
echo "skill" > "$repo/.github/skills/x/SKILL.md"
agents="$repo/.github/agents"
sync() { out="$("$repo/tools/herdr/sync-agents.sh" 2>&1)" && code=0 || code=$?; }

cp "$src" "$agents/skate-a.agent.md"
sync
check "an agent file on build.sh syncs" '[[ $code == 0 && -f "$repo/.claude/agents/skate-a.md" ]]'

# A planted direct-Gradle line inside Build & test.
awk '{print} /^## Build & test/ {print "\n```bash\ncmd.exe /c gradlew.bat :test --tests X\n```"}' "$src" > "$agents/skate-b.agent.md"
sync
check "a planted gradlew block is refused" '[[ $code == 1 && "$out" == *"skate-b.agent.md: runs Gradle directly"*"gradlew.bat :test"* ]]'
check "nothing is generated when refused" '[[ ! -f "$repo/.claude/agents/skate-b.md" ]]'
rm "$agents/skate-b.agent.md"

# The old block: gradlew commands and no build.sh at all.
awk '/^## Build & test/ {print; print "\n```bash\ncmd.exe /c gradlew.bat test\n```\n"; skip = 1; next}
     /^## / {skip = 0} !skip' "$src" > "$agents/skate-c.agent.md"
sync
check "a Build & test without build.sh is refused" '[[ $code == 1 && "$out" == *"skate-c.agent.md: '"'"'## Build & test'"'"' does not use tools/herdr/build.sh"* ]]'
rm "$agents/skate-c.agent.md"

# A file with no Build & test section and no DONE line (the lead's): checked whole; "never" sentences are allowed.
awk '/^## / {skip = ($0 ~ /^## Build & test/)} !skip && !/`DONE <TASK-ID>:/' "$src" > "$agents/skate-d.agent.md"
echo "- Never run gradlew directly; use tools/herdr/build.sh." >> "$agents/skate-d.agent.md"
sync
check "a never-gradlew sentence outside Build & test is allowed" '[[ $code == 0 ]]'
echo "- Run \`cmd.exe /c gradlew.bat test\` once per round." >> "$agents/skate-d.agent.md"
sync
check "a file without Build & test is checked whole" '[[ $code == 1 && "$out" == *"skate-d.agent.md: runs Gradle directly"* ]]'
rm "$agents/skate-d.agent.md"

# TLG-104, TLG-164: a domain agent runs build.sh check before DONE and reports its parts in the DONE line.
grep -v 'build.sh check' "$src" > "$agents/skate-e.agent.md"
sync
check "a domain agent without build.sh check is refused" '[[ $code == 1 && "$out" == *"skate-e.agent.md: '"'"'## Build & test'"'"' does not run build.sh check"* ]]'
for part in lint guards check; do
  sed "/\`DONE <TASK-ID>:/s/; $part: <[^>]*>//" "$src" > "$agents/skate-e.agent.md"
  sync
  check "a DONE line without $part is refused" '[[ $code == 1 && "$out" == *"skate-e.agent.md: the DONE line does not report $part"* ]]'
done
grep -v 'build.sh check' "$src" | grep -v '`DONE <TASK-ID>:' > "$agents/skate-e.agent.md"
sync
check "an agent without a DONE-with-tests line needs no check" '[[ $code == 0 ]]'
rm "$agents/skate-e.agent.md"

# TLG-139: an agent with owned paths names the three test roots (src, engine-runtime, engine-desktop).
sed 's/, `engine-runtime\/src\/test\/kotlin`//' "$src" > "$agents/skate-f.agent.md"
sync
check "owned paths without the engine-runtime test root are refused" '[[ $code == 1 && "$out" == *"skate-f.agent.md: '"'"'## Owned paths'"'"' does not name the test root engine-runtime/src/test/kotlin"* ]]'
awk '/^## Owned paths/ {skip = 1; next} /^## / {skip = 0} !skip' "$src" | grep -v 'test roots' > "$agents/skate-f.agent.md"
sync
check "an agent without owned paths needs no test roots" '[[ $code == 0 ]]'
rm "$agents/skate-f.agent.md"

((fails == 0)) && echo "sync-agents.test.sh: all passed" || { echo "sync-agents.test.sh: $fails failed"; exit 1; }
