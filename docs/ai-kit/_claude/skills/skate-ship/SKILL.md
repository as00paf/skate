---
name: skate-ship
description: "Shipping the game: export targets (Windows, Linux, macOS, Android APK and App Bundle), packing, splash, icon, Steam settings, multiplayer settings and the release checklist. Use for exports, packing, Android builds, Steam and multiplayer settings. Not for game content (skate-scenes, skate-scripting) or testing the game itself (skate-testing)."
---

# Skate Ship

An export turns the project into a game a player runs without the editor: the engine's game player plus
`game.bin`, one packed file holding the scenes, assets, scripts and strings. `project.export` saves the project,
validates it, packs it and writes the build. The CLI alias is `skate export`.

## The release checklist

1. `skate validate .` with no errors. Fix warnings too: a missing asset warning is a hole in the shipped game.
2. A smoke run of every scene (skate-testing) with no errors in the logs.
3. The game's identity: icon, splash, default scene, fullscreen, target FPS, graphics defaults (below).
4. `skate pack . --stats` to see the pack size and index cost before the first full export.
5. Export each target. Keep `Builds/` out of git (the kit's `.gitignore` does it).
6. Start the exported build once on each desktop target you can run, and install the Android build on a device.

## Exporting

```
skate export . --out Builds/windows --target windows
skate export . --out Builds/linux --target linux
skate export . --out Builds/pack --target pack_only           # game.bin only, no game player
skate export . --out Builds/android --target android          # signed <name>.apk
skate export . --out Builds/play --target android --bundle    # signed <name>.aab for Google Play
```

`skate export` needs `--out`; with no `--target` it writes only the pack. `skate op project.export . --target
WINDOWS` runs the operation itself, with the options the alias does not expose:

- `--mode RELEASE|DEBUG`: debug starts the game with debug checks and keeps the console open on a crash; ship
  release.
- `--launcher EXE|JAR`: a native launcher (falls back to the jar when the JDK has no `jpackage`), or a plain jar that
  needs Java 17 on the player's machine.
- `--onlyReferenced` (default true): packs only assets a scene, prefab or script references. An asset loaded only by
  a name built at run time is then missing: reference it from a scene, or export with `--onlyReferenced false`.
- `--compress` (default true), `--embedPack` (pack inside the game jar), `--excludedScenes` (test scenes out).
- The default output folder is the project's `Builds/`.

The export validates first and stops on errors, so a failed export usually means `skate validate .` fails too.

## Identity

| Setting | Operation |
|---|---|
| Window and executable icon | `project.setIcon --path Assets/Textures/icon.png` (an image outside the project is copied in) |
| Splash at start | `project.setSplash --path Assets/Textures/splash.png --seconds 2` (empty path: none) |
| First scene | `project.setDefaultScene --scene Scenes/Menu.scene` (skate-project) |
| Fullscreen or windowed, vsync | `project.setDisplay --fullscreen true --vsync true` (either one alone keeps the other) |
| Letterbox to a fixed aspect | `project.setDisplayAspect --mode FIXED --aspect 16:9` |
| Frame cap, graphics defaults | `project.setTargetFps`, `project.setGraphicsQuality`, `project.setGraphicsBackend` (skate-project) |
| Languages offered and the start language | `project.setLanguages --languages en,fr --startup en` (skate-game-ui) |

## Android

1. `project.setAndroidSettings --settings '{"packageId": "com.studio.mygame", "keystorePath": "", "keyAlias": ""}'`.
   The package id is permanent once published: choose it once, reverse-domain, lowercase.
2. Without a keystore the build is signed with a debug key: fine for testing on a device, refused by Google Play.
   For release, create an upload keystore with the JDK's `keytool`, then set `keystorePath` (project-relative or
   absolute, kept out of git) and `keyAlias`.
3. Passwords are never saved in the project: set `SKATE_APK_STORE_PASSWORD` (and `SKATE_APK_KEY_PASSWORD` when the
   key has its own) in the environment of the export.
4. The export needs the Android SDK: `--android-sdk <folder>`, or `ANDROID_HOME` / `ANDROID_SDK_ROOT`.
5. `skate op project.installAndroid .` installs `Builds/android/<name>.apk` on the connected device or emulator
   (`--device <serial>` when several are connected).
6. Phones need touch-friendly UI and the gamepad or touch bindings in the project's input actions (skate-project).

## Steam

`project.setSteamSettings --settings '{"enabled": true, "appId": 480, "achievements": [{"id": "FIRST_WIN", "note":
"Win a race"}]}'`. Steam starts only when `enabled` is on and the app id is valid; 480 is Valve's public test app,
use your own for release. Achievement ids must match the ones set up in Steamworks. Development runs also need a
`steam_appid.txt` in the working folder; the game writes it there when it starts with Steam on.

## Multiplayer settings

`project.setNetConfig --config '{...}'` takes the project's whole network block: `tickRate` (60), `snapshotRate`
(20), `interpolationDelayMs` (100), `maxPlayers` (16), `lagCompensationMs` (250), `inputRedundancy` (3),
`maxPredictionMs` (3000), `transport` (`AUTO` picks Steam when it runs, else direct UDP), `port` (27015),
`lobbyVisibility`, the owner-authority limits `maxOwnerSpeed` (80 m/s) and `maxOwnerJump` (10 m per update), past
which the host refuses an owner's upload, and `netActions` (input actions every client sends the host each step, the
same list in the same order on every peer). Read the current block from the `.skateproject` file and send it back changed. Replicated
entities carry a `NetworkIdentity` (its `prefabId` names the prefab clients spawn) and a `NetState`.

## Worked example

Gives the game its identity and Android and Steam settings in one batch (`skate batch . ship.jsonl`); the two images
and `Assets/strings_fr.properties` (skate-game-ui) must exist first.

```jsonl
{"op": "project.setIcon", "args": {"path": "Assets/Textures/icon.png"}}
{"op": "project.setSplash", "args": {"path": "Assets/Textures/splash.png", "seconds": 1.5}}
{"op": "project.setLanguages", "args": {"languages": "en,fr", "startup": "en"}}
{"op": "project.setDisplay", "args": {"fullscreen": true, "vsync": true}}
{"op": "project.setAndroidSettings", "args": {"settings": {"packageId": "com.example.mygame", "keystorePath": "", "keyAlias": ""}}}
{"op": "project.setSteamSettings", "args": {"settings": {"enabled": false, "appId": 0, "achievements": [{"id": "FIRST_WIN", "note": "Win the first level"}]}}}
{"op": "project.validate", "args": {}}
```

Then `skate export . --out Builds/windows --target windows` and start the game from `Builds/windows`.

## Common mistakes

- Exporting while the editor has unsaved changes in the same project: the export packs what is on disk.
- An asset loaded only by a string the script builds (`"Assets/Sounds/" + name`): left out by `--onlyReferenced`.
- A keystore or `game.bin` committed to git. Keep both out.
- Shipping a debug-signed Android bundle: Play refuses it.
- A game that opens in a window: the project's `fullscreen` is off. Check it in the `.skateproject` and set it
  with `project.setDisplay --fullscreen true` before the export.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/components.md`](references/components.md): Components
