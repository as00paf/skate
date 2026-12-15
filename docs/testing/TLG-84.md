# TLG-84: the release player APK is the Android export template

Automated: `GameJarLocatorTest`, `AndroidTemplateBuildTest` (root `:test`), `AndroidTemplateLocationTest`
(`build.sh test --module tools:cli`) and `tools/herdr/builder_test.py` (`python3 -m unittest builder_test` in
`tools/herdr`).

Manual check (needs the Android SDK; launches nothing, no emulator):

1. The lead restarts `skate-builder` from master once this is merged (the `template` command is new).
2. Run `tools/herdr/build.sh android template`. It passes and its result lists two APKs:
   `android/build/outputs/apk/release/android-release-unsigned.apk` and `build/libs/skate-player.apk`.
3. `build/libs/skate-player.apk` sits beside `build/libs/skate-game.jar`. Optional: `unzip -l build/libs/skate-player.apk`
   lists `AndroidManifest.xml`, `classes*.dex`, `lib/arm64-v8a/…` and `lib/x86_64/…`, and no `META-INF/*.RSA`
   (the release build is unsigned).
4. Optional, the CLI distribution: `gradlew.bat :tools:cli:installDist` (after step 2) puts the APK at
   `tools/cli/build/install/skate/lib/skate-player.apk`. Without step 2 the distribution simply has no template.

Where the export looks (`GameJarLocator.locate(GameJarLocator.ANDROID_TEMPLATE_NAME)`, the same search as the game
jars): beside the editor's own jar (installed: `lib/`; dev run, including `gradlew :tools:cli:run`: the root
`build/libs`), then beside the game jar set in Editor Settings, then beside `-Dskate.gameJar`. The Android export's
front ends (EDT-166 in the editor, TLG-56 in the CLI) call this; until they land there is no export button to try.
