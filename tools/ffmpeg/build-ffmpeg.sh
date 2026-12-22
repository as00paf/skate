#!/usr/bin/env bash
# Builds the minimal LGPL FFmpeg that video export ships next to a game as tools/ffmpeg(.exe).
# Flags, prerequisites and the licence rules: tools/ffmpeg/README.md. Offline test: tools/ffmpeg/build-ffmpeg.test.sh
#
#   build-ffmpeg.sh <win64|linux64|macos> [--out DIR] [--work DIR] [--jobs N] [--no-vaapi] [--print-config]
#
# --out   where <platform>/ffmpeg(.exe), FFMPEG-COPYING.LGPLv2.1, FFMPEG-NOTICE.txt and BUILDINFO.txt go
#         (default: build/libs/ffmpeg, beside the game jars, where the editor's export finds them).
# --work  downloads and build trees (default: build/ffmpeg-work). Downloads are checked against the SHA-256 below.
# --print-config  print the FFmpeg configure line for the platform and exit (no download, no build).
set -euo pipefail

FFMPEG_VERSION=9.1
FFMPEG_URL="https://ffmpeg.org/releases/ffmpeg-${FFMPEG_VERSION}.tar.xz"
FFMPEG_SHA256=1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433
LIBVPX_VERSION=1.17.0
LIBVPX_URL="https://github.com/webmproject/libvpx/archive/refs/tags/v${LIBVPX_VERSION}.tar.gz"
LIBVPX_SHA256=1020f184046187baa2985dbde38e0691f49c44088bca7a1842b0236c6081dc0a
OPUS_VERSION=1.6.1
OPUS_URL="https://downloads.xiph.org/releases/opus/opus-${OPUS_VERSION}.tar.gz"
OPUS_SHA256=6ffcb593207be92584df15b32466ed64bbec99109f007c82205f0194572411a1
NASM_VERSION=3.01
NASM_URL="https://www.nasm.us/pub/nasm/releasebuilds/${NASM_VERSION}/nasm-${NASM_VERSION}.tar.xz"
NASM_SHA256=b7324cbe86e767b65f26f467ed8b12ad80e124e3ccb89076855c98e43a9eddd4

here=$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)
repo=$(cd "$here/../.." && pwd)

die() { echo "build-ffmpeg: $*" >&2; exit 2; }

platform=""; out="$repo/build/libs/ffmpeg"; work="$repo/build/ffmpeg-work"; vaapi=1; print_config=0
jobs=$( (nproc || sysctl -n hw.ncpu) 2>/dev/null || echo 4)
while [ $# -gt 0 ]; do
  case "$1" in
    win64|linux64|macos) [ -z "$platform" ] || die "one platform only"; platform=$1 ;;
    --out) [ $# -ge 2 ] || die "--out needs a folder"; out=$2; shift ;;
    --work) [ $# -ge 2 ] || die "--work needs a folder"; work=$2; shift ;;
    --jobs) [ $# -ge 2 ] && [[ $2 =~ ^[1-9][0-9]*$ ]] || die "--jobs needs a number"; jobs=$2; shift ;;
    --no-vaapi) vaapi=0 ;;
    --print-config) print_config=1 ;;
    -h|--help) sed -n '2,11p' "$0" | sed 's/^# \{0,1\}//'; exit 0 ;;
    *) die "unknown argument: $1" ;;
  esac
  shift
done
[ -n "$platform" ] || die "usage: build-ffmpeg.sh <win64|linux64|macos> [--out DIR] [--work DIR] [--jobs N] [--no-vaapi] [--print-config]"
[ "$vaapi" = 1 ] || [ "$platform" = linux64 ] || die "--no-vaapi is for linux64 only"

prefix="$work/$platform/prefix"
[ "$platform" != macos ] || export MACOSX_DEPLOYMENT_TARGET="${MACOSX_DEPLOYMENT_TARGET:-11.0}"

