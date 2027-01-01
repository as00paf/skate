# Android export

Design: [docs/design/TLG-12.md](design/TLG-12.md). Owner: `skate-android` (`AND-*` tasks).

## Build host

The Android SDK is Android Studio's, at `%LOCALAPPDATA%\Android\Sdk` (on the herd's host
`C:\Users\as00p\AppData\Local\Android\Sdk`). Checked 2026-12-08 (AND-1):

| Component | Version |
|---|---|
| platform | android-37.0 (the only one installed: `compileSdk = 37`) |
| build-tools | 36.0.0 (pinned in `android/build.gradle.kts`), 38.0.0-rc1 |
| NDK | 30.0.16248370 (for OpenAL Soft, AND-5) |
| CMake | 4.1.2 |
| cmdline-tools | latest |
| AVD | `Medium_Phone_API_37.0` (x86_64, Google Play image, `hw.gpu.mode=auto`) |

Gradle 8.14 limits AGP to 8.13 (`agp` in `gradle/libs.versions.toml`); AGP 8.13 was tested up to compileSdk 36
and warns about 37.

## The `:android` module

`android/` is the player app (`com.pafoid.skate.player`). It supports Android 16 (API 36) and newer only (`minSdk = 36`, TLG-12 §9 Q6), so the
code has no `SDK_INT` checks. Gradle includes it only when the property
`skate.android=true` is set (`settings.gradle`). Then the root build script also adds AGP to its class path. Desktop
builds, CI and the other agents never configure it and need no SDK. To open it in Android Studio or IntelliJ, put
`skate.android=true` in `~/.gradle/gradle.properties` and set `ANDROID_HOME` (or `sdk.dir` in `local.properties`,
which stays out of git).

Physics natives come from the `Libbulletjme-Android` and `jolt-jni-Android` AARs (`SpRelease`, ABIs arm64-v8a and
x86_64). On Android, `NativeLibraryLoader` loads them with `System.loadLibrary` and extracts nothing.

## Building: the builder's Android lane

Agents never run Gradle, `adb` or the emulator themselves. Everything goes through `tools/herdr/build.sh android`:

| Command | Gradle | Lane |
|---|---|---|
| `build.sh android compile` | `:android:compileDebugKotlin`, unit and androidTest sources | `android` (normal slots) |
| `build.sh android test [--tests P]` | `:android:testDebugUnitTest` (JVM) | `android` |
| `build.sh android clean` | `:android:clean` | `android` |
| `build.sh android assemble` | `:android:assembleDebug`; the result names the APK | `apk` (one at a time) |
| `build.sh android device [--serial S] [--tests a.Class[#method]]` | `:android:connectedDebugAndroidTest` | `device` (one at a time, never beside `gpu`) |

