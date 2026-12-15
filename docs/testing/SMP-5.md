# SMP-5: Feature Showcase in the editor templates, clip catalogs in engine defaults (TLG-85 S4)

A code move with no behaviour change: the Feature Showcase must look and play exactly as before.

What moved:

- `FeatureShowcase` (the showcase scene builder) from the engine (`game/samples`) to the editor's
  `templates/showcase`; its four scripts (`ShowcaseSeed.kts`, `ShowcaseInput.kts`, `ShowcaseVehicle.kts`,
  `ShowcasePicker.lua`) to the editor's `templates/showcase` resources.
- `MixamoParkourClips`, `MixamoSwimClips` and `ParkourClips` to `engine/assets/defaults/clips` (the skater's swim and
  climb-out clips use them).
- The showcase tests to `templates/showcase`, the clip catalog tests to `engine/assets/defaults/clips`.

Checked headless by the agent: the showcase tests (`com.pafoid.skate.templates.showcase.*`, which create a new
Feature Showcase project, load the scene from disk and play it), the clip catalog tests, the CLI and MCP template
and input tests, and the architecture guards.

## Steps (editor)

1. Start the editor, **File > New Project**, pick the **Feature Showcase** template, create it.
2. Expected: the project opens on the `FeatureShowcase` scene with every area present (legend top left lists them).
3. Open `Assets/Scripts/` in the asset browser. Expected: `ShowcaseSeed.kts`, `ShowcaseInput.kts`,
   `ShowcaseVehicle.kts` and `ShowcasePicker.lua` are there.
4. Click a legend button (for example **Animation**), then press **Play**. Expected: the parkour clip characters,
   the parkour state row (`[Animation] Parkour state: VAULT` ...) and the swim clip row (`[Animation] Swim clip:
   swim_tread` ...) animate, as before.
5. Stop. Open the default skate project (MainScene), press **Play**, run the skater into the pool. Expected: the swim
   clips play and the climb-out works, as before.

Not run by the agent: the steps above in the running editor (GUI).
