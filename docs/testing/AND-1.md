# AND-1 manual test: Android toolchain check and the builder's Android lane

Branch: `agents/android`. Run from the repository root in WSL, through the build queue (the herd's builder must run
the code from this branch: restart it with `herd.sh` after the merge). Close Android Studio's own emulator first, or
leave it running: the device lane reuses an online emulator.

## A. Automated checks

1. `bash tools/herdr/builder.test.sh`
   Expected: `OK` (61 tests: the Android lane's tests use a fake adb and emulator).
2. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.physics3d.native.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line.
3. `tools/herdr/build.sh android test`
   Expected: exit 0, `tests: 3 run, 0 failures` (`GlesVersionTest`).

## B. The APK

4. `tools/herdr/build.sh android assemble`
   Expected: exit 0 and a line `apk: .../android/build/outputs/apk/debug/android-debug.apk`.
5. Open the APK in Android Studio (*Build › Analyze APK...*). Expected: `lib/arm64-v8a` and `lib/x86_64` each hold
   `libbulletjme.so` and `libjoltjni.so`.

## C. On a device

6. Connect the Pixel 8 Pro over USB (USB debugging on, this computer allowed), then
   `tools/herdr/build.sh android device`
   Expected:
   - No emulator boots: the phone is picked first.
   - A line `android device: 37301FDJG004HB (Pixel 8 Pro), API 37, arm64-v8a, GL ES 3.2`.
   - `tests: 2 run, 0 failures` (`DeviceToolchainTest`: the GL ES 3.2 probe and the physics natives through
     `NativeLibraryLoader`).
   - `logcat:` and `screenshot:` lines; the logcat holds `SkateGles: GL ES probe: OpenGL ES 3.2 ...`.
7. `tools/herdr/build.sh android device --serial emulator-5554`
   Expected: boots `Medium_Phone_API_37.0` headless if no emulator runs, then `android device: emulator-5554
   (sdk_gphone64_x86_64), API 37, x86_64, GL ES 3.0 (...)`. The physics test passes, and
   `glesContext_reportsVersion3_2OrNewer` fails with `the device reports GL ES 3.0, the engine needs 3.2`: no emulator
   on this host offers 3.2 (`docs/android.md`).
8. Run step 7 again. Expected: no boot message, and the device line no longer ends with `booted by this job`.
9. Optional, on the phone: open *Skate* from the app drawer. Expected: a dark blue-grey screen in landscape.
