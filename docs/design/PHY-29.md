# PHY-29 — Destruction system (design note)

Status: **revision 3, APPROVED by the human on 2026-11-18** (answers in §16). Implementation starts with slice 29a.

History:
- Revision 1 (2026-11-17): pre-fractured pieces only; eight open questions.
- Revision 2 (2026-11-18): records the answers; adds runtime fracture (algorithm, cost budget, determinism, slices
  29l–29o); the editor generator (29h) reuses the runtime algorithm offline.
- Revision 3 (2026-11-18): records the answers to Q9–Q12. Runtime fracture keeps an anchored base piece (§6.4.5) and
  pieces can break again, bounded by a depth limit and piece budgets (§6.4.6). The base piece is rebuilt from the
  saved seed and impact point after a load or for a late joiner (§9, §10).

Task (GameEngine.md, Physics, human on Discord 2026-11-17): "plan a destruction system (fractured meshes,
pre-fractured vs runtime, debris pooling and lifetime, damage thresholds, effects and audio hooks, network and
save-state concerns with REN-37's remembered props). Design note `docs/design/PHY-29.md` with sliced tasks; ask for
approval before code." Done when the note is approved and its slices are in the backlog.

Reviewers: skate-gameplay (§5 damage, GPL-24), skate-render (§6.3 debris rendering, §9 scatter records), skate-assets
(§6 `.skfracture`), skate-online (§10), skate-audio (§8), skate-editor (§11).

All paths are relative to `src/main/kotlin/com/pafoid/skate/` unless they start with `src/test/` or `docs/`.
**NEW** marks a file or type that does not exist yet.

## Implementation status

- **29a (done, 2026-11-25):** `physics3d/ContactImpulse.kt` (one impulse on Bullet, Jolt and Simple, `ContactImpulseParityTest`);
  `DestructibleComponent` (+ `DestructionMode`, `FractureSource`); `DestructionSystem` (impacts, own integrity, break queue of 4 per
  step, `REMOVE`, `SWAP`); `physics3d/destruction/DestructionService` (`damage`, `breakNow`); `DestructibleDamaged` and
  `Fractured` events. Choices made while building it:
  - The §4.2 runtime state lives inside `DestructionSystem` (identity maps), not as a component.
  - Until 29c, `SHATTER` breaks like `REMOVE`, and so does a `SWAP` whose prefab can't be loaded (warned once per prefab);
    `Fractured.mode` reports what actually happened.
  - A swapped-in prefab takes the prop's body pose (not last frame's interpolated Transform) and gets its velocities once
    `PhysicsSystem` has created its body.
  - `FollowCameraComponent.impactShakeImpulse` (150 N·s) checked against the new measure: it is the skater (180 kg) hitting
    a wall at ≈ 0.8 m/s, about what Bullet reported before, so it stays.
  - Open: registering `DestructionSystem` in `Engine.kt` with the prefab resolver (ECS); physics events are not yet
    bridged to scripts (SCR).

- **29b, PHY half (done, 2026-12-07):** `physics3d/destruction/FractureData.kt` (the §6.1 schema: `model`, `interiorMaterial`,
  pieces with `meshPart`, `partIndex`, `hull` ≤ 64 points, `center`, `volume`, `anchored`; `massOf` by volume share),
  `FractureFormat` (JSON encode/decode, refuses a newer `version`), `PrefracturedImport.build(model, reference)` (one piece per
  mesh part; `PrefracturedImportTest`). Choices made while building it:
  - Mesh part names were already kept (`MeshPart.name`, node transforms baked into the vertices), so no AST import change.
  - `partIndex` is stored next to `meshPart` for models whose parts are unnamed.
  - Volume and centre come from the closed surface (vertices welded at seams first); an open part falls back to its
    bounding box and is listed in `Result.approximated`; a part with fewer than 4 distinct points is skipped (`Result.skipped`).
  - Anchored pieces: by default a part whose name contains "anchor"; the caller can pass its own rule (the 29f inspector
    can toggle it).
  - Open (AST): the `.skfracture` file type in the registry, packing and hot reload, loading through `FractureFormat`;
    (EDT/AST) an asset-browser action "Create fracture data" on a model that calls `PrefracturedImport` and saves the file.

- **29d (done, 2026-12-07):** `DestructionService.explode(position, radius, damage, impulse, type, layerMask)` on
  `DestructionSystem`, through `PhysicsSystem.queries` (new constructor argument `queries`); `explosionFalloff`;
  `DestructionExplosionTest` (Bullet and Jolt), `ExplosionFalloffTest`. Choices made while building it:
  - The query sphere is a capsule with no straight part (there is no sphere `ColliderShape`; every backend accepts it).
  - Falloff is measured to each object's origin (its body's current position): a large object whose origin is outside
    the radius takes nothing, even when the sphere touches it.
  - Pushed: dynamic, non-trigger rigid bodies and characters, away from the centre (straight up at the centre). Damaged:
    destructibles, through `damage` (so `DestructibleDamaged` with type `explosion`, and the usual break queue).
    Static and kinematic bodies are neither pushed nor reported unless they are destructible.
  - The result lists the objects pushed or damaged, nearest first.
  - Open (ECS): pass `queries = { physicsSystem.queries }` when registering `DestructionSystem` in `Engine.kt`.
  - 29c (SHATTER, `DebrisSystem`) waits on REN-32 per-part visibility (or a one-model-per-piece fallback in
    `FractureData`) and on AST-61 for loading `.skfracture` files.