# The whole component list is opt-in (--disable-everything): rawvideo and WAV in (a pipe or a file), the OS H.264 and
# AAC encoders, FFmpeg's native AAC encoder, VP9/Opus for the WebM fallback, MP4 and WebM out, the filters that turn
# the engine's RGBA frames into the encoders' formats, and lavfi's color/anullsrc for the engine's one-frame probe.
common_flags() {
  cat <<EOF
--disable-everything
--disable-autodetect
--disable-doc
--disable-debug
--disable-ffplay
--disable-ffprobe
--disable-network
--disable-shared
--enable-static
--enable-pic
--enable-libvpx
--enable-libopus
--enable-protocol=file,pipe
--enable-demuxer=rawvideo,wav
--enable-decoder=rawvideo,wrapped_avframe,pcm_u8,pcm_s16le,pcm_f32le,pcm_f64le
--enable-encoder=aac,libvpx_vp9,libopus
--enable-muxer=mp4,webm
--enable-parser=h264,aac,vp9,opus
--enable-bsf=aac_adtstoasc,vp9_superframe
--enable-filter=scale,format,vflip,null,anull,aresample,aformat,color,anullsrc
--enable-indev=lavfi
--pkg-config-flags=--static
EOF
}

platform_flags() {
  case "$platform" in
    win64) cat <<EOF
--arch=x86_64
--target-os=mingw32
--cross-prefix=x86_64-w64-mingw32-
--pkg-config=pkg-config
--enable-w32threads
--enable-mediafoundation
--enable-encoder=h264_mf,aac_mf
--extra-ldflags=-static
EOF
      ;;
    linux64)
      echo "--enable-pthreads"
      echo "--extra-ldflags=-static-libgcc"
      if [ "$vaapi" = 1 ]; then echo "--enable-vaapi"; echo "--enable-encoder=h264_vaapi"; echo "--enable-filter=hwupload"; fi
      ;;
    macos) cat <<EOF
--enable-pthreads
--enable-videotoolbox
--enable-audiotoolbox
--enable-encoder=h264_videotoolbox,aac_at
EOF
      ;;
  esac
}

configure_flags() { common_flags; platform_flags; }

if [ "$print_config" = 1 ]; then
  configure_flags
  exit 0
fi

sha256_of() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1" | cut -d' ' -f1; else shasum -a 256 "$1" | cut -d' ' -f1; fi; }

fetch() {
  local url=$1 sha=$2 file=$3
  mkdir -p "$work/downloads"
  local path="$work/downloads/$file"
  if [ ! -f "$path" ] || [ "$(sha256_of "$path")" != "$sha" ]; then
    curl -fsSL --show-error --retry 3 -o "$path.part" "$url"
    mv "$path.part" "$path"
  fi
  local got
  got=$(sha256_of "$path")
  [ "$got" = "$sha" ] || { echo "build-ffmpeg: SHA-256 mismatch for $file: got $got, want $sha" >&2; rm -f "$path"; exit 1; }
  echo "$path"
}

step() {
  local name=$1 dir=$2
  shift 2
  local log="$work/$platform/logs/$name.log"
  mkdir -p "$(dirname "$log")"
  echo "build-ffmpeg: $name"
  if ! (cd "$dir" && "$@") >"$log" 2>&1; then
    echo "build-ffmpeg: $name failed; last lines of $log:" >&2
    tail -n 80 "$log" >&2
    local config_log
    for config_log in "$dir/config.log" "$dir/ffbuild/config.log"; do
      [ -f "$config_log" ] || continue
      echo "build-ffmpeg: last lines of $config_log:" >&2
      tail -n 80 "$config_log" >&2
    done
    exit 1
  fi
}

unpack() {
  local archive=$1 dir=$2
  rm -rf "$dir"; mkdir -p "$dir"
  tar -xf "$archive" -C "$dir" --strip-components=1
}

host_flag=""; cross=""
case "$platform" in
  win64) host_flag="--host=x86_64-w64-mingw32"; cross="x86_64-w64-mingw32-" ;;
esac
[ -z "$cross" ] || command -v "${cross}gcc" >/dev/null 2>&1 || die "${cross}gcc not found: install mingw-w64 (or put llvm-mingw's bin on PATH)"
command -v pkg-config >/dev/null 2>&1 || die "pkg-config not found"

mkdir -p "$prefix/bin" "$prefix/lib/pkgconfig"
export PATH="$prefix/bin:$PATH"
export PKG_CONFIG_PATH="$prefix/lib/pkgconfig${PKG_CONFIG_PATH:+:$PKG_CONFIG_PATH}"
[ -z "$cross" ] || export PKG_CONFIG_LIBDIR="$prefix/lib/pkgconfig"

