#!/usr/bin/env bash
# Verifies each part of a stacked PR as its own code state (TLG-81): checks every part out, bottom first, in the
# worktree ../skate-worktrees/verify-stack (detached HEAD) and runs, through the herd's build queue,
#   tools/herdr/build.sh compile
#   tools/herdr/build.sh test --tests <each guard pattern>
# It stops at the first part that fails and names it.
#
#   tools/herdr/verify-stack.sh <part> [<part> ...]      parts in stack order: branches, tags or commits
#
# Env: GUARDS     space-separated --tests patterns (default: the architecture guards and every *CoverageTest),
#      WAIT_MAX   seconds to wait for the builds (default 540, under the tool-call limit; 0 = until they end).
# Exit: 0 every part passed, 1 a part failed (compile or guards), 2 bad argument or dirty verify worktree,
#      otherwise build.sh's code (69 builder down, 70 build host failure, 75 still running: wait for the job with
#      tools/herdr/build.sh wait <id>, then rerun from the part it names; its earlier parts already passed).
set -euo pipefail

(($# >= 1)) || { sed -n '2,15p' "$0" | sed 's/^# \{0,1\}//'; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
git="$here/shims/git"; [[ -x "$git" ]] || git=git
# The main checkout, also when this runs from a worktree (as integrate.sh, TLG-36).
common="$(git -C "$here" rev-parse --path-format=absolute --git-common-dir)"
repo="$(dirname "$common")"
wt="$repo/../skate-worktrees/verify-stack"
read -r -a guards <<< "${GUARDS-com.pafoid.skate.architecture.* *CoverageTest}"
((${#guards[@]} > 0)) || { echo "GUARDS is empty: name at least one --tests pattern" >&2; exit 2; }
budget="${WAIT_MAX:-540}"
[[ "$budget" =~ ^[0-9]+$ ]] || { echo "WAIT_MAX must be a number of seconds" >&2; exit 2; }

# pipefail: a build pipeline's status is build.sh's (tee succeeds).
# Resolve every part before touching the worktree, so a bad argument changes nothing.
parts=("$@"); shas=()
for p in "${parts[@]}"; do
  sha="$(git -C "$repo" rev-parse --verify --quiet "$p^{commit}" || true)"
  [[ -n "$sha" ]] || { echo "bad part '$p': not a branch or commit" >&2; exit 2; }
  shas+=("$sha")
done
# A lower part that got new commits after the next was cut is still verified, but the warning says the upper part
# does not contain them yet (or the parts are out of order).
for ((i = 1; i < ${#shas[@]}; i++)); do
  git -C "$repo" merge-base --is-ancestor "${shas[i-1]}" "${shas[i]}" \
    || echo "warning: '${parts[i-1]}' is not an ancestor of '${parts[i]}' (parts go bottom first)" >&2
done

if [[ ! -d "$wt" ]]; then
  git -C "$repo" worktree add --detach "$wt" "${shas[0]}" >/dev/null
fi
# Only this script commits nothing here, so anything uncommitted is someone's work or a half-done checkout.
[[ -z "$("$git" -C "$wt" status --porcelain)" ]] || { echo "worktree $wt has uncommitted changes" >&2; exit 2; }

start=$SECONDS
left() { if ((budget == 0)); then echo 540; else echo $((budget - (SECONDS - start))); fi; }
log="$(mktemp)"; trap 'rm -f "$log"' EXIT
# Runs one build.sh verb in the verify worktree and waits for it within WAIT_MAX; prints its output.
build() {
  local status=0 job w
  w="$(left)"; ((w > 0)) || w=1
  (cd "$wt" && "$here/build.sh" "$@" --wait-max "$w" 2>&1) | tee "$log" || status=$?
  job="$(sed -n 's/^job \([^ ]*\) submitted$/\1/p' "$log" | head -n1)"
  while ((status == 75)) && [[ -n "$job" ]]; do
    w="$(left)"
    ((w > 0)) || break
    status=0
    (cd "$wt" && "$here/build.sh" wait "$job" --wait-max "$w" 2>&1) | tee "$log" || status=$?
  done
  last_job="$job"
  return "$status"
}

test_args=()
for g in "${guards[@]}"; do test_args+=(--tests "$g"); done
n=${#parts[@]}
for i in "${!parts[@]}"; do
  p="${parts[$i]}"; sha="${shas[$i]}"; label="part $((i + 1))/$n '$p' (${sha:0:10})"
  git -C "$wt" checkout -q --detach "$sha"
  for step in compile guards; do
    echo "== $label: $step"
    status=0
    if [[ $step == compile ]]; then build compile || status=$?; else build test "${test_args[@]}" || status=$?; fi
    case "$status" in
      0) ;;
      1) echo "FAILED $label: $step (worktree $wt)"; exit 1 ;;
      75) echo "STILL RUNNING $label: $step. Wait with tools/herdr/build.sh wait $last_job (from $wt), then resume:"
          echo "  tools/herdr/verify-stack.sh ${parts[*]:$i}"
          exit 75 ;;
      *) echo "STOPPED $label: $step, build.sh exit $status"; exit "$status" ;;
    esac
  done
  echo "== $label: passed"
done
echo "stack verified: $n part(s) compile and pass ${guards[*]}"
