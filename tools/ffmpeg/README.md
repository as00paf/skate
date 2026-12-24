# FFmpeg for video export

Video export (*Build Settings › Include video export*) ships a game with its own minimal FFmpeg, run as a separate
program: `tools/ffmpeg.exe` on Windows, `tools/ffmpeg` on Linux and macOS, next to `tools/FFMPEG-COPYING.LGPLv2.1`
and `tools/FFMPEG-NOTICE.txt`. With the option off, the export ships none of them and removes copies an earlier
export left. Design: `docs/design/REN-130.md`, section 5.

## Build

```bash
tools/ffmpeg/build-ffmpeg.sh win64     # on Linux, with mingw-w64 (a cross build)
tools/ffmpeg/build-ffmpeg.sh linux64   # on Linux, with libva-dev (VA-API)
tools/ffmpeg/build-ffmpeg.sh macos     # on macOS, for the host's architecture (CI: macos-15, arm64; runs on macOS 11+)
```

Each writes `build/libs/ffmpeg/<platform>/` (`--out` to change): the program, its LGPL text, the notice (with the
libvpx and Opus licences appended) and `BUILDINFO.txt` (versions, SHA-256, configure line, size). The export looks
for `ffmpeg/<platform>/` beside the game jars (the root `build/libs` in a dev run, `lib/` in an installed editor,
which the distribution copies from `build/libs/ffmpeg`), then in the folder the `skate.ffmpegDir` system property
names. An export with the option on and no build found succeeds with the warning
`lbl.export.warning.video_export_ffmpeg_missing`.

Prerequisites: a C and C++ compiler, `make`, `pkg-config`, `curl`, `tar`. A failing step prints the end of its log and of its `config.log`; every step's full log is in `<work>/<platform>/logs/`. The script builds the pinned NASM itself for x86-64.

CI: `.github/workflows/ffmpeg.yml` runs on changes to `tools/ffmpeg/**` and on demand, and uploads `ffmpeg-win64`,
`ffmpeg-linux64` and `ffmpeg-macos`; the run summary lists each binary's size. Download one into
`build/libs/ffmpeg/<platform>/` to export with it.

Offline test of the script (no download, no build): `tools/ffmpeg/build-ffmpeg.test.sh`.

## Pinned sources

| Source | Version | Archive | SHA-256 |
|---|---|---|---|
| FFmpeg | 9.1 | https://ffmpeg.org/releases/ffmpeg-9.1.tar.xz | `1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433` |
| libvpx | 1.17.0 | https://github.com/webmproject/libvpx/archive/refs/tags/v1.17.0.tar.gz | `1020f184046187baa2985dbde38e0691f49c44088bca7a1842b0236c6081dc0a` |
| Opus | 1.6.1 | https://downloads.xiph.org/releases/opus/opus-1.6.1.tar.gz | `6ffcb593207be92584df15b32466ed64bbec99109f007c82205f0194572411a1` (as xiph's `SHA256SUMS.txt`) |
| NASM (build tool only) | 3.01 | https://www.nasm.us/pub/nasm/releasebuilds/3.01/nasm-3.01.tar.xz | `b7324cbe86e767b65f26f467ed8b12ad80e124e3ccb89076855c98e43a9eddd4` |

A download whose SHA-256 differs stops the build. To move to a new version, change the version, URL and SHA-256 in
the script, `NOTICE.txt` and `THIRD_PARTY_NOTICES.md` together (the offline test checks they agree).

## Licence rules

- Never `--enable-gpl`, `--enable-nonfree` or `--enable-version3`, and no GPL or non-free libraries (libx264,
  libx265, libfdk-aac, OpenH264). The build stops unless FFmpeg's `config.h` has `CONFIG_GPL 0`, `CONFIG_NONFREE 0`
  and the licence `LGPL version 2.1 or later`.
- FFmpeg is built unmodified from the archive and shipped as its own program, so a player can replace it. libvpx and
  Opus (BSD-3-Clause) are linked in statically.
- H.264 and AAC go through the operating system's encoders (Media Foundation, VideoToolbox, VA-API), so their patent
  licensing stays with the OS vendor. FFmpeg's native `aac` encoder is the fallback, and VP9/Opus in WebM is the
  fallback when no H.264 encoder opens.

## Configure flags

Common to every platform (`build-ffmpeg.sh <platform> --print-config` prints the full line):

| Flag | Why |
|---|---|
| `--disable-everything` | every component below is opt-in |
| `--disable-autodetect` | no system library is picked up by accident; each one is enabled by name |
| `--disable-doc --disable-debug --disable-ffplay --disable-ffprobe` | only the `ffmpeg` program, stripped |
| `--disable-network` | the game never streams |
| `--disable-shared --enable-static --enable-pic` | one self-contained executable |
| `--enable-libvpx --enable-libopus` | the VP9/Opus WebM fallback (BSD) |
| `--enable-protocol=file,pipe` | frames and audio arrive on stdin or from a file; the video goes to a file |
| `--enable-demuxer=rawvideo,wav` | raw RGBA frames, WAV audio |
| `--enable-decoder=rawvideo,wrapped_avframe,pcm_u8,pcm_s16le,pcm_f32le,pcm_f64le` | the inputs' decoders, lavfi's included |
| `--enable-encoder=aac,libvpx_vp9,libopus` | native AAC, the WebM fallback |
| `--enable-muxer=mp4,webm` | the two outputs |
| `--enable-parser=h264,aac,vp9,opus` | timestamps and extradata for the muxers |
| `--enable-bsf=aac_adtstoasc,vp9_superframe` | AAC and VP9 packets as MP4 and WebM want them |
| `--enable-filter=scale,format,vflip,null,anull,aresample,aformat,color,anullsrc` | NV12 to the planar YUV of VP9, the bottom-up OpenGL read flipped, audio to the encoder's rate and format, and test sources |
| `--enable-indev=lavfi` | the engine's one-frame encoder probe (`-f lavfi -i color`) without piping |
| `--pkg-config-flags=--static` | link libvpx and Opus statically |

Per platform:

| Platform | Flags | Notes |
|---|---|---|
| win64 | `--arch=x86_64 --target-os=mingw32 --cross-prefix=x86_64-w64-mingw32- --pkg-config=pkg-config --enable-w32threads --enable-mediafoundation --enable-encoder=h264_mf,aac_mf --extra-ldflags=-static` | Cross-built on Linux with mingw-w64 (gcc and g++: libvpx has C++ sources). `--pkg-config`: configure would look for `x86_64-w64-mingw32-pkg-config`; the script limits `PKG_CONFIG_LIBDIR` to its own prefix instead, so no host library leaks in. No DLL besides Windows' own. |
| linux64 | `--enable-pthreads --extra-ldflags=-static-libgcc --enable-vaapi --enable-encoder=h264_vaapi --enable-filter=hwupload` | Links `libva.so.2` and `libva-drm.so.2` (MIT) dynamically: the program does not start on a system without libva, and the engine then falls back as when no encoder works. Built on Ubuntu 22.04 (glibc 2.35). `--no-vaapi` builds without VA-API for hosts without libva-dev. |
| macos | `--enable-pthreads --enable-videotoolbox --enable-audiotoolbox --enable-encoder=h264_videotoolbox,aac_at` | Native build for the host's architecture; `MACOSX_DEPLOYMENT_TARGET` defaults to 11.0. Needs signing and notarization with the game, like the rest of a macOS export. |
