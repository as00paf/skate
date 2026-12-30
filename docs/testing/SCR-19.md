# SCR-19: Kotlin scripts precompiled at export

No new scene content: this changes how an exported game loads the scripts the **Feature Showcase** already has.
`ShowcaseSeed.kts`, `ShowcaseInput.kts` and `ShowcaseVehicle.kts` are now compiled during the export. The game runs
their classes without the Kotlin compiler. `ShowcasePicker.lua` is read from the pack.

The game now reads script sources through its asset paths (the pack), the same way it reads every other asset.

1. Create a project from the **Feature Showcase** template (or open one), then **File > Export Project**, target
   **Windows**, and export.
   - Expected: the export takes a few seconds longer the first time, while the scripts compile. The console shows no
     `not precompiled` warning.
   - Expected: `atlas_report.txt` in the output folder lists `skate/scripts/index.json` and three
     `skate/scripts/<hash>.jar` entries.
2. Run the exported game from its output folder (`<name>.exe`).
   - Expected: the seed label at the top shows the seed and five dice rolls (`ShowcaseSeed.kts`).
   - Expected: pressing P raises the input counter label (`ShowcaseInput.kts`).
   - Expected: in the Vehicle area, I and K drive the car, J and L steer, B brakes (`ShowcaseVehicle.kts`).
   - Expected: in the Terrain area, Backspace lifts the crates on the mound (`ShowcasePicker.lua`, SCR-18).
   - Expected: the scripts work from the first frame, with no compile pause at start.
3. Back in the editor, edit `ShowcaseSeed.kts` (for example, add `ctx.log.info("edited")` in `onCreate`), save, and press Play.
   - Expected: the edit runs. The editor still compiles at run time and hot reloads; precompiled classes are only used
     by exported games.

Automated: `PrecompiledScriptsTest` (cooking, loading without the compiler, an edited source falling back, compile
errors, the Android TypeScript/JavaScript check) and `FeatureShowcaseExportedScriptsTest` (a generated Showcase
project is exported, its folder deleted, and all its scripts run from the pack with no compiler).
