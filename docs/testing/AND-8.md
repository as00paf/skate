# AND-8: Google Play App Bundle

The engine can now build a game's Android App Bundle (`.aab`), the format Google Play takes, signed with an upload
key. The Export window and the CLI don't offer it yet (see the note at the end). These steps check the bundle the
build makes for the FeatureShowcase, then optionally an upload with your own account.

## Before you start

- Everything in `docs/testing/EDT-166.md` › *Before you start*: the Android SDK and the emulator (AVD
  `Medium_Phone_API_37.0`) or a phone.
- Nothing needs a real key or a Play Console account up to step 5. The build makes a throwaway upload key under
  `android/build/showcaseBundle/work/`.

## Steps

1. Build the templates: `gradlew -Pskate.android=true :android:playerTemplate`. `build/libs/` now holds
   `skate-player.apk` and `skate-player.aab` (about 20 MB).
2. Run the bundle test on the emulator:
   `gradlew -Pskate.android=true :android:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.pafoid.skate.android.ExportedBundleTest`.
   The build log shows `App Bundle information` (bundletool validated the bundle) and then
   `Showcase bundle: about 80000 KiB, universal APK about 90000 KiB`. The test passes.
3. While the test runs, the emulator shows the FeatureShowcase starting as its own app, **Feature Showcase**,
   version 1.2.4. Afterwards the test uninstalls it.
4. Optional: open `android/build/showcaseBundle/work/showcase.aab` with a zip tool. It holds `base/assets/game.bin`,
   four `base/assets/skate/scripts/*.dex` and `META-INF/UPLOAD.SF` / `UPLOAD.RSA` (the upload key's signature).
5. Optional, needs your account and your own key (`docs/android.md` › *The upload key*, *Uploading*). Do not upload
   the test bundle: its package id `com.skate.featureshowcase.bundle` would be taken for good. When the front ends
   exist, export your game as an App Bundle with your upload key and upload it to an internal testing track.

## Automated checks

- `AabAssemblerTest` (JVM): the manifest edit, icons, uncompressed pack, refusals, a real `jarsigner` signature.
- `ExportedBundleTest` (device), after `:android:showcaseBundle` (bundletool `validate`, `dump manifest`,
  `build-apks --mode=universal`).

## Note

The Export window (EDT) and the CLI (TLG) still need an **App Bundle (Google Play)** choice that calls `AabAssembler`
with `skate-player.aab`. Until then, a game's bundle is made with `AabAssemblerKt.main`.
