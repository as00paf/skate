#!/usr/bin/env bash
# Offline test of the WSL delegation in the install's Unix launchers (TLG-150, src/launcher/wsl-delegate.sh): under
# WSL, bin/skate runs bin/skate.bat through cmd.exe with WSL paths turned into Windows paths; elsewhere, or with
# SKATE_NO_WSL_DELEGATE, it stays the Linux launcher. Stubs cmd.exe and wslpath; needs bash and git.
# Also checks build.gradle.kts inserts the block into every launcher. Run: tools/herdr/wsl-launcher.test.sh
# check() evals its condition later, so conditions are single-quoted on purpose.
# shellcheck disable=SC2016,SC2034
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(git -C "$here" rev-parse --show-toplevel)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
check() { if eval "$2"; then pass "$1"; else fail "$1"; fi; }

# A fake install, its bin/skate built like the Gradle task does: shebang, the block, then the Linux launcher.
install="$work/mnt/c/skate"
mkdir -p "$install/bin" "$work/stub" "$work/links" "$work/linux/proj" "$work/winproj"
{
  echo '#!/bin/sh'
  tr -d '\r' <"$repo/src/launcher/wsl-delegate.sh"
  echo 'echo "LINUX $*"'
} >"$install/bin/skate"
chmod +x "$install/bin/skate"
: >"$install/bin/skate.bat"
: >"$work/linux/proj/p.skateproject"

