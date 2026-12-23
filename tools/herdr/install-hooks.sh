#!/usr/bin/env bash
# Points git at tools/herdr/hooks (core.hooksPath) for the main checkout and every worktree, which installs every hook
# there (pre-commit, pre-push). Idempotent; run by herd.sh.
# Also sets core.checkStat=minimal and core.trustctime=false: git then compares only a file's size and time to the second,
# the two values Linux and Windows git agree on, so either can use an index the other wrote (tools/herdr/shims/git).
# The path is relative, so each worktree runs the hooks of its own checkout. A worktree with its own config
# (extensions.worktreeConfig) that overrides core.hooksPath is reset to the same value.
set -euo pipefail
repo="$(git -C "${1:-$(dirname "${BASH_SOURCE[0]}")}" rev-parse --show-toplevel)"
want=tools/herdr/hooks
[[ "$(git -C "$repo" config --get core.hooksPath || true)" == "$want" ]] || git -C "$repo" config core.hooksPath "$want"
for setting in core.checkStat=minimal core.trustctime=false; do
  [[ "$(git -C "$repo" config --local --get "${setting%%=*}" || true)" == "${setting#*=}" ]] ||
    git -C "$repo" config "${setting%%=*}" "${setting#*=}"
done
git -C "$repo" worktree list --porcelain | sed -n 's/^worktree //p' | while IFS= read -r wt; do
  [[ -d "$wt" ]] || continue
  if [[ "$(git -C "$wt" config --get core.hooksPath || true)" != "$want" ]]; then
    git -C "$wt" config --worktree core.hooksPath "$want"
  fi
done
echo "git hooks: core.hooksPath=$want, $(ls "$repo/$want" | tr '\n' ' ')($(git -C "$repo" worktree list | wc -l | tr -d ' ') checkouts)"
