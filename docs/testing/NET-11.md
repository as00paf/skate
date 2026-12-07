# NET-11: Manual test steps (Steam settings)

**Project Settings › Steam** turns Steam on, sets the app ID and lists the achievement API names the game unlocks. Steam networking is not set here: it follows **Project Settings › Network › Transport** (NET-10), and the Steam page shows what it is.

Nothing in Play starts Steam yet: no game or editor code creates the platform services (`PlatformServicesFactory`) today. These steps cover the settings; `PlatformServicesTest` covers what the factory does with them.

Start the editor the way you usually do (IntelliJ `PAFSK8`, or `.\gradlew.bat run` on Windows) and open any project.

## 1. Project Settings › Steam

1. Open **Settings › Project Settings...** and pick **Steam**. Typing `steam`, `appid` or `achievement` in the search box also finds it.
   - **App** group: **Use Steam** (off), **App ID** (empty, hint "e.g. 480"), and a grey **Networking** line: "Steam lobbies and peer-to-peer when Steam runs (Friends only, up to 16 players). Change it under Network."
   - **Achievements** group: a short description and an **Add achievement** button. Every label has a help tooltip.
2. Tick **Use Steam**. A yellow warning appears: "Steam is on but the app ID is not set, so the game runs without Steam."
3. Type `480` in **App ID** and press Enter (letters cannot be typed). The warning goes away.
4. Press **Ctrl+Z** twice: the App ID empties, then Use Steam unticks. **Command History** lists "Set Steam Settings".
5. Click **Add achievement** twice: rows `ACHIEVEMENT_1` and `ACHIEVEMENT_2` appear in a table with **API name** and **Note** columns.
   - Rename the first to `FIRST KICKFLIP` (with a space) and press Enter: "Letters, digits and _ only" shows under it, and a warning shows at the bottom. Rename it `FIRST_KICKFLIP`: both go away.
   - Rename the second to `FIRST_KICKFLIP` too: "Two achievements have the same API name." Click its **x**: the row goes away, and so does the warning.
   - Type a note ("Land a kickflip") and press Enter.
6. Go to **Network**, set **Transport** to **Direct UDP**, and come back to **Steam**: the Networking line reads "Off: Network > Transport is Direct UDP, …". Set Transport back to Automatic.
7. Set Use Steam on and App ID 480, click **OK** (saves the project), close the project and reopen it. Project Settings › Steam still shows them, and the achievement and its note.
8. Switch the editor language to French: the page reads **Utiliser Steam**, **ID d'application**, **Succès**, **Ajouter un succès**.

## 2. Automated tests

```
tools/herdr/build.sh test --tests "com.pafoid.skate.engine.platform.*" --tests "com.pafoid.skate.editor.commands.project.SteamSettingsCommandTest" --tests "com.pafoid.skate.editor.systems.ProjectManagerCreateTest"
```

- `SteamSettingsTest`:
  - Steam is off by default and the defaults have no issues.
  - The issues: a missing or out-of-range app ID while Steam is on, and bad or repeated achievement names.
  - App ID text is read or cleared; achievements are added with free names, renamed and removed.
  - The settings save and load, and older project files get the defaults.
  - `steam_appid.txt` is written only for a valid ID and only when it differs.
- `PlatformServicesTest`:
  - The factory starts Steam only when the project turns it on with an app ID, writing `steam_appid.txt` first.
  - Otherwise it falls back with a reason, and by default it reads `PlatformSettings`.
- `SteamSettingsCommandTest`:
  - The command applies to the project and `PlatformSettings`, and undo restores both.
  - The project file keeps the settings.
  - Every issue has an English and a French string.
- `ProjectManagerCreateTest.ProjectManager_SaveOpenAndClose_KeepAndApplyTheNetworkAndSteamSettings`: opening a project applies its Steam settings, and closing it resets them.
