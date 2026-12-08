# REN-53: mesh LOD bias and thresholds in the editor: what the engine needs first

REN-53 (from the QA-20 gap list) asks for an editor surface for `render/lod/ScreenErrorLod.kt`: an LOD bias and thresholds in the render settings, and per model. skate-editor picked it up on 2026-12-08. The editor work can't start yet: the engine has no value for it to edit.

## What the engine has today

- `ScreenErrorLod` is a pure helper. It takes `maxPixelError` as a parameter and holds no settings.
- It has two callers, both with compile-time constants:
  - `TerrainLod`: `PIXEL_ERROR = 2f`, `HYSTERESIS = 0.5f`. `TerrainRenderer.drawChunks` also has a `lodBias` parameter, but only shadows pass it (`1`).
  - `WaterLod`: `MAX_PIXEL_ERROR = 2f`.
- **Models have no mesh LOD.** `RenderComponent` and `ModelImportSettings` have no LOD chain, and nothing selects a coarser mesh for a model. The only mesh LODs are foliage types' (`FoliageType.lods`, `minScreenSize` per LOD, chosen by `VegetationLod`, not `ScreenErrorLod`). Foliage types are edited in their `.skfoliage` files.

A field in Render Settings would therefore change nothing.

## What the editor needs from REN (NEEDS REN)

1. **A runtime setting**, for example `object LodSettings { var pixelErrorScale = 1f; var bias = 0 }` in `engine/render/lod`. `TerrainLod` and `WaterLod` would read `PIXEL_ERROR × pixelErrorScale` instead of the constants, and add `bias` to the selected level, clamped to the coarsest. Hysteresis would scale with it.
2. **Where it is saved:** the project's graphics settings, beside shadow and texture quality. Its quality-tier defaults (for example Low ×2, High ×1) are REN's call.

Once 1 exists, the editor part is small:
- the value in `Project` and in `GraphicsSettings.applyToEngine()`;
- a row in **Project Settings › Graphics**;
- a command for undo;
- EN and FR strings;
- tests.

## Questions for the human

1. **What does "per model" mean?** Recommended: (a).
   - **(a) Recommended:** drop it from REN-53. Models have no mesh LODs, and foliage types already have per-type LOD sizes in their `.skfoliage`. REN-53 becomes the project-wide bias and threshold for terrain and water.
   - (b) A per-object LOD bias on `TerrainComponent` and `WaterComponent`, as well as the project-wide one.
   - (c) Real mesh LODs for models: LOD models per `RenderComponent` or in the import settings, picked with `ScreenErrorLod`. That is a new REN feature with its own design, not an editor task.

## Decision (2026-12-08)

The lead chose **(a)**: REN-53 has no per-model part. It is the project-wide LOD bias and threshold for terrain and water only. The editor work waits for **REN-76** (REN's `LodSettings`); skate-editor picks REN-53 up again once REN-76 lands.
