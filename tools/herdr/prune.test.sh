#!/usr/bin/env bash
# Offline test of prune.sh on a fake Gradle home and a fake temp folder, with a fake powershell.exe (bash only).
# Run: tools/herdr/prune.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
gone() { if [[ -e "$2" ]]; then fail "$1: ${2##*/} is still there"; else pass "$1"; fi; }
stays() { if [[ -e "$2" ]]; then pass "$1"; else fail "$1: ${2##*/} is gone"; fi; }
says() { if grep -qF -- "$2" <<<"$out"; then pass "$1"; else fail "$1: no '$2' in: $out"; fi; }

temp=$work/Temp cache=$work/gradle/caches/build-cache-1 bin=$work/bin
id=1234567890123456789
mkdir -p "$bin" "$work/dist"
cat >"$bin/powershell.exe" <<'F'
#!/usr/bin/env bash
[[ -n "$FAKE_JAVA" ]] && printf '%s\r\n' "$FAKE_JAVA"
exit 0
F
# Stands for Windows, which refuses to rename a folder with an open file.
cat >"$bin/mv" <<'F'
#!/usr/bin/env bash
for a in "$@"; do [[ -e "$a/held-open" ]] && exit 1; done
exec /usr/bin/env -i PATH=/usr/bin:/bin mv "$@"
F
chmod +x "$bin"/*
export PATH=$bin:$PATH FAKE_JAVA=none
export GRADLE_USER_HOME_WSL=$work/gradle SKATE_BUILDER_DIST=$work/dist SKATE_PRUNE_TEMP=$temp

age() { find "$1" -depth -exec touch -h -d "$2" {} +; }
folder() { mkdir -p "$temp/$1/sub"; echo data >"$temp/$1/sub/file"; age "$temp/$1" "$2"; }
setup() {
  rm -rf "$temp" "$work/outside"
  mkdir -p "$temp" "$work/outside"
  echo keep >"$work/outside/keep"
  age "$work/outside" '5 days ago'
  folder "skate-copy$id" '3 days ago'
  folder "qa96$id" '3 days ago'
  folder "skate-run-saves-$id" '3 days ago'
  folder "skate-assets$id" '1 hour ago'
  folder "skate-cli$id" '3 days ago'
  touch "$temp/skate-cli$id/sub/file"
  folder "skate-mcp$id" '3 days ago'
  touch -d '3 days ago' "$temp/skate-mcp$id/held-open"
  age "$temp/skate-mcp$id" '3 days ago'
  folder "skate-copy" '9 days ago'
  folder "skate-copy-mine" '9 days ago'
  folder "my-skate-copy$id" '9 days ago'
  folder "project$id" '9 days ago'
  folder "other/skate-copy$id" '9 days ago'
  echo data >"$temp/skate-parity$id"
  ln -s "$work/outside" "$temp/skate-ops$id"
  ln -s "$work/outside" "$temp/skate-copy$id/link"
  age "$temp" '9 days ago' 2>/dev/null
  local f
  for f in "skate-copy$id" "qa96$id" "skate-run-saves-$id" "skate-mcp$id"; do age "$temp/$f" '3 days ago'; done
  touch "$temp/skate-assets$id" "$temp/skate-cli$id/sub/file"
}
prune() { out=$("$here/prune.sh" "$@" 2>&1) || fail "prune.sh $* exits $?: $out"; }

setup
before=$(find "$work" | sort)
prune --dry-run
says "dry run names an old folder" "would remove skate-copy$id"
says "dry run sums up" "would go: 4 folders (2 too recent"
if grep -qE "remove (project|my-|skate-copy-mine|skate-assets|skate-cli|skate-ops|skate-parity)" <<<"$out"; then
  fail "dry run names only what goes: $out"
else pass "dry run names only what goes"; fi
if [[ "$(find "$work" | sort)" == "$before" ]]; then pass "dry run changes nothing"; else fail "dry run changed files"; fi

prune
gone "an old folder goes" "$temp/skate-copy$id"
gone "a prefix that ends in a digit" "$temp/qa96$id"
gone "a prefix that ends in a dash" "$temp/skate-run-saves-$id"
stays "a recent folder stays" "$temp/skate-assets$id"
stays "an old folder with a recent file stays" "$temp/skate-cli$id"
stays "a folder in use stays" "$temp/skate-mcp$id/sub/file"
says "a folder in use is named" "skate-mcp$id is in use, kept"
stays "a prefix without digits stays" "$temp/skate-copy"
stays "a prefix with a word behind it stays" "$temp/skate-copy-mine"
stays "a prefix inside a name stays" "$temp/my-skate-copy$id"
stays "an unlisted prefix stays" "$temp/project$id"
stays "a folder deeper down stays" "$temp/other/skate-copy$id"
stays "a file with our prefix stays" "$temp/skate-parity$id"
stays "a link with our prefix stays" "$temp/skate-ops$id"
stays "a link's target is not followed" "$work/outside/keep"
if compgen -G "$temp/*.pruning" >/dev/null; then fail "a renamed folder is left"; else pass "no renamed folder is left"; fi

setup
mv "$temp/qa96$id" "$temp/qa96$id.pruning"
FAKE_JAVA=$(date -d '4 days ago' +%s) prune
stays "a folder changed since a running Java program started stays" "$temp/skate-copy$id"
prune
gone "what an interrupted run renamed goes" "$temp/qa96$id.pruning"

setup
FAKE_JAVA= prune
says "no answer from Windows: says so" "skipped: could not ask Windows"
stays "no answer from Windows: nothing goes" "$temp/skate-copy$id"

for bad in "--temp-days 0" "--temp-days x" "--cache-gb -1"; do
  # shellcheck disable=SC2086
  if "$here/prune.sh" $bad >/dev/null 2>&1; then fail "$bad is refused"; else pass "$bad is refused"; fi
done
stays "a refused call deletes nothing" "$temp/skate-copy$id"

entry() { printf '%032x' "$1"; }
cache_setup() {
  rm -rf "$cache"
  mkdir -p "$cache"
  local i
  for i in 1 2 3; do
    fallocate -l 600M "$cache/$(entry "$i")"
    touch -d "$((30 - i)) hours ago" "$cache/$(entry "$i")"
  done
  echo x >"$cache/gc.properties"
  touch -d '40 hours ago' "$cache/gc.properties"
  echo x >"$cache/$(entry 9)"
  touch -d '9 days ago' "$cache/$(entry 9)"
}
cache_setup
prune --dry-run --cache-gb 1
says "dry run shows what the limit takes" "1.2 GB more would go"
stays "dry run keeps the cache" "$cache/$(entry 1)"
prune
gone "an entry past its age goes" "$cache/$(entry 9)"
stays "no limit: the rest stays" "$cache/$(entry 1)"
prune --cache-gb 1
gone "limit: the longest unused goes first" "$cache/$(entry 1)"
gone "limit: until the rest fits" "$cache/$(entry 2)"
stays "limit: the last used stays" "$cache/$(entry 3)"
stays "limit: Gradle's own files stay" "$cache/gc.properties"

(( fails == 0 )) || { echo "$fails failed" >&2; exit 1; }
echo "all passed"
