# AND-19 manual test: closing the player releases the game

Branch: `agents/android`. The checks run through the build queue, from the repository root in WSL. Without
`--serial`, the device lane uses the emulator. To use the phone, add `--serial <wireless serial>` (Pixel 8 Pro on
wireless adb).

## A. Release and relaunch (run by the agent)

1. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.PlayerReleaseTest`
   Expected: exit 0, `tests: 1 run, 0 failures`. The test plays the FeatureShowcase, closes the activity, checks that
   the EGL context is destroyed and that the engine, scene, assets, renderer, systems, audio and GL ES device are
   collected, then launches the showcase again in the same process.
2. In the job's `logcat.txt` (path printed by the command), search for `Release test`. Expected, in order:
   - `Release test: first showcase playing`
   - `Release test: the first game was collected` (about 1 s after the close on the emulator)
   - `Release test: the relaunch plays`
   There should be no `OutOfMemoryError` and no `Releasing the game's ... failed` warning.
3. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.PlayerActivityTest --tests com.pafoid.skate.android.ShowcasePlayerTest`
   Expected: exit 0. Pause, stop, context loss and close behave as before.

## B. JVM checks (run by the agent)

4. `tools/herdr/build.sh android test`. Expected: exit 0. `AndroidPlatformHostTest` covers two cases. On close, the
   host forgets the graphics device. When a game fails before its frame loop, `release()` destroys its context.
   `AndroidInputBackendTest` checks that a closed engine's pad callback leaves the shared input state.
5. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.core.EngineReleaseTest" --tests "com.pafoid.skate.engine.render.rhi.gles.*" --tests "com.pafoid.skate.architecture.*"`
   Expected: exit 0. A destroyed engine is collected. An older engine's destroy leaves a newer engine's reader. A
   closed `GlesDevice` keeps no resources.

## C. By hand on the phone (not run by the agent)

6. Launch the exported Showcase (or the player installed by step 1). Quit from the pause menu, then launch it from
   the launcher again, five times in a row. Each launch should reach the scene. No crash, and no load that gets slower
   and slower.
7. Optional, with Android Studio's profiler attached to the debug player: after Quit, force a GC. The Java heap should
   fall back near its size before the first launch (before AND-19, about 244 MB stayed).
