
# WSL (TLG-150): the install ships Windows natives only (LWJGL, Bullet, ImGui), so Linux Java fails with
# "liblwjgl.so not found". Under WSL, run the Windows launcher beside this script (<name>.bat) through cmd.exe instead,
# with absolute WSL paths in the arguments turned into Windows paths. cmd.exe cannot start in a Linux folder (\\wsl$
# path), so from one it starts in this bin/ and pushd maps the folder to a drive letter, where relative paths resolve.
# SKATE_NO_WSL_DELEGATE=1 keeps Linux Java. The build inserts this block after the shebang of bin/skate,
# bin/skate-mcp and bin/skate-editor (build.gradle.kts).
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
        case $skate_cwd in
            \\\\*)
                cd "$(dirname "$skate_self")" || exit 1
                exec cmd.exe /c pushd "$skate_cwd" "&&" "$skate_bat" "$@" ;;
        esac
        exec cmd.exe /c "$skate_bat" "$@"
    fi
fi
