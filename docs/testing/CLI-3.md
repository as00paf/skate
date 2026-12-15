# CLI-3: `skate export --target android --bundle` (Google Play App Bundle)

`skate export <project> --out <folder> --target android --bundle` runs the editor's Android export (`project.export`
with `androidFormat` AAB, as the Export window's App Bundle choice, EDT-190) with no window, and writes
`<folder>/<name>.aab` signed with the project's upload key, plus `<name>-play-icon.png` when the project has its own
icon. Without `--bundle`, `--target android` still writes the APK. The MCP tool `project_export` already takes
`androidFormat: "AAB"`.

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`). Use a scratch folder for `<tmp>`, and a private folder (not the project, not the
repository) for `<keys>`.

## Setup

1. Build the player templates once: `gradlew -Pskate.android=true :android:playerTemplate` (docs/testing/AND-8.md,
   step 1). `build/libs/skate-player.aab` must exist. The Android SDK must be installed (ANDROID_HOME or the default
   install).
2. `skate sample --dir <tmp>` creates `<tmp>/FeatureShowcase`.
3. Make a throwaway upload key:
   `keytool -genkeypair -keystore <keys>\upload.p12 -storetype PKCS12 -alias upload -keyalg RSA -keysize 2048 -validity 30 -dname "CN=Skate test"`
   (password of your choice).

## Refusals (no window opens; each exits 1)

4. `skate export <tmp>/FeatureShowcase --out <tmp>/aab --bundle` fails at once: `--bundle is an Android export: add
   --target android`. The same with `--target linux --bundle`.
5. `skate export <tmp>/FeatureShowcase --out <tmp>/aab --target android --bundle` (the sample has no upload key yet)
   fails with `Google Play refuses bundles signed with the debug keystore: choose your upload keystore and key alias
   in Project Settings > Android`. No `.aab` in `<tmp>/aab`.
6. Set the key: `skate op project.setAndroidSettings <tmp>/FeatureShowcase --settings "{\"keystorePath\":\"<keys>/upload.p12\",\"keyAlias\":\"upload\"}"`
   (forward slashes in the path). With `SKATE_APK_STORE_PASSWORD` unset, step 5's command now fails with
   `no password for the keystore ...: type it in the Export window, or set SKATE_APK_STORE_PASSWORD`.

## The bundle

7. `$env:SKATE_APK_STORE_PASSWORD = "<your password>"`, then run step 5's command again. It prints the export's JSON
   with `"bundle": "<tmp>/aab/FeatureShowcase.aab"` (and `playIcon` when the project has its own icon) and exits 0.
8. `jarsigner -verify <tmp>/aab/FeatureShowcase.aab` prints `jar verified.` The bundle holds `META-INF/UPLOAD.SF`
   and `META-INF/UPLOAD.RSA` (signed with the upload key, not the debug one).
9. Optional: upload the `.aab` to a Play Console internal-testing track (docs/android.md, "Uploading").
10. `skate export <tmp>/FeatureShowcase --out <tmp>/apk --target android` (no `--bundle`) still writes
    `FeatureShowcase.apk`.

## Covered by unit tests (headless)

- `CliArgumentsTest.CliArguments_ExportRequiresOutput`: `--bundle` parses, and is refused without `--target android`.
- `CommandAliasesTest.Aliases_MapToTheirOperations`: `--bundle` sends `androidFormat: AAB`; no `--bundle`, no format.
- `AndroidExportCliTest.Export_AndroidBundle_WithoutAnUploadKey_RefusesTheDebugKeystore`: step 5.
- `AndroidExportCliTest.Export_AndroidBundle_WritesAnAabSignedWithTheUploadKey`: the CLI's arguments through
  `project.export` write `<name>.aab`, signed by jarsigner with a keytool upload key, `game.bin` stored,
  `jarsigner -verify` passes. The password, the bundle template (from the release bundle's `.pb` fixtures) and d8 are
  injected; steps 1, 6-8 cover the real template, the environment password and the SDK.
