# REN-38: Vegetation (World phase E), how to test

REN-38 runs in slices (see `docs/design/REN-38.md`). This page grows with each one.

## 38a: grass, bushes and trees on flat patches

A **Foliage** component draws a patch of plants over a rectangle centred on its object. The rectangle is
10 × 10 m by default, and only the object's position and yaw count. By default it has one layer of built-in grass.
- **Layers:** up to 8, each one a kind of plant with its own density, spacing, scale range and yaw jitter.
- **Kinds of plant:** a layer's `Foliage Type` is either the built-in grass (`engine:foliage/grass`) or a
  `.skfoliage` file. A `MESH` type gives trees, bushes or rocks with up to 3 LODs.
- **Placement:** seeded from the object's name (or `Seed Name`). The same patch always grows the same plants, and
  `Seed Offset` rerolls it.

How it draws:
- Grass sways in the scene wind and thins out with distance. The distance depends on the quality setting: Low 35 m,
  Medium 60 m, High 80 m, Ultra 100 m.
- Trees switch LOD with distance, cross-fading over 0.3 s, and cast shadows. At Low quality their shadows stay still
  while the trees sway.
- Clicking a plant selects its patch.

**Before you start:** Add Component doesn't offer Foliage yet. That needs the ECS registration, which is requested
from skate-ecs. Until it lands, only the automated checks below apply. Placement modes `Terrain` and `Mesh` come in
slices 38b and 38c; until then they place nothing.

1. Open a scene with a floor and an Environment with some wind (Wind Speed 3 m/s or more). Create an empty object
   at the floor's height, at (0, 0, 0), and add a **Foliage** component.
   - Expected: a 10 × 10 m lawn of grass tufts appears around the object, swaying in the wind.
2. Set Area Size X and Z to 30, then move and rotate the object with the gizmo.
   - Expected: the patch grows, then follows the object a moment after each change. The plants stay the same
     relative to the patch.
3. Change `Seed Offset` to 1.
   - Expected: other plants grow in other places. Set it back to 0 and the first set comes back.
4. Move the editor camera away from the patch.
   - Expected: the grass thins out and is gone at about 60 m (Medium quality).
5. Save this file as `Assets/tree.skfoliage` in the project:

   ```json
   { "kind": "MESH", "lods": [ { "model": "engine:Models/cube.obj", "minScreenSize": 0.05 } ],
     "wind": { "profile": "TREE", "stiffness": 0.5, "flutter": 0.5 } }
   ```

   Then add a second layer to the patch with Foliage Type `Assets/tree.skfoliage`, Density 3, Min Spacing 4, and
   Scale 0.8 to 1.2.
   - Expected: grey cubes stand among the grass and cast shadows.
   - Set the project quality to Low: the cubes' shadows stop swaying.
6. Click a tuft or a cube in the viewport.
   - Expected: the patch's object is selected.
7. Save the scene, reopen it, and press Play.
   - Expected: the same patch, with the same plants, in edit mode and in Play.

Automated:
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.vegetation.*" --tests "com.pafoid.skate.engine.ecs.systems.FoliageSystemTest"`:
  - `.skfoliage` JSON round trip;
  - the grass clump mesh;
  - LOD selection with hysteresis;
  - deterministic placement per cell and layer, slope rejection, and every-level placement;
  - patches placed over frames and replaced after edits;
  - grass and tree draws, cross-fades, shadow casters and signature, picking, freed buffers;
  - quality rules.
- `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.vegetation.VegetationGpuTest"`: renders a
  grass patch and a patch of cube "trees" in the main scene. The images are in `build/ren38/`.
