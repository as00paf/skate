#!/usr/bin/env bash
# TLG-90: which open agents/* branches the skate package move (tools/herdr/skate-move.py) collides with.
#   skate-branch-check.sh [--base <ref>]     (default base: master)
# For every agents/* branch with commits past its merge base with <base>, prints the files it changes that the move
# renames or rewrites, and the lines it adds that still name the old packages (`skate-move.py rewrite` fixes those
# after the branch merges the move). The move's file list comes from `skate-move.py plan --json` on this checkout,
# so run it on a tree at <base>.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
base=master
[[ "${1:-}" == "--base" ]] && base="$2"
plan=$(mktemp)
trap 'rm -f "$plan"' EXIT
python3 -I -B tools/herdr/skate-move.py plan --json > "$plan" || { echo "skate-move.py plan failed"; cat "$plan"; exit 1; }
old_names='com\.pafoid\.skate\.game\.(player|input|net|skateboard|items|prefabs|ui)\b|com/pafoid/skate/game/(player|input|net|skateboard|items|prefabs|ui)/'

clean=() busy=0
while read -r br; do
  mb=$(git merge-base "$base" "$br")
  ahead=$(git rev-list --count "$mb..$br")
  if [[ "$ahead" == 0 ]]; then clean+=("$br (merged)"); continue; fi
  hits=$(git diff --name-only "$mb" "$br" | python3 -I -c '
import json, sys
plan = json.load(open(sys.argv[1]))
touched = {old: "moves" for old, new in plan["moves"]}
touched.update({p: "rewritten" for p in plan["rewrites"] if p not in touched})
for line in sys.stdin:
    p = line.strip()
    if p in touched:
        print(f"    {touched[p]:9} {p}")
' "$plan")
  added=$(git diff "$mb" "$br" | grep -E '^\+' | grep -v '^+++' | grep -cE "$old_names" || true)
  if [[ -z "$hits" && "$added" == 0 ]]; then clean+=("$br ($ahead ahead)"); continue; fi
  busy=$((busy + 1))
  echo "$br: $ahead commits ahead, $(grep -c . <<<"$hits" || true) files the move touches, $added added lines with old names"
  [[ -n "$hits" ]] && echo "$hits"
done < <(git for-each-ref --format='%(refname:short)' 'refs/heads/agents/*')
echo "clear: ${clean[*]:-none}"
echo "$busy branch(es) collide with the move"
