# TLG-12: Android export, feasibility spike

Status: **proposal, awaiting the human's approval** (spike; no product code). Author: skate-tooling, 2026-12-07.

## 1. Answer first

**Go for a time-boxed prototype gate, but not for a full port yet. Use an OpenGL ES 3.0 backend, not Vulkan.**

An exported Skate game can run on Android, but not by shipping the desktop game jar. Nothing that uses LWJGL can
run on Android: LWJGL has no Android natives (3.3.6 ships Windows, Linux, macOS and FreeBSD builds only). The engine
must therefore run on Android without LWJGL, and that needs four things:

1. A GL ES backend behind the existing RHI. GL is already isolated there (REN-12).
2. Android versions of the window, input, audio and decoders. Today these call GLFW, OpenAL, STB and Assimp
   directly.
3. An export step that cooks what Android can't load at runtime: models, fonts, compressed textures and Kotlin
   scripts.
4. An Android host app and APK packaging.

Physics is the easy part: Bullet and Jolt both ship Android AARs at the versions we pin (§3).

Estimated cost: **15 slices, 6 of them large (about 21 agent tasks), over about 6 to 10 rounds** (§6). The work has a cheap,
useful first half: a module split, a memory facade and a GL ES backend tested on desktop. The prototype gate (§7)
stops after Slice 0 to 4: a phone renders and runs a showcase scene, with no audio and no Kotlin scripts. The human
then decides on the rest with real device numbers.

**Vulkan on Android: no-go for now.** LWJGL's Vulkan bindings need LWJGL's own native core library, and it has no
official Android build. The only way would be an unofficial fork (the PojavLauncher LWJGL fork) or our own Vulkan
JNI. Either one costs more and risks more than the GL ES backend (§4).

## 2. What was checked

These come from the source tree on `agents/tooling` after the round 51 merge, from `build.gradle.kts`, and from Maven
Central on 2026-12-07.

| Area | Finding | Where |
|---|---|---|
| OpenGL | Only the 11 files of `engine/render/rhi/opengl/` import `org.lwjgl.opengl` (guarded by `RhiGlIsolationGuardTest`). The calls used are a GL 3.3 subset: VAOs, UBOs, instancing, texture arrays, MRT, blit, queries | `engine/render/rhi/opengl/*` |
| GL features missing from GL ES 3.0 | `GL_DEPTH_CLAMP`, `glClearDepth` (ES has `glClearDepthf`), `glDrawBuffer`, `GL_TIME_ELAPSED` / `glGetQueryObjectui64` (ES needs `EXT_disjoint_timer_query`), S3TC/DXT5 and generic `GL_COMPRESSED_RGBA` formats, the `GL_MULTISAMPLE` enable, line width > 1, RGBA16F render targets (ES needs `EXT_color_buffer_float`) | same |
| Shaders | 44 shaders, all `#version 330 core`. GLSL ES 3.00 is close: change the version line, add precision qualifiers and make small fixes | `assets`, `src/main/resources` |
| Vulkan | The VK backend uses `org.lwjgl.vulkan`, `shaderc` and `vma`. None of them has Android natives | `engine/render/rhi/vulkan/*` |
| Window, loop, time | GLFW in `Engine`, `Window`, `WindowController`, `Time`, `GlContextHints`, `GameMain` and the input listeners (13 files) | `engine/core`, `engine/input`, `game/GameMain.kt` |
| Native memory | 20 files outside the RHI backends use `org.lwjgl.system` (`MemoryUtil`, `MemoryStack`). Its natives load at class init, so they would crash on Android | `engine/assets/loaders`, `render/terrain`, `render/ui`, `audio`, `utils` and others |
| Audio | OpenAL (with EFX reverb) via LWJGL in 7 files, behind small interfaces (`ListenerApi`, `BufferApi`). Decoding: `stb_vorbis`, plus the pure-Java `javamp3` | `engine/audio/*`, `engine/assets/loaders/SoundLoader.kt` |
| Images, models, fonts | STB image/vorbis (7 files) and Assimp (5 files) run at **runtime** in the exported game: the pack (AST-40/43) carries source models and images. `SdfFont` builds its atlas at runtime with `java.awt.Font`. `WebpDecoder` uses `javax.imageio`. Neither AWT nor ImageIO exists on Android | `engine/assets/*`, `engine/render/ui/SdfFont.kt` |
| Scripting | `KotlinScriptHost` compiles `.kts` at runtime with `kotlin-scripting-compiler-embeddable`, with a disk cache of compiled jars. ART can't load JVM bytecode, and the compiler is far too heavy for a phone. TypeScript runs on GraalJS (no Android). Lua runs on LuaJ (pure Java, works on Android) | `engine/scripting/host/*` |
| Physics | `Libbulletjme-Android:22.0.3` (SpRelease/SpDebug `.aar`) and `jolt-jni-Android:6.2.0` (SpRelease/SpDebug `.aar`) are on Maven Central, at exactly the versions we pin | Maven Central |
| Platform, network | Steam (steamworks4j) has no Android build, but `NoOpPlatformServices` already exists. Netty's NIO transport runs on Android | `engine/platform/*` |
| Packs | `PackSource` already reads a window (`baseOffset`, `windowLength`) of a file through a `FileChannel`. An **uncompressed** `game.bin` asset in the APK can be read in place the same way (`AssetFileDescriptor` gives the offset), as the embedded jar pack does (AST-43) | `engine/assets/pack/*` |
| Code layout | Editor, engine and game share one Gradle module and source set. `game/GameMain.kt` and `game/GameStartup.kt` import 5 editor types (`Project`, `ProjectManager`, `ScenePlaySnapshot`, `FileType`, `GraphicsQuality`). So do 2 engine utilities (`AssetsPacker`, `ProjectExporter`). An Android build can't compile only the runtime half today | `engine/utils`, `game/*` |
| Java level | JVM 17. ART desugars the language. `java.nio.file` needs API 26 or later. `ProcessBuilder` is used only by the editor-side `NativeLauncher` and `SteamCmd` | `build.gradle.kts` |

