# TLG-12: Android export (rev 2)

Status: **rev 2, after the human's answers of 2026-12-07 (§9). Proposal for skate-lead.** Spike; no product code.
Author: skate-tooling. Rev 1 (2026-12-07) was the feasibility study. It proposed a prototype gate, which the human
declined (Q1).

## 1. Goal and answer

**Goal (human, Q1):** the editor's export produces an **APK that runs a showcase scene** on Android. The GL ES
backend, the Android window and lifecycle, input and audio are all in scope. There is no prototype gate and no
phone preview. Play Store integration is a nice-to-have and goes last.

**Answer:** feasible, as a GL ES 3.2 port of the runtime. The exported game can't ship as the desktop jar, because
LWJGL 3.3.6 has no Android natives (it ships Windows, Linux, macOS and FreeBSD builds only). The runtime therefore
runs on Android without LWJGL:

- an RHI backend over the Android SDK's `android.opengl.GLES32`;
- Android implementations of the window, loop, input and audio seams;
- an export that cooks what Android can't decode at runtime: models, textures, fonts and Kotlin scripts;
- an APK assembled from a prebuilt player template.

Physics needs no work beyond packaging: Bullet and Jolt ship Android AARs at our pinned versions (§2).

Vulkan stays desktop-only. LWJGL Vulkan needs LWJGL's native core, which has no official Android build (rev 1 §4).

A new agent, **skate-android (`AND`)**, owns the Android-specific work (§5). The existing domain agents own the
platform seams and their desktop implementations.

**Size:** 19 slices (§6), about 28 agent tasks, in 4 phases. With domains working in parallel, allow about 8 to 10
rounds.

## 2. Findings (rev 1, still true)

- **OpenGL** is confined to the 11 files of `engine/render/rhi/opengl/` (`RhiGlIsolationGuardTest`). The calls are a
  GL 3.3 subset (VAOs, UBOs, instancing, texture arrays, MRT, blit, queries), all core in GL ES 3.2. 44 shaders, all
  `#version 330 core`.
- **GL features absent from GL ES 3.2:**
  - `GL_DEPTH_CLAMP`: use `EXT_depth_clamp` when present, else clamp shadow casters in the vertex shader;
  - `glClearDepth` (use `glClearDepthf`) and `glDrawBuffer` (use `glDrawBuffers`);
  - timer queries: only with `EXT_disjoint_timer_query`, else the GPU timings read n/a;
  - S3TC/DXT and generic compressed formats.

  GL ES 3.2 gives us RGBA16F render targets (`EXT_color_buffer_float` is core) and ASTC LDR, both core.
- **Desktop-only APIs at game runtime:** about 70 of the 784 engine and game files.
  - GLFW: 13 files (window, loop, time, input listeners, `GameMain`).
  - `org.lwjgl.system` memory: 20 files outside the RHI backends.
  - OpenAL with EFX: 7 files, behind `ListenerApi` and `BufferApi`.
  - STB image, vorbis and truetype: 7 files. Assimp: 5 files. Both run at runtime: the pack carries source models
    and images.
  - `java.awt`: `SdfFont` builds its atlas at runtime. `javax.imageio`: `WebpDecoder`.
- **Scripting:** `KotlinScriptHost` compiles `.kts` at runtime with the embeddable compiler. That can't run on ART,
  so scripts must be compiled at export. LuaJ is pure Java. TypeScript (GraalJS) has no Android build. The showcase
  uses only Kotlin scripts (`ShowcaseSeed`, `ShowcaseInput`, `ShowcaseVehicle`).
- **Physics, checked on Maven Central:**

  | AAR | ABIs inside |
  |---|---|
  | `Libbulletjme-Android:22.0.3-SpRelease.aar` | arm64-v8a, armeabi-v7a, x86, x86_64 |
  | `jolt-jni-Android:6.2.0-SpRelease.aar` | arm64-v8a, armeabi-v7a, riscv64, x86, x86_64 |

  x86_64 means the emulator runs them.
- **Packs:** `PackSource` reads a window (`baseOffset`, `windowLength`) of a file in place. An uncompressed
  `game.bin` asset in the APK can be read the same way through its `AssetFileDescriptor` offset.
