#!/usr/bin/env bash
# Offline test of hooks/pre-push, installed by install-hooks.sh, against a bare remote in a throwaway dir (bash, git).
# Run: tools/herdr/pre-push.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }

git init -q --bare -b master "$work/origin.git"
repo=$work/repo
git init -q -b master "$repo"
git -C "$repo" config user.email t@t
git -C "$repo" config user.name t
git -C "$repo" remote add origin "$work/origin.git"
mkdir -p "$repo/tools/herdr/hooks"
cp "$here/install-hooks.sh" "$repo/tools/herdr/"
cp "$here/hooks/pre-push" "$repo/tools/herdr/hooks/"
git -C "$repo" add -A
git -C "$repo" commit -q --no-verify -m init
"$repo/tools/herdr/install-hooks.sh" "$repo" >/dev/null

commit() { git -C "$repo" commit -q --no-verify --allow-empty -m "$1"; }

# push <name> <expect: pass|reject> <git push args...>; a rejection must come from the hook, not from git
push() {
  local name=$1 expect=$2
  shift 2
  local before out rc=0
  before=$(git -C "$work/origin.git" for-each-ref --format='%(refname) %(objectname)')
  out=$(git -C "$repo" push -q origin "$@" 2>&1) || rc=$?
  if [[ $expect == pass ]]; then
    ((rc == 0)) && pass "$name" || fail "$name: refused: $out"
  elif ((rc == 0)); then
    fail "$name: push was accepted"
  elif [[ $out != *"pre-push: refusing"* ]]; then
    fail "$name: not refused by the hook: $out"
  elif [[ $before != "$(git -C "$work/origin.git" for-each-ref --format='%(refname) %(objectname)')" ]]; then
    fail "$name: the remote changed"
  else
    pass "$name"
  fi
}

push "new master branch" pass master
commit second
push "fast-forward master" pass master
git -C "$repo" checkout -q -b integration/r1
commit round
push "new integration branch" pass integration/r1
commit more
push "fast-forward integration branch" pass integration/r1

git -C "$repo" commit -q --no-verify --amend --allow-empty -m "more, amended"
push "force push of a rewritten integration branch" reject --force integration/r1
push "force-with-lease of a rewritten integration branch" reject --force-with-lease integration/r1
git -C "$repo" checkout -q master
git -C "$repo" reset -q --hard HEAD~1
commit diverged
push "force push of a rewritten master" reject --force master
push "deleting master" reject --delete master

git -C "$repo" checkout -q -b agents/x
commit agent
push "new agent branch" pass agents/x
git -C "$repo" commit -q --no-verify --amend --allow-empty -m "agent, amended"
push "force push of an agent branch" pass --force agents/x
push "deleting an integration branch" pass --delete integration/r1

if ((fails)); then
  echo "$fails failure(s)" >&2
  exit 1
fi
echo "all pre-push tests passed"
