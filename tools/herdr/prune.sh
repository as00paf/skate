#!/usr/bin/env bash
# Frees disk the herd piles up on the Windows drive. Run by the lead after a merged round.
#
#   tools/herdr/prune.sh [--dry-run] [--days N] [--cache-gb N] [--dist-days N] [--daemon-days N] [--temp-days N]
#
#   build cache   <gradle home>/caches/build-cache-1: files not touched for N days (default 2);
#                 with --cache-gb N, then the longest unused files until the cache is at most N GB (default: no limit)
#   dists         <dist root>/<worktree> folders not installed for N days (--dist-days, default 1); the lead's own "skate" dist stays
#   daemon logs   <gradle home>/daemon/*/daemon-*.out.log older than --daemon-days (default 7)
#   temp folder   folders directly in the Windows temp folder named <prefix><15 to 20 digits>, for the prefixes in
#                 temp-prefixes.txt, in which nothing changed for --temp-days (default 1, at least 1) nor since the
#                 oldest running Java program started; links are not followed
#
# Nothing in use is touched on purpose: a file or folder Windows holds open is skipped, and a recent one stays.
# Env: GRADLE_USER_HOME_WSL (WSL path of the Windows Gradle home), SKATE_BUILDER_DIST (dist root, as builder.py),
# SKATE_PRUNE_TEMP (WSL path of the Windows temp folder).
# Test: tools/herdr/prune.test.sh
set -uo pipefail

dry=0 days=2 cache_gb="" dist_days=1 daemon_days=7 temp_days=1
while (( $# )); do
  case "$1" in
    --dry-run) dry=1 ;;
    --days) days="${2:?--days N}"; shift ;;
    --cache-gb) cache_gb="${2:?--cache-gb N}"; shift ;;
    --dist-days) dist_days="${2:?--dist-days N}"; shift ;;
    --daemon-days) daemon_days="${2:?--daemon-days N}"; shift ;;
    --temp-days) temp_days="${2:?--temp-days N}"; shift ;;
    *) echo "usage: prune.sh [--dry-run] [--days N] [--cache-gb N] [--dist-days N] [--daemon-days N] [--temp-days N]" >&2; exit 2 ;;
  esac
  shift
done
for n in "$days" "${cache_gb:-0}" "$dist_days" "$daemon_days" "$temp_days"; do
  [[ "$n" =~ ^[0-9]{1,5}$ ]] || { echo "prune.sh: '$n' is not a whole number" >&2; exit 2; }
done
(( 10#$temp_days >= 1 )) || { echo "prune.sh: --temp-days must be at least 1" >&2; exit 2; }
here="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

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
report() { printf '%-12s %s GB %s\n' "$1" "$2" "$3"; }

# Entries (not Gradle's own files) not deleted for their age, longest unused first, until the rest is within --cache-gb.
over_limit() {
  find "$cache" -maxdepth 1 -type f -regextype posix-extended -regex '.*/[0-9a-f]{32}' ! -mtime "+$days" \
    -printf '%T@ %k %p\n' 2>/dev/null | sort -n | awk -v max="$cache_gb" '
      { kb[NR] = $2; sub(/^[^ ]+ [^ ]+ /, ""); path[NR] = $0; total += kb[NR] }
      END { for (i = 1; i <= NR && total > max * 1048576; i++) { print kb[i], path[i]; total -= kb[i] } }'
}

cache="$gradle_home/caches/build-cache-1"
if [[ -d "$cache" ]]; then
  before="$(size "$cache")"
  if (( dry )); then
    old="$(find "$cache" -type f -mtime "+$days" -printf '%k\n' 2>/dev/null | awk '{s+=$1} END {printf "%.1f", s/1048576}')"
    report "build cache" "$old" "of $before GB would go (older than $days days)"
    [[ -n "$cache_gb" ]] && report "build cache" "$(over_limit | awk '{s+=$1} END {printf "%.1f", s/1048576}')" \
      "more would go (longest unused, to stay under $cache_gb GB)"
  else
    find "$cache" -type f -mtime "+$days" -delete 2>/dev/null
    [[ -n "$cache_gb" ]] && over_limit | cut -d' ' -f2- | tr '\n' '\0' | xargs -0 -r rm -f -- 2>/dev/null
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

# Start time (epoch seconds) of the oldest running program with a Java VM: java.exe and exported games, not the IDEs.
# Such a program may still read a folder it made without holding a file open. Prints "none", or nothing on failure.
oldest_java() {
  powershell.exe -NoProfile -Command '
    $ErrorActionPreference = "SilentlyContinue"
    $s = Get-Process | Where-Object { $_.ProcessName -notmatch "^(idea|studio)" -and ($_.ProcessName -match "^javaw?$" -or $_.Modules.ModuleName -contains "jvm.dll") } |
      ForEach-Object { [DateTimeOffset]::new($_.StartTime).ToUnixTimeSeconds() } | Sort-Object | Select-Object -First 1
    if ($s) { $s } else { "none" }' 2>/dev/null </dev/null | tr -d '\r' | tail -n 1
}

prune_temp() {
  local temp="${SKATE_PRUNE_TEMP:-}" java cutoff names d name old s kb=0 gone=0 kept=0 busy=0
  [[ -z "$temp" ]] && temp="$(win_path TEMP)"
  [[ -n "$temp" && -d "$temp" ]] || { echo "temp folder  not found at ${temp:-%TEMP%}"; return; }
  names="$(sed -nE 's/^([A-Za-z0-9-]+) .*/\1/p' "$here/temp-prefixes.txt" | paste -sd'|')"
  [[ -n "$names" ]] || { echo "temp folder  skipped: no prefixes in $here/temp-prefixes.txt"; return; }
  java="$(oldest_java)"
  cutoff=$(( $(date +%s) - 10#$temp_days * 86400 ))
  if [[ "$java" =~ ^[0-9]+$ ]]; then
    (( java < cutoff )) && cutoff=$java
  elif [[ "$java" != none ]]; then
    echo "temp folder  skipped: could not ask Windows which Java programs run"
    return
  fi
  while IFS= read -r -d '' d; do
    name="${d##*/}"
    # A folder in which find fails is not known to be old, so it stays.
    old="$(find "$d" -newermt "@$cutoff" -print -quit 2>/dev/null)" || old=unknown
    [[ -n "$old" ]] && { kept=$((kept + 1)); continue; }
    s="$(du -sk "$d" 2>/dev/null | cut -f1)"
    if (( dry )); then
      echo "temp folder  would remove $name ($(( ${s:-0} / 1024 )) MB)"
    else
      # Windows refuses to rename a folder while a program has anything in it open, so nothing is half deleted.
      if [[ "$d" != *.pruning ]]; then
        mv -T -n "$d" "$d.pruning" 2>/dev/null
        if [[ -e "$d" ]]; then echo "temp folder  $name is in use, kept"; busy=$((busy + 1)); continue; fi
        d="$d.pruning"
      fi
      rm -rf "$d" 2>/dev/null
      if [[ -e "$d" ]]; then echo "temp folder  could not remove all of $name"; busy=$((busy + 1)); continue; fi
    fi
    kb=$((kb + ${s:-0})) gone=$((gone + 1))
  done < <(find "$temp" -mindepth 1 -maxdepth 1 -type d -regextype posix-extended \
    -regex ".*/($names)[0-9]{15,20}(\.pruning)?" -print0 2>/dev/null)
  report "temp folder" "$(awk "BEGIN {printf \"%.1f\", $kb / 1048576}")" \
    "$( ((dry)) && echo "would go" || echo freed): $gone folders ($kept too recent, $busy in use or not removed)"
}
prune_temp