- **Code layout:** editor, engine and game share one module. `game/GameMain.kt` and `game/GameStartup.kt` import 5
  editor types (`Project`, `ProjectManager`, `ScenePlaySnapshot`, `FileType`, `GraphicsQuality`), as do the engine's
  `AssetsPacker` and `ProjectExporter`.

## 3. Build host: the Android SDK on this machine (Q4)

Found by Android Studio's install at `C:\Users\as00p\AppData\Local\Android\Sdk`, checked 2026-12-07. Nothing was
installed.

| Component | State |
|---|---|
| build-tools | **36.0.0**: `aapt2`, `d8`, `zipalign`, `apksigner`. Enough to assemble and sign an APK |
| platforms | **android-37.0** only |
| platform-tools | 37.0.1 (`adb`) |
| emulator | 37.2.12, system image `android-37.0/google_apis_playstore/x86_64`, AVD **`Medium_Phone_API_37.0`** |
| JDK | Android Studio's JBR at `C:\Program Files\Android\Android Studio\jbr`; the builder's JDK 17 (`C:\Program Files\Microsoft\jdk-17…`) also works with AGP 8 |
| **NDK** | **missing** (no `ndk/` or `ndk-bundle/`). Needed for the OpenAL Soft build (AND-5) |
| **CMake** | **missing**. Needed with the NDK |
| **cmdline-tools** | **missing** (`sdkmanager`, `avdmanager`). Not needed to build, but needed to script AVD creation and installs on CI |
| `ANDROID_HOME` / `ANDROID_SDK_ROOT` | **not set** in Windows. The Android lane sets it, or the build writes `local.properties` (`sdk.dir`) |
| debug keystore | none yet (`%USERPROFILE%\.android\debug.keystore` is created by the first debug build or by `keytool`) |

Toolchain points to settle in AND-1:

- The project's Gradle is 8.14, so the newest AGP it supports is 8.13.
- The only installed platform is android-37. AGP 8.x may reject `compileSdk 37` without
  `android.suppressUnsupportedCompileSdk`.
- The cleaner fix is to also install **platform android-36**.

**To install, for the human, in Android Studio › SDK Manager:**
- *SDK Tools*: **NDK (Side by side)**, **CMake** and **Android SDK Command-line Tools**;
- *SDK Platforms*: **Android 16 (API 36)**.

The NDK and CMake can wait until AND-5 (audio). The others are needed before AND-1.

**Risk to check first (AND-0):** GL ES 3.2 on the emulator. The emulator's host-GPU renderer may advertise only
GL ES 3.1 (AVD setting *OpenGL ES API level*). If it does:
- a physical arm64 GL ES 3.2 device becomes the test target for rendering;
- the emulator still runs the non-GPU instrumented tests;
- or the human allows 3.1 plus the AEP extensions on the emulator only.

## 4. Architecture

```
:engine-runtime   engine + game runtime (pure JVM). No LWJGL, AWT, ImageIO, ImGui, Graal or Steam imports (guard).
                  Seams: PlatformHost, InputBackend, AudioDevice, NativeMemory, ImageDecoder/FontSource/AudioDecoder,
                  ScriptLoader. GlesApi + the GL ES RHI backend (pure Kotlin over GlesApi).
:engine-desktop   GLFW host, LWJGL input/OpenAL/STB/Assimp, GL 3.3 and Vulkan backends, LwjglGlesApi (desktop tests).
:editor           editor (ImGui), export UI, cooking (Assimp import, texture/font/script cooking).
:android          player app (AGP): Activity + EGL thread, AndroidGlesApi (android.opengl.GLES32), Android input,
                  OpenAL Soft JNI, pack from APK assets, dex script loader. Builds the template APK.
:tools:cli        `skate export --target android` (headless cook + APK assembly).
```

The export runs on the desktop:

1. Cook the project: models to the runtime mesh format, textures to ASTC in KTX2, fonts to baked SDF atlases, Ogg
   to a pure-Java decoder (or keep it), `.kts` to class files.
2. Convert the scripts to dex with `d8`.
3. Copy the template APK and add `assets/game.bin` (STORED) and the dex scripts.
4. Set the label, icon, package id and version (`aapt2` link of a generated manifest, or binary manifest patching:
   decided in AND-10).