- **29l (done, 2026-12-07):** `physics3d/fracture/RuntimeFracture` (pure, deterministic): welds and validates the input
  (closed, ≤ 4096 triangles), places sites (anchor first, half near the 1 mm-quantized impact, half uniform, minimum spacing),
  clips each Voronoi cell nearest plane first with capped cuts (`MeshClipper`, `CapTriangulator` with hole bridging),
  welds and splits islands, drops dust under 0.5 %, and gives each piece its mesh, centroid, volume and ≤ 32 hull
  points; `RuntimeFractureTest`. Choices made while building it:
  - Determinism: its own SplitMix64 generator, cube root by Newton's method, double math limited to `+ − × ÷ sqrt`, hashed
    collections used only for lookups. The test pins identical output for the same input and a different cut for another seed.
  - Hull: not quickhull, but the extreme points along the 26 axis and diagonal directions, then farthest-point samples, up
    to 32. All are on or near the hull, which is enough for a debris collider.
  - Each cell is welded at 1e-5 m (on float-rounded positions) before validation, so a piece passes the same watertight
    check when it is fractured again (§6.4.6); plane distances snap at twice that.
  - `Request.anchor` is the §6.4.5 extra site (counted in `pieces`); its largest island is the base piece. Choosing the
    anchor point (support side, raycast) stays with 29o.
  - **Cost: over budget.** The benchmark (2028 triangles, 12 sites) measured 7 ms best and 11 to 16 ms median on the shared
    build host, against the 4 ms budget. About 124 clips per fracture touch about 107k triangles: every cell starts from the
    whole mesh, and caps need the whole surface near each cut. Still well inside the 100 ms fallback (§6.4.3) on a worker.
  - **PHY-50 speed pass (2026-12-08): within budget, output unchanged bit for bit.** `RuntimeFractureTest` pins a hash of
    15 fractures taken from the 29l code. Measured on the shared build host, warmed: the benchmark median went from 9 to 14 ms
    to 2.7 to 3.4 ms depending on host load; interleaved with the 29l code in one JVM, a fracture takes 0.41 of the time.
    The 29l benchmark also mostly measured the JIT: after 10 warm-up fractures, its first 30 timed runs were still
    interpreted (10 to 15 ms). It now warms up for 100 fractures, the steady state a worker reaches after its first breaks.
    What changed:
    - Each cell first drops the triangles its clips would only discard whole: strictly inside every plane before one they
      are strictly outside of. Such a triangle is never cut and never borders a cap, so no clip result changes.
    - The cell is clipped in place: triangles stay in a linked list in surface order and a clip rewrites only the ones it
      cuts or removes (a cut triangle's pieces take its place, caps go last). Before 50, every clip copied the mesh.
      Points are numbered by first use only at the end, which is the numbering the copies produced. A plane with no live
      point outside returns before the triangle walk, and dead points are compacted away once they outnumber live ones.
    - The corner pool, the clipper and its buffers are kept per worker thread (`ThreadLocal`, a few MB), cleared before
      use. The pool goes back to the input's corners after each cell, so it stays in cache. Hash maps that boxed their keys
      became open-addressing tables, and clearing the cut table is free (per-entry stamps).
    - The weld is done while numbering the finished cell, and the ear clipper walks a linked ring instead of copying the
      polygon at each removal. The hull finds the next farthest point in the same pass that updates distances.

- **29g (done, 2026-12-07):** the `HealthComponent` bridge (§5.3) in `DestructionSystem`; `DestructionHealthTest`. Choices made
  while building it:
  - A health prop's impact, explosion and script damage is published as `HitEvent` (impacts: attacker = the other body's
    object, type `impact`; explosions `explosion`); `integrity` is left alone. The prop breaks on its `DiedEvent`, at the
    last hit's point with the last impact's impulse.
  - Each `DamagedEvent` on a health prop is also published as `DestructibleDamaged` (crack sounds work the same either way).
  - A `HitEvent` from a weapon or script on a destructible without health lowers its integrity (§5.1 item 2).
  - `breakNow` on a health prop sets it dead and publishes one `DiedEvent` (killer null), so score and loot hear of it.
  - Subscription order between `HealthSystem` and `DestructionSystem` is not guaranteed: when `HealthSystem` hears a
    weapon's hit first, the break happens at the prop's position instead of the hit point (both orders are tested).

- **29c, PHY-51 (done, 2026-12-08):** `SHATTER` in `DestructionSystem` (new constructor arguments `debris`, `fractures`,
  `models`) and `ecs/systems/DebrisSystem` (implements `physics3d/destruction/DebrisSpawner`); constants, `ShatterRequest` and
  `DebrisMath` in `physics3d/destruction/Debris.kt`; `CharacterDescription` drops `DEBRIS_LAYER` from character masks.
  Tests: `DebrisSystemTest`, `DestructionShatterTest` (Bullet and Jolt where it matters), `DebrisMathTest`, `DebrisLayerTest`.
  Choices made while building it:
  - REN-32 isn't on master, so each piece shows one mesh part through its own `3dModel(path, listOf(part))` sharing the
    loaded `MeshPart` (no copy, no new files). The fractured model is `models(fracture.model)`, else the prop's own model.
    A piece's part is found by `meshPart` name, by `partIndex` when unnamed. The piece copies the prop's material,
    `materialPath`, texture scale and shadow flags.
  - A piece is a runtime-only top-level object at the piece centre (prop rotation and scale), with a dynamic body and its
    hull as a one-hull `CompoundHullCollider3D`; its look is a child placed at −centre, so shrinking scales the child about
    the centre. Pieces carry the prop's angular velocity and a velocity of linear + ω × r + `breakImpulse` away from the
    break point (straight up for a piece at the point). Mass: the prop's mass by volume share; a static prop's pieces use
    500 kg/m³ of their scaled volume. Minimum 0.05 kg.
  - Anchored pieces are static, go under the prop's parent as "<name> (remains)" on the default layer, and never expire.
  - Budget (`maxActiveDebris`, default High 256): spawning past it evicts settled pieces oldest first, then moving
    pieces smallest first. Settled means under 0.15 m/s and 0.3 rad/s for 1 s; the body then turns kinematic until it
    expires. Lifetime 10 s, shrink 0.4 s, then back to the pool (one per `.skfracture` piece; a pooled object is reused
    only once `PhysicsSystem` has dropped its old body). Pools unused for 30 s are dropped.
  - Spawn caps count per fixed step: breaks before `DebrisSystem` runs in a step, and between frames, count toward it.
  - Layers (§7.3): loose debris is on `DEBRIS_LAYER` (bit 30) with a mask without it; characters' masks drop it. With
    `debrisCollidesWithCharacters` the pieces use the default layer instead (they still skip loose debris, not each other).
  - Falls back to `REMOVE`, warned once: no debris system, runtime fracture (`RUNTIME`, or `AUTO` without a `.skfracture`;
    slice 29o), fracture data missing or empty, or a piece whose mesh part the model lacks.
  - Out of scope: §7.2 persistent pieces (`FracturePiece` has no flag for it); the `DESTROYED`/remains save record (§9).
  - Open (ECS, with ECS-40): register `DebrisSystem` with `cameraPosition` from the camera and `maxActiveDebris` from the
    graphics quality (Low 96, Medium 192, High 256), and pass `debris` (and an asset-manager `models` lookup) to
    `DestructionSystem`. Until then nothing in the editor or game shatters.

