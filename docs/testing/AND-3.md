# AND-3 manual test: the Android player app

Branch: `agents/android`. AND-3 adds the player app:
- its frame thread and platform host (pause, resume, context loss, back button, safe area);
- the pack read from the APK, and the save folder;
- the engine runtime playing the pack's default scene (`EngineGame`).

Everything below runs through the build queue, from the repository root in WSL. The builder boots the emulator; do
not start it yourself.

What the game does not do on Android yet:
- the showcase's Kotlin scripts don't run (dex scripts, AND-4), so the seeded colours, the vehicle and the
  instructions panel stay as authored;
- there is no input (AND-5) and no sound (AND-6).

## A. The host's logic and the image decoder (JVM, no emulator)

1. `tools/herdr/build.sh android test`
   Expected: exit 0, `tests: 35 run, 0 failures`. They cover:
   - the host over a fake EGL: no frames without a window or in the background, a time step of 0 on the first
     frame after a resume, back toggling the pause menu, a lost context replaced and the device rebuilt,
     `surfaceDestroyed` returning only once the window is released, closing with the context current;
   - the image decoder's conversion to 1 to 4 channels and its vertical flip;
   - the audio decoder (AND-9).

## B. On the emulator

2. `tools/herdr/build.sh android device`
   Expected: exit 0, `tests: 22 run, 0 failures, 1 skipped`, and `android device: emulator-5554, ... GL ES 3.0`. The
   first run takes about 10 minutes: the build makes the FeatureShowcase pack with the CLI (`Showcase pack: ... KiB`
   in the job's `log.txt`, about 60 000 KiB) before it installs the test APK. Later runs reuse the pack and take about
   3 minutes. The skip is `DeviceToolchainTest`'s GL ES 3.2 check, which the emulator (3.0) cannot pass.
   - `ShowcasePlayerTest` plays the showcase pack in the player. It checks that the scene renders, then pauses,
     stops and resumes the activity and loses the GL context. After each step it checks that the same scene still
     renders with its objects.
   - `PlayerActivityTest` runs the player with a test game and checks the drawn texels through pause, stop and
     context loss, plus back and closing.
   - `PlayerFilesTest` reads the test APK's pack in place and puts saves under the app's files folder.
3. Open the job's `logcat.txt` (path printed by the command) and search for `Showcase`.
   Expected, in this order:
   - `Player on OpenGL ES 3.0 (...): FeatureShowcase`
   - `Showcase test on OpenGL ES 3.0 (...): scene 'FeatureShowcase', 259 objects, 2400x1080, <n> colours`, with n
     in the thousands (about 9,000)
   - `Showcase frame after a pause`, `after a stop (new window)`, `after a context loss`, each with about 2,700
     colours: the game opens its pause menu when it goes to the background, and the menu covers the scene.
4. In the same `logcat.txt`, search for `SkateEngine`. Expected errors, and only these:
   - `Cannot load precompiled script class ...: can't load this type of class file` (4 scripts, AND-4);
   - `AudioEngine: Failed to open OpenAL device` (AND-6).

   No `The game stopped` line.

## C. Desktop unchanged

5. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.rhi.gles.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line. AND-3 changes no desktop source.

The app installed on the emulator by step 2 has no pack of its own (the template APK; packing a game into it is
AND-7), so starting **Skate** by hand closes it at once, with `the APK carries no game pack` in logcat.
