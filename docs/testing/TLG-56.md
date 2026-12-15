# TLG-56: `skate export --target android`

The headless CLI exports a project to a signed Android APK. It runs the editor's own operation
(`project.export target=ANDROID`, EDT-166), so the CLI and **File › Export Project › Android (APK)** build the same APK.
You don't need a window. `--android-sdk <folder>` picks the SDK. Without it, the export looks in `ANDROID_HOME`, then
`ANDROID_SDK_ROOT`, then `%LOCALAPPDATA%\Android\Sdk`.

## Before you start

- Android Studio's SDK is installed (`%LOCALAPPDATA%\Android\Sdk`, with build-tools and platform-tools).
- The debug keystore exists: `%USERPROFILE%\.android\debug.keystore`. Android Studio creates it on its first build.
- The player template is built: `tools/herdr/build.sh android template`. It writes `build/libs/skate-player.apk`.
- The CLI is installed: `gradlew.bat :tools:cli:installDist`. It writes `tools\cli\build\install\skate\bin\skate.bat`.
  The steps below call it `skate`.
- For step 6, start the emulator (AVD `Medium_Phone_API_37.0`) or plug in a phone with USB debugging on.

## Steps

1. In a terminal, in an empty folder, run `skate sample feature-showcase --dir showcase`. It prints the project file.
2. Run `skate export showcase --out out-android --target android`. It takes about a minute. It prints JSON with
   `"apk": "...\\out-android\\FeatureShowcase.apk"` (the name is the project's), `assets`, `packedBytes` and `warnings`.
   No window opens.
3. `out-android` holds `game.bin` and the `.apk`.
4. Run `skate export showcase --out out-bad --target android --android-sdk C:\nowhere`. It fails with exit code 1. The
   message contains `ANDROID_SDK_MISSING` and `C:\nowhere`.
5. Run `skate help`. The `export` line lists `android` among the targets and shows `[--android-sdk <folder>]`.
6. Install and start the APK:
   `skate op project.installAndroid showcase --apk out-android\FeatureShowcase.apk`. Then open **Feature Showcase** on
   the device. The showcase scene plays.
7. Optional, to compare with the editor: export the same project from **File › Export Project › Android (APK)**. You
   get the same files. The editor writes the APK to the project's `Builds\android` folder.

## Automated coverage

- `AndroidExportCliTest` (tools:cli): the FeatureShowcase becomes an APK through `skate export --target android`. The
  test checks the stored `assets/game.bin`, the script dex files and `classes.dex`, and runs `apksigner verify`. It runs
  where the SDK, template and keystore are installed and is skipped elsewhere. A second test checks that the export
  fails when the SDK is missing.
- `CliArgumentsTest` and `CommandAliasesTest`: `--target android --android-sdk <folder>` becomes
  `project.export target=ANDROID androidSdk=<absolute folder>`.
