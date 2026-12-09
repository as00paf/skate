# AND-1 manual test: Android toolchain check and the builder's Android lane

Branch: `agents/android`. Run from the repository root in WSL, through the build queue (the herd's builder must run
the code from this branch: restart it with `herd.sh` after the merge). Close Android Studio's own emulator first, or
leave it running: the device lane reuses an online emulator.

## A. Automated checks

1. `bash tools/herdr/builder.test.sh`
   Expected: `OK` (57 tests: the Android lane's tests use a fake adb and emulator).
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.physics3d.native.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.
3. `tools/herdr/build.sh android test`
   Expected: exit 0, `tests: 3 run, 0 failures` (`GlesVersionTest`).

## B. The APK

4. `tools/herdr/build.sh android assemble`
   Expected: exit 0 and a line `apk: .../android/build/outputs/apk/debug/android-debug.apk`.
5. Open the APK in Android Studio (*Build › Analyze APK...*). Expected: `lib/arm64-v8a` and `lib/x86_64` each hold
   `libbulletjme.so` and `libjoltjni.so`.

## C. The emulator

6. `tools/herdr/build.sh android device`
   Expected:
   - If no emulator was running, the log shows `[android-device] no emulator running: booting Medium_Phone_API_37.0
     headless` and no emulator window opens.
   - A line `android device: emulator-5554, API 37, x86_64, GL ES x.y (...)`. On the herd's host it says
     `GL ES 3.0` (measured 2026-12-09): the emulator's renderer does not offer 3.2 (TLG-12 §3; `docs/android.md`).
   - `tests: 2 run`: `physicsNatives_loadFromTheApkThroughNativeLibraryLoader` passes; `glesContext_reportsVersion3_2OrNewer`
     passes only on a GL ES 3.2 device, and on the emulator fails with `the device reports GL ES 3.0, the engine
     needs 3.2`.
   - `logcat:` and `screenshot:` lines; the logcat holds `SkateGles: GL ES probe: OpenGL ES 3.2 ...`.
7. Run step 6 again. Expected: no boot message this time, and the device line no longer ends with
   `booted by this job` (the emulator was reused).
8. Optional, on the emulator's screen (Android Studio's *Running Devices*, or start the AVD with a window): launch
   *Skate* from the app drawer. Expected: a dark blue-grey screen in landscape, and
   `adb logcat -s SkateGles` shows `GL_VERSION OpenGL ES 3.2 ...`.