Engine plus game: 784 Kotlin files, about 89,000 lines. **About 70 files** touch a desktop-only API. That number is
the real size of the port, not the line count.

## 3. Dependency inventory

| Dependency | Used at game runtime | Android | Plan |
|---|---|---|---|
| LWJGL core, GLFW, OpenGL | yes | **no** | GL ES backend through `android.opengl.GLES30` (SDK Java API, no native lib), an Android window and loop host, and a `NativeMemory` facade over direct `ByteBuffer`s |
| LWJGL Vulkan, shaderc, VMA | yes (Vulkan backend) | **no** | Not on Android (§4) |
| LWJGL OpenAL (+EFX) | yes | **no** | §5.3 |
| LWJGL STB (image, vorbis, truetype) | yes | **no** | Cook at export, or decode with Android APIs (§5.4) |
| LWJGL Assimp | yes | **no** | Cook models at export (§5.4) |
| LWJGL tinyfd | editor only | n/a | — |
| imgui-java | editor only | n/a | — |
| Libbulletjme | yes | **yes**: `Libbulletjme-Android:22.0.3-SpRelease.aar` | Add the AAR. On Android, `NativeLibraryLoader` uses `System.loadLibrary` instead of extracting with snaploader |
| jolt-jni | yes | **yes**: `jolt-jni-Android:6.2.0-SpRelease.aar` | Same |
| JOML, kotlinx coroutines and serialization, kotlin-reflect | yes | yes | — (kotlin-reflect adds about 3 MB) |
| Kotlin scripting compiler | yes (runtime compile) | **no** | Precompile at export (§5.5) |
| GraalJS + TypeScript | yes (TS host) | **no** | TypeScript scripts unsupported on Android |
| LuaJ | yes | yes | — |
| Netty | yes (netcode) | yes | Test in a later slice |
| steamworks4j | yes (Steam builds) | no | `NoOpPlatformServices` |
| javamp3 | yes | yes (pure Java) | — |
| imageio-webp (`javax.imageio`) | yes | **no** | Android's `BitmapFactory` decodes WebP |
| JTS, JGit | editor only | n/a | — |

## 4. Graphics: GL ES backend or Vulkan backend

