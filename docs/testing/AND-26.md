# AND-26 — Android player shows the project splash (BUG-033)

The exported Android game shows the project's splash (Project Settings > Game > Splash, or the engine's when none is
set) over its first frames, then plays the default scene. `EngineGame` calls `PlayerSplash.runWithSplash`, which starts
`Renderer.showSplash` before the game loop, as the desktop's `GameStartup.runWithSplash` does.

## Automated

- `tools/herdr/build.sh android test --tests "com.pafoid.skate.android.game.PlayerSplashTest"`: the splash call comes
  before the loop; with no splash the loop still runs.
- `tools/herdr/build.sh android device --tests "com.pafoid.skate.android.ShowcaseSplashTest"`: the FeatureShowcase pack's
  first frame shows the splash, it still shows 0.7 s in, then ends and the game keeps running. The test logs a small
  JPEG of the screen under the logcat tag `SkateSplashShot` (base64 lines between `BEGIN` and `END`). To view it:

  ```bash
  grep SkateSplashShot <job>/logcat.txt | sed 's/.*SkateSplashShot[^:]*: //' | sed -n '/^BEGIN/,/^END/p' \
    | grep -v '^BEGIN\|^END' | tr -d '\r\n' | base64 -d > splash.jpg
  ```

## By hand (a phone or the emulator)

1. In the editor, open a project, set Project Settings > Game > Splash to an image (or leave it blank for the engine
   splash) and the seconds to 3.
2. Export the game for Android (the export window, Android target) and install the APK on the device.
3. Launch the game: the splash image shows, letterboxed to fit, fades out after about 3 s, then the default scene plays.
4. Set the seconds to 0, export and launch again: the scene plays at once, with no splash.