The builder sets `ANDROID_HOME` and passes `-Pskate.android=true`. adb always comes from the SDK
(`<SDK>\platform-tools\adb.exe`), never from `PATH`. A `device` job:
1. picks its target: an online emulator by default, booting `Medium_Phone_API_37.0` headless (`-no-window -gpu
   host`) when none is online and leaving it running for the next job (the builder owns it). A phone runs only when
   named: `--serial <wireless serial>` for the Pixel 8 Pro on wireless adb (or `ANDROID_SERIAL` in the builder's environment);
2. reports the device, e.g. `android device: <wireless serial> (Pixel 8 Pro), API 37, arm64-v8a, GL ES 3.2`. The
   version is SurfaceFlinger's `GLES:` line when it has one, else `ro.opengles.version`. A phone whose
   RenderEngine runs on Vulkan, like the Pixel, has no such line;
3. runs the connected tests on that device (`ANDROID_SERIAL`);
4. keeps `logcat.txt` and `screenshot.png` in the job directory (paths in the result).

To find a phone's serial, run `<SDK>\platform-tools\adb.exe devices`: over USB the first column is `<serial>`, on wireless
adb it is `<wireless serial>` (an mDNS name ending in `._adb-tls-connect._tcp`, or `<ip>:<port>`). When
`ANDROID_SERIAL` is set in the builder's environment, it names the phone and `--serial` can be left out. The repo is
public: these docs use the placeholders, never a real serial or address.

An emulator that does not boot within 300 s is a build host failure (exit 70, retried once).

## GL ES on the emulator (measured 2026-12-09, AND-1)

`build.sh android device` on `Medium_Phone_API_37.0` (`-gpu host`, Intel Arc Pro B390 host GPU) reports
**GL ES 3.0**: `Android Emulator OpenGL ES Translator (Intel(R) Arc(TM) Pro B390 GPU), OpenGL ES 3.0 (4.5.0 - Build
32.0.101.8976)`, and `ro.opengles.version` says 3.0 too. The engine needs 3.2 (TLG-12 §9 Q2), so
`DeviceToolchainTest.glesContext_reportsVersion3_2OrNewer` fails on this emulator by design. The fallbacks are in
TLG-12 §3: a physical GL ES 3.2 phone as the rendering target, or 3.1 + AEP on the emulator only. The physics
natives load on the emulator through `NativeLibraryLoader`.

Tried on 2026-12-09 to raise it (the lead's cheap fixes). Every boot reported the same `OpenGL ES 3.0 (4.5.0 - Build
32.0.101.8976)`, with `ro.opengles.version` = `ro.boot.opengles.version` = 196608:

| Setting | Boot | GL ES |
|---|---|---|
| `-gpu host`, AVD `hw.gpu.mode=auto`, no feature override | builder, quick boot | 3.0 |
| + `~/.android/advancedFeatures.ini`: `GLESDynamicVersion = on`, AVD `hw.gpu.mode=host` | builder, quick boot | 3.0 |
| + AVD `fastboot.forceColdBoot=yes` | builder, cold boot (uptime 43 s) | 3.0 |
| + command line `-feature GLESDynamicVersion -no-snapshot-load -verbose` | by hand, cold boot | 3.0 |
| `-gpu angle_indirect -feature GLESDynamicVersion -no-snapshot-load` | by hand, cold boot | 3.0 (`Google SwiftShader`, `OpenGL ES 3.0 SwiftShader 4.0.0.1`) |
| `-gpu swiftshader_indirect -feature GLESDynamicVersion -no-snapshot-load` | by hand, cold boot | 3.0 (`Google SwiftShader`, `OpenGL ES 3.0 SwiftShader 4.0.0.1`) |

The verbose log confirms the feature is on (`Feature 'GLESDynamicVersion' (54) is overridden to 'enabled'`,
`gfxstreamFeature:GlesDynamicVersion = 1`) and still says `Graphics API Version OpenGL ES 3.0 (4.5.0 - Build
32.0.101.8976)`. No emulator renderer on this host offers more than 3.0: the GL translator over the Intel Arc driver, and
SwiftShader (which `angle_indirect` also falls back to). Rendering on Android needs a physical GL ES 3.2 device. Left in place:
`advancedFeatures.ini` (`GLESDynamicVersion = on`) and `hw.gpu.mode=host`; the boot options are back to quick boot.

## Targets that reach GL ES 3.2 (2026-12-09)

| Target | Android | GL ES |
|---|---|---|
| Pixel 8 Pro (`husky`, USB) | 17, API 37, arm64-v8a | **3.2** (`ro.opengles.version` 196610) |
| AVD `Medium_Phone_API_37.0` (Google Play image), any `-gpu` mode | API 37, x86_64 | 3.0 |
| AVD `Pixel_8_Pro` (human's, `android-37.2;google_apis_playstore_ps16k;x86_64`, 16 KB pages), cold boot: `-gpu auto` (SwiftShader) and `-gpu host` + GLESDynamicVersion (Intel Arc translator) | API 37, x86_64 | 3.0 |
| AVD `Medium_Phone_API_37_GoogleApis` (`system-images;android-37.0;google_apis;x86_64`, installed 2026-12-09), `-gpu host` + GLESDynamicVersion, cold boot | API 37, x86_64 | 3.0 (same Intel Arc translator line) |

Decision (TLG-12 §9 Q2 revised 2026-12-09): the engine supports GL ES 3.0 with fallbacks (AND-10), so the emulator
is the device lane's default target. `DeviceToolchainTest` checks GL ES 3.0 or newer and logs the tier. The phone
(3.2, the full renderer) runs with `build.sh android device --serial <wireless serial>` (wireless adb; the
USB `<serial>` only answers over USB). The emulator's limit is its host renderer, not the
system image. The `google_apis` image was installed with `cmdline-tools/latest/bin/android.exe sdk install
system-images/android-37.0/google_apis/x86_64`, because `sdkmanager.bat` splits a package id at its semicolons
when called from WSL. Its AVD was created from `Medium_Phone.avd/config.ini`: the `android` CLI has no AVD command.

## CI: android-smoke (AND-18)

`.github/workflows/android-smoke.yml` runs the smoke set nightly on a GitHub runner (4 vCPU, KVM, no GPU). What it
needs, found in runs 49352873746 to 49382991552:

- `ANDROID_AVD_HOME` set for both avdmanager and the emulator: without it the emulator does not find the AVD
  (`Unknown AVD name [smoke]`) and the step waited 10 minutes for nothing.
- An 8 GB data partition (`disk.dataPartition.size=8G`, `-partition-size 8192`): the default one is full after the
  first boot and the test APK does not install.
- Image `system-images;android-36;google_apis;x86_64` (minSdk). The API 37.0 image's gralloc mapper aborts
  SurfaceFlinger (`Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma`) under emulator 37.3.10 on Linux,
  with every `-gpu` mode tried (`swiftshader_indirect`, `angle_indirect`, `guest`) and with `-feature -GLDMA2` or
  `-GLDMA,-GLDMA2`. Each abort restarts system_server, so installs and tests fail at random.
- A wait after `sys.boot_completed` until the settings and package services answer 3 times in a row.

The image, `-gpu` mode and extra emulator flags are dispatch inputs (`-f image=... -f gpu=... -f emulator_flags=...`).
The smoke set leaves out `ShowcasePlayerTest` and `ExportedApkTest` (lead, 2026-12-14): they run on a phone through
`build.sh android device --tests ...`, and `-f tests=all` still runs them on the runner. On the runner they cannot
render. The emulator's legacy SwiftShader (GL ES 3.0, `GL_MAX_FRAGMENT_UNIFORM_VECTORS` 261) gives uniform blocks
registers in the same file as plain uniforms (`OutputASM::allocate`), and checks only the plain uniforms' register
index against 261. `shader_3d_default.glsl` has `LightBlock` (256 vectors) and `ShadowBlock` (88, REN-98), so plain
uniforms first used after them land past 261 and the link fails (run 49445546568). Moving more uniforms into blocks
does not help there. The ANGLE modes (`-gpu swangle_indirect` gives GL ES 3.1, and `guest`) lose the emulator during
the tests (runs 49448998107, 49449001487).

## The GL ES 3.2 backend (AND-2)

`render/rhi/gles/` implements the RHI over `GlesApi`, an interface of plain GL ES calls. It holds no LWJGL and no
`android.*`, so the same code runs on the phone (AND-3 binds `GlesApi` to `android.opengl.GLES32`). On the desktop,
the tests bind it to LWJGL `opengles` on a GLFW ES 3.2 context (`LwjglGlesApi`, `GlesTestContext`, test sources
only; dependency `lwjgl-opengles`, BSD-3-Clause, test scope).

- **Shaders.** `GlslToGles` rewrites the engine's GLSL 330 to `#version 320 es` and adds highp precision. Without
  `GL_EXT_depth_clamp`, a shader drawn with a clamping pipeline (the shadow casters) is relinked once with the clamp
  in it: see "Depth clamp without the extension" below.
- **Format fallbacks.** GL ES has no S3TC, so BC1/BC3 textures are stored decompressed as RGBA8 or SRGB8_ALPHA8. An
  RGB32F attachment becomes RGBA32F. Float textures sample NEAREST without `OES_texture_float_linear`. Readback
  reads RGBA and repacks it. GPU timers use `EXT_disjoint_timer_query` when it is present, and are off otherwise.
- **Cooked textures.** Exported packs carry each image cooked twice: `<image>.ktx2` (ASTC 4x4) and
  `<image>.etc2.ktx2` (ETC2). A texture created with `TextureDesc.blocks` takes each cooked level as it is, through
  `RhiTexture.uploadBlocks` and `glCompressedTexImage2D`, keeps it on the CPU for context loss, and builds no mips.
  `RhiCaps.blockFormats` lists what the device reads: ETC2 always (core since GL ES 3.0), ASTC 4x4 only when the
  driver lists it in `GL_COMPRESSED_TEXTURE_FORMATS` and accepts a probe upload of one block. The probe is needed:
  the Intel Arc desktop driver lists ASTC and refuses it with `GL_INVALID_ENUM`. The loader picks the file with
  `TextureCooker.cookedPathFor(path, BlockFormat.ASTC_4X4 in caps.blockFormats)`. Desktop backends list nothing and
  keep decoding to RGBA8.
- **Context loss.** `GlesDevice.onContextLost()` drops every GL name. `restore()` rebuilds every live object, in
  creation order, on the new context:
  - buffers, from a CPU copy;
  - textures, from their retained levels;
  - shaders, which are relinked with their uniforms replayed;
  - vertex arrays, render targets and timers.

  Render-target contents are not kept: the next frame redraws them. A target read before it is redrawn is logged to
  `skate.rhi.gles` and listed in `targetsReadWithLostContents`.

  The CPU copies cost about as much RAM as the GPU data they mirror. That is the usual price on Android, where the
  driver gives no way to read GPU memory back after a loss.
- **Tests.** `GlesShowcaseParityGpuTest` renders every QA-16 view on GL ES and compares it with GL 3.3. Every
  view must match exactly. The GL reference runs with block compression off (`allowBlockCompression = false`), because
  GL ES has no S3TC and keeps "Compressed" textures uncompressed. The same test class also checks that
  frames rendered after a context loss match frames rendered without one. Steps: `docs/testing/AND-2.md`.

### Depth clamp without the extension (AND-42)

The Pixel 8 Pro, the emulator and the Intel Arc desktop driver have no `EXT_depth_clamp`. The first fallback clamped
`gl_Position.z` per vertex. That bends the depth of every triangle that crosses the light's near or far plane: a
4 km floor was entirely in its own sun shadow. Now, for a shader that a clamping pipeline uses:

- the vertex stage passes clip z and w on and sets `gl_Position.z` to 0, so neither plane clips;
- the fragment stage writes `gl_FragDepth`: its own z / w, plus the pipeline's polygon offset (a written depth ignores
  the fixed-function one), clamped to 0..1.

`GlesDevice.createPipeline` asks for it (`GlesShader.clampInShader`), so other shaders do not change. A written depth
turns off early depth tests in the shadow pass; its cost on a phone is not measured. Tests:
`GlesLargeCasterShadowGpuTest`. In `GlesShowcaseParityGpuTest`, up to 6 pixels of a view are one colour level off
OpenGL on this path, and the test allows no more than one level. The exception is `main-scene`: since the Skate
template moved into a warehouse (SMP-67), 3 of its pixels differ, one of them by two levels, so that view alone may
differ by two levels, with a mean that five pixels off by two in every channel would exceed. The cause is the written
depth: with fixed-function depth, or without shadows, the same view matches OpenGL exactly (measured on Intel Arc,
2026-12-23). The likely mechanism is rounding that flips a shadow comparison at a shadow's edge.

## The GL ES 3.0 path (AND-10)

The backend runs on GL ES 3.0 and 3.1 as well. It chooses at context creation from the version and the extensions,
in `GlesFeatures`; `caps.backend` reads `OpenGL ES 3.0` on that path. The emulators on the build host are GL ES 3.0.

- **Shaders** are translated to `#version 300 es`. The engine's shaders use nothing from GLSL ES 3.10 or 3.20, except
  dynamic indexing into a sampler array (`texture(uTextures[id], uv)` in the 2D batch, 3D texture and picking
  shaders), which 3.00 forbids: the translator turns it into a helper that switches over constant indices. On both
  versions the `#version` line now comes first; the emulator's compiler rejects even a blank line before it.