5. `zipalign`, then `apksigner` with the debug keystore or the project's keystore.

## 5. The new agent: skate-android (`AND`)

**Scope:** the Android player and the Android side of every seam:

- the GL ES 3.2 RHI backend (shared code, as skate-vulkan owns `rhi/vulkan`);
- the Activity, EGL thread and lifecycle (pause, resume, context loss);
- the Android input backend (gamepad first, touch for UI) and the audio device (OpenAL Soft, NDK + JNI);
- loading packs and dex scripts from the APK;
- APK assembly and signing;
- the Android quality tier on device;
- later, the Play Store (AAB, upload).

**Owned paths (proposal):**

- `android/**` (the new `:android` Gradle module, its manifest, resources, JNI, `CMakeLists.txt`)
- `src/main/kotlin/com/pafoid/skate/engine/render/rhi/gles/**` (GL ES backend, `GlesApi`, GLSL 330 → 320 es
  translation), moving with the runtime module in slice 1
- `src/main/kotlin/com/pafoid/skate/engine/export/android/**` (APK assembly, signing, manifest patching; no
  editor UI)
- `docs/android.md`, `docs/design/AND-*.md`, `docs/testing/AND-*.md`
- tests under `android/src/test/**`, `android/src/androidTest/**` and `src/test/kotlin/com/pafoid/skate/engine/render/rhi/gles/**`

**Not owned (asks the owner with `NEEDS <PREFIX>`):**

- the RHI interface and the passes (REN);
- the seam interfaces and the desktop implementations (ECS, INP, AUD, AST, SCR);
- the editor's export window (EDT);
- the CLI (TLG);
- the build queue (lead / skate-builder);
- CI (QA).

**Domain rules (proposal):**

- Desktop stays pixel-identical: any RHI or pass change made for GL ES keeps the GL 3.3 and Vulkan backends
  unchanged, and asks REN to review.
- Nothing in `:engine-runtime` imports `android.*`. Android code calls the runtime only through the seams.
- Every Android build and every emulator or device run goes through the builder's Android lane. The agent never
  calls Gradle, `adb` or the emulator directly.
- Unit tests run on the JVM: the GL ES backend runs over a fake `GlesApi` and over LWJGL `opengles` on desktop.
  Instrumented tests (emulator) are for the host and lifecycle only.

The lead writes `.github/agents/skate-android.agent.md` from this section, using `skate-vulkan.agent.md` as the
model.

### Builder: the Android lane (Q4)

Proposed for `tools/herdr/build.sh`, owned by the lead and skate-builder:

| Command | Runs | Concurrency |
|---|---|---|
| `build.sh android compile` | `:android:compileDebugKotlin` | normal lanes |
| `build.sh android test` | `:android:testDebugUnitTest` (JVM) | normal lanes |
| `build.sh android assemble` | `:android:assembleDebug` (template APK) and the CLI's `export --target android` on the FeatureShowcase | one at a time |
| `build.sh android device [--tests …]` | boots `Medium_Phone_API_37.0` headless if needed, `connectedDebugAndroidTest`, collects logcat and a screenshot | **serial**, like the GPU lane; never alongside the GPU lane |

The lane sets `ANDROID_HOME` to the SDK above and owns the emulator process. Agents never start or kill it, as with
Gradle daemons today.

## 6. Slices (rev 2)

Sizes: S is less than one task, M one task, L two or more. "→ AND" marks work that moves to the new agent.

### Phase 1: runtime boundary (desktop only, no Android yet)

