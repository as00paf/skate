#!/usr/bin/env bash
# Offline test of build-ffmpeg.sh: the configure lines (--print-config), the argument checks, and that the notice
# names the pinned versions and SHA-256. Downloads and builds nothing. Run: tools/ffmpeg/build-ffmpeg.test.sh
set -euo pipefail

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
script="$here/build-ffmpeg.sh"
fails=0
pass() { echo "ok   $1"; }
fail() { echo "FAIL $1" >&2; fails=$((fails + 1)); }
has() { if grep -qxF -- "$3" <<<"$2"; then pass "$1"; else fail "$1: no line '$3'"; fi; }
lacks() { if grep -qE -- "$3" <<<"$2"; then fail "$1: matches '$3'"; else pass "$1"; fi; }

for p in win64 linux64 macos; do
  cfg=$("$script" "$p" --print-config)
  lacks "$p: no GPL" "$cfg" '^--enable-(gpl|nonfree|version3)'
  lacks "$p: no GPL encoders" "$cfg" 'libx26[45]|libopenh264|libfdk'
  has "$p: opt-in components" "$cfg" "--disable-everything"
  has "$p: no autodetected libraries" "$cfg" "--disable-autodetect"
  has "$p: static" "$cfg" "--disable-shared"
  has "$p: native AAC and WebM fallback" "$cfg" "--enable-encoder=aac,libvpx_vp9,libopus"
  has "$p: MP4 and WebM" "$cfg" "--enable-muxer=mp4,webm"
done
has "win64: Media Foundation" "$("$script" win64 --print-config)" "--enable-encoder=h264_mf,aac_mf"
has "win64: cross build" "$("$script" win64 --print-config)" "--cross-prefix=x86_64-w64-mingw32-"
has "macos: VideoToolbox" "$("$script" macos --print-config)" "--enable-encoder=h264_videotoolbox,aac_at"
has "linux64: VA-API" "$("$script" linux64 --print-config)" "--enable-encoder=h264_vaapi"
lacks "linux64 --no-vaapi" "$("$script" linux64 --no-vaapi --print-config)" 'vaapi'

for args in "" "win64 linux64" "beos" "win64 --jobs x" "win64 --no-vaapi" "linux64 --out"; do
  # shellcheck disable=SC2086
  if "$script" $args --print-config >/dev/null 2>&1; then code=0; else code=$?; fi
  if [ "$code" = 2 ]; then pass "refuses '$args'"; else fail "'$args' exited $code, want 2"; fi
done

for v in FFMPEG LIBVPX OPUS; do
  sha=$(grep -E "^${v}_SHA256=" "$script" | cut -d= -f2)
  ver=$(grep -E "^${v}_VERSION=" "$script" | cut -d= -f2)
  if grep -q "$sha" "$here/NOTICE.txt" && grep -q "$ver" "$here/NOTICE.txt"; then pass "notice names $v $ver"; else fail "notice misses $v $ver / $sha"; fi
  if grep -q "$sha" "$here/../../THIRD_PARTY_NOTICES.md"; then pass "THIRD_PARTY_NOTICES names $v"; else fail "THIRD_PARTY_NOTICES misses $v $sha"; fi
done

[ "$fails" = 0 ] || { echo "$fails failure(s)" >&2; exit 1; }
echo "all passed"