- **Float render targets.** An RGBA16F attachment is RGBA16F with `EXT_color_buffer_float` or
  `EXT_color_buffer_half_float`, else R11F_G11F_B10F with `APPLE_color_buffer_packed_float` (no alpha), else RGBA8.
  Readback turns an RGBA8 stand-in back into floats. Without `EXT_color_buffer_float`, RGBA/FLOAT reads of an
  RGBA16F or R11F_G11F_B10F target are not guaranteed: readback asks the driver for its pair
  (`IMPLEMENTATION_COLOR_READ_FORMAT/TYPE`, once per context) and decodes half floats or packed 11/11/10 floats. If
  the query fails or names another pair, it reads RGBA/HALF_FLOAT, the pair `EXT_color_buffer_half_float` adds. The
  emulator refuses the query (`GL_INVALID_OPERATION`) and reads RGBA/HALF_FLOAT cleanly (AND-14). The engine's scene target is RGBA8 on every backend and
  tonemaps in its passes, so the RGBA8 tier needs no separate mobile tonemap. RGB32F is RGBA32F, else RGBA16F, else
  RGBA8 with a warning. The picking target is RGBA8 on every backend: `picking_id.glsl` writes the entity id's three
  bytes in R, G and B (REN-94), so picking is exact without a float colour buffer.
- **Depth clamp, timers, ASTC.** Unchanged rules: `EXT_depth_clamp` else the clamp in the shader,
  `EXT_disjoint_timer_query` else no GPU timings, ASTC only after the probe upload (GL ES 3.0 does not know
  `GL_DEBUG_OUTPUT` without `KHR_debug`, so the probe leaves it alone there). ETC2 is core.
- **The emulator** (measured 2026-12-13): GL ES 3.0 with `EXT_color_buffer_float` (RGBA16F targets), ASTC and ETC2,
  no depth clamp extension, no timer queries.
- **Tests.** On the desktop, `GlesDevice.create(api, withoutExtensions, forceEs30 = true)` takes the 3.0 path on the
  driver's 3.2 context. `GlesShowcaseParityGpuTest` renders `main-scene`, the overview and the lights, shadows and
  materials areas on the bare 3.0 path (no extension at all) and matches GL 3.3 as closely as the 3.2 path does (report
  in `build/and10/`); the other views use nothing that differs there (VK-27). On the emulator,
  `GlesBackendDeviceTest` runs the real `GlesDevice` on the device's driver through `AndroidGlesApi`: it compiles
  every engine shader, renders a scene with known texels, and renders it again after a real EGL context loss. The
  instrumented tests compile the RHI, GL ES backend and shader preprocessor from the engine's sources until the
  engine runtime is a module. Showing the showcase scene on the emulator needs the player app (AND-3). Steps:
  `docs/testing/AND-10.md`.

## The player app (AND-3)

`PlayerActivity` is a full-screen `SurfaceView` and the game's frame thread (`skate-frame`). The game, and its GL ES
context, live on that thread; the activity only reports to the host from the UI thread.

- **`AndroidPlatformHost`** (`android/.../host/`) implements the engine's `PlatformHost`. The frame thread calls
  `attach()` (a GL ES 3 context, current on a 1x1 pbuffer), builds the device and the game, then `run(app)`:
  - frames only while the activity is resumed and has a window; going to the background calls `HostApp.paused()`
    (the game opens its pause menu), coming back calls `resumed()`, and the next frame's time step is 0;
  - the context is kept across pauses and stops. When EGL reports `EGL_CONTEXT_LOST`, or `loseContext()` asks,
    `Graphics.contextLost()` runs, a new context is made current, then `Graphics.contextRestored()` rebuilds the
    GPU resources (`createGlesDevice()` wires these to `GlesDevice.onContextLost()` and `restore()`);
  - `surfaceDestroyed` waits (2 s at most) until the frame thread has released the window, as Android requires; a
    surface lost at swap is dropped until the next window;
  - the back button and gesture (`OnBackInvokedCallback`) reach `HostApp.backPressed()`: the game's pause menu;
  - `safeArea` (the display cutout and system bar insets, in pixels) and `dpiScale` (the display density) are written
    through to `display`, the engine's `Engine.uiDisplay`, which `EngineGame` hands over once its engine exists: a
    canvas with `useSafeArea` keeps its root clear of the cutout (GUI-38);
  - `requestClose()` (the pause menu's Quit) or the activity's destruction calls `HostApp.closing()` with the
    context current, then destroys it, forgets the graphics device and finishes the activity. A game that fails
    before its frame loop leaves its context to `release()`, which the activity's frame thread always calls last.
- **`PlayerFiles`**: the pack is the APK's `game.bin` asset, stored uncompressed (`noCompress "bin"`), read in place
  as a window of the APK file (`FileChannelPackSource`), with no copy. Saves go to `filesDir/saves/<game>`.
- **`PlayerGame`**: what the frame thread runs. The default, `EngineGame` (`android/.../game/`), is the exported game:
  the engine runtime (`:engine-runtime`) on the host's GL ES context, playing the pack's default scene as the desktop's
  `GameMain` does:
  - `PackedGame` reads the pack's index and project; `Engine.start(0, device)` (no GLFW window);
    `ProjectRuntime.openPacked` opens the default scene; saves go to `PlayerFiles.saves`, the player's
    `game.settings.json` to `filesDir`. `FirstScene` attaches those settings before the scene opens, so its
    scripts read the player's choices, and `installGameUi` attaches them again after the project's audio levels;
  - the platform runtime finds no provider and runs without Steam (`NoOpPlatformServices`);
  - each frame runs `GameLoop` (shared with the desktop) and blits the engine's frame buffer to the window. Back
    toggles the pause menu, going to the background opens it, Quit closes the activity;
  - engine log lines go to logcat under `SkateEngine`;
  - the project's graphics settings apply under the mobile quality tier (see *The mobile quality tier*), before
    `Engine.start`, so the scene loads with them.

  No pack in the APK stops the activity with `the APK carries no game pack` in logcat.

### What the app takes from the engine

The app depends on `:engine-runtime` (`android/build.gradle.kts`), minus the Kotlin compiler
(`kotlin-scripting-compiler-embeddable`, `kotlin-compiler-embeddable`, `kotlin-scripting-dependencies`): an exported
game runs its scripts precompiled. Also:

- **Bullet and Jolt**: their classes come from the engine's class jars (the Windows natives are separate jars, not
  pulled in), the Android natives from the AARs.
- **`GameLoop` and `GameView`** live in `:engine-desktop` but use no desktop API: the `engineSources` task copies
  their two sources into the app.
- **Engine shaders and skater configs**: the classpath copies `EngineDefaults.classpathResource` reads (`/shaders/`,
  `/configs/`) come with `:engine-runtime`'s jar, whose `processResources` copies them from `assets/` (TLG-91).
- **Images**: `AndroidImageDecoder` (`android/.../decode/`) is the app's `ImageDecoder`, through `BitmapFactory`,
  unpremultiplied, converted to the channel count asked for as STB does. A 4096x4096 texture is 64 MiB of Java heap
  (direct buffers live on the heap on Android), so it is decoded with one copy and the app sets `largeHeap`.
- **Kotlin scripts, as dex** (AND-4): the export precompiles each `.kts` into a jar in the pack
  (`skate/scripts/<key>.jar`, SCR-19). ART cannot load JVM classes, so `ScriptDexer`
  (`engine-desktop/.../engine/export/android/`) runs the SDK's `d8` (newest stable build-tools, `--min-api 36`,
  the newest platform's `android.jar`) on each jar and writes `skate/scripts/<key>.dex`. These are APK assets at the
  same paths, beside `game.bin`; the pack is unchanged, so one pack serves every platform. `EngineGame` registers
  `DexScriptLoader.host` with the scripting system before the scene opens: it reads the index from the pack and
  each dex from the APK (`PlayerFiles.readAsset`), then loads the class with `InMemoryDexClassLoader` (no file
  written), parented to the app's class loader. There is no compiler: a script missing from the index fails with
  an error naming it. The engine builds its compiler host only when a script needs compiling, so the app carries
  no compiler stand-ins.
