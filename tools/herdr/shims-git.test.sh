#!/usr/bin/env bash
# Offline test of shims/git with a stand-in git.exe that records its arguments (bash, git). The checkout must look like
# one on a Windows drive, so the cases that reach git.exe need a writable /mnt/<drive> and are skipped without one.
# Run: tools/herdr/shims-git.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
shim=$here/shims/git
work=$(mktemp -d)
on_drive=""
trap 'rm -rf "$work" ${on_drive:+"$on_drive"}' EXIT
fails=0
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1" >&2; fails=$((fails + 1)); fi; }

cat >"$work/git.exe" <<'STUB'
#!/usr/bin/env bash
printf '%s\n' "$PWD" "$@" >"$SHIM_CALL"
STUB
chmod +x "$work/git.exe"
export SKATE_GIT_EXE=$work/git.exe SHIM_CALL=$work/call

new_repo() { git init -q -b master "$1"; git -C "$1" -c user.name=t -c user.email=t@t commit -q --allow-empty -m init; }
windows() { rm -f "$SHIM_CALL"; (cd "$repo" && "$shim" "$@") >"$work/out" 2>&1 || true; [[ -e $SHIM_CALL ]]; }
share_index() { git -C "$1" config core.checkStat minimal; git -C "$1" config core.trustctime false; }

repo=$work/repo
new_repo "$repo"
share_index "$repo"
check "a checkout outside /mnt stays with Linux git" '! windows status --porcelain'
touch "$repo/new"
windows status --porcelain || true
check "Linux git answers there" '[[ $(cat "$work/out") == "?? new" ]]'
check "piped input reaches Linux git" '[[ $(cd "$repo" && printf "one\ntwo\n" | "$shim" hash-object --stdin) == $(printf "one\ntwo\n" | git hash-object --stdin) ]]'
check "exit codes pass through" '! (cd "$repo" && "$shim" rev-parse --verify -q nothing)'

for d in "$here" /mnt/*/; do
  [[ $d == /mnt/[a-z]/* && -w $d ]] && on_drive=$(mktemp -d "${d%/}/.shim-test.XXXXXX" 2>/dev/null) && break
done
if [[ -z $on_drive ]]; then
  echo "skip no writable /mnt/<drive>"
else
  repo=$on_drive/repo
  new_repo "$repo"
  check "without the shared index settings Linux git keeps the index to itself" '! windows status'
  share_index "$repo"
  for c in "status --porcelain" "diff" "ls-files" "grep x" "add new" "merge --no-edit topic"; do
    check "$c runs in Windows git" "windows $c"
  done
  windows status --porcelain
  drive=${repo#/mnt/}
  check "it gets the checkout as Windows paths" 'grep -qxF -- "--work-tree=${drive%%/*}:/${drive#*/}" "$SHIM_CALL" && grep -qxF -- "--git-dir=${drive%%/*}:/${drive#*/}/.git" "$SHIM_CALL"'
  check "line endings do not depend on the Windows configuration" 'grep -qxF core.autocrlf=false "$SHIM_CALL" && grep -qxF core.eol=lf "$SHIM_CALL"'
  mkdir "$repo/sub"
  windows -C sub status
  check "-C sets the folder" '[[ $(head -n1 "$SHIM_CALL") == "$repo/sub" ]]'
  GIT_OPTIONAL_LOCKS=0 windows status
  check "GIT_OPTIONAL_LOCKS=0 is passed on" 'grep -qxF -- --no-optional-locks "$SHIM_CALL"'
  for c in "commit -m x" "rev-parse HEAD" "push" "stash list" "-c a.b=c status" "add $repo/x" "merge --edit topic"; do
    check "$c stays with Linux git" "! windows $c"
  done
  check "a redirected index stays with Linux git" '! GIT_INDEX_FILE=$work/i windows status'
  check "an empty SKATE_GIT_EXE turns it off" '! SKATE_GIT_EXE= windows status'
  git -C "$repo" worktree add -q "$on_drive/wt"
  main=$repo repo=$on_drive/wt
  windows status
  drive=${main#/mnt/}
  check "a worktree uses its own git folder" 'grep -qxF -- "--git-dir=${drive%%/*}:/${drive#*/}/.git/worktrees/wt" "$SHIM_CALL"'
fi

((fails == 0)) && echo "all passed" || { echo "$fails failed" >&2; exit 1; }