# wslpath -w: paths under $STUB_WORK/mnt/c are drive C:, the rest are \\wsl.localhost\Test; a missing path fails.
cat >"$work/stub/wslpath" <<'EOF'
#!/bin/sh
[ "$1" = -w ] || exit 2
p=$2
[ -e "$p" ] || [ -d "$(dirname "$p")" ] || exit 1
case $p in
  "$STUB_WORK"/mnt/c/*) printf 'C:/%s\n' "${p#"$STUB_WORK"/mnt/c/}" | tr / '\\' ;;
  /*) printf '//wsl.localhost/Test%s\n' "$p" | tr / '\\' ;;
  *) exit 1 ;;
esac
EOF
# cmd.exe records its folder and arguments, one per line
cat >"$work/stub/cmd.exe" <<'EOF'
#!/bin/sh
printf '%s\n' "$SKATE_WSL_RUN" >"$STUB_WORK/run-id"
[ -z "${STUB_HANG:-}" ] || exec sleep 30
: >"$SKATE_WSL_STATE"  # as wsl-run-end.bat does once java has ended
printf 'CWD %s\n' "$PWD"
for a in "$@"; do printf 'ARG %s\n' "$a"; done
EOF
# powershell.exe records the run id it was asked to end
cat >"$work/stub/powershell.exe" <<'EOF'
#!/bin/sh
echo "$SKATE_WSL_RUN" >>"$STUB_WORK/ended"
EOF
chmod +x "$work/stub/wslpath" "$work/stub/cmd.exe" "$work/stub/powershell.exe"
echo "Linux version 6.6 (microsoft-standard-WSL2)" >"$work/wsl-version"
echo "Linux version 6.6 (generic)" >"$work/linux-version"

mkdir -p "$work/tmp"
export TMPDIR="$work/tmp"  # the launcher's state files
wsl() { env -u WSL_DISTRO_NAME STUB_WORK="$work" PATH="$work/stub:$PATH" SKATE_PROC_VERSION="$work/wsl-version" "$@"; }
mkdir -p "$work/mnt/c/game"

out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" --version)
check "WSL runs skate.bat through cmd.exe" '[[ "$out" == *"ARG /c"*"ARG C:\\skate\\bin\\skate.bat"*"ARG --version"* ]] && [[ "$out" != *LINUX* ]]'
check "from a Windows folder cmd.exe starts there" '[[ "$out" == *"CWD $work/mnt/c/game"* ]]'

out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" online sync-boards "$work/linux/proj" --dry-run)
check "an absolute Linux path becomes a UNC path" '[[ "$out" == *"ARG online"*"ARG sync-boards"*"ARG \\\\wsl.localhost\\Test$(tr / "\\\\" <<<"$work")\\linux\\proj"*"ARG --dry-run"* ]]'

out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" create "$work/mnt/c/newgame")
check "a new project under /mnt/c becomes a drive path" '[[ "$out" == *"ARG C:\\newgame"* ]]'

out=$(cd "$work/linux" && wsl "$install/bin/skate" create proj2 --dir ./games)
check "from a Linux folder cmd.exe starts in the install" '[[ "$out" == *"CWD $install/bin"* ]]'
check "and pushd maps the Linux folder before the launcher" '[[ "$out" == *"ARG /c"*"ARG pushd"*"ARG \\\\wsl.localhost\\Test"*"\\linux"*"ARG &&"*"ARG C:\\skate\\bin\\skate.bat"*"ARG create"* ]]'
check "relative paths stay relative to the mapped folder" '[[ "$out" == *"ARG proj2"*"ARG --dir"*"ARG ./games"* ]]'

out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" --version)
check "from a Windows folder there is no pushd" '[[ "$out" != *pushd* ]]'

out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" create "a b" '{"x": 1}')
check "arguments with spaces and JSON pass whole" '[[ "$out" == *"ARG a b"* && "$out" == *"ARG {\"x\": 1}"* ]]'

ln -s "$install/bin/skate" "$work/links/skate"
out=$(cd "$work/mnt/c/game" && wsl "$work/links/skate" --version)
check "a link from add-to-path.sh finds the .bat beside the target" '[[ "$out" == *"ARG C:\\skate\\bin\\skate.bat"* ]]'

out=$(cd "$work/mnt/c/game" && wsl SKATE_NO_WSL_DELEGATE=1 "$install/bin/skate" --version)
check "SKATE_NO_WSL_DELEGATE keeps Linux Java" '[[ "$out" == "LINUX --version" ]]'

out=$(cd "$work/mnt/c/game" && env -u WSL_DISTRO_NAME STUB_WORK="$work" PATH="$work/stub:$PATH" SKATE_PROC_VERSION="$work/linux-version" "$install/bin/skate" --version)
check "plain Linux keeps Linux Java" '[[ "$out" == "LINUX --version" ]]'

out=$(cd "$work/mnt/c/game" && env STUB_WORK="$work" PATH="$work/stub:$PATH" WSL_DISTRO_NAME=Test SKATE_PROC_VERSION="$work/linux-version" "$install/bin/skate" --version)
check "WSL_DISTRO_NAME alone means WSL" '[[ "$out" == *"ARG --version"* && "$out" != *LINUX* ]]'

# --- a run cut off from WSL ends its own Windows program (TLG-199) ---
watched() { for _ in $(seq 50); do [[ -z $(ls -A "$TMPDIR") ]] && return 0; sleep 0.1; done; return 1; }
check "a run that ends by itself ends nothing and leaves no state file" 'watched && [[ ! -e "$work/ended" ]]'
for sig in TERM INT HUP KILL; do
  rm -f "$work/ended"
  code=0
  (cd "$work/mnt/c/game" && STUB_HANG=1 wsl timeout -s "$sig" 1 "$install/bin/skate" test .) >/dev/null 2>&1 || code=$?
  check "$sig ends the Windows program of that run, by its id" '((code > 0)) && watched && [[ $(<"$work/ended") == $(<"$work/run-id") ]]'
done

rm "$install/bin/skate.bat"
out=$(cd "$work/mnt/c/game" && wsl "$install/bin/skate" --version)
check "no .bat beside the launcher keeps Linux Java" '[[ "$out" == "LINUX --version" ]]'

check "sh -n accepts the block" 'sh -n "$install/bin/skate"'
check "build.gradle.kts inserts the block into every start script" \
  'grep -q "src/launcher/wsl-delegate.sh" "$repo/build.gradle.kts" && grep -q "tasks.withType<CreateStartScripts>().configureEach" "$repo/build.gradle.kts"'

if ((fails)); then echo "$fails failed" >&2; exit 1; fi
echo "all passed"
