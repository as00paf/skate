# REN-38: World phase E, vegetation (slice plan)

REN-38 runs REN-29's phase E (`docs/design/REN-29.md` §12): tasks 4, 5, 6, 17 and 11 for REN, with 5 (AST), 18 (PHY),
10b (EDT), 13b (TLG) and 14b (VK) for the other domains. The design is REN-29 §3.2, §3.3, §3.6, §4 and §10. The
human decisions it depends on are already recorded in REN-29 §14 and §15: CC0 trees and bush, procedural grass,
swaying shadows at Medium and above, foliage on meshes now. This note only slices the work and records how the code
maps onto the design. It asks the human nothing new.

## Slices

| Slice | REN-29 task | What | Domain | Depends on |
|---|---|---|---|---|
| 38a | 4 | `FoliageType` (`.skfoliage` JSON), `GrassMeshBuilder`, `FoliageComponent` (FLAT), `FoliagePlacer` + `SurfaceProbe`, `FoliageCell`, `FoliageSystem`, `VegetationLod`, `VegetationRenderer`, `VegetationPass` (colour, picking, shadows with the §14.7 quality rule), stats | REN | none |
| 38b | 6 | `ScatterRule.foliageType`, `HeightFieldSurfaceProbe` (`TERRAIN` placement), biome vegetation, terrain foliage cells streamed with the terrain chunks | REN | 38a |
| 38c | 17 | `PhysicsSurfaceProbe` (`MESH` placement), budgeted bake, placement cache and its surface signature, rebake after edits | REN | 38a (PHY task 18 turned out not to be needed, see 38c notes) |
| 38d | 11 | `ImpostorBaker` and the far impostor LOD | REN | 38a, AST bake hook |
| AST | 5 | `.skfoliage` asset type (GUIDs, import, thumbnails, hot reload), density mask sidecars, bundled CC0 trees, bush and water textures | AST | 38a schema |
| PHY | 18 | Static and kinematic colliders kept in the physics world in edit mode, without stepping | PHY | none |
| ECS / EDT | 10b | `FOLIAGE` in Add Component (`ComponentType`), foliage inspector, paint tools | ECS, EDT | 38a |
| TLG | 13b | Showcase "Nature" part 2, `docs/vegetation.md` | TLG + REN | 38a to 38c, AST 5 |
| VK | 14b | Vulkan parity of the vegetation pass | VK | 38a |

## 38a: implementation notes (where the code differs from, or details, REN-29)

- **Placement is its own pure placer.** REN-29 §4.4 has `ScatterPlacer` take a probe. The REN-28 `ScatterPlacer` reads
  terrain chunk heights directly, and its seed streams are already saved in projects. So foliage gets
  `FoliagePlacer`, which follows the same rules: a jittered grid at `minSpacing`, 8 draws per grid point whatever is
  rejected, and a seed per layer and cell (`"<seedName>/<layer>/<cx>,<cz>"`). It takes a `SurfaceProbe`.
  Terrain scatter stays as it is. 38b only adds `foliageType` to scatter rules.
- **Placement runs in `FoliageSystem`** (an ECS system, like `TerrainSystem`): it needs the project seed. It places
  16 cells per update over all patches. The old cells keep drawing until the new set is complete. It runs in edit
  mode and while paused.
- **Grass mesh:** blades with 5 vertices and 3 triangles each, double-sided. The vertex colour alpha is the height in
  the clump, which the `GRASS` wind profile reads. It is uploaded through `VAOLoader`, so instanced inputs work, and
  cached per `GrassParams`.
- **Shader:** under `INSTANCED`, the mesh shader now reads the instance parameters:
  - **tint:** brightness and hue, scaled by `uFoliageTint`;
  - **random:** grass density falls off with distance in the vertex shader, over `uFoliageFade` = (start, end);
  - **LOD fade:** a screen-door dither. An incoming LOD has fade 0..1. An outgoing one has −1 − fade and keeps exactly
    the pixels the incoming one drops.

  Terrain scatter passes tint 0 and fade 1 and uses the INSTANCED variant without WIND, so it is unchanged.
- **Vegetation uses the INSTANCED + WIND variants.** A type without wind uploads profile 0.
- **LOD and buckets:** `VegetationRenderer.update` runs once per frame, triggered by the first of shadow collection,
  picking or the colour pass.
  - Each instance keeps its LOD, with 10 % hysteresis. The last LOD is drawn down to `cullScreenSize` until
    impostors exist (§4.3).
  - Mesh instances go into one stream batch per patch × layer × LOD × part.
  - Grass cells keep a static batch each.
- **Shadows:**
  - Meshes cast one LOD coarser. Instances at LOD ≥ 2 and grass never cast.
  - The signature hashes each instance's shadow LOD.
  - At Medium and above, the WIND shadow variant draws and the wind clock is mixed into the signature. At Low, the
    rest-pose variant draws and the clock is left out (§14.7). The quality comes from `PostProcessConfig.quality`.
