#!/usr/bin/env bash
# Frees disk the herd piles up on the Windows drive. Run by the lead after a merged round.
#
#   tools/herdr/prune.sh [--dry-run] [--days N] [--dist-days N] [--daemon-days N]
#
#   build cache   <gradle home>/caches/build-cache-1: files not touched for N days (default 2)
#   dists         <dist root>/<worktree> folders not installed for N days (--dist-days, default 1); the lead's own "skate" dist stays
#   daemon logs   <gradle home>/daemon/*/daemon-*.out.log older than --daemon-days (default 7)
#
# Nothing in use is touched on purpose: a file or folder Windows holds open is skipped, and a recent one stays.
# Env: GRADLE_USER_HOME_WSL (WSL path of the Windows Gradle home), SKATE_BUILDER_DIST (dist root, as builder.py).
set -uo pipefail

dry=0 days=2 dist_days=1 daemon_days=7
while (( $# )); do
  case "$1" in
    --dry-run) dry=1 ;;
    --days) days="${2:?--days N}"; shift ;;
    --dist-days) dist_days="${2:?--dist-days N}"; shift ;;
    --daemon-days) daemon_days="${2:?--daemon-days N}"; shift ;;
    *) echo "usage: prune.sh [--dry-run] [--days N] [--dist-days N] [--daemon-days N]" >&2; exit 2 ;;
  esac
  shift
done

win_path() { # $1 = a Windows environment variable, printed as a WSL path (empty when unknown)
  local v
  v="$(cmd.exe /c "echo %$1%" 2>/dev/null | tr -d '\r')"
  [[ -n "$v" && "$v" != "%$1%" ]] && wslpath -u "$v" 2>/dev/null
  return 0
}

gradle_home="${GRADLE_USER_HOME_WSL:-}"
[[ -z "$gradle_home" ]] && gradle_home="$(win_path USERPROFILE)/.gradle"
dist_root="${SKATE_BUILDER_DIST:-}"
[[ -z "$dist_root" ]] && dist_root="$(win_path LOCALAPPDATA)/skate-builder/dist"

size() { du -sk "$@" 2>/dev/null | awk '{s+=$1} END {printf "%.1f", s/1048576}'; }
total_gb=0
report() { printf '%-12s %s GB %s\n' "$1" "$2" "$3"; }

cache="$gradle_home/caches/build-cache-1"
if [[ -d "$cache" ]]; then
  before="$(size "$cache")"
  if (( dry )); then
    old="$(find "$cache" -type f -mtime "+$days" -printf '%k\n' 2>/dev/null | awk '{s+=$1} END {printf "%.1f", s/1048576}')"
    report "build cache" "$old" "of $before GB would go (older than $days days)"
  else
    find "$cache" -type f -mtime "+$days" -delete 2>/dev/null
    after="$(size "$cache")"
    report "build cache" "$(awk "BEGIN {printf \"%.1f\", $before - $after}")" "freed ($before -> $after GB)"
  fi
else
  echo "build cache  not found at $cache"
fi

if [[ -d "$dist_root" ]]; then
  freed=0
  for d in "$dist_root"/*/; do
    d="${d%/}"
    [[ "$(basename "$d")" == skate ]] && continue
    [[ -n "$(find "$d" -maxdepth 0 -mtime "-$dist_days" 2>/dev/null)" ]] && continue
    s="$(size "$d")"
    if (( dry )); then
      echo "dist         would remove $(basename "$d") ($s GB)"
    else
      rm -rf "$d" 2>/dev/null
      if [[ -e "$d" ]]; then echo "dist         $(basename "$d") is in use, kept"; else echo "dist         removed $(basename "$d") ($s GB)"; fi
    fi
    freed="$(awk "BEGIN {print $freed + $s}")"
  done
  report "dists" "$freed" "$( ((dry)) && echo would go || echo freed) (kept skate and those newer than $dist_days days)"
else
  echo "dists        not found at $dist_root"
fi

logs="$gradle_home/daemon"
if [[ -d "$logs" ]]; then
  if (( dry )); then
    n="$(find "$logs" -type f -name 'daemon-*.out.log' -mtime "+$daemon_days" 2>/dev/null | wc -l)"
    echo "daemon logs  $n files would go (older than $daemon_days days)"
  else
    find "$logs" -type f -name 'daemon-*.out.log' -mtime "+$daemon_days" -delete 2>/dev/null
    echo "daemon logs  old files removed (older than $daemon_days days)"
  fi
fi