- **29f, PHY-52 (done, 2026-12-08):** Destructible inspector (`editor/imgui/components/DestructibleInspector.kt`) and
  `.skfracture` file inspector (`editor/ui/windows/assets/FractureFileInspector.kt`); pure `physics3d/destruction/HullWire`
  (hull wireframe edges, coplanar faces merged) and `BreakPreview` (ballistic piece positions); `FracturePiece.persistent`.
  Tests: `HullWireTest`, `BreakPreviewTest`, `DestructibleInspectorModelTest`, `FractureFileInspectorTest`, a persistent case
  in `DebrisSystemTest`. Choices made while building it:
  - "Break now" in edit mode is a hold-to-preview: while held, the pieces' hulls are drawn as debug wireframes flying from
    the pieces' volume-weighted centre with `breakImpulse` and the scene's gravity (no collisions), looping every 1.5 s.
    Nothing in the scene changes, so there is nothing to undo; the prop itself stays visible under the wireframes. In
    Play mode the button breaks the prop through `DestructionSystem.breakNow` (greyed until ECS-41 registers it).
  - The fields stay the reflected ones (undoable through the inspector's edit tracker); `fracture` now has
    `AssetRef(endsWith = ".skfracture")`, so its picker offers fracture files only. The section adds the fracture status
    (not Shatter / runtime / unreadable / N pieces) and the live debris count (`DebrisSystem.activeCount`).
  - The `.skfracture` inspector edits the anchored and persistent flags (they exclude each other) with Revert and Apply;
    Apply is `SaveConfigFileCommand` (undoable). Hulls, centres and volumes come from the model and are shown, not edited.
    The hull view is a turntable drawn with ImGui lines in the inspector, not in the scene viewport.
  - Persistent pieces (§7.2) are additive in the format (older readers ignore the field). `DebrisSystem` spawns them as
    dynamic pieces on the default layer that are never pooled, expired, culled or evicted. They stay runtime-only:
    saving them would reload the whole model until per-part visibility (REN-32) and the §9 save records exist.

- **29o, PHY-54 (done, 2026-12-08):** the runtime break path: `ecs/systems/RuntimeBreaker` (driven by `DestructionSystem`),
  `physics3d/destruction/RuntimeBreaks.kt` (`DestructionSettings`, `RuntimeBreakMath`, `RuntimeFractureKey`,
  `RuntimeFractureService`), runtime looks and piece bookkeeping in `DebrisSystem` (`PieceMeshUploads` over REN-72's
  `RuntimeMeshPool`), CPU meshes from AST-63's `ModelCpuMeshes`. Tests: `RuntimeBreakTest` (Bullet, Jolt, Simple),
  `RuntimeFractureServiceTest`, `RuntimeBreakMathTest`. Choices made while building it:
  - A SHATTER prop takes this path with `fractureSource = RUNTIME`, or `AUTO` and no `.skfracture`; so does a runtime
    piece breaking again. The prop is marked broken at once (no more damage) and stays solid until its job's result.
  - Jobs run on two shared daemon worker threads; `RuntimeFractureService` keeps at most `maxJobsInFlight` running, first
    breaks before re-fractures, and caches 32 results. The 100 ms fallback counts fixed steps from the job's start; a
    break waiting for a free slot waits without limit, like the §5.4 queue.
  - **Determinism:** the impact point is snapped to the centre of its 5 cm cell in the prop's frame *before* cutting, so
    a cache key is the exact input and a cached result is what a fresh cut would give. The seed comes from the ECS-14
    stream `destruction/<GUID>/0` (a prop breaks once) and carries the piece count in its low 6 bits, because the count
    depends on the overkill, which isn't saved; `fractureSeed` and `fracturePoint` alone then give the same cut.
  - Piece count: `clamp(4 + 8 × excess / maxIntegrity, 4, maxRuntimePieces)`; the maximum is a destructible's integrity
    when first damaged. Health props have no excess (4 pieces).
  - **Base (§6.4.5):** a parent gives the support side towards its origin. Otherwise the support is down (gravity) for
    a static, kinematic or nearly still (< 0.5 m/s) body, confirmed by a ray from the centre that must hit within the
    mesh's lowest point plus 5 % of its height (+1 cm). The mesh extent for that ray comes from the CPU vertices the
    prop's model keeps; without them, support is assumed. The anchor site is computed on the worker from the mesh.
  - With a base, a first-break prop stays in the scene as a **marker**: its `RigidBody3D` and colliders are removed and
    it is hidden, keeping `broken`, the seed and the point. Its remains (static, or kinematic for a kinematic prop) go
    under its parent, placed relative to it. On the first running step after a load, every broken runtime marker is
    hidden again and its base is cut again (support from the parent or gravity, no ray). A prop without a base is
    destroyed as before. A pre-fractured shatter with anchored pieces now also leaves a marker, and its remains come
    back on load the same way.
  - Runtime pieces' looks are uploaded per material slot (one `MeshPart` each, the prop's material of that slot by name,
    the first one for caps) within the frame budget; a piece whose upload waits spawns without a look and gets it on a
    later step. Pooled pieces keep their uploads; they are released when the pool is dropped or the scene changes.
    Without a GPU device (headless, server) pieces have no look.
  - **Re-fracture (§6.4.6):** each runtime piece gets a `DestructibleComponent` one level deeper with the original's
    integrity and impact threshold times its volume share (integrity at least 1). A breaking piece turns to dust
    (`REMOVE`) at `maxFractureDepth`, under the size limit, or past the family budget of 48 runtime pieces per original.
    A broken piece goes back to the debris pool (`DebrisSpawner.release`). Pre-fractured pieces don't break again yet
    (they get no destructible; re-fracturing them needs their `MeshPart` arrays as a mesh).
  - Fixed on the way: 29c's remains under a non-scene parent were placed with world coordinates as their local pose.
  - Open: the seed and point in `FracturedMessage` (with 29j, NET); `DestructionSettings` in the project physics
    settings (today the defaults, passed to `DestructionSystem`); interior material for runtime caps (the first slot).