- **Grass distance per quality:** Low 35 m, Medium 60 m, High 80 m, Ultra 100 m. Grass thins out from half of that
  distance.
- **Not in 38a:**
  - `TERRAIN` and `MESH` placement (38b, 38c): `FoliageSystem` places nothing for them yet.
  - Density masks (AST sidecars).
  - Colliders on foliage types: the field is in the schema, and 38b wires it with the scatter colliders.
  - Alpha-tested shadows for `MASK` leaves: instanced shadow draws don't bind materials. Neither do terrain scatter's.
  - GUIDs for `.skfoliage`: they are read by path until AST task 5.

## 38b: implementation notes

- **`ScatterRule.foliageType`:** a rule with a `.skfoliage` is vegetation. It is drawn by the vegetation pass and is
  never a scatter model (`TerrainScatterRenderer` skips it, even with a model set) or an entity. A biome's rules
  are its vegetation, so biome blending and soft borders come from REN-28 placement unchanged.
- **One patch per resident chunk (`TerrainFoliage`):** foliage on terrain streams with the chunks.
  - A chunk's cell is rebuilt when its scatter list, its remembered scatter state (taken or destroyed items) or the
    terrain position changes.
  - It is dropped when the chunk leaves.
  - Mesh LOD buckets are therefore per chunk rather than per type over the whole terrain: more draws on a big
    terrain, but no full rebuild when streaming moves the ring.
- **`FoliagePlacement.TERRAIN`:** `HeightFieldSurfaceProbe` samples the height field and normal of the first
  enabled terrain that contains the patch origin. The patch is placed again when that terrain is rebuilt
  (`runtime.version`) or moves. Outside every terrain it places nothing.
- **Not in 38b:**
  - Colliders for foliage rules: scatter colliders are PHY's `ScatterCollider3D`, which reads `rule.model`. It
    should read the foliage type's collider: NEEDS PHY.
  - The scatter rule inspector row: NEEDS EDT.

## 38c: implementation notes

- **PHY task 18 is not needed for raycasts.** `PhysicsSystem` already keeps static bodies in the world in edit mode,
  and `PhysicsFrameSystem` moves them after transform edits. `FoliageMeshPlacementTest` proves both with the real
  Bullet world and a scene that never starts.
- **`PhysicsSurfaceProbe`** casts `raycastAll` from the top of the area box (patch height + 1 m) to its bottom
  (patch height − `areaHeight`).
  - Skipped hits, which the ray goes through: dynamic and kinematic bodies, `CharacterBody3D`, and downward normals.
    Static follows `BodyDescription`'s rule (static type, mass 0, or a static-only collider such as a mesh) without
    building the shapes.
  - `TOP` keeps the first remaining hit. `ALL` keeps every one. Slopes stay the placer's job.
- **Budget:** `MESH` cells are placed under 2 ms of main-thread time per update over all patches, with at least one
  cell per update. `FLAT` and `TERRAIN` keep the 16-cell budget.
- **Surface signature:** the static objects overlapping the area box (a box `overlap` query), sorted by GUID. For
  each one it hashes:
  - the world matrix;
  - the body type and mass;
  - every collider's class and value hash (all colliders are data classes over floats, vectors and lists, so the
    hash is stable).

  The signature is part of the patch key.
- **Rebake after edits:** a changed `MESH` key must hold for 0.5 s before a bake starts, so nothing bakes during a
  drag. The first placement does not wait. `FoliageRuntime.rebakeRequested` (for the EDT "Rebake" button) bakes at
  once and ignores the cache.
- **Placement cache:** `FoliagePlacementCache` stores the cells in a small binary format (`SKFC`, version 1).
  - Key hash: FNV-1a 64 of the key's data-class text, which holds no identity or enum hash codes.
  - With a `FoliageSystem.cacheStore`, each finished bake is written, and a patch's first placement loads the cache
    when its hash matches, without casting a ray.
  - A missing or stale cache while the scene runs is baked again under the same budget, with one warning per patch.
  - `FoliageCacheStore.directory { folder }` reads and writes `<folder>/<guid>/placement.bin`, and
    `FoliageCacheStore.folderFor(sceneFile)` gives `<scene>.foliage`.
- **Not in 38c (other domains):**
  - Setting `cacheStore` to the open scene's folder: NEEDS EDT. The engine does not know the scene file.
  - The "Rebake" button: NEEDS EDT.
  - Packing `<scene>.foliage/` into exported games, with a pack-backed store: NEEDS AST.

  Until those land, `MESH` patches bake on load, in edit mode and in Play, under the 2 ms budget, and without a
  warning (there is no store to miss).