- **Game module, as dex** (AND-23, TLG-93 §7): a project's `Code/` module is in the pack as
  `skate/code/module.jar` with `skate/code/module.json` (its entry point and key, AST-87). `ScriptDexer` dexes the
  jar with the same `d8` to `skate/code/module.dex`, an APK asset (`ApkAssembler` and `AabAssembler` add it with the
  scripts). `EngineGame` calls `PlayerModule.register` before the first scene: it reads `module.json` from the pack
  and the dex from the APK, loads it with `DexModuleLoader` (`InMemoryDexClassLoader`, parented to the app's
  loader) into a `ProjectModuleHost`, which runs the module's `register`, so scene components of its types load.
  `startPlay` runs `install` (systems, options, handlers) once the scene is open, and the game's end closes the
  host, which releases everything from the process-wide hook ledger, so the next launch registers again. A pack
  without `module.json` has no module; a module that fails to load is logged and the game runs without it (its
  components stay missing). There is no compiler on the phone, so no hot reload.
- **Lua scripts**: `LuaScriptHost` runs on ART unchanged. LuaJ's compiler produces Lua bytecode for its
  interpreter, never JVM classes; the showcase's `ShowcasePicker.lua` runs on the emulator (`ShowcaseScriptsTest`).
- **Packaging**: Netty's and LWJGL's jar metadata (`META-INF/INDEX.LIST`, ...) is dropped; Jolt's Metal and Vulkan
  shaders, which both its class jar and its AAR carry, are packed once.

Not on Android yet:
- TypeScript and JavaScript scripts (GraalJS): the Android export refuses them (`androidUnsupportedScripts`),
  entity scripts and project scripts in `Code/` alike;
- on-screen touch controls for gameplay: touch drives the UI only (TLG-12 Q5).

The JVM tests (`android test`) run the host's loop over a fake EGL, plus the image decoder's pixel conversion. The
emulator tests:
- `PlayerActivityTest` runs the activity with a test game: frames, pause, stop (the window goes away), a context
  loss, back and closing, with the rendered texels checked each time;
- `PlayerFilesTest` reads the pack from the test APK;
- `ShowcaseScriptsTest` checks that every Kotlin script in the showcase's pack has a precompiled class and a dex
  file, then runs the default scene's scripts for three frames: the Kotlin ones from dex, the Lua ones through LuaJ,
  with no script error. It takes the scripts from the pack and the scene, so a new script needs no change here;
- `ShowcaseModuleTest` registers the showcase pack's game module from its dex on ART and decodes one of its
  components. While the sample has no `Code/` of its own, the `showcasePack` task adds the probe module
  `android/showcase-module/AndroidProbe.kt` (a component and a system) before packing;
- `ShowcasePlayerTest` plays the FeatureShowcase pack through `EngineGame`. The `showcasePack` task builds it before
  the test APK, with the CLI (`skate sample feature-showcase`, then `skate pack`; about 60 MB) on the build host. It
  checks that the scene loads and renders (thousands of colours in the window) and that the player loaded the
  scene's Kotlin scripts from dex and runs the probe module's system, then that the same scene keeps
  rendering after a pause, a stop and a context loss. On the emulator (GL ES 3.0, 2026-12-14): scene
  `FeatureShowcase`, 259 objects, 2400x1080, about 9,000 colours at start. After the pause the pause menu covers
  the scene, so it shows about 2,700.

## Audio output (AND-6)

The player's `AudioDevice` is `AndroidAudioDevice` (`android/.../audio/`), registered in
`META-INF/services/com.pafoid.skate.engine.audio.AudioDevice`, so `AudioDevices.default` picks it as the desktop picks
`LwjglAudioDevice`. Every engine call reaches the same OpenAL as on the desktop: OpenAL Soft, with EFX, so 3D sources,
the reverb zones and the low-pass filters behave the same.

- **Native build.** `android/src/main/cpp/CMakeLists.txt`, through AGP's `externalNativeBuild` (NDK 30.0.16248370,
  CMake 4.1.2, both ABIs). At configure time it downloads OpenAL Soft 1.25.2 and Oboe 1.11.2 and checks their SHA-256
  (network needed on the first build of a clean tree; `-DFETCHCONTENT_SOURCE_DIR_OPENALSOFT=<dir>` or
  `-DFETCHCONTENT_SOURCE_DIR_OBOE=<dir>` builds from a local copy). AGP's work tree is `android/build/cxx/`, not `android/.cxx/`: the downloads hold
  Kotlin samples, which the source guards (`CommentRulesGuardTest`) would scan.
- **AAudio.** OpenAL Soft has no AAudio backend of its own: its Oboe backend is the AAudio one. Oboe is linked into
  `libopenal.so` statically. The OpenSL ES backend is off (minSdk 36 always has AAudio). The device's log shows
  `[ALSOFT] (II) Initialized backend "oboe"` and `AAudioStreamBuilder_openStream() returns 0 = AAUDIO_OK`.
- **Libraries.** `libopenal.so` (OpenAL Soft, LGPL, kept its own shared library so a game ships it replaceable; about
  6 MB per ABI in a debug build, its HRTF data embedded) and `libskate_openal.so`, the JNI binding in C
  (`skate_openal_jni.c`). The C++ STL is static: no `libc++_shared.so`. Notices: `THIRD_PARTY_NOTICES.md`.
- **Binding.** `OpenAlNatives` lists the JNI calls; `OpenAlJni` implements them. EFX and extension enums stay in C,
  from OpenAL Soft's headers, so no enum value is copied by hand; Kotlin passes only the core values in `Al`.
  `OpenAlDevice` maps `AudioDevice` onto them (buffer data from direct, heap or read-only buffers, buffer info, loop
  points). When `libskate_openal.so` does not load, `AndroidAudioDevice` is `SilentAudioDevice`: the game runs silent.
- **Tests.** JVM: `AndroidAudioDeviceTest` (the mapping on a mock, and the silent fallback through `ServiceLoader`).
  Device: `OpenAlDeviceTest` opens the device through `AudioEngine`, plays a mono 440 Hz source at (3, 0, -2) with the
  `HALL` reverb and a send and low-pass on it, and checks it is playing, that its sample offset moves, and that OpenAL
  reports no error; and that `AL_SOFT_loop_points` is accepted. It passes on the emulator, which runs with `-no-audio`
  (AAudio still opens a stream and consumes it).

## Audio decoding (AND-9)

`AndroidAudioDecoder` (`android/.../audio/`) is the app's `AudioDecoder`, registered in
`android/src/main/resources/META-INF/services` (AST-73 Q1, lead decision 2026-12-08: the platform's codec, no Java
Vorbis port, no new dependency).

- **Ogg Vorbis and MP3**: `MediaExtractor` + `MediaCodec` (`c2.android.vorbis.decoder` on the emulator), 16-bit
  interleaved PCM. `decode` reads the whole file; `openStream` returns a `PcmStreamDecoder` that decodes one codec
  buffer at a time, `rewind` seeks to 0 and flushes the codec, `mono` averages the channels as `MonoDownmix` does on
  the desktop. The extractor passes the last page's granule position to the codec, so the length matches stb_vorbis.
- **WAV**: the engine's `WavDecoder`, shared with the desktop: 8, 16, 24 and 32-bit integer PCM and 32-bit float (also
  `WAVE_FORMAT_EXTENSIBLE`) of 1 or 2 channels, played as 16 bits. Live WAV sounds are loaded whole; replays stream them.
- Cost, measured on the loaded x86_64 emulator (2026-12-13): creating the codec takes 0.2 to 1.8 s, and each packet
  costs a few codec calls into the media process (the fixture's 174 short-block packets: about 3.5 s). Real Vorbis
  files use long blocks, about 43 packets per second at 44.1 kHz. Sounds decode at load time, never per frame.
- Decoding takes a file path, as on the desktop. Where the pack's sounds land on the device (a path, or a file
  descriptor into the APK) comes with the engine runtime on Android.
- `AudioDecoder` names `PcmStreamDecoder`, which is declared in `StreamingPlayer.kt` next to LWJGL code: the build's
  `pcmStreamDecoderSource` task copies only the interface, and fails if it cannot find it.

The test fixture `android/src/androidTest/assets/audio/noise-22050-stereo.ogg` comes from
`android/tools/make_vorbis_fixture.py` (no encoder library: the smallest valid Vorbis setup, LFSR noise, 2 channels,
22050 Hz, 22050 frames, the last page trimming 94 frames). stb_vorbis on the desktop (LWJGL 3.3.6) decodes it to
2 channels, 22050 Hz, 22050 frames, peak 3048 (checked 2026-12-13). `AndroidAudioDecoderTest` checks the rate, channels
and exact length against those, and the peak within 10% (the platform decoder is fixed-point); the stream against `decode`, after `rewind` and in mono. The JVM tests
cover the PCM queue and the downmix. The cooked KTX2 ASTC 4x4 upload is checked against `Astc.decode`
by `CookedTextureUploadTest` (AND-12).

