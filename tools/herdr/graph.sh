#!/usr/bin/env bash
# The shared graphify code graph for the herd (code-only, local tree-sitter AST, no LLM or API key).
#
#   tools/herdr/graph.sh build    full extraction into <main checkout>/graphify-out (~5 min)
#   tools/herdr/graph.sh update   incremental re-extraction after a merge to master (~2 min)
#   tools/herdr/graph.sh link     point graphify-out in every ../skate-worktrees/* at the main graph
#   tools/herdr/graph.sh status   graph age, size and which worktrees are linked
#
# One graph lives in the main checkout (on master). Worktrees get a graphify-out symlink to it, so agents
# query it read-only; only the lead rebuilds it (graph.sh update after each merged round).
set -euo pipefail

command -v graphify >/dev/null || { echo "graphify is not installed: uv tool install graphifyy" >&2; exit 1; }

here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# The main checkout, also when this runs inside a worktree.
common="$(git -C "$here" rev-parse --path-format=absolute --git-common-dir)"
main="$(dirname "$common")"
wt_root="$(dirname "$main")/skate-worktrees"
graph="$main/graphify-out/graph.json"
export GRAPHIFY_BACKEND=none GRAPHIFY_QUERY_LOG_DISABLE=1

link() {
  local wt n=0
  # Ignored in every worktree at once, also on branches whose .gitignore predates graphify.
  grep -qx 'graphify-out' "$common/info/exclude" 2>/dev/null || echo 'graphify-out' >> "$common/info/exclude"
  [[ -d "$wt_root" ]] || return 0
  for wt in "$wt_root"/*/; do
    wt="${wt%/}"
    [[ -e "$wt/.git" ]] || continue
    if [[ -d "$wt/graphify-out" && ! -L "$wt/graphify-out" ]]; then
      echo "  $wt/graphify-out is a real directory (own graph); left alone" >&2
      continue
    fi
    ln -sfn "$main/graphify-out" "$wt/graphify-out"
    n=$((n + 1))
  done
  echo "linked graphify-out in $n worktree(s) to $main/graphify-out"
}

case "${1:-}" in
  build)
    graphify extract "$main" --code-only
    link
    ;;
  update)
    [[ -f "$graph" ]] || { echo "no graph yet: run '$0 build' first" >&2; exit 1; }
    graphify update "$main"
    link
    ;;
  link)
    link
    ;;
  status)
    if [[ -f "$graph" ]]; then
      echo "graph: $graph ($(du -h "$graph" | cut -f1), built $(date -r "$graph" '+%F %T'))"
      echo "master: $(git -C "$main" log -1 --format='%h %cd %s' --date=format:'%F %T')"
    else
      echo "graph: none (run '$0 build')"
    fi
    for wt in "$wt_root"/*/; do
      wt="${wt%/}"
      [[ -e "$wt/.git" ]] || continue
      if [[ -L "$wt/graphify-out" ]]; then s=linked; elif [[ -d "$wt/graphify-out" ]]; then s=own; else s=missing; fi
      printf '  %-14s %s\n' "$(basename "$wt")" "$s"
    done
    ;;
  *)
    sed -n '2,10p' "$0" | sed 's/^# \{0,1\}//'
    exit 2
    ;;
esac
