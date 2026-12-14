# AND-16: Android exports carry the project icon

An Android export now replaces the player template's launcher icon with the project's icon, including with the release
template (`build/libs/skate-player.apk`), whose resource files have short names (`res/9w.png`, ...).
`ApkAssembler` finds them through the APK's `resources.arsc`.

## Before you start

- Everything in `docs/testing/EDT-166.md` › *Before you start*: the Android SDK, the debug keystore, the emulator
  (AVD `Medium_Phone_API_37.0`) or a phone.
- Build the template again: `gradlew :android:playerTemplate` (or `tools/herdr/build.sh android template`).
- Wait until EDT-166's Export window uses `ApkAssembler.hasLauncherIcons` (see the note at the end). Before that, the
  window still says the APK keeps the template's icon and doesn't pass the icon on.
- Open a project whose icon is a PNG or JPEG (Project Settings › the project icon). Pick one that looks nothing like
  the placeholder (a skateboard on dark blue), for example a plain red square.

## Steps

1. **File › Export Project**, target **Android (APK)**, debug keystore, **Export**.
2. The export log has no warning that the template has no launcher icon, and the Export window shows no
   "icon not applied" notice.
3. Install the APK (**Install on device** in the Export window, or `adb install -r <the apk>`).
4. Open the device's app drawer: the game shows your project icon, not the skateboard placeholder. Long-press it ›
   App info shows the same icon.
5. Export once more with a project that has no icon (or the engine's default): the APK keeps the skateboard
   placeholder, without an error.

## Automated checks

- `ResourceTableTest` reads the release template's real `resources.arsc` (`src/test/resources/export/android/player-release.arsc`)
  and finds the five shortened `ic_launcher` files.
- `ApkAssemblerTest.Assemble_WithIcon_ReplacesTheShortenedIconsTheResourceTableNames` exports with that table and
  checks each density's file holds the project icon at its size (48 to 192 px), while other resources are unchanged.
- `ApkAssemblerTest.HasLauncherIcons_NamedOrThroughTheResourceTable`.

## Note

EDT-166's `AndroidExport` checks for the icon itself, by path (`res/mipmap-*/ic_launcher.png`). It must call
`ApkAssembler.hasLauncherIcons(template)` instead, or it keeps dropping the icon with the release template.