## The APK export (AND-7)

`ApkAssembler` (`engine-desktop/.../engine/export/android/`) makes a game's APK from the player's APK (the template)
and the game's `game.bin`, with no `aapt2` and no Gradle:

1. **Checks.** The app (`AndroidApp`: package id, name, version code and name, icon) must be valid: a package id of
   two or more parts, a version code from 1 to 2,100,000,000. A pack holding TypeScript or JavaScript stops the export
   with `androidUnsupportedMessage`. `AndroidApp.of(project)` takes the project's name and version (1.2.3 is code
   10203) and `com.skate.<name>` as the package id until Project Settings has one.
2. **Copy.** Every template entry is copied, stored or deflated as it was (`resources.arsc`, the dex and the `.so`
   files must stay stored), except its old signature (`META-INF/MANIFEST.MF`, `*.SF`, `*.RSA`, ...), its
   `assets/game.bin` and its `assets/skate/scripts/`.
3. **Manifest.** `BinaryManifest` edits the compiled `AndroidManifest.xml`: it appends the new strings to the string
   pool and points `package`, `android:versionCode`, `android:versionName` and the application's `android:label` at
   them. Provider authorities and permission names under the old package id are renamed with it, so two exported
   games never clash; activity class names stay.
4. **Icon.** The template's `mipmap/ic_launcher` PNGs (a placeholder skateboard on dark blue) are replaced by the
   game's icon, scaled to each one's size. There is no adaptive icon, so these are the icons launchers show. The
   release template (`:android:playerTemplate`) has its resource paths shortened by AGP (`res/9w.png`, ...), so
   `ResourceTable` reads `resources.arsc` for the files `mipmap/ic_launcher` points to; a template without a table
   entry falls back to `res/mipmap-<density>/ic_launcher.png`. `ApkAssembler.hasLauncherIcons(template)` tells a
   front end whether an icon will be applied. Shortening stays on (`android.enableResourceOptimizations` is
   deprecated and goes away in AGP 9; the table works either way).
5. **Game.** `assets/game.bin` is added stored (the player reads it in place), and `ScriptDexer.dexPack` adds each
   Kotlin script's dex at `assets/skate/scripts/<key>.dex` and the game module's at `assets/skate/code/module.dex`.
6. **Align and sign.** The SDK's `zipalign -P 16 -f 4` (16 KiB pages for the native libraries), then `apksigner`
   with v2 and v3 signatures (no v1 at minSdk 36, no v4 `.idsig`). `ApkSigning.debug()` is the SDK's debug keystore
   (`$ANDROID_USER_HOME` or `~/.android/debug.keystore`). A project keystore's passwords reach `apksigner` through
   its environment, never its command line. Both tools come from the newest stable build-tools
   (`ApkTools.fromSdk`).

`ApkAssemblerKt.main` runs it from a command line (debug keystore). The `showcaseApk` task does that on the debug
APK and the showcase pack (about 115 MB). `ExportedApkTest` streams the result to `pm install`, checks its version in
`dumpsys package`, launches it (a cold emulator's `am start -W` may answer `Status: timeout`; the test accepts it
and waits up to 120 s for the process) and waits for the player's `Playing 'FeatureShowcase'` log line. Then it checks the
game is still running 10 s later, with no crash and no precompiled-script error. A real export should use an
unsigned release build of the player as its template; shipping that template with the editor and the CLI belongs to
the export's front ends.

## The mobile quality tier (AND-17)

`MobileGraphics.apply` (`android/.../game/MobileGraphics.kt`) maps the project's settings through REN-83's
`MobileQualityTier` before `Engine.start`. Each tier field caps the project's value, so a project set lower keeps
its own:

| Setting | From the project | Mobile cap (`MobileGraphics.TIER` = `MobileQualityTier.DEFAULT`) |
|---|---|---|
| Shadows | `shadowQuality` | `LOW`: one 1024 cascade, no PCF; `MobileQualityTier.MOBILE_SHADOWS` (REN-109): sun shadows only, out to 30 m, no spot or point light shadows |
| Post-processing | `graphicsQuality` | `MEDIUM`: bloom and FXAA, no SSAO |
| MSAA | `msaaSamples` (0..8), else the quality's default | 0 |
| LOD pixel error | `lodErrorScale`, else the quality's default | at least 2 |
| LOD bias | `lodBias` (-2..4) | kept |
| Terrain rings, debris budget | `graphicsQuality` | `LOW` |
| Textures | `textureQuality` | `MEDIUM`: 4x anisotropy |
| Cloth | `graphicsQuality` | kept |

The log shows the result: `Mobile quality tier: Resolved(shadow=LOW, postProcess=MEDIUM, msaaSamples=0, ...)`.

On top of the tier, the player sets (`MobileGraphics`, `MobileTiming`, `PlayerActivity`):

- **Local shadow budget.** `ShadowSettings.localUpdatesPerFrame = 2`: a local shadow layer whose light did not move but
  whose casters did waits its turn, so a point light's six faces refresh over three frames. A light that moved or
  changed layers redraws at once. The desktop keeps the unlimited default. Since REN-109 the tier draws no local
  shadow layers, so this only applies to a tier that allows them again.