| # | Slice | Owner | Size |
|---|---|---|---|
| 1 | Runtime code imports no editor package: move `Project`, `GraphicsQuality`, `ScenePlaySnapshot`, `FileType` and what `GameMain` needs from `ProjectManager` into engine or game. Add a guard test | ECS (+EDT review, QA guard) | M |
| 2a | **TLG-55**: `RuntimeDesktopApiGuardTest`, a ratchet over the runtime sources: today's desktop API uses (LWJGL, AWT, ImageIO, ImGui, Graal, Steam) per file, list only shrinks. No build change (docs/design/TLG-55.md) | TLG | S |
| 2b | **TLG-61**, after slices 3 and 4: Gradle split into real directories `engine-runtime/` and `engine-desktop/`; the root project stays the editor; tests stay at the root. Desktop game jar and editor unchanged | lead + TLG (+QA) | L |
| 3 | `NativeMemory` facade over direct `ByteBuffer`s. The 20 runtime files using `org.lwjgl.system` migrate in their owners' tasks: REN (render), AST (loaders), AUD (streaming) | ECS facade; REN, AST, AUD migrate | M + 3 S |
| 4 | Seams with the desktop implementation behind them, desktop identical: `PlatformHost` (loop, time, surface, lifecycle, back button) by ECS; `InputBackend` by INP; `AudioDevice` (the AL and EFX calls we use) by AUD; `ImageDecoder`/`FontSource`/`AudioDecoder` by AST | ECS, INP, AUD, AST | 4 × M |

### Phase 2: the GL ES backend and cooking (desktop-tested)

| # | Slice | Owner | Size |
|---|---|---|---|
| 5 | **AND-0**: toolchain check. An empty `:android` app builds through the new Android lane (AGP 8.13, compileSdk 36 or 37 per §3). The emulator reports its GL ES version. Physics AARs load: `System.loadLibrary` path in `NativeLibraryLoader` (PHY review) | → AND (+ lead for the lane) | M |
| 6 | **AND-1**: GL ES 3.2 RHI backend over `GlesApi`; GLSL 330 → `#version 320 es` translation; the §2 fallbacks; context-loss rebuild of every GPU resource (`GpuResourceCache`, targets, terrain textures). Tested in `testGpu` on desktop through LWJGL `opengles` (a GLFW ES 3.2 context) | → AND (REN reviews RHI and pass changes) | L |
| 7 | Model and animation cooking (Assimp at export) + a pure-Kotlin runtime reader used on every platform | AST (+ANI) | L |
| 8 | Texture cooking to ASTC in KTX2 with mips, uploaded by the GL ES backend (AND) and by desktop as uncompressed fallback; baked SDF font atlases; WebP and PNG through `ImageDecoder`; Ogg through a pure-Java decoder | AST (+GUI fonts, AND upload) | M |
| 9 | Kotlin scripts compiled at export to class files with a `ScriptLoader` seam (desktop keeps runtime compile for the editor and hot reload). TypeScript projects get a clear Android export error | SCR | M |

### Phase 3: the Android player and the export

| # | Slice | Owner | Size |
|---|---|---|---|
| 10 | **AND-2**: player app: Activity + EGL 3.2 thread, `AndroidPlatformHost` (pause, resume, context loss, safe area, back to the pause menu), pack from the APK asset in place, saves in `filesDir`, `NoOpPlatformServices` | → AND | L |
| 11 | **AND-3**: `d8` of the cooked scripts and loading them with `InMemoryDexClassLoader` behind `ScriptLoader`; LuaJ check. Instrumented test: the showcase's three `.kts` run on the emulator | → AND (+SCR review) | M |
| 12 | **AND-4**: Android input backend: gamepads (`InputDevice`, axes, buttons, hot-plug, rumble with `VibratorManager`) into the existing gamepad model; touch as UI pointer events only (Q5) | → AND (+INP review) | M |
| 13 | **AND-5**: audio: OpenAL Soft built with the NDK (AAudio backend) and a JNI binding for the `AudioDevice` calls, EFX included, so 3D audio and reverb match desktop. Needs the NDK and CMake (§3) | → AND (+AUD review) | L |
| 14 | **AND-6**: APK assembly in `engine/export/android`: template APK + `game.bin` (STORED) + dex + manifest (label, icon, package id, version) + `zipalign` + `apksigner` (debug keystore by default, project keystore later) | → AND | M |
| 15 | `skate export --target android` in the CLI (headless cook + AND-6) and `SampleExportTest`-style coverage for the FeatureShowcase | TLG | M |
| 16 | Export window target **Android**: SDK path preference (auto-filled from `%LOCALAPPDATA%\Android\Sdk`), package id and keystore in Project Settings, "Install on device" button (`adb install`) | EDT (+AND backend) | M |

