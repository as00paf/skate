# SCR-18: detach a scatter item from a script

Scripts reach a prefab scatter item (REN-68) through `getComponent("ScatterItem")` (Kotlin:
`getComponent<ScriptScatterItem>()`). It has `ruleId`, `isRecording` and `detach()`. Detaching records the item as
taken, exactly like gameplay code calling `ScatterItem.detach()`.

The demo is in the **Feature Showcase** scene, in the Terrain area. The small `[Terrain] Hills` mound scatters brown
crates (prefab `Assets/Prefabs/ShowcaseScatterCrate.prefab`, rule `crates`), and `[Terrain] Crate Picker (Backspace: take crates)`
runs `Assets/Scripts/ShowcasePicker.lua`.

1. Create a new project from the **Feature Showcase** template and open its scene. An older showcase project lacks
   the crate prefab and the script, because they are written when the project is generated.
   - Expected: in the Hierarchy, `[Terrain] Crate Picker (Backspace: take crates)` is next to `[Terrain] Hills`. Select it: its
     Script component points at `ShowcasePicker.lua`.
2. Click the **Terrain** entry in the overlay's area legend (or double-click `[Terrain] Hills`), then press Play.
   - Expected: a few small brown crates (0.4 m) sit on the mound among the grey rocks. Expand `[Terrain] Hills` in the
     Hierarchy: the crates (`ScatterCrate`) are its children.
3. Press Backspace (click the Game Viewport first so it has the keyboard).
   - Expected: every crate jumps 2 m up and stays in the air (crates have no rigid body).
   - Expected: the console Engine tab shows one line per crate, `crates recording true detached true`, then
     `took N crates` with N the number of crates.
   - Expected: in the Hierarchy the crates are now directly under the scene, no longer under `[Terrain] Hills`, and a
     selected crate has no ScatterItem component.
4. Press Backspace again.
   - Expected: `took 0 crates`. Taken crates are no longer scatter items, so nothing is detached twice.
5. Stop Play.
   - Expected: the scene is back to how it was before Play, with the crates on the mound under `[Terrain] Hills`.

Automated: `ScriptScatterItemTest` (Kotlin, Lua and TypeScript; compares the record with a gameplay detach) and
`FeatureShowcaseCratePickerTest` (the generated project: crates spawn from the real prefab, and the real
`ShowcasePicker.lua` takes all of them and lifts them 2 m).