| | **A. GL ES 3.0 backend** (recommended) | **B. Vulkan backend on Android** |
|---|---|---|
| Binding | `android.opengl.GLES30`/`GLES31`/`GLES32`: part of the Android SDK, no native library | LWJGL Vulkan needs `liblwjgl.so`: unofficial fork, or our own JNI over the NDK's `libvulkan` |
| Reuse | The GL backend's structure (11 files, about the same calls). A `GlesApi` interface puts one GL ES backend on both: the Android SDK on phones, LWJGL `opengles` on desktop | The whole VK backend, but only if the binding problem is solved |
| Desktop testing | Yes: LWJGL `lwjgl-opengles` with a GLFW ES context (`GLFW_OPENGL_ES_API`, from the NVIDIA, AMD or Intel drivers or ANGLE) runs in the herd's `testGpu` lane on Windows, to verify in Slice 3 | Only on a device or emulator |
| Shaders | GLSL 330 → GLSL ES 3.00 by a small rewrite step (version line, precision, a handful of built-ins) | SPIR-V from shaderc. shaderc has no Android natives, so shaders would have to compile at export time |
| Device reach | GL ES 3.0 is on almost every Android 8+ device | Vulkan 1.1 drivers are uneven on mid and low-end devices |
| Cost | L (one backend, about 2 tasks) | XL (binding work, plus all of B's risk) |
| Risk | Medium: missing features (§2) need fallbacks | High: unofficial binding, driver quirks |

Option **C**, running the unofficial LWJGL Android fork for everything (GLFW emulation as Minecraft launchers do),
was rejected. It ties shipped games to an unmaintained fork with emulated windowing and no input or lifecycle
integration.

Fallbacks for GL ES (Slice 3):

- No depth clamp: shadow casters are clamped in the vertex shader instead.
- Timer queries are used only when `EXT_disjoint_timer_query` exists. Otherwise the GPU timings read n/a.
- RGBA16F targets: used when `EXT_color_buffer_float` exists, else `R11F_G11F_B10F` or RGBA8 with a mobile tonemap.
- No BC/DXT textures: ETC2 (core in ES 3.0) or ASTC from the export (§5.4).

**Context loss**: Android destroys the GL context when the app is paused. Every GPU resource
(`GpuResourceCache`, render targets, terrain chunk textures) must rebuild on resume. That is a REN requirement on
the backend, not on the game.

## 5. The other areas

### 5.1 Window, loop and lifecycle (TLG + ECS)

The engine owns the loop (`Engine` + GLFW). The Android host is an `Activity` with a `GLSurfaceView` (or our own EGL
thread) that calls one engine frame per vsync. The engine needs a `PlatformHost` seam, with GLFW as the desktop
implementation, covering:

- frame time;
- surface size, density and safe area (notches);
- cursor mode, as a no-op on Android;
- the lifecycle events pause, resume and context lost;
- the back button, mapped to the pause menu (GUI-12).

The pack loads from the APK in place (§2, Packs); saves go to `Context.filesDir`.

### 5.2 Input (INP + GUI)

`InputProvider` reads GLFW listeners. It needs an `InputBackend` seam:

- **Gamepad**: Android `InputDevice` / `MotionEvent` axes map onto the existing gamepad model, including rumble
  through `VibratorManager`. Skate controls are stick-based, so a pad works with no design change.
- **Touch**: a touch backend feeds pointer events to the in-game UI (`UiInputSystem` already takes pointer frames).
  An on-screen controls overlay (left stick, push, ollie, trick stick) is game UI: a GUI widget plus INP virtual
  axes. Designing touch skate controls is a product question (Q5).

### 5.3 Audio (AUD)

The engine's mixer, voice manager and streaming are pure Kotlin. Only the device layer uses OpenAL, through 7 files
with the `ListenerApi` and `BufferApi` seams. There are two options:

- **(a) OpenAL Soft built for Android** (it has AAudio and OpenSL backends), with a small JNI binding that mirrors
  the AL and EFX calls we use. 3D audio and reverb stay exactly the same. Cost: an NDK build in our toolchain. M.
- **(b) An AAudio backend** (Oboe, or `AudioTrack` from Java), where we do the 3D panning, distance attenuation and
  reverb in software. Cost: reimplementing what OpenAL does. L, and the result would differ from desktop.

Recommendation: (a). Decoding: Ogg moves from `stb_vorbis` to a pure-Java decoder (JOrbis) or `MediaCodec`; MP3
already decodes in pure Java.

### 5.4 Assets (AST)

Today the exported pack holds source files decoded at runtime by Assimp, STB and AWT. Android can't run those
decoders, so the Android export cooks them on the desktop:

- **Models and animations**: the editor's Assimp import writes a GLB (`GlbWriter` exists) or a small engine mesh
  format, and a **pure-Kotlin reader** loads it on every platform. This also speeds up desktop loading.
- **Textures**: ETC2 (or ASTC where the device has it) with mips, in KTX2, made at export. Uncompressed PNG is the
  fallback, decoded with `BitmapFactory`. `BlockCompression` (DXT/BC) stays desktop-only.
- **Fonts**: SDF atlases baked at export (the `SdfFont.generate` output, saved), so `java.awt.Font` never runs on
  Android.
- **WebP**: `BitmapFactory`.

### 5.5 Scripting (SCR)

The biggest technical risk, because Kotlin scripts compile at runtime today.

- **Kotlin `.kts`**: compile every project script at export on the desktop. The jar cache (`CompiledScriptJarsCache`)
  already holds class files. Convert them to dex with D8, put them in the APK, and load them with
  `InMemoryDexClassLoader`. Two parts are unverified and need a spike inside Slice 5: the scripting runtime's
  evaluator (`kotlin-scripting-jvm`), and our `SkateScript` receiver, running on ART. There is no hot reload on a
  device.
- **Lua** works as is (LuaJ).
- **TypeScript** is unsupported on Android: GraalJS has no Android build. Exporting a project with TS scripts to
  Android fails with a clear message.

### 5.6 Packaging and export (TLG + EDT)

- **Build**: an Android application Gradle module (AGP, minSdk 26, arm64-v8a only, Kotlin 2.0.21) depends on a new
  runtime-only engine module. The herd's build host needs the Android SDK, plus the NDK for audio option (a) (Q4).
- **Export from the editor**: a prebuilt "player" APK template, with the project's pack and cooked scripts injected
  as assets and the manifest's label, icon and package id set. It is then aligned (`zipalign`) and signed
  (`apksigner`; debug keystore by default, release keystore from Project Settings). No Gradle run happens on the
  user's machine; only the SDK build-tools are needed.
- **Export UI**: a target "Android (experimental)" next to Windows, Linux and macOS (AST-30), with an SDK path
  preference. Installing on a connected device (`adb install`) is an optional button.
- **Size**: the engine's dex is about 15 to 25 MB with Kotlin, coroutines, serialization and Netty. Bullet and Jolt
  arm64 are about 10 MB. Then the pack. R8 shrinking can come later; it would need keep rules for serialization and
  scripts.

### 5.7 Performance (REN)

The renderer targets desktop: cascaded shadows, SSAO, bloom, HDR targets, terrain and water. Tile-based mobile GPUs
are hurt by many render-target switches and by full-screen passes. A **Mobile** quality tier (REN-30 quality
settings) is needed: one cascade, no SSAO, half-res bloom, no MSAA on HDR, lower terrain LOD. Until a device runs
the showcase, there are no numbers (prototype gate).

## 6. Cost and risk

Sizes: S is less than one agent task, M one task, L two or more.

| # | Slice | Domain | Size | Risk |
|---|---|---|---|---|
| 0 | Move the editor types the runtime needs (`Project`, `GraphicsQuality`, `ScenePlaySnapshot`, `FileType`, the `ProjectManager` bits GameMain uses) into engine or game. A guard test: runtime code imports no editor package | ECS/EDT + QA guard | M | low |
| 1 | Split Gradle modules: `:engine-runtime` (engine + game runtime, no LWJGL/AWT/ImageIO/ImGui/Graal/Steam imports, enforced by a guard), `:engine-desktop` (GLFW, OpenAL, STB, Assimp, GL and VK backends), `:editor`. The desktop build stays identical | lead + TLG + QA | L | medium (touches every build file) |
| 2 | `NativeMemory` facade (allocation, stack scopes) over direct `ByteBuffer`s, replacing `org.lwjgl.system` in the 20 runtime files. The LWJGL implementation stays on desktop | REN + AST + AUD | M | low |
| 3 | GL ES 3.0 RHI backend over a `GlesApi` seam, GLSL 330 → 300 es rewriting, the §4 fallbacks, context-loss rebuild. Tested on desktop with LWJGL `opengles` in `testGpu` | REN | L | medium |
| 4 | **Android host prototype**: `:android` module, Activity + EGL loop, `PlatformHost` seam, pack from APK, physics AARs, no audio, Lua only, hand-built APK of the FeatureShowcase | TLG + ECS + PHY | L | medium |
| | **Gate: human review with device screenshots and frame times (§7)** | | | |
| 5 | Kotlin script precompile + D8 + dex loading; TS refused for Android | SCR + TLG | L | **high** |
| 6 | Model and animation cooking + pure-Kotlin runtime reader (all platforms) | AST + ANI | L | medium |
| 7 | Texture cooking (ETC2/ASTC, KTX2), baked SDF fonts, Android image and Ogg decoders | AST + REN + GUI | M | low |
| 8 | Android audio: OpenAL Soft `.so` + JNI binding (option a) | AUD | M | medium (NDK) |
| 9 | Input: Android gamepad + touch backend, rumble | INP | M | low |
| 10 | On-screen skate controls overlay (after Q5) | GUI + GPL | M | product |
| 11 | Mobile quality tier and tile-GPU pass tuning | REN | M | **high** (unknown perf) |
| 12 | Editor export target: APK template, injection, zipalign, signing, keystore settings, optional `adb install` | EDT + TLG + AST | L | medium |
| 13 | Lifecycle polish: pause/resume, back button, safe area, saves in `filesDir`, netcode on Android | ECS + GUI + NET | M | low |
| 14 | CI: an Android build job and an instrumented smoke test (emulator, GL ES) | QA | M | medium (CI time) |

That is 15 slices, 6 of them large: about 21 agent tasks if each large slice counts as two. They run in parallel across domains after Slice 1, so allow about 6 to 10
rounds. Slices 0 to 3 are worth doing even if Android stops at the gate. They make the engine's runtime boundary
explicit and give the editor a GL ES path (ANGLE, low-end PCs).

## 7. The prototype gate (Slices 0 to 4)

Done when:

- an arm64 Android 8+ phone or tablet installs a hand-built APK of the **FeatureShowcase** pack;
- it renders the scene with the GL ES backend at the Mobile tier, with physics running;
- pause and resume keep the scene with no GPU resource lost;
- frame times are logged for three areas (Overview, Terrain, Surfaces).

There is no audio, no Kotlin scripts (the showcase's `.kts` scripts are skipped) and no touch controls at the gate.

The human then picks one of:

- **go**: Slices 5 to 14, in that order of risk;
- **narrow**: a phone viewer only, with no scripts and gamepad only;
- **stop**: keep Slices 0 to 3 as desktop improvements.

## 8. Questions for the human

1. **What is Android for?** (a) **A tech demo first, decided at the gate** (recommended), (b) a store-quality port
   committed now, (c) not now: shelve this note.
2. **Minimum device.** (a) **Android 8.0 (API 26), arm64-v8a only, GL ES 3.0, using 3.1/3.2 features when present**
   (recommended), (b) GL ES 3.2 only (fewer fallbacks, fewer devices), (c) also 32-bit armeabi-v7a.
3. **Scripts on Android.** (a) **Kotlin scripts precompiled at export (no hot reload on device), Lua as is,
   TypeScript unsupported** (recommended), (b) also port TypeScript to a different JS engine (QuickJS via JNI; large).
4. **Build host.** (a) **Install the Android SDK (build-tools, platform 34) and the NDK on the build machine, and
   give the builder an Android lane** (recommended), (b) SDK only: audio then uses option (b), the software
   AAudio backend.
5. **Controls for the first playable build.** (a) **Gamepad first, with touch for the UI only; on-screen skate
   controls after the gate** (recommended), (b) touch skate controls from the start.

## 9. Not covered

- iOS: same blockers plus Apple's JIT and code-signing rules; a separate study.
- Web: no JNI physics and no LWJGL; out of scope.
- Play Store requirements (target SDK bumps, app bundles `.aab`, privacy forms): at Slice 12, if the answer to Q1
  is (b).