- **29i, PHY-55 (done, 2026-12-08):** broken props in saves, loads, late joins and scatter streaming. In
  `DestructionSystem` (with small hooks in `RuntimeBreaker` and `DebrisSystem`). Tests: `DestructionSaveTest`, three
  more in `RuntimeBreakTest`. Choices made while building it:
  - **Shown broken, one rule:** any enabled destructible that is `broken` but was not broken by the system (a scene
    file, a save, a scatter item streamed back in with its recorded override) is shown broken at the next running
    step, without debris, `Fractured` or inherited velocities. The scan reruns only when the ECS structure version
    changes. SHATTER: a marker plus its anchored remains (pre-fractured), or its base cut again from seed and point
    (runtime), else removed. SWAP: its broken prefab in place. REMOVE, or a debris piece: removed. This replaces
    29o's first-step rebuild.
  - **`DestructionService.showBroken(target, seed?, localPoint?)`** does the same on demand, for late joiners (NET
    passes the replicated `fractureSeed` and `fracturePoint`). **`breakNow(target, point, impulse = 0, seed = null)`**:
    the impulse is what `Fractured` reports, and the seed replaces the ECS-14 draw for a runtime cut (a server's).
    `Fractured.seed` carries the runtime seed (0 otherwise), for the network message.
  - A runtime break that leaves nothing in the scene (no base, the fallback removal, dust) clears `fractureSeed` and
    `fracturePoint`, so a load shows nothing instead of cutting a base that never existed. `Fractured.seed` still has it.
  - **Game saves:** `DestructionSystem` is a `SaveParticipant`. It writes section `destruction/<scene GUID>` (JSON:
    GUID, `broken`, `integrity`, seed, point, depth) for props it broke or showed broken, and for damaged unbroken ones
    (integrity below its first-seen value). Debris and scatter items are left out. `read` keeps the save. The next
    running step shows the saved broken props broken, restores saved integrity, and gives unlisted props their
    first-seen integrity back. A prop broken since the save can't be mended (warned once): load the scene again first.
    Registering the system with `Engine.gameSaves` is ECS's wiring.
  - **Scatter:** REMOVE and SHATTER without remains destroy the item, so its `ScatterItem` hook records `DESTROYED`. A
    scatter item that leaves something (SWAP, remains) stays as an invisible marker. Its chunk then captures its
    overrides (`broken`, seed, point) as `CHANGED` when it streams out, and the item comes back shown broken. A marker
    that leaves the scene takes its remains (`DebrisSpawner.releaseRemainsOf`) and its swapped-in, runtime-only prefab
    with it, so a reload never doubles them. A damaged scatter item's integrity goes the same way (live overrides).
    Open (REN): a resident scatter item's change reaches the save only once its chunk streams out.
  - Fixed on the way: a break of a static or kinematic prop read its body's velocities, which libbulletjme asserts
    against.

- **Explode on break, PHY-56 (done, 2026-12-08; asked by TLG-46 for the showcase's explosive barrel):**
  `DestructibleComponent` has `explosionRadius` (0 = none), `explosionDamage` and `explosionImpulse`. When such a prop
  breaks (impact, damage, `breakNow`, a health prop's death), `DestructionSystem` calls `explode` from its centre (its
  body's position, else its world position), taken before the prop is removed or swapped. The damage type is
  `explosion`. The prop itself is already broken, so it takes nothing. Neighbours brought to 0 are queued like any
  break, so a row of barrels goes off within a few steps (at most 4 breaks per step). `showBroken`, loads and late joins
  never explode. Network: only the server should run it (NET-01 authority); a client replaying a break with `breakNow`
  would explode too, so NET must skip the explosion's damage on clients or replicate its results. Script access to
  `explode` lives in SCR's `ScriptApi`.

- **29h, PHY-53 (done, 2026-12-08):** the editor fracture generator. `physics3d/destruction/FractureGenerator` (pure)
  runs `RuntimeFracture` on a model's CPU mesh and returns the pieces as an OBJ plus the `FractureData`. The editor
  side: Asset Browser › **Generate Fracture…** on a model opens `FractureGeneratorModal` (pieces 2–32, seed with a
  re-roll, interior material from the model's materials, Keep a Base, a Preview that reports the pieces without
  saving). Generate saves `<model>_fractured.obj` and `<model>_fractured.skfracture` naming it by GUID, one undo step
  (`GenerateFractureCommand`, run by `FractureActionHandler`). Tests: `FractureGeneratorTest`, three more in
  `FractureActionHandlerTest` (a real OBJ through the CPU mesh reader and the engine's model loader). Choices:
  - The impact point is the model's bounds centre (no field yet), so the pieces are evenly sized around the middle.
    `Settings.impact` exists for a later viewport pick.
  - Keep a Base anchors the cell of the anchor site on the bottom face (support straight down, §6.4.5).
  - Each piece is an OBJ object `<model>_piece_<i>`, its faces grouped by `usemtl` with the source's material names
    (the interior material appended when it is not one of them). Assimp splits a piece with several materials into
    several mesh parts of the same name, so `DebrisSystem` now draws every part with a piece's name
    (`DebrisSystem.partsOf`), which also helps multi-material Blender pieces.
  - UVs are written unflipped (`1 − v`): the CPU mesh has the render path's flipped V and the loader flips again.
  - The materials themselves aren't written (no `.mtl`): the pieces get the importer's default material of each name
    until the prop's material override applies (`DebrisSystem` copies the prop's `RenderComponent.material`). Open:
    an `.mtl` or a mapping to the source model's materials.
  - The preview is a text summary (pieces, anchored, smallest and largest volume share, dust). A wireframe preview
    in the viewport would need a scene object; the Destructible inspector's Preview Break shows one once the
    `.skfracture` is picked.

## 1. What exists today

| Area | Code today | What destruction can use |
|---|---|---|
| Collision events | `engine/events/PhysicsEvents.kt` `Collision(self, other, point, normal, impulse)`, published by `PhysicsSystem` once per pair at contact start, on Bullet, Jolt and `SimplePhysics3D` | Impact damage. **But** `impulse` is not the same quantity on every backend: Bullet and Simple report the impulse the solver applied, Jolt an estimate taken in the contact callback before solving (`physics3d/jolt/JoltContacts.kt` `impulseEstimate`). §5.2 fixes this. |
| Queries | PHY-22: `ScenePhysicsQueries` (raycast, shapeCast, `overlap`) as `PhysicsSystem.queries` | Explosions and area damage (§5.1) |
| Shapes | `ColliderShape.ConvexHull`, `CompoundHull`, `Box`, `Capsule`, `Cylinder`; `CompoundHullCollider3D`, `CustomCollider3D` | One convex hull per debris piece; no convex decomposition or fracture tool exists |
| Bodies | `IPhysics3D.add/remove(go)` for scene objects, `createRigidBody(shape, mass)` for standalone bodies, `applyImpulse`, `isKinematic`, sleeping (`activeBodyCount`) | Spawning pieces, freezing settled debris |
| Cost | PHY-17 benchmark (release natives): a 1000-box pile steps in 0.53 ms (Bullet) / 0.92 ms (Jolt) mean, p95 2.6 / 1.7 ms | A few hundred active debris pieces fit the frame (§12) |
| Damage pipeline | GPL-24 §4 (in progress as GPL-27 slice 24b): `HealthComponent` (data), `HitEvent`, `DamagedEvent`, `DiedEvent`, `HealthSystem` applies damage synchronously | Reused when present (§5.3) |
| Remembered props | REN-28 §15.10 (REN-37 tasks 23–25, not built): `ScatterItemKey`, `ChunkStateDelta` records `DESTROYED` / `CHANGED`, `ScatterItem` destroy hook, save container with named sections. Today `engine/ecs/systems/TerrainScatterEntitySystem.kt` spawns scatter prefabs and keeps removed items gone for the session only | Broken scatter props stay broken (§9) |
| Network | NET-01: server-authoritative, `NetReplicated` opt-in per component, snapshots of Transform and `RigidBody3D` velocity, no deterministic physics across machines | §10 |
| Effects | `AudioSystem` already turns `WaterEntered` into splash sounds (`engine/audio/WaterAudio.kt`); `FollowCameraSystem` reacts to `Collision`; `ParticleEmitter` has `burstCount`; `engine/render/particles/ParticlePool.kt` | §8: break events feed the same kind of hooks |
| Rendering | `RenderComponent` draws a whole model; per-part visibility is REN-32 (2) (GPL-24, not built); no per-object fade or dissolve | §6.3 |

## 2. Goals and non-goals

Goals:
- Props (crates, fences, glass, statues, scatter rocks) take damage from impacts, weapons and explosions, and break.
- Breaking can remove the object, swap it for a broken version, or shatter it into physical pieces.
- Debris is cheap: pooled, budgeted, short-lived, and never a frame spike.
- Effects (sound, dust, camera shake, scripts) hook in through events.
- Broken props stay broken across chunk streaming and save/load (REN-37), and in multiplayer.
- Same behaviour on Bullet, Jolt and `SimplePhysics3D`.

Non-goals (now): structural collapse of buildings (later, §16.1 Q7), destructible terrain, soft bodies.

## 3. Overview

```
 damage sources                         DestructionSystem (NEW, FIXED_UPDATE, after PhysicsSystem)
 ─ Collision impulse ──► impact damage ─┐
 ─ HitEvent (GPL-24)  ──────────────────┼─► integrity / HealthComponent ──► break queue (budget per step)
 ─ Explosion (overlap) ─────────────────┘                                     │
 ─ API: DestructionService.damage()                                           ▼
                                               REMOVE │ SWAP (broken prefab) │ SHATTER (.skfracture pieces)
                                                                              │
                                    events: DestructibleDamaged, Fractured ◄──┤──► DebrisSystem (pool, budget,
                                    (audio, particles, camera, scripts, saves)        lifetime, freeze, despawn)
```

## 4. Components

### 4.1 `DestructibleComponent` (NEW, `engine/ecs/components/DestructibleComponent.kt`, PHY; ECS registers)

| Field | Default | Notes |
|---|---|---|
| `mode` | `SHATTER` | `REMOVE` (just disappears, with effects), `SWAP` (replaced by `brokenPrefab`), `SHATTER` (pieces from `fracture`) |
| `integrity` | 100 | Own hit points, used when the object has no `HealthComponent` (§5.3) |
| `impactThreshold` | 150 N·s | Impacts below this do nothing (a crate dropped from knee height survives) |
| `impactDamagePerNs` | 0.5 | Damage per N·s above the threshold. A 70 kg skater at 6 m/s (≈ 420 N·s) breaks a default crate; a 20 kg crate thrown at 5 m/s (100 N·s) does not |
| `fractureSource` | `AUTO` | For `SHATTER`: `PREFRACTURED` (the `fracture` asset), `RUNTIME` (§6.4), or `AUTO` (the asset when set, else runtime) |
| `fracture` | "" | `.skfracture` asset for `SHATTER` (§6) |
| `maxRuntimePieces` | 12 | Upper bound on runtime pieces (4–16, §6.4.3) |
| `brokenPrefab` | "" | Prefab GUID or path for `SWAP` |
| `breakImpulse` | 2 N·s/kg | Outward push of the pieces from the break point |
| `surface` | `"wood"` | Key for sounds and dust (§8); free string like GPL-24 damage types |
| `debrisCollidesWithCharacters` | false | Small pieces don't trip the skater (§7.3) |
| `broken` | false | Saved and replicated: the prop is already broken (§9, §10) |
| `fractureSeed`, `fracturePoint` | 0, (0,0,0) | Saved and replicated with `broken` for runtime fracture: the seed and the quantized impact point (prop frame) that rebuild the same base piece after a load or for a late joiner (§6.4.5) |
| `fractureDepth` | 0 | 0 for an authored prop; a runtime piece is one deeper than the prop it came from (§6.4.6) |

Plain data, like `HealthComponent`. All behaviour is in systems.

### 4.2 Runtime state (not serialized)

`DestructionRuntime` holds the queued break and the impact accumulated this step, so several contacts in one step
count once (the largest).

## 5. Damage and breaking

### 5.1 Damage sources

1. **Impacts:** `DestructionSystem` subscribes to `Collision`. For a destructible `self`, damage is
   `max(0, J − impactThreshold) × impactDamagePerNs`, where `J` is the normalised impact impulse (§5.2). Both sides
   of a contact can be destructible.
2. **Weapons:** a `HitEvent` (GPL-24) whose target is a destructible (§5.3).
3. **Explosions:** `DestructionService.explode(position, radius, damage, impulse, type)` (NEW, pure apart from the
   query) uses `ScenePhysicsQueries.overlap` (PHY-22) with a sphere, applies damage falling off linearly with distance
   (as GPL-24's area attacks) and pushes every dynamic body hit. GPL-24c's area attack can call it.
4. **Scripts and gameplay:** `DestructionService.damage(target, amount, point, type)` and `breakNow(target, point)`.

### 5.2 One impact measure on every backend

Today `Collision.impulse` differs between backends (§1), so a crate would break on Jolt and survive on Bullet. Slice
29a defines it as **the closing speed along the normal at contact start, times the pair's reduced mass**
(`m₁m₂/(m₁+m₂)`, the lighter-static case gives `m`), computed from the velocities **before** the step. Each backend
already sees those velocities when it detects the contact (Jolt in the callback; Bullet and Simple from the bodies'
velocities saved before `step`). A contract test checks that the same drop gives the same impulse within 10 % on all
three backends. Existing users (`FollowCameraSystem` shake) keep working; their thresholds get a one-time check.

### 5.3 Integrity or health

- **No `HealthComponent`:** damage lowers `DestructibleComponent.integrity`; at 0 the prop breaks.
- **With a `HealthComponent`** (GPL-24b): health is the only source of truth. Impact and explosion damage are
  published as `HitEvent(attacker = other body's object or null, type = "impact" | "explosion")`, `HealthSystem`
  applies resistances, and `DestructionSystem` breaks the prop on its `DiedEvent`. Weapons, armour-like resistances
  (`resist.fire` on a wooden door) and scripts then work the same for characters and props.
- Slice 29a shipped the first path; the bridge is slice 29g (done).

### 5.4 Breaking

- Breaks are queued and run at most **4 per fixed step** (the rest wait a step), so a chain reaction never spikes one
  frame. A queued prop can't break twice.
- **REMOVE:** effects, then the object is destroyed (scatter: `DESTROYED` record, §9).
- **SWAP:** the broken prefab is instantiated at the same transform with the body's velocities, the original
  destroyed.
- **SHATTER:** the original's body is removed and its render hidden; `DebrisSystem` spawns the pieces of its
  `.skfracture` at their places in the prop's frame, with the prop's linear and angular velocity plus `breakImpulse`
  pointing away from the break point. Pieces marked `anchored` (a fence post's stump, a statue's base) stay static and
  become the prop's "remains" (§9).
- `broken = true` is set on the original before it goes, for saves and replication.

## 6. Fracture data

### 6.1 `.skfracture` (NEW asset, AST reviews)

A sidecar of a model, JSON, versioned:
- `model`: GUID of the fractured model (one mesh part per piece);
- per piece: `meshPart` name, `hull` (convex hull points, ≤ 64), `center`, `volume`, `anchored` flag;
- `interiorMaterial`: material slot used for the cut faces.

Mass per piece is the prop's mass times its volume share. Hulls are precomputed, so a break never runs a hull build.

### 6.2 Two ways to make one

1. **Import pre-fractured models (first):** a model whose mesh parts are the pieces, e.g. exported from Blender's
   Cell Fracture add-on. The editor builds the `.skfracture` from it (hull and volume per part). Needs AST to keep mesh
   part names on import (GPL-24's AST-xx task already asks for it).
2. **Editor fracture generator (later slice 29h):** runs the runtime algorithm of §6.4 offline (more pieces, up to
   32, no time limit) and writes the pieces as a new model file (OBJ, like `assets/procedural/MeshBuilder.toObj`) plus
   its `.skfracture`. Same code as the game, so what the editor previews is what a runtime break gives for the same
   seed and impact point.

### 6.3 Rendering the pieces

Each piece is a GameObject with a `RenderComponent` showing **one mesh part** of the fractured model. That is REN-32's
per-part visibility (GPL-24); until it lands, the generator and import can write one small model per piece instead
(more files, same result). Debris fade-out needs a per-object fade or dissolve, which the renderer doesn't have:
debris shrinks to zero over 0.4 s before despawning instead (no REN dependency); a dissolve is an optional REN task.

### 6.4 Runtime fracture (rev 2, human 2026-11-18: in scope)

A prop with `fractureSource = RUNTIME` (or `AUTO` without a `.skfracture`) is cut into pieces at the moment it breaks,
around the actual impact point. Pre-fractured pieces stay the first choice for hero props (authored look, remains,
zero break-time cost); runtime fracture covers everything else without authoring.

#### 6.4.1 Inputs

- **The render mesh on the CPU:** positions, normals, UVs and the material slot of each triangle, welded. Models keep
  only GPU buffers today, and `CollisionMeshes` reads positions only, so slice 29m (AST) adds `ModelCpuMeshes.get(ref)`
  (NEW), cached like `CollisionMeshes` (LRU, 16 MB), with a **watertight** flag computed once per model (every edge
  shared by exactly two triangles).
- The impact point in the prop's frame (quantized to 1 mm), the piece count, and a seed (§6.4.4).
- Limits: at most **4096 input triangles**. Bigger or non-watertight meshes don't fracture at runtime; they fall back to `REMOVE` with effects (§16.2 Q12).

#### 6.4.2 Algorithm (pure Kotlin, `engine/physics3d/fracture/RuntimeFracture.kt`, NEW)

1. **Sites:** N Voronoi sites in the prop's local bounds. Half are drawn in a sphere around the impact point (radius
   35 % of the bounds diagonal), half uniformly, so pieces are small near the hit and large far from it. A minimum
   spacing (15 % of `diagonal / N^(1/3)`) is kept by rejection with a bounded number of tries.
2. **Cells:** each site's cell is the mesh clipped by the bisecting half-spaces towards every other site
   (`(x − mᵢⱼ)·(sⱼ − sᵢ) ≤ 0`). Planes are applied nearest first, and a plane farther from the site than the cell's
   current bounding radius is skipped, so a cell sees about 8–12 planes, not N − 1.
3. **Clipping a closed mesh by a plane:** per triangle, keep the inside part and split straddling triangles,
   interpolating normals and UVs. The cut edges are chained into loops; each loop is triangulated on the plane (ear
   clipping in 2D) to cap the hole. Caps get the prop's `interiorMaterial` slot (or its first material), the plane's
   normal and planar UVs at 1 UV per metre in the prop's frame.
4. **Clean-up:** a cell that splits into islands (concave input) becomes one piece per island. Pieces under 0.5 % of
   the prop's volume are dropped and counted as dust for the effect (§8).
5. **Per piece:** centroid, volume (signed tetrahedra over the closed surface), mass share, and a **convex hull** of
   its vertices (quickhull, reduced to ≤ 32 points by farthest-point sampling) for the collider. Concave pieces collide
   as their hull, which is fine for debris.

#### 6.4.3 Cost budget and pipeline

| Step | Where | Budget |
|---|---|---|
| Break decided | main thread, fixed step *k* | as today (§5.4) |
| Fracture job | `JobSystem` worker, inputs copied (immutable) | ≤ 4 ms for 2k triangles × 12 pieces (benchmark test in 29l); **at most 2 jobs in flight**, later breaks wait in the §5.4 queue |
| Piece meshes to the GPU | main thread, via the REN API (29n) | ≤ 8192 triangles uploaded per frame (≈ 0.2 ms) |
| Pieces spawned | main thread, `DebrisSystem` | the §7.1 caps (32 per break, 64 per step), pooled GameObjects and bodies |

- **The original stays visible and solid until its pieces are ready**, normally 1–3 fixed steps (17–50 ms), then
  swaps in one step (decided, §16.2 Q9). After 6 steps (100 ms) without a result, the break falls back to `REMOVE` with its
  effects, so a slow machine never shows a prop that refuses to break.
- **Piece count** grows with the overkill: `N = clamp(4 + 8 × excessDamage / maxIntegrity, 4, maxRuntimePieces)`.
- **Cache:** results are cached per (model, seed, impact cell of 5 cm) in an LRU of 32 entries, so a row of identical
  crates broken the same way costs one job.
- Runtime meshes are released to the REN pool when their piece expires (§7.1); debris is never saved (§9), so
  in-memory models (empty `path`) are never serialized.

#### 6.4.4 Determinism

- The algorithm is pure Kotlin float math in a fixed order: no parallel reductions, no hash-ordered collections, no
  platform math beyond `+ − × ÷ sqrt` (IEEE strict on JDK 17). The same input mesh, seed and quantized impact point
  give **byte-identical** pieces on every machine; a test pins this.
- **Seed:** the server draws it from the ECS-14 stream `"destruction/<object GUID>/<break index>"`. In multiplayer
  `FracturedMessage` already carries the seed (§10) plus the quantized impact point, so every client computes the
  same pieces. Only their flight differs, as decided (§16.1 Q4).
- Single player uses the same stream, so a replayed save breaks the same way.

#### 6.4.5 The anchored base piece (human, Q10)

A runtime-fractured prop that was held in place keeps one **base piece**: it stays where it was (static, or still
attached to its static parent) and becomes the prop's remains.

- **When:** the prop's body was static or kinematic, has a static parent (a fence post in a static fence), or was
  resting on support (asleep, or moving under 0.5 m/s with support found below). A crate flying through the air has
  no base and breaks entirely into debris.
- **Support side:**
  1. a static parent: the direction from the prop's centre to the parent's attachment point (its origin);
  2. otherwise gravity: the down direction. A ray cast down from the prop's centre (the `ScenePhysicsQueries`
     raycast, excluding the prop) confirms there is support within 5 % of the prop's height below its lowest point;
     without support there is no base.
- **Which piece:** the support face is the band of the mesh within 10 % of the prop's extent along the support side.
  The **anchor point** is the point of that band farthest from the impact point (so the base stays on the side away
  from the hit). Before the cells are cut (§6.4.2 step 1), one extra site is placed at the anchor point, raised by 20 %
  of the extent, so its cell reliably covers the support face. That cell is the base piece. If it falls under the 0.5 %
  volume threshold or validation fails, the prop has no base.
- **What it becomes:** the original body is replaced by the base piece's hull, static (or kinematic when the prop was
  kinematic), parented like the original. It stays `DestructibleComponent`-bearing with `broken = true` and can break
  again (§6.4.6).
- **Saves and multiplayer:** because the algorithm is deterministic, the base piece is never stored as a mesh.
  `fractureSeed` and `fracturePoint` are saved and replicated with `broken`, and the same base is rebuilt on load and
  on a late joiner's client (§9, §10). A changed model (game patch) gives a slightly different base; nothing else
  depends on it.

#### 6.4.6 Re-fracture and its budgets (human, Q11)

Pieces can break again: debris, base pieces and pre-fractured pieces alike, as long as these limits hold. Defaults,
all in `DestructionSettings` (NEW, project physics settings):

| Limit | Default | When it is reached |
|---|---|---|
| `maxFractureDepth` | 2 (the prop's pieces, then their pieces) | The piece can't break again; heavy damage turns it to dust (`REMOVE` with effects) |
| `minRefractureVolume` | 5 % of the original prop's volume, and at least 0.001 m³ | Same as above |
| Pieces per re-fracture | 2–6 (`N = clamp(2 + 4 × excess / maxIntegrity, 2, 6)`) | — |
| Runtime pieces per fixed step | 64, shared with the §7.1 spawn cap | Later breaks wait in the §5.4 queue |
| Runtime pieces per original prop (all depths, its "family") | 48 | Further breaks in that family turn pieces to dust |
| Live debris | `maxActiveDebris` (256 High / 96 Low) | The §7.1 eviction order makes room; a break never exceeds it |
| Fracture jobs in flight | 2; first breaks (depth 0) before re-fractures | Later jobs wait |

- **A piece's toughness:** its integrity is the original's maximum integrity times its volume share, and its impact
  threshold the original's times its mass share, so small pieces break more easily but need a real hit.
- **Seeds:** a re-fracture's seed is derived from the parent's seed, the piece index and the break index, so it is
  deterministic like the first break.
- **Multiplayer:** debris is local to each client (Q4), so a debris piece's re-fracture is local and cosmetic too; only
  base and persistent pieces break through the server (§10).
- **Pre-fractured pieces** re-fracture at runtime when their mesh qualifies (§6.4.1).
- **Unsuitable meshes** (not watertight, over 4096 triangles, skinned) fall back to `REMOVE` with effects and log once
  per model (human, Q12).

## 7. Debris

### 7.1 `DebrisSystem` (NEW, `engine/ecs/systems/DebrisSystem.kt`, PHY)

- **Pool:** piece GameObjects (Transform, RenderComponent, RigidBody3D, ConvexHull collider) are pooled per
  `.skfracture` piece and reused; a pooled piece is disabled and its body removed from the world.
- **Budget:** at most `maxActiveDebris` live pieces (Quality setting: Low 96, Medium 192, High 256). Past it, the
  oldest settled pieces go first, then the smallest.
- **Lifetime:** a piece lives `debrisLifetime` (10 s), then shrinks and is returned to the pool. A piece that rested
  for 1 s becomes kinematic (frozen, no solver cost) until it expires; touching it again doesn't wake it.
- **Distance:** pieces beyond 60 m from the active camera are returned at once.
- **Spawn cost:** at most 32 pieces per break and 64 per fixed step; the rest of a break spawns next step.

### 7.2 Persistent pieces

A `.skfracture` piece can be marked `persistent` (a door that falls off and must stay, a key piece of a puzzle). It
isn't pooled or expired: it becomes a normal scene object, saved and replicated like any prop (§9, §10).

### 7.3 Layers

Debris uses a `Debris` collision layer (NEW constant): it collides with the world and other props, not with other
debris (no pile jitter), and with characters only when `debrisCollidesWithCharacters` is on or for anchored and
persistent pieces.

## 8. Effects and hooks

New events in `engine/events/PhysicsEvents.kt`:
- `DestructibleDamaged(target, amount, remaining, point, type)`;
- `Fractured(target, point, impulse, surface, mode, pieces: Int)`.

Users, each in its own domain:
- **AUD:** break sounds per `surface` (wood, glass, stone, metal), random per break, like `WaterAudio`'s splashes; a
  small crack sound on `DestructibleDamaged` above a threshold.
- **REN/GPL:** a dust or splinter burst per `surface` at the break point (`ParticleEmitter` burst from a small
  per-surface prefab).
- **GPL:** camera shake from `Fractured.impulse`; score or loot drops.
- **SCR:** scripts get both events through the existing event bridge.

## 9. Saves and streaming (with REN-37)

- **Hand-placed props:** `broken`, `integrity`, `fractureSeed`, `fracturePoint` and `fractureDepth` are serialized
  fields, so the scene-state section of the save container (REN-37 task 25, AST) keeps them. On load, a broken
  `SHATTER` prop spawns only its anchored remains (pre-fractured anchored pieces, or the runtime base piece rebuilt
  from its seed and point), a broken `SWAP` prop its broken prefab, a broken `REMOVE` prop nothing.
- **Scatter props:** the break calls the `ScatterItem` destroy hook (REN-37 task 24): `REMOVE` and `SHATTER` without
  remains write `DESTROYED`; `SWAP`, remains, or a damaged but unbroken prop write `CHANGED` with the component
  override (`broken`, `integrity`). Instanced scatter (rocks with colliders, PHY-27) can be destroyed through
  `TerrainScatter.remove(key)` (REN-28 §15.10.2).
- **Debris is never saved**, except persistent pieces (§7.2). After a load, the remains are there and the pieces are
  gone, as if they had expired.
- Until REN-37 exists, hand-placed props already work through the scene state; scatter props stay broken for the
  session only (today's `TerrainScatterEntitySystem` behaviour).

## 10. Network (with skate-online)

- **Authority:** only the server applies damage and decides breaks (NET-01: physics isn't deterministic across
  machines). Clients never break props on their own; a predicted local skater hitting a crate sees it break when the
  server's event arrives (≈ one round trip).
- **Replicated state:** `DestructibleComponent` implements `NetReplicated` with `integrity` (quantized) and `broken`.
  Breaks travel as a reliable `FracturedMessage(netId, point, impulse, seed)`; the point is in the prop's frame,
  quantized to 1 mm, so runtime fracture gives the same pieces on every client (§6.4.4).
- **Debris is cosmetic and local:** each client spawns the pieces from the message with the same seed and initial
  velocities, then simulates them itself. Pieces end up in slightly different places per client, which is fine for
  short-lived debris. Persistent pieces (§7.2) are server-spawned networked objects.
- **Late join:** `broken` in the snapshot spawns the remains, never debris; a runtime base piece is rebuilt from the
  replicated `fractureSeed` and `fracturePoint` (§6.4.5).
- **Lag compensation:** weapon hits on props use the same `rewound` window as characters (NET-03).

## 11. Editor (PHY writes the UI, EDT reviews)

- Destructible inspector: mode, thresholds, fracture and broken-prefab pickers, surface, a "Break now" preview button
  that previews the break in edit mode (undone on release; no scene change), and a debris count readout.
- `.skfracture` file inspector: piece list, hull wireframes, anchored and persistent toggles.
- Fracture generator dialog (slice 29h): piece count, seed, interior material, preview.
- Physics tuner: live counters (active debris, breaks per step).

## 12. Performance budgets

| Item | Budget |
|---|---|
| Breaks per fixed step | 4 (queued beyond) |
| Pieces spawned per fixed step | 64 |
| Active debris (High) | 256, ≈ 0.5–1 ms per step with most frozen (PHY-17 box pile: 1000 bodies ≈ 0.5–0.9 ms mean) |
| Break cost on the main thread | < 0.3 ms for 32 pooled pieces (no hull building, no allocation once pools are warm) |
| Memory | a `.skfracture` of 32 pieces ≈ 30 KB; pools grow to the live peak and shrink after 30 s idle |
| Runtime fracture | ≤ 4 ms per job on a worker, ≤ 2 jobs in flight, ≤ 8192 triangles uploaded per frame, CPU mesh cache 16 MB, result cache 32 entries (§6.4.3) |
| Re-fracture | depth ≤ 2, ≤ 48 runtime pieces per original prop, ≤ 64 runtime pieces per step (§6.4.6) |

## 13. Tests (no GL)

- `DestructionMath`: impact damage below and above the threshold; explosion falloff; piece masses add up to the prop.
- Impact parity: the same drop gives the same normalised impulse within 10 % on Bullet, Jolt and Simple.
- `DestructionSystem` with a real `EventSystem`: integrity reaches 0 → one `Fractured`; a queued prop never breaks
  twice; at most 4 breaks per step; `HealthComponent` path breaks on `DiedEvent` only.
- `SHATTER`: pieces spawn at their places with inherited and outward velocities; anchored pieces are static.
- `DebrisSystem`: budget eviction order, freeze after rest, expiry returns to the pool, distance cull, no allocation
  after warm-up.
- Save round-trip: broken hand-placed props of each mode reload as their remains; scatter records (with REN-37).
- Network: a server break reaches a loopback client as `broken` plus one local debris spawn (with NET).
- `RuntimeFracture` (29l): a cube cut by one plane gives two closed pieces whose volumes add up to the cube; N sites
  give at most N pieces, all watertight, volumes summing to the input within 0.1 %; caps use the interior slot; a
  concave L-shape gives separate islands; the same mesh, seed and point give byte-identical output; changing the seed
  changes it; a non-watertight mesh is rejected; benchmark (2k triangles, 12 pieces) logged against the 4 ms budget.
- Runtime break path (29o): the original stays until the result arrives; the 100 ms fallback gives `REMOVE`; the
  cache returns the same pieces for the same key; at most 2 jobs in flight.
- Base piece (29o): a static box hit on one side keeps a base on the floor side, away from the hit; a flying crate
  has none; a fence post with a static parent keeps the parent side; the base rebuilt from the saved seed and point
  is byte-identical.
- Re-fracture budgets (29o): depth 2 stops further breaks; the family budget of 48 turns later breaks to dust; no step
  spawns more than 64 runtime pieces; the live-debris cap is never exceeded.

## 14. Slices

| Slice | Owner | Content | Deps |
|---|---|---|---|
| **29a** | PHY | Normalised `Collision.impulse` (§5.2) with the parity test; `DestructibleComponent`, `DestructionSystem` (impacts, own integrity, break queue), `DestructionService.damage/breakNow`, `REMOVE` and `SWAP`, events | — |
| **29b** | AST + PHY | `.skfracture` asset (AST: format, registry, packing); import from a pre-fractured model (PHY: hulls, volumes) | AST keeps mesh part names (GPL-24's AST-xx) |
| **29c** | PHY | `SHATTER` and `DebrisSystem` (pool, budget, lifetime, freeze, distance, `Debris` layer); shrink-out | 29a, 29b; REN-32 (2) or one model per piece |
| **29d** | PHY | Explosions through `overlap` (`DestructionService.explode`) | 29a, PHY-22 (done) |
| **29e** | AUD, REN | Break and crack sounds per surface (AUD); dust bursts per surface (REN or GPL) | 29a |
| **29f** | PHY (EDT reviews) | Destructible and `.skfracture` inspectors, "Break now" preview | 29a–29c |
| **29g** | PHY + GPL | `HealthComponent` bridge (`HitEvent`/`DiedEvent`) | 29a, GPL-24b |
| **29h** | PHY (EDT reviews) | Editor fracture generator: runs `RuntimeFracture` offline, writes OBJ + `.skfracture` | 29b, 29l |
| **29i** | PHY + REN + AST | Saves: remains on load; scatter `DESTROYED`/`CHANGED` through the `ScatterItem` hook | 29c, REN-37 tasks 24–25 |
| **29j** | NET + PHY | `NetReplicated` destructible state, `FracturedMessage`, local cosmetic debris | 29c, NET-02 |
| **29k** | TLG | Feature Showcase "Destruction" corner: crates of three strengths, a glass pane, a fence, an explosive barrel, and a runtime-fractured statue | 29a–29e, 29o |
| **29l** | PHY | `RuntimeFracture` (pure): sites, cell clipping with caps, islands, hulls, volumes; determinism and benchmark tests | — |
| **29m** | AST | `ModelCpuMeshes`: CPU positions, normals, UVs and material slots of a model, cached, with the watertight flag | — |
| **29n** | REN (+ VK parity) | Upload an in-memory mesh as a `MeshPart` for a `RenderComponent` and release it, pooled buffers, GL and Vulkan | — |
| **29o** | PHY | Runtime break path in `DestructionSystem`/`DebrisSystem`: `fractureSource`, worker jobs, 100 ms fallback, result cache, seeds from ECS-14, the anchored base piece (rebuilt from seed and point on load), re-fracture with its depth and piece budgets (`DestructionSettings`); the seed and point in `FracturedMessage` (with 29j) | 29c, 29l, 29m, 29n |
| (optional) | REN | Per-object dissolve for debris fade-out | 29c |

29a, 29b, 29d, 29l, 29m and 29n can start right after approval, in parallel; 29a alone already gives breakable
crates (`SWAP`/`REMOVE`).

## 15. Risks

- **Impulse parity (29a)** changes a value other systems read. Mitigation: the parity test, and a check of
  `FollowCameraSystem`'s shake threshold in the same slice.
- **Chain reactions** (a broken crate's pieces breaking the next crate): pieces deal impact damage like any body, but
  the break queue bounds the cost per step; a `.skfracture` piece can't itself be destructible.
- **Jolt keeps islands awake** (PHY-17 benchmark): frozen (kinematic) debris avoids that cost.
- **Multiplayer:** clients see debris in different places; persistent pieces are the escape hatch for gameplay.
- **Content:** pre-fractured models need authoring (Blender) until the generator (29h) exists; runtime fracture
  covers unauthored props meanwhile.
- **Runtime fracture robustness:** plane clipping of real meshes meets degenerate cases (vertices on the plane, sliver
  triangles, tiny loops). Mitigation: epsilon snapping to the plane, welding before and after, loop validation, and
  the `REMOVE` fallback when a result fails validation (not watertight, volume off by > 1 %).
- **Runtime fracture latency** (1–3 steps): fast impacts may show the intact prop for a frame or two after contact;
  accepted by the human (§16.2 Q9).
- **Re-fracture cascades:** each break can feed more breaks; the depth limit, the family budget of 48 pieces and the
  per-step cap of 64 bound the total work of any chain (§6.4.6).

## 16. Decisions and open questions

### 16.1 Answers to revision 1 (human, 2026-11-18)

| # | Question | Answer |
|---|---|---|
| Q1 | Leave out runtime fracture? | **Changed: runtime fracture is in scope**, alongside pre-fractured pieces (§6.4) |
| Q2 | Import pre-fractured models first, editor generator later? | Yes |
| Q3 | Debris cosmetic, expires, never saved? | Yes, with `persistent` pieces for gameplay (§7.2) |
| Q4 | Each client simulates its own debris? | Yes |
| Q5 | Budgets: 256 High / 96 Low, 10 s lifetime, 4 breaks per step | Yes, as proposed |
| Q6 | Any body impact can break a prop? | Yes, tuned with `impactThreshold` |
| Q7 | Structural destruction | Later |
| Q8 | `HealthComponent` where present, `integrity` otherwise | Yes |

### 16.2 Answers to revision 2 (human, 2026-11-18)

| # | Question | Answer |
|---|---|---|
| Q9 | Compute runtime pieces on a worker (1–3 steps late; `REMOVE` with effects after 100 ms)? | Yes |
| Q10 | Runtime-fractured props leave no remains? | **Changed: keep an anchored base piece**, chosen by the impact and the support side (the part touching the ground or a static parent), §6.4.5 |
| Q11 | Runtime pieces never break again? | **Changed: re-fracture is allowed**, bounded by a maximum depth and per-step and total piece budgets with stated defaults, §6.4.6 |
| Q12 | Unsuitable meshes fall back to `REMOVE` with effects, logged once per model? | Yes |
