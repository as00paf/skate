#!/usr/bin/env bash
# Merges agents/<domain> branches into integration/<round> (in its own worktree). It runs no tests by default (TLG-127,
# docs/audit/2026-12-16-testing-load.md §2): the integrator then runs the round's GPU classes (build.sh gpu --affected
# master, TLG-128) and the architecture guards, and sharded CI is the unit check. FULL=1 also runs the full suite through the herd's build queue
# (tools/herdr/build.sh full: test and testGpu, runs alone).
#
#   tools/herdr/integrate.sh <round-name> [<domain>[=<sha>] ...]
#
# <domain>=<sha> merges that commit of agents/<domain> (it must be on the branch), not the branch tip. With only a
# round name it creates or switches integration/<round> from BASE and stops (no merge, no tests).
# It refuses to run when this copy differs from origin/master's tools/herdr/integrate.sh (git fetch first).
# Env: BASE (base ref for a new integration branch, default: current HEAD branch),
#      FULL=1 to run build.sh full after the merges (SKIP_TESTS=1, the old switch, still skips it and wins),
#      WAIT_MAX seconds to wait for the suite (default 540, under the tool-call limit; 0 = until it ends).
# Exit: 0 merged (and passed with FULL=1), 1 conflict or failed tests, otherwise build.sh's code
#      (69 builder down, 70 build host failure, 75 still running: tools/herdr/build.sh wait <id>).
set -euo pipefail

(($# >= 1)) || { sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
round="$1"; shift
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
git="$here/shims/git"; [[ -x "$git" ]] || git=git
# TLG-36: the main checkout, also when this runs from a worktree (--show-toplevel would give the worktree, and
# ../skate-worktrees/integration would land inside skate-worktrees/).
common="$(git -C "$here" rev-parse --path-format=absolute --git-common-dir)"
repo="$(dirname "$common")"
branch="integration/$round"
wt="$repo/../skate-worktrees/integration"
base="${BASE:-$(git -C "$repo" rev-parse --abbrev-ref HEAD)}"

# TLG-79: an integrator running a stale copy (an old worktree, an unmerged branch) merges with outdated rules.
self="$here/$(basename "${BASH_SOURCE[0]}")"
want="$(git -C "$repo" rev-parse --verify --quiet "origin/master:tools/herdr/integrate.sh" || true)"
have="$(git -C "$repo" hash-object --path=tools/herdr/integrate.sh "$self")"
if [[ "$have" != "$want" ]]; then
  echo "stale integrate.sh: $self differs from origin/master's tools/herdr/integrate.sh${want:+ ($want)};" \
    "run it from an up-to-date checkout (git fetch, then merge origin/master)" >&2
  exit 2
fi
# Parse <domain>[=<sha>] before touching any branch, so a bad argument changes nothing.
domains=(); shas=()
for arg in "$@"; do
  d="${arg%%=*}"; sha=""
  [[ "$arg" == *=* ]] && sha="${arg#*=}"
  [[ -n "$d" ]] || { echo "bad argument '$arg': expected <domain> or <domain>=<sha>" >&2; exit 2; }
  git -C "$repo" show-ref --verify --quiet "refs/heads/agents/$d" || { echo "no branch agents/$d" >&2; exit 2; }
  if [[ "$arg" == *=* ]]; then
    full="$(git -C "$repo" rev-parse --verify --quiet "$sha^{commit}" || true)"
    [[ -n "$sha" && -n "$full" ]] || { echo "bad argument '$arg': '$sha' is not a commit" >&2; exit 2; }
    git -C "$repo" merge-base --is-ancestor "$full" "agents/$d" \
      || { echo "bad argument '$arg': $sha is not on agents/$d" >&2; exit 2; }
    sha="$full"
  fi
  domains+=("$d"); shas+=("$sha")
done

git -C "$repo" config --local user.name >/dev/null || { echo "git identity not set (git config --local user.name/user.email)" >&2; exit 1; }

if [[ ! -d "$wt" ]]; then
  if git -C "$repo" show-ref --verify --quiet "refs/heads/$branch"; then
    git -C "$repo" worktree add "$wt" "$branch"
  else
    git -C "$repo" worktree add -b "$branch" "$wt" "$base"
  fi
fi
if [[ "$(git -C "$wt" rev-parse --abbrev-ref HEAD)" != "$branch" ]]; then
  # Reuse the worktree left on a previous round's branch, but never discard work in it.
  [[ -z "$("$git" -C "$wt" status --porcelain)" ]] || { echo "worktree $wt has uncommitted changes" >&2; exit 1; }
  if git -C "$repo" show-ref --verify --quiet "refs/heads/$branch"; then
    git -C "$wt" switch "$branch"
  else
    git -C "$wt" switch -c "$branch" "$base"
  fi
fi

if ((${#domains[@]} == 0)); then
  echo "integration branch: $branch ($wt), no domains merged"
  exit 0
fi

for i in "${!domains[@]}"; do
  d="${domains[$i]}"; sha="${shas[$i]}"
  if [[ -n "$sha" ]]; then
    echo "== merging agents/$d at $sha"
    merge=(merge --no-ff -m "Merge agents/$d at $sha" "$sha")
  else
    echo "== merging agents/$d"
    merge=(merge --no-ff --no-edit "agents/$d")
  fi
  if ! "$git" -C "$wt" "${merge[@]}"; then
    echo "CONFLICT in agents/$d: abort with 'git -C $wt merge --abort' and ask skate-$d to rebase onto $branch" >&2
    exit 1
  fi
done

status=0
if [[ "${FULL:-0}" != 1 || "${SKIP_TESTS:-0}" == 1 ]]; then
  echo "no tests run (FULL=1 runs build.sh full): run build.sh gpu --affected master (a quick set, plus the full" \
    "showcase comparison on drawing changes, or when it says DUE TODAY) and the architecture guards," \
    "and wait for green CI"
else
  # The builder runs the suite from the integration worktree (requester skate-integrator, high priority). The client
  # returns 75 at its own wait limit while the job keeps running; keep waiting until WAIT_MAX is spent.
  budget="${WAIT_MAX:-540}"
  start=$SECONDS
  [[ "$budget" =~ ^[0-9]+$ ]] || { echo "WAIT_MAX must be a number of seconds" >&2; exit 2; }
  chunk() { local left=$((budget - (SECONDS - start))); ((budget == 0)) && left=540; echo "$left"; }
  log="$(mktemp)"; trap 'rm -f "$log"' EXIT
  run() { (cd "$wt" && "$here/build.sh" "$@" 2>&1) | tee "$log"; return "${PIPESTATUS[0]}"; }
  run full --wait-max "$(chunk)" || status=$?
  job="$(sed -n 's/^job \([^ ]*\) submitted$/\1/p' "$log" | head -n1)"
  while ((status == 75)) && [[ -n "$job" ]]; do
    left="$(chunk)"
    ((left > 0)) || break
    status=0
    run wait "$job" --wait-max "$left" || status=$?
  done
  ((status != 75)) || echo "the suite is still running: tools/herdr/build.sh wait $job (from $wt)"
fi
echo "integration branch: $branch ($wt)"
exit "$status"