### Phase 4: quality, CI, store

| # | Slice | Owner | Size |
|---|---|---|---|
| 17 | Mobile quality tier (one shadow cascade, no SSAO, half-res bloom, no MSAA on HDR, lower terrain LOD) defined by REN, tuned on device by AND until the showcase holds 30 fps on the emulator / target device | REN + → AND | M |
| 18 | CI: an Android build job (assemble + JVM tests) on every PR; emulator smoke test nightly or on demand | QA | M |
| 19 | Play Store (nice-to-have, last): Android App Bundle (`.aab`), release signing and upload key, target SDK policy, store listing assets | → AND | M |

Done when (the human's goal): from the editor or `skate export --target android`, the FeatureShowcase becomes an APK
that installs and runs on the emulator (and on a GL ES 3.2 phone). In it:
- the scene renders;
- physics, the Kotlin scripts, the gamepad and 3D audio work;
- pause and resume keep the scene.

The Phase 3 slices 10 to 16 deliver that; Phase 4 hardens it.

Order and parallelism:

- Phase 1 blocks everything: slice 2a needs slice 1, slice 4 needs slice 3, and slice 2b (TLG-61) needs slices 3
  and 4 (lead, 2026-12-08: without them the ECS core and `GameMain` still reach LWJGL; docs/design/TLG-55.md).
- In Phase 2, slices 5 to 9 run in parallel across AND, AST and SCR.
- In Phase 3, AND has 10 → 11, 12, 13 → 14 in sequence, while TLG (15) and EDT (16) follow 14.

## 7. Risks

| Risk | Level | Mitigation |
|---|---|---|
| The emulator lacks GL ES 3.2 | medium | Checked first in AND-0 (§3); fallback is a device or 3.1+AEP on the emulator only |
| Mobile GPU performance of the desktop renderer | high | Mobile tier (17); measure from AND-1's first emulator frames |
| Context loss on pause | medium | Rebuild path designed into AND-1, tested in AND-2 instrumented tests |
| Kotlin script runtime (`kotlin-scripting-jvm` evaluator, `SkateScript`) on ART | medium | AND-3 runs the showcase scripts on the emulator; fallback is to load the compiled script classes directly, without the scripting evaluator |
| Gradle split breaks the desktop build or the herd's workflow | medium | One slice (2), with guards; desktop game jar and editor must stay byte-equivalent in behaviour |
| NDK toolchain on the build host | low | Install per §3; only AND-5 needs it |
| APK size (Kotlin, coroutines, serialization, Netty, physics) | low | 20 to 40 MB plus the pack; R8 later with keep rules |

## 8. Not covered

- iOS: a separate study. It has the same blockers plus Apple's JIT and code-signing rules.
- Web: no JNI physics and no LWJGL.
- On-screen touch skate controls: after the human's Q5 default, a later GUI and GPL task.

## 9. Human decisions (2026-12-07)

| Q | Decision |
|---|---|
| Q1 | No prototype gate and no phone preview. Goal: an export that produces an APK running a showcase scene. The GL ES backend and Android window, input and audio are all needed. Play Store integration is a nice-to-have, last. A new specialised agent for Android (§5) |
| Q2 | GL ES 3.2 only; the GL ES 3.0 fallbacks are dropped |
| Q3 | Kotlin scripts precompiled at export, plus Lua; no TypeScript on Android |
| Q4 | The Android SDK from Android Studio is used as is: found, with what is missing reported in §3 (not installed). skate-builder gets a dedicated Android lane (§5) |
| Q5 | Gamepad first; touch for the UI only |
| Q2 revised 2026-12-09 | The GL ES backend also supports GL ES 3.0, with fallbacks for the 3.1/3.2 features it uses (AND-10, after AND-2; ETC2 texture cooking in AST-76). The emulators on the build host offer only 3.0, so GPU tests run there without a phone. 3.2 devices (Pixel 8 Pro) run the full renderer. The device lane targets the emulator by default; a phone only through `ANDROID_SERIAL` (`build.sh android device --serial`) |
| Q6 | (2026-12-08) The oldest supported Android is Android 16, API 36: `minSdk = 36`, no compatibility code for older versions (no `SDK_INT` checks) |
