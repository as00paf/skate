
# WSL (TLG-150): the install ships Windows natives only (LWJGL, Bullet, ImGui), so Linux Java fails with
# "liblwjgl.so not found". Under WSL, run the Windows launcher beside this script (<name>.bat) through cmd.exe instead,
# with absolute WSL paths in the arguments turned into Windows paths. cmd.exe cannot start in a Linux folder (\\wsl$
# path), so from one it starts in this bin/ and pushd maps the folder to a drive letter, where relative paths resolve.
# When this side of a run ends first (timeout, Ctrl+C, a closed pipe, even kill -9), WSL ends cmd.exe but not the java it
# started, so a watcher ends that one program (TLG-199): the .bat gives java this run's id, -Dskate.wsl.run=<id>, and
# empties the state file once java has ended by itself. The watcher finds the process ids by that id, and needs setsid.
# SKATE_NO_WSL_DELEGATE=1 keeps Linux Java. The build inserts this block after the shebang of bin/skate,
# bin/skate-mcp and bin/skate-editor (build.gradle.kts).
skate_wsl_watch() {
    command -v powershell.exe >/dev/null 2>&1 && command -v setsid >/dev/null 2>&1 || return 0
    SKATE_WSL_STATE=$(mktemp "${TMPDIR:-/tmp}/skate-wsl.XXXXXX" 2>/dev/null) || { unset SKATE_WSL_STATE; return 0; }
    echo running >"$SKATE_WSL_STATE"
    SKATE_WSL_RUN=$(cat /proc/sys/kernel/random/uuid)
    WSLENV="SKATE_WSL_RUN:SKATE_WSL_STATE/p${WSLENV:+:$WSLENV}"
    export SKATE_WSL_RUN SKATE_WSL_STATE WSLENV
    # shellcheck disable=SC2016
    skate_ps='$all = @(Get-CimInstance Win32_Process)
        $own = "-Dskate\.wsl\.run=" + [regex]::Escape($env:SKATE_WSL_RUN) + "(\s|$)"
        $tree = @($all | ? { $_.CommandLine -match $own })
        if (-not $tree) { Start-Sleep 1; $all = @(Get-CimInstance Win32_Process); $tree = @($all | ? { $_.CommandLine -match $own }) }
        for ($i = 0; $i -lt $tree.Count; $i++) {
            $p = $tree[$i]
            $tree += @($all | ? { $_.ParentProcessId -eq $p.ProcessId -and $_.CreationDate -ge $p.CreationDate -and $tree.ProcessId -notcontains $_.ProcessId })
        }
        $tree | % { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }'
    # shellcheck disable=SC2016
    setsid sh -c '
        trap "" HUP INT TERM
        cd /
        while read -r stat 2>/dev/null <"/proc/$1/stat"; do
            case $stat in *") Z "*) break ;; esac
            sleep 0.5
        done
        if [ -s "$SKATE_WSL_STATE" ]; then powershell.exe -NoProfile -NonInteractive -Command "$2"; fi
        rm -f "$SKATE_WSL_STATE"' skate-wsl-watch "$$" "$skate_ps" \
        </dev/null >/dev/null 2>&1 3>&- 4>&- 5>&- 6>&- 7>&- 8>&- 9>&- &
}
if [ -z "${SKATE_NO_WSL_DELEGATE:-}" ] && { [ -n "${WSL_DISTRO_NAME:-}" ] || grep -qi microsoft "${SKATE_PROC_VERSION:-/proc/version}" 2>/dev/null; } \
    && command -v cmd.exe >/dev/null 2>&1 && command -v wslpath >/dev/null 2>&1; then
    skate_self=$(readlink -f "$0" 2>/dev/null || printf '%s' "$0")
    if [ -f "$skate_self.bat" ]; then
        skate_n=$#
        while [ "$skate_n" -gt 0 ]; do
            skate_arg=$1
            shift
            case $skate_arg in
                /?*)
                    if [ -e "$skate_arg" ] || [ -d "$(dirname "$skate_arg")" ]; then
                        skate_arg=$(wslpath -w "$skate_arg" 2>/dev/null || printf '%s' "$skate_arg")
                    fi ;;
            esac
            set -- "$@" "$skate_arg"
            skate_n=$((skate_n - 1))
        done
        skate_bat=$(wslpath -w "$skate_self.bat")
        skate_cwd=$(wslpath -w "$PWD" 2>/dev/null || true)
        skate_wsl_watch
        case $skate_cwd in
            \\\\*)
                cd "$(dirname "$skate_self")" || exit 1
                exec cmd.exe /c pushd "$skate_cwd" "&&" "$skate_bat" "$@" ;;
        esac
        exec cmd.exe /c "$skate_bat" "$@"
    fi
fi
