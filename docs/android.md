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
| `build.sh android device [--tests a.Class[#method]]` | `:android:connectedDebugAndroidTest` | `device` (one at a time, never beside `gpu`) |

The builder sets `ANDROID_HOME` and passes `-Pskate.android=true`. A `device` job:
1. boots `Medium_Phone_API_37.0` headless (`-no-window -gpu host`) when no emulator is online, and leaves it running
   for the next job (the builder owns it);
2. reports the device: `android device: emulator-5554, API 37, x86_64, GL ES 3.2 (<SurfaceFlinger's GLES line>)`;
3. runs the connected tests on that device (`ANDROID_SERIAL`);
4. keeps `logcat.txt` and `screenshot.png` in the job directory (paths in the result).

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