src="$work/$platform/src"
arch=$(uname -m)
if [ "$platform" != macos ] || [ "$arch" = x86_64 ]; then
  if ! "$prefix/bin/nasm" -v 2>/dev/null | grep -q "version $NASM_VERSION"; then
    unpack "$(fetch "$NASM_URL" "$NASM_SHA256" "nasm-$NASM_VERSION.tar.xz")" "$src/nasm"
    step nasm-configure "$src/nasm" ./configure --prefix="$prefix"
    step nasm-make "$src/nasm" make -j"$jobs" nasm
    install -m 755 "$src/nasm/nasm" "$prefix/bin/nasm"
  fi
fi

unpack "$(fetch "$OPUS_URL" "$OPUS_SHA256" "opus-$OPUS_VERSION.tar.gz")" "$src/opus"
step opus-configure "$src/opus" ./configure $host_flag --prefix="$prefix" --enable-static --disable-shared --with-pic \
  --disable-doc --disable-extra-programs
step opus-make "$src/opus" make -j"$jobs" install

unpack "$(fetch "$LIBVPX_URL" "$LIBVPX_SHA256" "libvpx-$LIBVPX_VERSION.tar.gz")" "$src/libvpx"
vpx_target=()
[ "$platform" != win64 ] || vpx_target=(--target=x86_64-win64-gcc)
step libvpx-configure "$src/libvpx" env CROSS="$cross" ./configure ${vpx_target[@]+"${vpx_target[@]}"} \
  --prefix="$prefix" --enable-static --disable-shared --enable-pic --disable-examples --disable-tools --disable-docs \
  --disable-unit-tests --disable-vp8 --disable-vp9-decoder --enable-vp9-encoder
step libvpx-make "$src/libvpx" make -j"$jobs" install

unpack "$(fetch "$FFMPEG_URL" "$FFMPEG_SHA256" "ffmpeg-$FFMPEG_VERSION.tar.xz")" "$src/ffmpeg"
flags=()
while IFS= read -r f; do flags+=("$f"); done < <(configure_flags)
step ffmpeg-configure "$src/ffmpeg" ./configure --prefix="$prefix" "${flags[@]}"
step ffmpeg-make "$src/ffmpeg" make -j"$jobs"

config_h="$src/ffmpeg/config.h"
grep -q '^#define CONFIG_GPL 0' "$config_h" || { echo "build-ffmpeg: CONFIG_GPL is on" >&2; exit 1; }
grep -q '^#define CONFIG_NONFREE 0' "$config_h" || { echo "build-ffmpeg: CONFIG_NONFREE is on" >&2; exit 1; }
grep -q '^#define FFMPEG_LICENSE "LGPL version 2.1 or later"' "$config_h" || { echo "build-ffmpeg: licence is not LGPL 2.1+" >&2; exit 1; }

exe=ffmpeg; [ "$platform" != win64 ] || exe=ffmpeg.exe
dest="$out/$platform"
rm -rf "$dest"; mkdir -p "$dest"
cp "$src/ffmpeg/$exe" "$dest/$exe"
if [ "$platform" = macos ]; then strip -x "$dest/$exe"; else "${cross}strip" "$dest/$exe"; fi
cp "$src/ffmpeg/COPYING.LGPLv2.1" "$dest/FFMPEG-COPYING.LGPLv2.1"
{
  cat "$here/NOTICE.txt"
  printf '\nlibvpx licence:\n\n'; cat "$src/libvpx/LICENSE"
  printf '\nOpus licence:\n\n'; cat "$src/opus/COPYING"
} > "$dest/FFMPEG-NOTICE.txt"
{
  echo "FFmpeg $FFMPEG_VERSION ($FFMPEG_URL, SHA-256 $FFMPEG_SHA256)"
  echo "libvpx $LIBVPX_VERSION ($LIBVPX_URL, SHA-256 $LIBVPX_SHA256)"
  echo "Opus $OPUS_VERSION ($OPUS_URL, SHA-256 $OPUS_SHA256)"
  echo "Platform: $platform ($(uname -s) $arch)"
  echo "License: LGPL version 2.1 or later"
  echo "Configure: ${flags[*]}"
  echo "Size: $(wc -c < "$dest/$exe") bytes"
} > "$dest/BUILDINFO.txt"
echo "build-ffmpeg: $dest/$exe $(wc -c < "$dest/$exe") bytes"
