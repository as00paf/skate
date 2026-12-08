# REN-76: project-wide LOD setting for terrain and water, how to test

`LodSettings` (`engine/render/lod`) is the LOD value that REN-53's render settings will edit. `TerrainLod` and
`WaterLod` read it every frame instead of their fixed 2-pixel threshold:
- **Error scale:** multiplies the screen-space error allowed before a coarser level is used. Above 1, terrain and water
  coarsen sooner; below 1, they keep detail further away. Terrain's hysteresis scales with it.
- **Bias:** moves every chunk that many levels coarser (positive) or finer (negative), clamped to the levels that
  exist.

Both follow the graphics quality until the editor overrides them:

| Quality | Error scale | Bias |
|---|---|---|
| Low | 2 | 0 |
| Medium, High | 1 (as before) | 0 |
| Ultra | 0.75 | 0 |

**Before you start:** there is no editor control for the scale or the bias yet; that is REN-53 (skate-editor). Only
the quality tiers can be tried by hand.

1. Open a scene with a large procedural terrain. On its Environment, tick **Streaming Stats**: the panel at the
   top-left of the game view shows `triangles N`, the terrain triangles drawn last frame. Set the project graphics
   quality to **Medium**, then put the camera high above the terrain, looking across it, and note `N`.
   - Expected: the same count as before REN-76 for the same view.
2. Set the graphics quality to **Low** without moving the camera.
   - Expected: `triangles` drops clearly. Distant terrain looks coarser, starting closer to the camera. Water, if the
     scene has some, also turns coarser further out (it has no counter).
3. Set it to **Ultra**.
   - Expected: `triangles` is higher than at Medium.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.lod.LodSettingsTest"`:
- tier defaults, overrides and their limits;
- a larger or smaller error scale changes the terrain level at the same distance, and the scaled hysteresis keeps
  the current level;
- the water level follows the scale and the bias, clamped to the levels that exist;
- both read `LodSettings` when no value is passed.
