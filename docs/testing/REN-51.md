# REN-51 — TerrainComponent inspector (recipe, layers, biomes, climate): how to test

Start from a project that has the Feature Showcase (`.\gradlew.bat run`, File > New Project). Open the
`FeatureShowcase` scene and fly to the `Terrain` pad. In the Hierarchy, select **`[Terrain] Hills`** (the small island
mound with grey rocks). The terrain is 8 m wide, so stay close to see changes. Edits rebuild the ground after a short
delay (the terrain debounces rebuilds).

In the Properties window, under the usual settings (Size, Sample Spacing, ...), the Preset row and Reroll Seed, there are
seven sections: **Recipe**, **Material Layers**, **Biomes**, **Climate**, **Terrain Asset**, **Tools**, **Stamps**.
Hover each section title: every one has a tooltip.

1. **Recipe.** Open Recipe. It lists the Island preset's 5 steps: `1. Domain Warp: warp`, `2. Noise: hills`,
   `3. Noise: peaks`, `4. Falloff`, `5. Clamp`. Each row has ▲, ▼ and − buttons in front of it.
   - Open `2. Noise: hills`: Name, Amplitude, Offset and a **Noise** node. Open Noise: Type, Frequency, Fractal,
     Octaves, Lacunarity, Gain, Weighted Strength, Domain Warp, Output Scale, Output Bias.
   - Drag **Amplitude** to 0.8 and release: after a moment the mound gets taller. **Ctrl+Z** brings it back in one step,
     and Edit > Command History shows a single new entry for the edit, on `[Terrain] Hills`. **Ctrl+Y** redoes it.
   - Set **Type** to Cellular: Cell Distance, Cell Output and Cell Jitter appear. Set **Fractal** to Ping Pong: Ping Pong
     Strength appears. Set Fractal to None: Octaves, Lacunarity, Gain and Weighted Strength disappear (one octave).
     Set **Domain Warp** to OpenSimplex2: Warp Amplitude and Warp Frequency appear.
   - Ranges: Frequency cannot be dragged below 0.0001, Octaves stays within 1 to 12.
   - Open `4. Falloff`: Shape combo, Inner Edge, Outer Edge, Floor. Inner Edge cannot be dragged past Outer Edge.
   - At the bottom, pick **Terrace** in the step combo and press **Add Step**: `6. Terrace` appears (Levels,
     Sharpness) and the mound shows steps. Press ▲ on it: it becomes `5. Terrace`, above Clamp. Press − on it: it is
     gone. Each is one undo step.
   - Add a **Curve** step and open it, then its **Curve Points** node: two (x, y) rows. **Add Point** inserts one halfway.
     Dragging a point's x stops at its neighbours' x. A curve keeps at least two points (− is greyed out at two).
2. **Material Layers.** Open it: `1. (no material)` to `4. (no material)` (the default sand, grass, rock and snow
   layers, shaded by flat colours). Open layer 2: **Material** (a picker; you can also drop a `.skmat` from the Asset
   Browser), **Tiling (m)** (0.1 to 200), **Triplanar**. Pick `engine:Materials/rock.skmat` for layer 2: the grassy
   slopes take the rock material. Press **Add Layer** until there are 8 layers: the button turns grey.
   - Press ▼ on layer 2: it becomes layer 3, and in Biomes > `1. Showcase hills` > Layer Rules, the rule that showed
     it now names layer 3, so the ground looks the same. Undo restores both in one step.
3. **Biomes.** Open it: **Biome Source** (Procedural / Painted) and `1. Showcase hills`. Open the biome: Name, Debug
   Color, **Layer Rules (2)** and **Scatter Rules (1)**.
   - Turn on Tools > **Show Biomes**, then change **Debug Color**: the mound's debug colour follows.
   - Open a layer rule: Layer (a combo of the layers by number and material), Weight, Min/Max Height, Min/Max Slope,
     Height Blend, Slope Blend. Max Slope cannot be dragged below Min Slope.
   - Open Scatter Rules > `1. rocks`: Id, Model (shows `engine:Models/sphere.obj`), Material Override (shows
     `engine:Materials/rock.skmat`), Prefab, Density (per 100 m²), Min Spacing, Min/Max Height, Min/Max Slope,
     Min/Max Scale, Rotation Jitter, Align to Ground, Collider, Avoid Stamps, Draw Distance, Thinning Start, Max
     Objects, Respawn After. Set **Density** to 60: more rocks appear. Set **Max Scale** to 1: bigger rocks.
   - **Add Rule**, **Add Scatter Rule** and **Add Biome** add entries; ▲ ▼ − reorder and remove them.
4. **Climate.** Open it: **Temperature Noise** and **Moisture Noise** nodes (the same noise fields as in step 1),
   Cooling per Metre, **Grid Size** (1 to 6), the **Biome Grid** (3 × 3 combos, all `1. Showcase hills`) and Border
   Sharpness.
   - Biomes > **Add Biome** (`2. Biome 2`, magenta in Show Biomes). In the grid, set the three cells of the left column
     to `2. Biome 2`: with Show Biomes on, magenta patches appear where the climate is cold.
   - Remove `1. Showcase hills` with its − button: the grid cells that named it now name biome 1, the old biome 2.
     Undo restores both.
   - Set Grid Size to 2: the grid becomes 2 × 2 and keeps the top-left cells.
   - Set Biome Source to Painted: Climate shows "the climate is not used..." until you set it back.
5. **Terrain Asset.** Hover the section title: the tooltip explains the `.skterrain` file. With no asset yet, it offers
   **Create Terrain Asset**. Press it: the section then names the linked asset.
6. **Stamps.** Press **Add Stamp** twice, select the first row: ▲ ▼ buttons next to Remove move it in the list (undoable).
   The selected stamp shows **Priority** (-100 to 100) after Falloff. Set Footprint to Prefab: a **Prefab** picker
   appears.
7. **French.** Preferences > Language > Français: every label, tooltip, combo value (step kinds, noise types,
   biome source) and button of these sections is in French.
8. **Narrow dock.** Make the Properties window as narrow as the dock allows, with everything open: rows stack, no
   horizontal scroll bar appears.
9. **Save.** Save the scene, reopen it: the recipe, layers, biomes and climate keep your edits.
10. **Automated.** `.\gradlew.bat :test --tests "*TerrainInspector*" --tests "*ComponentInspectorCoverageGuardTest"`
    (the showcase test draws `[Terrain] Hills` headless with every node open and checks that drawing alone records no
    edit).
