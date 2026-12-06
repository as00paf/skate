#!/usr/bin/env bash
# Merges agents/<domain> branches into integration/<round> (in its own worktree) and runs the full suite through the
# herd's build queue (tools/herdr/build.sh full: test and testGpu, runs alone).
#
#   tools/herdr/integrate.sh <round-name> <domain> [domain ...]
#
# Env: BASE (base ref for a new integration branch, default: current HEAD branch),
#      SKIP_TESTS=1 to skip the test run,
#      WAIT_MAX seconds to wait for the suite (default 540, under the tool-call limit; 0 = until it ends).
# Exit: 0 merged and passed (or SKIP_TESTS), 1 conflict or failed tests, otherwise build.sh's code
#      (69 builder down, 70 build host failure, 75 still running: tools/herdr/build.sh wait <id>).
set -euo pipefail

(($# >= 2)) || { sed -n '2,12p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
round="$1"; shift
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# TLG-36: the main checkout, also when this runs from a worktree (--show-toplevel would give the worktree, and
# ../skate-worktrees/integration would land inside skate-worktrees/).
common="$(git -C "$here" rev-parse --path-format=absolute --git-common-dir)"
repo="$(dirname "$common")"
branch="integration/$round"
wt="$repo/../skate-worktrees/integration"
base="${BASE:-$(git -C "$repo" rev-parse --abbrev-ref HEAD)}"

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
  [[ -z "$(git -C "$wt" status --porcelain)" ]] || { echo "worktree $wt has uncommitted changes" >&2; exit 1; }
  if git -C "$repo" show-ref --verify --quiet "refs/heads/$branch"; then
    git -C "$wt" switch "$branch"
  else
    git -C "$wt" switch -c "$branch" "$base"
  fi
fi

for d in "$@"; do
  echo "== merging agents/$d"
  if ! git -C "$wt" merge --no-ff --no-edit "agents/$d"; then
    echo "CONFLICT in agents/$d: abort with 'git -C $wt merge --abort' and ask skate-$d to rebase onto $branch" >&2
    exit 1
  fi
done

status=0
if [[ "${SKIP_TESTS:-0}" != 1 ]]; then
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
