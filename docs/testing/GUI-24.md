# GUI-24 test steps: choose which game options the pause menu shows

Project Settings > Game now ends with a **Pause menu options** section: one checkbox per game option registered by the
engine and the game (frame rate, control scheme, control device, control hints). Unticked options are left out of the
pause menu in editor Play and in the exported game. Each click is saved at once in the project's `game.settings.json`
(`hiddenOptions`), like the pause menu's own choices: Cancel does not undo it, and it is not on the Undo stack.

1. `.\gradlew.bat run`, create a new Feature Showcase project (File > New Project > Feature Showcase).
2. Open **Settings > Project Settings...** > **Game**. Below the splash settings, the **Pause menu options** section lists, all
   ticked: "Frame rate: Game default", the control scheme (e.g. "Controls: …"), the control device, and
   "Control hints: On". Hover a checkbox: the tooltip says it is shown when ticked and saved at once.
3. Untick "Frame rate: Game default" and "Control hints: On". Close the dialog.
4. Press Play, then Esc: the pause menu shows Resume, Restart, Volume, Language and the control rows, but no Frame rate
   and no Control hints row; the panel is shorter by those two rows.
5. With the menu still open in Play, reopen Project Settings > Game and tick "Control hints: On" again, then close the
   dialog: the Control hints row is back in the open pause menu at once (no restart needed).
6. Stop Play. Open `game.settings.json` in the project folder: `"hiddenOptions": ["engine.frameRate"]`.
7. Close and reopen the project: Project Settings > Game shows Frame rate still unticked.
8. A hidden option keeps its value: tick Frame rate again, Play, Esc, click the Frame rate row until it reads 30, stop
   Play, untick Frame rate. `game.settings.json` keeps `"engine.frameRate": "30"` under `options`, and Play still runs
   capped at 30 frames per second.
9. Export the game (File > Export) and run it: its pause menu also leaves out Frame rate. Its exported
   `game.settings.json` has the same `hiddenOptions`.
10. Switch the editor to French: the section reads "Options du menu pause", and the option labels follow the game
    language (set in Project Settings > Game > Game language).
