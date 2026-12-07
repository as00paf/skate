# NET-14: Manual test steps (Steam between Plays, read-only working folder)

Two changes to how editor Play runs Steam (NET-13):

- **Steam stays up between Plays.** Steamworks does not reliably start twice in one process. The first Play that starts Steam keeps it running: Stop ends the Play, and the next Play reuses the same Steam session. The editor shuts Steam down when it closes. If Steam did not start (off in the project, or the client was closed), the next Play tries again.
- **A read-only working folder is reported.** Outside the Steam client, Steam needs `steam_appid.txt` in the working folder. When the editor cannot write it there, the Console now shows a warning naming the folder and the app ID instead of failing silently. Steam is still tried: an existing file with the right ID, or a launch through Steam, still works.

Start the editor the way you usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows) and open any project with a scene. Project Settings › Steam: **Use Steam** on, **App ID** `480` (Valve's Spacewar test app).

## 1. Steam stays up between Plays (needs the Steam client)

1. Start the Steam client and log in. Press **Play**: Steam shows you playing **Spacewar**.
2. Press **Stop**: Steam still shows you playing Spacewar.
3. Press **Play** again: no new Steam start-up, and no "without Steam" line in the Console. Press Stop.
4. Change **App ID** to another number and press Play. The Console shows the warning "Steam settings changed while Steam is running; restart the editor to apply them", and Play keeps the running Steam session. Set it back to 480.
5. Close the editor: within a few seconds Steam no longer shows you in game.

## 2. Steam started later is picked up

1. Close the Steam client. Press **Play**: the Console shows "Play runs without Steam: Steam not available". Press Stop.
2. Start the Steam client, then press **Play** again: Steam shows you playing Spacewar (each Play retries while Steam is not running).

## 3. Read-only working folder

1. Close the editor. Make the folder the editor starts in read-only: when it starts from IntelliJ, that is the repo root. On Windows, the simplest way is to start the editor from a folder you cannot write to, for example a copy of the run configuration whose working directory is `C:\Windows`. Delete any `steam_appid.txt` there first.
2. Start the editor, open the project and press **Play**.
   - The Console shows a warning: "Steam: could not write steam_appid.txt with app ID 480 to <folder> (read-only?). …".
   - With the Steam client closed, it also shows "Play runs without Steam: Steam not available". Play runs normally.
3. Put the working directory back.

## 4. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.platform.*" --tests "com.pafoid.skate.editor.systems.PlayModeControllerTest" --tests "com.pafoid.skate.game.GameStartupTest"
```

- `PlatformRuntimeTest`:
  - **Second run:** reuses running Steam; Stop keeps Steam running; shutdown releases it once and puts the fallback back.
  - **Changed settings:** changed Steam settings keep Steam and warn once; a change of achievement names alone does not warn.
  - **No Steam:** without Steam, each run retries and replaces the fallback.
  - **Read-only folder:** the app ID file warning from the real factory reaches the runtime's warning callback.
- `PlayModeControllerTest.Play_StartsPlatformServicesFromTheProjectSettings_ASecondPlayReusesThem`: a second Play reuses the running services, and editor exit shuts them down once.
- `PlatformServicesTest.PlatformFactory_AppIdFileNotWritten_WarnsAndStillTriesSteam`: a failed write is a warning, and Steam is still started.
- `SteamSettingsTest.AppIdFile_UnwritableFolder_GivesAWarning`: a folder that cannot take the file gives a warning naming it and the app ID.
