# AND-7: testing the Android APK assembly

The checks are automated. Step 3 lets you install the exported APK yourself.

1. `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.export.android.*"` passes: `BinaryManifestTest`
   (package id, version and label patched in the player's real compiled manifest; authorities and permissions renamed
   with the package; class names kept) and `ApkAssemblerTest` (template entries copied stored or deflated as they
   were, old signature dropped, `assets/game.bin` stored, the scripts' dex added, icon scaled, TypeScript refused).
2. `tools/herdr/build.sh android device --tests com.pafoid.skate.android.ExportedApkTest` passes on the emulator.
   The build assembles `showcase-export.apk` from the player's debug APK and the FeatureShowcase pack (task
   `showcaseApk`, log line `Assembled ... (N KiB, 4 scripts as dex)`). The test installs it with `pm install`
   (package `com.skate.featureshowcase.test`, version 1.2.3, code 10203), launches it, waits for
   `Playing 'FeatureShowcase'` in its log, and checks it is still running 10 s later with no crash and no
   precompiled-script error. It uninstalls the app at the end.
3. Optional, to see it: after step 2, the APK is at
   `android/build/generated/showcaseApk/showcase-export.apk`. With the emulator running, run
   `adb install android\build\generated\showcaseApk\showcase-export.apk`. The launcher shows **Feature Showcase** with
   the Skate icon (a skateboard on dark blue). Tap it: the showcase scene renders, and a gamepad drives it. Run
   `adb uninstall com.skate.featureshowcase.test` afterwards.
