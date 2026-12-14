# AND-8: Google Play export (App Bundle, upload key, listing)

Task: `issues show AND-8` (TLG-12 §6 slice 19, nice to have). Owner: `skate-android`. Status: the engine side is built
and tested against a throwaway test key. Everything that needs the human's Google account or the human's own key is
listed under *Questions for the human*. No real key, password or Play Console account was created, asked for or stored.

## What Google Play needs, and where each part comes from

| Play requirement | How the export meets it |
|---|---|
| An Android App Bundle (`.aab`), not an APK | `AabAssembler` builds it from the player's release bundle (`build/libs/skate-player.aab`, `:android:playerBundleTemplate`, built with the APK template by `build.sh android template`) |
| Signed with the developer's **upload key** (JAR signature) | `BundleSigner` runs the JDK's `jarsigner`, passwords through its environment (`SKATE_APK_STORE_PASSWORD`, `SKATE_APK_KEY_PASSWORD`) as for APKs. With Play App Signing, Google re-signs the APKs it serves with the app signing key it holds |
| Not debuggable | The release template is not; `AabAssembler` refuses a debuggable template |
| A unique, permanent package id; a growing version code | `AndroidApp` as for APKs (Project Settings › Android, the project's version: 1.2.3 is 10203) |
| Target API level policy (a target SDK within about a year of the newest Android) | The template targets API 37 (`android/build.gradle.kts`); minSdk 36 (Android 16+, decision 2026-12-08) |
| 64-bit native code, 16 KiB page support | arm64-v8a and x86_64 only; bundletool aligns the native libraries in the APKs it makes (AGP's bundle config) |
| Store listing: 512x512 icon, feature graphic, screenshots, texts, Data safety, content rating | `PlayListing.icon` makes the 512x512 PNG from the project icon. The rest is typed into Play Console by the human (`docs/android.md` › *Store listing*) |

## The bundle

A bundle is a zip with one module, `base/`: `manifest/AndroidManifest.xml` and `resources.pb` are aapt2's protocol
buffer formats (not an APK's binary XML and `resources.arsc`), `dex/`, `lib/`, `assets/`, `res/`, `root/`, plus
`BundleConfig.pb`. `AabAssembler` does what `ApkAssembler` does, on that layout:

1. the same checks, plus "not debuggable" and "is a bundle";
2. copies every entry except the old signature, `base/assets/game.bin` and `base/assets/skate/scripts/`;
3. `ProtoManifest` sets the package id, version code (text and compiled integer), version name and label, and renames
   authorities and permissions under the old package id. It edits the protobuf fields directly (`ProtoMessage`, a
   small wire-format reader and writer that keeps unknown fields): no protobuf runtime, no aapt2;
4. `ProtoResources` finds `mipmap/ic_launcher`'s files in `base/resources.pb` for the icon;
5. `BundleConfigs.keepUncompressed` makes sure `assets/game.bin` stays uncompressed in the APKs Play generates (the
   player reads the pack in place). AGP's config already does (`**[bB][iI][nN]`, from `noCompress "bin"`), so the
   template's config is normally copied as it is;
6. adds the pack (stored) and the scripts' dex, then `jarsigner`. No zipalign: bundletool aligns.

## Verification

- JVM (`AabAssemblerTest`): byte-exact protobuf round trip of the real template's three `.pb` files (fixtures from
  AGP 8.13's release bundle); the manifest patch; renames; a compiled `@string` label; icons through `resources.pb`;
  the uncompressed glob; debuggable and non-bundle templates refused; a real `keytool` + `jarsigner` signature that
  `jarsigner -verify` accepts.
- Build (`:android:showcaseBundle`, run before the instrumented tests): makes a throwaway PKCS12 upload key under
  `android/build/showcaseBundle/work/`, assembles the FeatureShowcase bundle (80 MB), runs bundletool 1.18.3
  `validate`, reads the package back with `dump manifest`, makes the universal APK Play would serve (`build-apks
  --mode=universal`, signed with the test key), and checks that `assets/game.bin` is stored in it.
- Device (`ExportedBundleTest`, emulator 2026-12-14): that universal APK installs, reports version 10204 / 1.2.4,
  launches and plays `FeatureShowcase` for 10 s with no crash and no script error.

New dependency: `com.android.tools.build:bundletool:1.18.3` (Apache-2.0), in the `:android` build's own
`bundletool` configuration only. The engine and the editor do not depend on it.

## Not done here (other domains)

- The export front ends: an **App Bundle (Google Play)** choice in the Export window (EDT) and in the CLI's export
  (TLG/CLI), calling `AabAssembler(D8.fromSdk(sdk), BundleSigner.find())` with the template `skate-player.aab`
  (`GameJarLocator`, next to `skate-player.apk`) and `AndroidExport.signing(...)`. For a bundle they should refuse
  the debug keystore (Play rejects it) and write `PlayListing.icon` next to the `.aab`.
- Upload automation (Play Developer API): not built, see Q4.

## Questions for the human

**Q1. Upload key.** Play App Signing: Google keeps the app signing key, and you sign each upload with an upload key
that only you hold. Can be reset through Google if lost.
- **(Recommended)** You make the upload key yourself, once, outside the repository:
  `keytool -genkeypair -keystore <somewhere private>\upload.p12 -storetype PKCS12 -alias upload -keyalg RSA -keysize 4096 -validity 10000`,
  back it up, and put its path and alias in Project Settings › Android. The password stays out of the project; you type
  it in the Export window or set `SKATE_APK_STORE_PASSWORD`.
- Let Google generate and hold everything (no local key): not possible, Play always needs an upload key.

**Q2. Play Console account.** A developer account (one-time fee, identity checks) is needed to upload. Only you can
create it. **(Recommended)** Create it when you want to publish; nothing in the engine waits on it.

**Q3. Package id.** The default `com.skate.<name>` cannot be changed after the first upload and may already be taken.
**(Recommended)** Choose your own reverse-domain id (for example `com.<you>.<game>`) in Project Settings › Android before
the first upload.

**Q4. Uploading.** **(Recommended)** Upload the `.aab` by hand in Play Console (internal testing track first). The
alternative, uploading from the editor or CLI through the Play Developer API, needs a Google Cloud service account
key on your machine; we can add it later if you publish often.

**Q5. Big games.** Play limits the base module (game included) to 200 MB compressed download. The showcase bundle is
80 MB. **(Recommended)** Leave it until a game comes close; past that, the pack moves to Play Asset Delivery asset
packs (a new task).