- **No debug drawing.** `DebugDrawSettings.enabled = false`: navigation, AI and IK debug lines are neither built nor
  drawn, even when a scene turns them on (the Showcase's [AI] area cost about 2% of the frame on the Pixel 8 Pro). The
  desktop keeps them.
- **Fixed-step catch-up.** At most 2 physics steps a frame (the desktop allows 5). A slow frame slows game time instead
  of owing more steps, which made the next frame slower still (17 fps instead of 27 on the Pixel 8 Pro).
- **ADPF.** A `PerformanceHintManager` session for the frame thread, target 33.3 ms, told each frame's work time
  (`AdpfFrameHint`), so the system sets CPU clocks and cores for the game.
- **Screen on.** `FLAG_KEEP_SCREEN_ON` while the player is in front: a gamepad game never touches the screen. Debug
  builds also show over the lock screen and turn the screen on (`src/debug/AndroidManifest.xml`), for the device lane
  on a phone on wireless adb, which is not charging and sleeps behind its lock.
- **Textures from heap.** Android's `GLES30` reads heap buffers (`GlesApi.readsHeapBuffers`), so textures upload and
  restore after a context loss from their own copy, without a native staging block (64 MB for the Showcase, which ran
  out of memory).

Streamed music decodes on its own thread (`ReadAheadPcmStream`, 2 s ahead): `MediaCodec` answers each buffer
through binder calls to the media service, and on the frame thread these took about a third of the frame.

### Frame rate record

`ShowcasePlayerTest` (device lane), once the FeatureShowcase has rendered and loaded its scripts, waits 10 s and then
records 15 s through `FrameRateProbe`: average fps, frame p50/p95, per-pass CPU times (GPU timers when the driver has
them), then samples the frame thread for 10 s (after the record: stack sampling suspends the thread and costs frames),
as `Showcase fps`, `Showcase device` (thermal status, charging, debuggable, hint session), `Showcase update` and
`Showcase profile` lines (inclusive, self, self by engine caller with its line, and by system: the first engine class `SystemManager` calls) in the job's logcat. It asserts 30 fps on GL ES 3.2 hardware only; on the emulator it records.

The fps check counts only a comparable run (AND-27, `FpsPreconditions`). Before it launches the player the test waits
up to 3 min for thermal status 0 (a throttled Pixel 8 Pro halves the showcase's fps). During the 15 s record it
samples the thermal status, battery saver and charging every second, and the resumed activity (`dumpsys activity
activities`) at both ends. A run that reached thermal status 1 or more, ran with battery saver on, charged (AND-30: a
USB-charging Pixel 8 Pro measured 22.4 fps where an unplugged one held 34) or had another app in front logs
`Showcase fps not valid: <reasons>` and skips the 30 fps assertion. The rest of the test (pause, stop, context loss)
still runs. A comparable run logs `Showcase fps valid`. Charging does not stop by itself, so the wait before the
launch ends at once on it, as on battery saver. Measure a phone on wireless adb (`--serial <ip>:<port>`), where it
does not charge; the emulator always reports AC charging, so its fps is never valid (it is not 3.2 hardware anyway).

### Flat cloud layer cost (AND-40)

`CloudCostDeviceTest` measures the flat cloud layer (REN-125) in the showcase, from three cameras: the scene's own
(looks down, no cloud visible), level (`HORIZON`, about half sky) and 40 degrees up (`SKY`, all sky). It skips when
somebody uses the phone (`DeviceState.inUseBy`: another app in front, picture-in-picture, audio playing). Each round
starts after a 30 s pause and runs eight 2.5 s blocks, clouds off, on, on, off, twice; `AbBlocks` takes the median
difference of the neighbouring blocks and drops a pair with a block that was throttled, charging or behind another
app. Then the pass alone is drawn 8 and 40 times between `glFinish` calls. Every `[cloud-cost]` line has the thermal
status, headroom, charging, battery saver and screen state; `[cloud-shot]` lines hold screenshots with clouds on and
off.

Pixel 8 Pro, 2244x1008, GL ES 3.2, debuggable build, 2026-12-22, job `20261222-120346-android-e301` (wireless adb, not
charging, battery saver off, player in front, thermal 0, headroom 0.62 at the start to 0.82):

| View | Cloud pass GPU | All passes GPU, off to on | Cloud pass CPU | One draw, default / full coverage | Valid pairs |
|---|---|---|---|---|---|
| Scene (no cloud visible) | 0.33 to 0.35 ms | +0.2, +0.5 ms on 22.5 | 0.16 ms | 0.38 to 0.39 / 0.35 to 0.39 ms | 7 of 8 |
| Horizon, half sky | **0.52 ms** | +0.4, +0.6 ms on 16.7 | 0.16 ms | 0.54 to 0.65 / 0.74 to 0.80 ms | 8 of 8 |
| All sky | **1.16 to 1.22 ms** | +0.4, +0.6 ms on 12 | 0.16 ms | 0.59 to 0.64 / 1.02 to 1.10 ms | 8 of 8 |

The two values of a cell are the two rounds. The frame-time difference is within the noise (medians -1.2 to +1.6 ms, on
frames of 17 to 41 ms that drift as the showcase plays), so the fps cost could not be told from zero.
The last scene round reached thermal status 1; its last pair is dropped and its single draws ran throttled.
The timer of the pass and the sum of all passes disagree for the all-sky view; the pass alone between `glFinish`
calls lies between them. Read it as about 0.5 ms for a normal view and up to 1.2 ms for a screen full of sky.

```
tools/herdr/build.sh android device --serial <serial> --tests com.pafoid.skate.android.CloudCostDeviceTest
```

### World text cost (AND-42)

`WorldTextCostDeviceTest` measures `WorldTextPass` in the showcase with 30 labels of 15 characters (0.5 m, one font, 12 m
from the camera, one draw). It shares `PassCostBench` with the cloud test (blocks off, on, on, off; pauses; device
state), and also skips when the phone charges. Lines: `[text-cost]`, screenshots `[text-shot]`.
These two, `ShadowCostDeviceTest` (docs/testing/AND-43.md) and `MeshTrailCostDeviceTest` (docs/testing/AND-46.md) skip a
phone that is asleep or locked: they do not wake it.

Pixel 8 Pro, 2244x1008, GL ES 3.2, debuggable build, 2026-12-23, job `20261223-124659-android-2fa3` (wireless adb, not
charging, battery saver off, thermal 0, headroom 0.53 to 0.74), 16 of 16 pairs valid:

| Round | Pass GPU (budget 0.3 ms) | Pass CPU (budget 0.2 ms) | One draw between `glFinish` | Frame, off to on |
|---|---|---|---|---|
| 0 (game still warming up) | 0.29 ms | 0.42 ms | 0.28 ms | not usable: frames went from 43 to 21 ms |
| 1 | 0.27 ms | 0.32 ms | 0.33 ms | +0.65 ms on 20.1 |
| 2 | 0.26 ms | 0.29 ms | 0.33 ms | +0.47 ms on 19.0 |
| 3 | 0.28 ms | 0.30 ms | 0.30 ms | +0.57 ms on 20.8 |

**The GPU cost is within its budget, the CPU cost is over it by about 0.1 ms (0.29 to 0.32 ms once warm).** The build
is debuggable, which slows Kotlin code on ART. **Without the debuggable flag it is 0.15 to 0.16 ms once warm, within the
budget** (AND-43, 2026-12-30). The same session measured the per-pixel shadow depth and the clouds again
(docs/testing/AND-43.md), and trails on meshes (docs/testing/AND-46.md).

### Device scenario runs (AND-30)

`DeviceScenarioTest` plays a scenario file (docs/scenarios.md) on the device: the test APK's FeatureShowcase pack in
real time for the scenario's `seconds`, its input timeline (`t` in seconds, inline or a `.jsonl` next to the file)
on the input system from the first frame, then the windowed expectations `fpsLow1`, `noErrors` and `pass` against the
engine's log. Headless keys (`frames`, `dt`, `track`, `expect.positions`, `expect.images`) are listed as skipped, so a
project's own windowed scenarios run unchanged; a `frames` scenario is refused. The phone's state is sampled as for the
showcase record. The report is logcat lines tagged `[device-scenario]`:

```
[device-scenario] Showcase on the device (scenarios/showcase.scenario.json): PASS
[device-scenario] device: charging yes, thermal status max 0, battery saver off, in front com.pafoid.skate.player, GL ES 3.0, 17 samples
[device-scenario] fps: 0.2 avg, 0.1 low1 over 13.5 s (3 frames); fps not valid: charging (unplug it: wireless adb); GL ES 3.0 (not 3.2 hardware)
[device-scenario] check fpsLow1 >= 15.0: skipped (fps not valid)
[device-scenario] check noErrors: pass
```

A busy phone (charging, throttled, battery saver, another app in front) or a device without GL ES 3.2 has "fps not
valid" and its `fpsLow1` check is skipped, not passed or failed; any other failed check fails the test. The fps counts
from the first frame, so the first frames' shader and terrain warm-up are in the 1% low. A `scene` other than the
pack's default scene fails (the player opens the default scene).

```
tools/herdr/build.sh android device --tests com.pafoid.skate.android.DeviceScenarioTest   # the bundled scenario
```

Instrumentation arguments: `scenario`, a path on the device (default: the test APK's
`scenarios/showcase.scenario.json`), and `pack`, a pack among the test APK's assets (default `showcase.bin`). Passing
a file from the host (`build.sh android device --scenario <file>`: push it, set the argument, lift the
`[device-scenario]` lines into the job result) is the builder's part (TLG).

Emulator `Medium_Phone_API_37.0` (GL ES 3.0 translator, Intel Arc host), 2400x1080, 2026-12-14:

| Run | fps | frame p50 | Main costs (share of the frame thread) |
|---|---|---|---|
| Tier on, music decoded on the frame thread | 2.8 (0.6 to 2.8 with the host busy) | 333 ms | music decode 29%, local shadows 19% (skinning UBO uploads 17%) |
| Tier on, read-ahead music | 3.3 | 289 ms | local shadows 30% (skinning UBO `glBufferSubData` 21%), physics 14%, geometry 11% |
| Same, shadow pass switched off (measurement only) | 5.8 | 162 ms | systems ~100 ms (physics up to 5 fixed steps a frame, animation, prediction), geometry 43 ms |

The frame thread is busy the whole frame and the swap takes 1%, so the emulator is CPU- and GL-call-bound: the
translator sends every GL call to the host. Tier fields cannot reach 30 fps there. What is left is in the renderer
and the systems (see the AND-17 report): one skinning palette upload per skeleton per frame instead of per local
shadow face, and fewer GL calls per draw.

Pixel 8 Pro (`build.sh android device --serial <wireless serial>`, wireless adb, not charging, debuggable build),
2244x1008, GL ES 3.2 (Mali), 2026-12-14 (AND-20). Runs on the same build moved between 15 and 28 fps until the
local shadow budget, so compare runs by their `Showcase device` line and repeat a run before trusting it:

| Change | fps | frame p50 / p95 | What it removed |
|---|---|---|---|
| Baseline (tier on, REN-96) | 17.3 | 59.5 / 68.7 ms | |
| Terrain chunk bounds cached per upload, caster signatures hashed once per collect | 27.6 (17 to 24 on later runs) | 40.4 / 53.3 ms | a scan of every terrain height per shadow layer (11% of the frame thread), per-layer caster hashing |
| Allocation-free `getComponent` / `getAllComponents`, 2 fixed steps, ADPF | 20.8 to 33.6 | bimodal | per-frame lists; physics spiral |
| Local shadow budget (2 faces a frame) | 24.2 | 40.0 / 51.2 ms | ShadowPass 14 to 19 ms CPU and GPU down to 8.5 |
| Animation channels grouped once, bones bound per skeleton, bulk palette copy | **33.9, 32.8** | 28.0 / 37.5, 28.8 / 37.9 ms | O(bones²) name searches per skeleton per frame |
| AND-27 valid runs (thermal 0, power save off, app in front), before REN-109 | 30.4, 28.6 | | none: first runs gated by `FpsPreconditions` |
| REN-109 baseline, same session (USB charging, thermal 1 by the record) | 22.4 | 42.1 ms / – | ShadowPass 7.7 ms CPU / 8.7 GPU |
| REN-109: `MOBILE_SHADOWS`, sun shadows only out to 30 m (not charging, thermal 0) | **34.3** | 28.5 / 35.6 ms | local light shadow faces: ShadowPass 2.5 ms CPU / 1.5 GPU; update 28.3 ms |
| AND-29 confirmation, master 447c83950 + AND-26 (valid run: thermal 0, headroom 0.79, power save off, not charging, 53%) | 27.0 (FAILED the 30 fps check) | 33.9 / 45.3 ms | none; update 36.1 ms, ShadowPass 2.7 ms CPU / 26.1 GPU (a stale timer sample, see REN-112 below), GeometryPass 7.2 / 8.8, WaterPass 0.9 / 7.5; physics 16% and animation 8% of the frame thread |
| REN-112, master + REN-110/111/113/114, same session, valid throughout (thermal 0, headroom 0.77 to 0.79, power save off, not charging, player in front) | 36.2, 32.9, 34.2 down to 25.4 in 4 s rounds; 31.6 over 15 s | | none; update 26.9 to 38.3 ms, all CPU (passes 11 to 17 ms, systems 15 to 22 ms); GPU passes 21 to 29 ms in all, ShadowPass 2.2 to 3.0 ms CPU / 0.8 to 3.2 GPU |

After AND-20, left at 32.8 fps (frame thread ~29 ms): systems about half (animation, physics, scripts), then shadows (5.8 ms CPU,
8.2 GPU), water (7.4 GPU) and geometry. The test measures the debuggable build; a release export is not debuggable.

Rows from AND-27 on are on wireless adb (`--serial <wireless serial>`), 2026-12-16.
The AND-29 run (job `20261216-180327-android-7c9d`) passed every precondition and still measured 27.0 fps, 7 fps
under REN-109's 34.3 on the same code path, with the phone shared by four agents that round (it had run other device
jobs just before, and thermal headroom was already 0.79). Its ShadowPass GPU time (26.1 ms against 1.5) does not match
its 2.7 ms CPU time: Mali's timer queries may count time spent waiting on earlier work. One valid run is not enough
to call this a regression; repeat it with the phone idle first.

REN-112 (job `20261216-215858-render-f40d`, 2026-12-16) explains both numbers. The 26.1 ms was not a shadow cost:
`GL_GPU_DISJOINT_EXT` is one flag per context and each read clears it, and every pass timer read it. On Mali it is
raised nearly every frame, so the first timer to read it (the iteration order differs per run; ShadowPass in AND-29)
dropped every result and kept one early sample (most likely a loading frame) for the whole run. The other timers read the
flag already cleared and kept working. Honouring the flag on every timer froze them all: identical GPU values for
40 s, through rounds with 1400 and 511 draws and through a `glFinish` round. The timers now keep their samples across
the flag (a mean can absorb a bad frame, not a frozen timer). With live timers, ShadowPass costs 0.8 to 3.2 ms GPU and
all passes together 21 to 29 ms, under the frame time: the GPU is not the limit.

The 34.3 vs 27.0 fps gap is the CPU, not a code change. In one valid session the same master build moved between
25.4 and 36.2 fps from one 4 s round to the next, and the update time moved with it (26.9 to 38.3 ms, passes and
systems together), while the CPU clocks sampled at each round jumped (big cores 0.4 to 2.4 GHz, the prime core 0.5 to
2.6 GHz). AND-29's 36.1 ms update and REN-109's 28.3 ms both sit inside that spread. A single 15 s record cannot tell
a 20% change from this scheduling noise: compare builds in alternating rounds in one session.

### Falling Blocks on the device (AND-38)

`FallingBlocksDeviceTest` (device lane) plays the Falling Blocks sample (SMP-40) in the test APK by touch, as a player would. The
build packs it beside the showcase (`fallingBlocksPack`: `skate sample falling-blocks`, `skate pack`, scripts dexed) under the test
APK's `falling-blocks/` assets. The test clears the `falling-blocks` save slot, launches the player, waits for the menu and the end of
the splash, then taps by real touch events (`UiAutomation.injectInputEvent`) at the centre of each button's laid-out
rect: TOUCH CONTROLS (it must read ON), PLAY, then records 15 s of the game with `FrameRateProbe`, taps PAUSE twice,
LEFT, RIGHT, ROTATE, DOWN and DROP (the score must rise) and DROP until the game is over. It taps MAIN MENU (the menu's
best must be the game's score), closes the activity and launches it again (a new engine reading the save from disk):
the best score and the touch setting must survive, with no engine error. Each step logs a `[falling-blocks-device]` line;
screenshots go to logcat as `[falling-blocks-shot] <name> <i>/<n> <base64 JPEG>` lines (the lane keeps one screenshot only).

`FpsPreconditions` also counts another app in picture-in-picture (`mode=pinned` in `dumpsys activity activities`) as
"fps not valid": a video in a PiP window over the game was still "app in front" before AND-38.

### Closing the player (AND-19)

Android keeps the process after `PlayerActivity` finishes, so the next launch runs in the same heap (576 MB on the
emulator) and must find nothing of the last game. Before AND-19 the first `Engine` stayed reachable (244 MB retained
after GC, 2026-12-14) and a second showcase load ran out of heap. `EngineGame` now ends the game once, from the frame
loop's close or, for a game that failed to start, from `play`'s `finally`:

- the platform services shut down, `ProjectRuntime.reset()` puts back the project statics (pack readers for collision
  meshes, terrain, fractures and CPU meshes, with their caches; physics and net settings; save slots; `ProjectSurfaces`,
  whose source kept the pack's `AssetsResolver` as its reload key, AND-32 and AST-91);
- `Engine.destroy()`, which also clears the statics that captured the engine: `CharacterConfigs.reader`,
  `MainThread.violationHandler`, the attached `DebrisSystem` and the foliage `ImpostorBaker` (each only while it is
  still this engine's), and `SceneSun`'s cached scene;
- the activity's input state forgets the engine's pad callback (`AndroidInputBackend.detach`); `PackCaches.clear()`
  empties the foliage, foliage collider and skeleton config caches;
- `GlesDevice.close()` drops its live resources with their retained texture levels and buffer copies; the host then
  destroys the EGL context and forgets the device.

`PlayerReleaseTest` (device lane) plays the showcase, closes the activity, checks that the EGL context is destroyed and
that the engine, its scene, assets, renderer, systems, audio and device are all collected, then relaunches it and
waits for frames. Emulator, 2026-12-14: collected within 1 s of the close; the relaunch plays.

AND-32 (2026-12-17): in the full device run `ShowcaseSplashTest` ran out of heap (a 64 MB terrain layer upload in
`GlesTexture.upload`) because `ShowcasePlayerTest`'s showcase was still reachable, 254 MB after GC:
`ProjectSurfaces.source` -> the pack's `AssetsResolver` -> its `LoggerService` -> the `consoleSink` lambda, which
captured the `EngineGame` (it called a member extension) -> `onFrame` -> the test's record -> the engine. The sink is
now a companion function and `ProjectRuntime.reset()` clears the source (AND-32 cleared it in `PackCaches`; AST-91
moved it to the reset, AND-34). `PlayerReleaseTest` missed it: its test holds only weak
references. `ShowcasePlayerTest` now checks after its close that its engine is collected (`HeapWatch`), after letting
go of its own record and of the frame thread (ART keeps a finished thread's runnable, which reaches the engine through
the host's game loop). The leak path came from a throwaway test that walked the static fields of every app and test
class by reflection to the leaked object (the device lane cannot pull a heap dump).

## Replay video export (AND-39)

A replay exported on Android is an MP4 (H.264 and AAC) in `Movies/<Game>/`, which Photos and Files show. It goes
through the same `ReplayAudioExporter`, `ReplayExporter` and `VideoStore` as on the desktop; Android supplies:

- **Sound** (`OpenAlNatives`, `skate_openal_jni.c`): `ALC_SOFT_loopback`, so the game's mixer renders into memory
  (48 kHz stereo float) while the live output is muted.
- **Encoder** (`android/.../video/MediaCodecEncoder`): `VideoEncoders.create()` asks the registered
  `VideoEncoderProvider`s first and falls back to MJPEG AVI. Each RGBA frame is uploaded to a texture and drawn into
  MediaCodec's input surface by the encoder thread's own GL ES context, stamped with `k / fps`; the driver converts it
  to YUV (BT.709, limited range). The size drops to 3/4, 2/3, 1/2, 1/3 or 1/4 of the preset when the codec does not
  support it, and the bit rate is clamped to the codec's range. `TrackGate` holds samples until both tracks have their
  format, as `MediaMuxer` needs. The frames still go through `readPixelsAsync`: sharing the export target with the
  encoder without a readback (REN-130 section 3.4) needs a change in `ReplayExporter`.
- **Sound start.** The AAC encoder puts 2048 samples (43 ms) of its own before the sound, and `MediaMuxer` does not
  record it. `SoundClock` drops those packets, so the sound is not late.
- **Release order.** The codec's callback thread is stopped and joined before the codec is released. Releasing first
  unmaps the buffer `MediaMuxer` is copying and crashes the process (seen on the Pixel 8 Pro when cancelling).
- **Files** (`AndroidVideoStore`, `MediaStoreGallery`): the video is a MediaStore entry with `IS_PENDING` while it is
  written, hidden from other apps; publishing clears it. No permission is needed. The WAV is in the app's cache folder.
  MediaStore picks another name when one is taken. A cancelled or failed export deletes both.
- **From the pause menu.** `EngineGame` sets `Engine.replayVideo.store`, which turns on *Export video* in the Replay
  screen (GUI-59) and deletes what a crashed export left: pending entries of this app in `Movies/<Game>/` and old WAVs,
  never those of a running export. The screen has no *Show in folder* button on Android.

`VideoExportDeviceTest` and `ReplayExportDeviceTest` skip when the device is in use or a phone is charging (as
`OpenAlDeviceTest` does), delete their videos from the device, and leave a copy on the PC (docs/testing/AND-39.md).

## Google Play: the App Bundle (AND-8)

Design and the questions that need the human's account: [docs/design/AND-8.md](design/AND-8.md).

Google Play takes an Android App Bundle (`.aab`), signed with the developer's upload key. `AabAssembler`
(`engine-desktop/.../engine/export/android/`) makes one, as `ApkAssembler` makes an APK:

- **Template.** `build/libs/skate-player.aab`, the player's unsigned release bundle. `build.sh android template`
  (`:android:playerTemplate`) builds it next to `skate-player.apk` (`:android:playerBundleTemplate`).
- **Manifest and icon.** A bundle's manifest and resource table are aapt2's protocol buffers
  (`base/manifest/AndroidManifest.xml`, `base/resources.pb`), so `ProtoManifest` and `ProtoResources` edit them (the
  same edits as `BinaryManifest` and `ResourceTable`), through `ProtoMessage`, a small wire-format reader and writer.
  No protobuf library, no aapt2.
- **Game.** `base/assets/game.bin` (stored), the scripts' dex at `base/assets/skate/scripts/<key>.dex` and the game
  module's at `base/assets/skate/code/module.dex`.
  `BundleConfig.pb` must keep `assets/game.bin` uncompressed in the APKs Play makes, or the player cannot read the
  pack in place: AGP's config already does (`noCompress "bin"`), and `BundleConfigs.keepUncompressed` adds the path
  if a template lacks it.
- **Refused.** A debuggable template (Play rejects it), an APK given as the template, TypeScript or JavaScript
  scripts, an invalid app identity.
- **Signing.** `BundleSigner` runs the JDK's `jarsigner` (a JAR signature, which is what Play reads on a bundle),
  found in the running JDK, else `$JAVA_HOME`. The passwords go through `SKATE_APK_STORE_PASSWORD` and
  `SKATE_APK_KEY_PASSWORD`, never the command line. A JRE without `jarsigner` cannot sign: `BundleSigner.find()` is
  null. No zipalign: bundletool aligns the APKs it makes.
- **Command line.** `AabAssemblerKt.main <template.aab> <game.bin> <out.aab> <package id> <label> <version code>
  <version name> <keystore> <key alias> [<sdk>]`, passwords from the environment.
- **Skate CLI.** `skate export <project> --out <folder> --target android --bundle` runs the editor's export
  (`project.export` with `androidFormat` AAB; MCP `project_export`) and writes `<folder>/<name>.aab` and the Play
  listing icon, signed with the project's upload key; the password comes from `SKATE_APK_STORE_PASSWORD` (CLI-3).

Nothing in the repository holds a real key. The engine's tests make throwaway keys with `keytool` in temporary folders.

### The upload key and Play App Signing

Use Play App Signing: Google keeps the key that signs the APKs it serves, and you sign each upload with your
**upload key**. Make it once, outside the project and the repository, and back it up:

```
keytool -genkeypair -keystore <private folder>\upload.p12 -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10000
```

Then Project Settings › Android: the keystore path and the alias `upload`. The password is typed in the Export window
or set in `SKATE_APK_STORE_PASSWORD` (and `SKATE_APK_KEY_PASSWORD` if the key has its own); it is never saved. Never
upload a bundle signed with the debug keystore: Play refuses it.

### Uploading

1. Play Console › create the app (its package id is permanent: set yours in Project Settings › Android first, not the
   default `com.skate.<name>`).
2. Testing › Internal testing › Create release › upload the `.aab`. Play App Signing is on by default for new apps.
3. Each new upload needs a higher version code: raise the project's version (1.2.3 is 10203).
4. Play checks the target API level: the template targets API 37 (`android/build.gradle.kts`), above Play's
   requirement in December 2026. Raise `targetSdk` in the template when Google raises the rule.
5. Play limits the base module (the game included) to 200 MB compressed. The showcase bundle is 80 MB. Bigger games
   need Play Asset Delivery, which the export doesn't support yet.

### Store listing

Play Console asks for these on the app's listing page; the export makes only the icon:

| Asset | Rule (Play Console) | Source |
|---|---|---|
| App icon | 512x512, 32-bit PNG | `PlayListing.icon(projectIcon)` |
| Feature graphic | 1024x500, JPEG or 24-bit PNG | by hand |
| Phone screenshots | at least 2 | from the game (the device lane keeps a `screenshot.png` per run) |
| Short and full description | 80 and 4000 characters at most | by hand |
| Data safety form, content rating, target audience, privacy policy | questionnaires in Play Console | by hand. The player requests only `VIBRATE` and sends no data. A game that adds networking or Steam must declare them |

### Tests

- JVM: `AabAssemblerTest` on the real release bundle's `.pb` files (`src/test/resources/export/android/player-bundle-*.pb`)
  and a real `keytool` + `jarsigner` signature checked with `jarsigner -verify`.
- Build: `:android:showcaseBundle` runs before the instrumented tests. It makes a throwaway upload key under
  `android/build/showcaseBundle/work/`, assembles the FeatureShowcase bundle and runs bundletool 1.18.3 (Apache-2.0,
  the `:android` build's `bundletool` configuration only): `validate`, `dump manifest` (the package id),
  `build-apks --mode=universal`. It also checks that `assets/game.bin` is stored in the universal APK.
- Device: `ExportedBundleTest` installs that universal APK, as Play would serve it, and plays it as `ExportedApkTest`
  does. It passed on the emulator on 2026-12-14: 80 MB bundle, 90 MB universal APK.
