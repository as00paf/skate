# GUI-50: Pause Menu panel fits its rows; game string overrides do not warn

Two fixes found while building CrashBang! (CB-5):

1. **Panel height.** Option rows (Display, Frame rate, game options) used to add to the panel's *saved* height. A
   scene whose Pause Menu panel was saved shorter than its rows pushed the last rows (Quit, Volume) out of the panel.
   The panel is now never shorter than its rows: paddings, each row's height and the spacing between them
   (`PauseMenu.contentHeight`). A panel saved taller than it needs keeps its height.
2. **String overrides.** An exported game packs the project's `Assets/strings.properties` with the engine's game
   tables (`hud.properties`, ...). A game key that overrides an engine key (`pause.title`, `frameRate.60`, ...) logged
   `String key ... is defined in several tables` on every run. A key defined by the game table and one engine table no
   longer warns, and the game's text wins. A key defined in two *engine* tables still warns.

## Headless (run by the agent)

`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ui.PauseMenuPanelFitTest" --tests "com.pafoid.skate.engine.core.GameStringOverrideTest"`

- `PauseMenuPanelFitTest`: the stock Pause Menu with the Display, Frame rate and a game option row, laid out on a
  1920x1080 canvas: every row's rect sits inside the panel's. The same holds with the panel saved at 600 px (before
  the fix, Quit fell below the panel).
- `GameStringOverrideTest`: the real engine game tables plus a `strings.properties` overriding `pause.title` and
  `frameRate.60`: the game's text is shown and no duplicate warning is logged (before the fix, it was). A key in two
  engine tables still warns.

## Steps (exported game)

1. `skate create Pm --no-ai-files`, then `skate op entity.createUi Pm --scene MainScene --kind PAUSE_MENU`.
2. Add `Pm/Assets/strings.properties` with:
   ```
   pause.title=Paused!
   frameRate.60=60 Hz
   ```
3. `skate export Pm`, run the game in `Pm/builds/`, press Esc.
4. The menu title reads `Paused!`; cycle the Frame rate row to 60: it reads `60 Hz`. Every row, down to the Volume
   slider, sits inside the dark panel.
5. Open the game's log (console output): no `is defined in several tables` line.
6. Optional: in the editor, select the Pause Menu's `Panel` child, set its height to 600, save, export and run again:
   the panel still grows to hold every row.

Not run by the agent: steps 1-6 (exported game window); the headless tests above cover the same layout and string
loading with the real engine tables.
