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
from skate-ecs. Until it lands, only the automated checks below apply. Placement modes `Terrain` and `Mesh` are
covered in the 38b and 38c sections.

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

## 38b: vegetation on terrain

Two ways to put plants on terrain:
- **Scatter rules:** a terrain biome scatter rule can name a `Foliage Type` (`engine:foliage/grass` or a
  `.skfoliage`) instead of a model or a prefab. Its items are then drawn as vegetation: grass that sways and thins
  with distance, or trees with LODs and shadows. They come and go with the terrain chunks when the terrain streams.
- **Patches:** a Foliage patch with Placement `Terrain` stands on the terrain under it.

**Before you start:** the terrain inspector's scatter rules don't show `Foliage Type` yet; that needs the editor row,
requested from skate-editor. Until it lands, only step 3 and the automated checks apply.

1. (Needs the editor row.) On a procedural terrain, open a biome's scatter rule. Clear its Model, set Foliage Type to
   `engine:foliage/grass`, Density 300 and Min Spacing 0.5.
   - Expected: the biome is covered in swaying grass that thins out with distance. Neighbouring biomes without the
     rule have none, with a soft border.
2. (Needs the editor row.) Give the terrain Streaming `On` and fly the camera across it.
   - Expected: the grass appears and disappears with the terrain chunks around the camera.
3. Add a Foliage patch above the terrain (Foliage component, see 38a) and set Placement to `Terrain`.
   - Expected: the plants sit on the ground, following hills, whatever the patch object's height.
   - Moving the patch off the terrain removes them. Sculpting or rerolling the terrain places them again on the new
     ground.

Automated: `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.vegetation.TerrainFoliageTest"`
- foliage rules make one patch per chunk at the terrain position, kept until the chunks change, dropped when they
  go;
- scatter models skip foliage rules;
- `Terrain` placement stands on the height field, and nothing is placed outside the terrain.

## 38c: vegetation on meshes

A Foliage patch with Placement `Mesh` stands on static colliders: floors, roofs, ledges, rocks. Its area is a box
under the patch object, from 1 m above it down to `Area Height` below it.
- `Surfaces` `Top` puts plants on the first static surface each ray meets. `All` puts them on every level: a roof
  and the ground under it.
- Dynamic and kinematic bodies and characters are not surfaces: plants grow through them, on the ground below.
- Slopes steeper than `Max Slope` stay bare.
- Moving or editing a surface bakes the patch again half a second after you let go, never during the drag.

**Before you start:** as in 38a, the Foliage component needs the ECS registration to show in Add Component. The
placement cache file and the "Rebake" button need the editor (requested from skate-editor). Until then, a `Mesh`
patch bakes each time the scene loads, which takes a few frames for a large patch.

1. Open a scene with a static floor (a box with a Rigid Body of mass 0 and a Box Collider, scaled to 20 × 1 × 20)
   and a static box of 4 × 4 × 4 m standing on it. Create an empty object 6 m above the floor and add a **Foliage**
   component. Set Placement to `Mesh`, Area Height to 10, and Area Size to 8 × 8, so the area covers part of the
   box.
   - Expected: grass covers the floor and the top of the box. There is none on the box's sides.
2. Set Surfaces to `All`.
   - Expected: no visible change for a solid box. Make the box a table instead (a thin static top on four static
     legs) and grass also grows on the floor under the tabletop.
3. Drag the box across the floor with the gizmo, hold it still for a moment, then let go.
   - Expected: the grass doesn't change while you drag. About half a second after you stop, it grows again on the
     box's new place, and the old place is grass-covered floor.
4. Add a dynamic crate (Rigid Body mass 5, Box Collider) inside the patch area, then move the patch a little to
   bake it again.
   - Expected: no grass on the crate's top; grass grows on the floor under it.
5. Press Play.
   - Expected: the same plants in the same places as in edit mode.

Automated:
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.ecs.systems.FoliageMeshPlacementTest"`: the real
  Bullet world, with a scene that never starts:
  - static colliders answer raycasts in edit mode;
  - `Top` and `All`, with a dynamic crate skipped;
  - no bake during a drag, and a bake 0.5 s after it ends;
  - the cache loads without a ray, and a stale cache in Play is baked again with one warning;
  - "Rebake" ignores the cache.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.vegetation.PhysicsSurfaceProbeTest"`:
  - which hits count (dynamic, kinematic, character, downward);
  - the cache format round trip, and stale, missing or truncated files;
  - the stable hash.

## 38d: far trees as impostors, foliage assets, density masks

What changed:
- **Foliage types by GUID:** a layer's `Foliage Type` can be a `.skfoliage` GUID or path. Editing the file updates
  the patches using it within a second.
- **Trees are no longer black:** the bundled trees (`engine:Data/Foliage/tree_round.skfoliage`, `tree_pine`, `bush`)
  draw lit. They are white for now: their bark and leaf colours need a fix in the model loader (requested from
  skate-assets).
- **Impostors:** the first time a tree type is used in the editor, the editor bakes its far view next to it
  (`<name>.skfoliage.impostor.png`). Far trees then draw as flat cards that turn with the camera, cross-fading from
  the last mesh LOD.
- **Density masks:** a grey PNG per layer at `<scene>.foliage/<entity guid>/<layer>.png` (white: full density,
  black: none) thins the layer.

**Before you start:** as in 38a, the Foliage component needs the ECS registration. Masks need the scene's path, which
the editor must give the foliage system (requested from skate-editor), and painting them is the editor's paint tool.
Until then, only steps 1 to 3 apply.

1. Add a Foliage patch of 60 × 60 m with one layer: Foliage Type `engine:Data/Foliage/tree_round.skfoliage`,
   Density 3, Min Spacing 6.
   - Expected: lit white trees with a trunk and a round canopy, swaying in the wind. The trunks are not black.
2. Fly the camera slowly away from the patch, to about 300 m.
   - Expected: a couple of hundred metres away, the far trees become flat cards that still look like the trees. They fade in
     without a pop and keep facing the camera as you circle round. Their shadows stop at that distance.
3. Copy `tree_round.skfoliage` into the project's `Assets`, use the copy as the layer's type, and change its
   `cullScreenSize` to `0.02` in a text editor.
   - Expected: within a second, the far trees disappear sooner. A file `tree_round.skfoliage.impostor.png` sits next
     to the copy.
4. (Needs the scene path from the editor.) Save a 16 × 16 grey PNG, black on its left half and white on its right
   half, as `<scene>.foliage/<patch guid>/0.png` next to the scene file.
   - Expected: within a second, the left half of the patch loses its plants and the right half keeps the same ones.

Automated:
- `tools/herdr/build.sh gpu --tests "com.pafoid.skate.engine.render.vegetation.ImpostorGpuTest"`: in the main scene,
  - the round trees draw lit (no near-black pixels);
  - the baker writes an atlas of 8 covered views with matching normals;
  - a patch of impostor-only trees draws lit.

  The images are `build/ren38/round-trees.png`, `impostor-trees.png` and `tree_round.impostor.png`.
- `tools/herdr/build.sh test --tests "com.pafoid.skate.engine.render.vegetation.*" --tests "com.pafoid.skate.engine.ecs.systems.Foliage*"`:
  - the impostor is the LOD after the last mesh LOD, never casts, and is culled at the cull size;
  - a changed type is prepared again;
  - framing and view selection, and edge dilation;
  - masks thin in proportion and only remove plants;
  - a painted mask file thins its patch;
  - the sidecar cache store writes next to the scene, and never in an exported game.
