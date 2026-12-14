# AND-3 manual test: the Android player app

Branch: `agents/android`. AND-3 adds the player app's frame thread, its platform host (pause, resume, context loss,
back button, safe area), the pack read from the APK and the save folder. The app cannot load a game yet: the engine
runtime does not build for Android until it is a module of its own. Until then the app clears the screen to dark
blue-grey. Everything below runs through the build queue, from the repository root in WSL. The builder boots the
emulator; do not start it yourself.

## A. The host's logic (JVM, no emulator)

1. `tools/herdr/build.sh android test`
   Expected: exit 0, `tests: 15 run, 0 failures`. Twelve of them cover the host over a fake EGL:
   - no frames without a window or in the background;
   - the first frame after a resume has a time step of 0;
   - back toggles the game's pause menu, going to the background opens it;
   - a lost context is replaced and the device rebuilt on the new one;
   - `surfaceDestroyed` returns only once the window is released;
   - closing runs with the context current.

## B. On the emulator

2. `tools/herdr/build.sh android device --tests "com.pafoid.skate.android.PlayerActivityTest" --tests "com.pafoid.skate.android.PlayerFilesTest"`
   Expected: exit 0, `tests: 6 run, 0 failures`, and `android device: emulator-5554, ... GL ES 3.0`. It can take
   10 minutes on a cold emulator.
   - `PlayerActivityTest` starts the player with a test game that draws an 8x8 texture into a target and stretches
     it over the window. The texels must match in the target and at the window's centre:
     - at start;
     - after a pause;
     - after a stop (the window is destroyed and created again);
     - after a context loss (the device rebuilds every resource on a new context).

     It also checks that back reaches the game and that closing the activity closes the game and its device.
   - `PlayerFilesTest` reads the test APK's `game.bin` in place, finds no pack where there is none, and puts saves
     under the app's files folder.
3. Open the job's `logcat.txt` (path printed by the command) and search for `Player test on`.
   Expected: `Player test on OpenGL ES 3.0 (...), window 2400x1080` (the emulator's landscape size).

## C. The app by hand (optional)

4. After step 2 the player app is installed on the emulator. In the emulator window, open the app list and start
   **Skate**.
   Expected: a full-screen dark blue-grey screen, landscape.
5. Press Home, then open **Skate** again from Recents.
   Expected: the same screen comes back; the app does not restart.
6. Press the emulator's Back button.
   Expected: the app stays open (back goes to the game's pause menu, which this placeholder doesn't draw).
7. Optional: `adb logcat -s SkateGles` while you start the app.
   Expected: `Player on OpenGL ES 3.0 (...), pack: none`. Only if you have `adb` set up yourself; agents don't run it.

## D. Desktop unchanged

8. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.rhi.gles.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0, no `FAILED` line. AND-3 changes no desktop source.
