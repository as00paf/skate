# NET-13: Manual test steps (Steam starts at Play and game start)

Editor **Play** and the exported game now start the platform services from **Project Settings › Steam** (NET-11). If Steam is turned on, has an app ID and is running, the game gets Steam (achievements, stats, leaderboards, lobbies). Otherwise it gets the no-op fallback, and the Console says why. Since NET-14, **Stop** leaves Steam running for the next Play; the editor shuts it down when it closes (`docs/testing/NET-14.md`). The game shuts it down when its window closes.

Start the editor the way you usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows) and open any project with a scene.

## 1. Steam off (the default)

1. Leave Project Settings › Steam › **Use Steam** unticked. Press **Play**.
   - The **Console** shows "Play runs without Steam: Steam off in the project settings".
2. Press **Stop**, then Play again: the same line appears once per Play. Pause, resume and **Reset** do not add a line.

## 2. Steam on, Steam client closed

1. Close the Steam client. In Project Settings › Steam, tick **Use Steam**, set **App ID** to `480` (Valve's Spacewar test app), click **OK**.
2. Press **Play**. The Console shows "Play runs without Steam: Steam not available" (or "Steam failed: …" if the Steamworks natives are missing). Play runs normally.
3. A `steam_appid.txt` containing `480` is now in the editor's working folder (the repo root when started from IntelliJ). Git ignores it.

## 3. Steam on, Steam client running (optional, needs Steam)

1. Start the Steam client and log in. Press **Play** with the settings from step 2.
   - No "without Steam" line appears. Your Steam friends list shows you as playing **Spacewar**.
2. Press **Stop**: Steam still shows you in game (NET-14 keeps Steam running between Plays). Close the editor: within a few seconds Steam no longer shows you in game.

## 4. Exported game

1. With Use Steam on and App ID `480`, export the project (File › Export) and run the exported game with the Steam client open.
   - Steam shows you playing Spacewar until you close the game window. A `steam_appid.txt` is written next to where the game was started.
2. With Use Steam off, the game's log has "Running without Steam: Steam off in the project settings".

## 5. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.platform.*" --tests "com.pafoid.skate.editor.systems.PlayModeControllerTest" --tests "com.pafoid.skate.game.GameStartupTest"
```

- `PlatformRuntimeTest`:
  - `start` creates the services from the given settings, or from `PlatformSettings` by default.
  - It registers the `PlatformSystem` and publishes the services as `Platform.services`.
  - `stop` unregisters the system, shuts the services down once and puts the fallback back; a second `start` stops the first run.
  - With the real factory, Steam off in the project falls back with its reason.
- `PlayModeControllerTest.Play_StartsPlatformServicesFromTheProjectSettings_StopShutsThemDown`:
  - Play from Edit creates the services from the project's Steam settings.
  - Pause, resume and Reset keep the same run; Stop shuts it down.
  - Play with no scene starts nothing.
- `GameStartupTest.startPlatform_CreatesTheServicesFromTheProjectsSteamSettings`: game start creates the services from the project's Steam settings.
