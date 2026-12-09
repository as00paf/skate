# EDT-96: terrain biome, layer-rule, scatter-rule and climate inspectors

The terrain inspector's **Layers**, **Biomes** (each with **Layer Rules** and **Scatter**) and **Climate** sections, and **Show biomes** under **Tools**, came with REN-51 and EDT-92. EDT-96 completes them:
- **Add Scatter Rule** gives each new rule an id no other rule of the terrain uses, such as `scatter-3fa21c`. It used to be `rule1`, `rule2`... per biome, so two biomes could share a seed and their taken items.
- Two rules with the same id show a warning under **Id**.
- Saving the scene also saves these settings into the terrain's asset. Before, a terrain linked to an asset got the asset's older settings back when the scene was reopened.

## A. Editing and undo

1. Open a scene and add a **Terrain** (or select one). Expand **Layers**, **Biomes** and **Climate**.
2. **Layers:** add a layer, pick a material, change **Tiling** and **Triplanar**. Each change shows in the viewport; **Ctrl+Z** undoes it.
3. **Biomes:**
   - Rename biome 1 and change its colour.
   - Under **Layer Rules**, add a rule and change its layer, height and slope bands.
   - **Ctrl+Z** undoes each edit, and each finished drag is one step.
4. **Tools › Show biomes:** the viewport colours the ground by biome, using the colours you set.
5. **Climate:** change **Lapse Rate**, **Grid Size** and a grid cell. With **Show biomes** on, the biome map changes. Ctrl+Z restores it.

## B. Scatter rule ids

1. In a biome's **Scatter**, click **Add Scatter Rule** twice. The ids are `scatter-` followed by six random characters, and they differ.
2. Remove one and add another: the new id differs from the removed one.
3. Type the id of a rule in another biome into a rule's **Id**. A warning appears under the field: "Another scatter rule of this terrain has this id...". Change it back: the warning goes.

## C. Saved in the terrain asset

1. Give the terrain an asset: **Asset › Create terrain asset** (or sculpt a stroke).
2. Change a biome name, a layer rule, a scatter rule and the climate, then press **Ctrl+S**.
3. Close the scene (or the project) and reopen it. Every change is still there.
4. In the project's `Assets/Data/<name>.skterrain/terrain.json` the new values are present.
5. Make a change, then close the project without pressing Ctrl+S (closing saves changed scenes). Reopen: the change is there.

## Covered by tests

- `TerrainScatterIdTest`: new ids are unique across every biome, never reuse a removed id, and duplicates are detected.
- `TerrainSettingsSaveTest`: layer, biome, layer-rule, scatter-rule, biome-source and climate edits are written to a real asset and applied to a fresh terrain. Unchanged and unlinked terrains are not rewritten, and nested terrains are found.
- `SaveSceneTerrainAssetsTest`: Save Scene saves the terrain assets, and an asset failure is reported while the scene is still saved.
- `TerrainInspectorRenderTest`: every settings field is drawn, including the duplicate-id warning.
- `TerrainInspectorUndoTest`: undo and redo, and the EN and FR labels.
