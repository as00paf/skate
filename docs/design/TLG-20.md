# TLG-20: Big Island sample and stateful props check (REN-28 tasks 22 and 27)

Status (2026-12-07): slices 1 to 3 done (the lead's "slice 2" is slices 2 and 3 here). Features A to D landed (REN-67,
REN-68, AST-60, SCR-14); two smaller gaps remain (E, F).

## Slices

| Slice | What | State |
|---|---|---|
| 1 | *Big Island* template (`BigIslandTemplate`): `bigIslandTerrain()` with its plateau, a six-piece skatepark on it, a free-fly camera at 15 m/s (60 m/s with Shift). Headless budget check `BigIslandStreamingTest`: 2 km at 60 m/s on the worker pool; CPU memory, resident chunks, detail under the camera, queue drain. CLI test (`skate sample big-island`, validate, reload, run). | done |
| 2 | Streaming stats overlay in Play and in the exported game (resident, queued, upload time, GPU and CPU memory, frozen focus, state bytes, worst frame). | done: `EnvironmentComponent(streamingStatsOverlay = true)` (REN-67) |
| 3 | Stateful props: a `breakableCrates` scatter rule on the island, a way for the human to break, take and throw a crate, then fly 2 km away and back, save, quit, load. Headless test of the same round trip. | done: `breakableCrates<N>` rule per biome, `BreakableCrate.prefab`, `bigisland.kts` (B break, T throw, F6 save, F9 load), `BigIslandSampleTest`. Take has no key (gap F) |

## Measurements (slice 1)

`BigIslandStreamingTest`, headless, `TerrainSystem` + `TerrainStreamingSystem` on the common pool, default rings
(128 m / 512 m / 4 km), 256 MB CPU budget, 2000 frames at 1/60 s flying 2 km at 60 m/s from the start view:

- worst main-thread time of the two terrain systems after the first second: 5.3 to 6.3 ms over two runs;
- peak resident detail memory 3 MB (budget 256 MB); peak 56 to 71 chunks (the detail ring with hysteresis allows 114);
- ground under the camera detailed on every frame after the first second (52 frames of far field during the first fill);
- queue and in-flight loads drained 16 to 32 frames after stopping.

Not measured headless: GPU upload time, GPU memory (`terrainGpuBytes`) and the full frame time. Those need the overlay
(slice 2) or a GPU test, and the human's check on the real machine.

## Missing engine features (all landed: A REN-67, B REN-68, C AST-60, D SCR-14)

Sample projects use public engine features only, so these are reported instead of worked around.

**A. Streaming stats readable at runtime (REN, or SCR for the script side).** Nothing reads `EngineStats.terrain*`
or `TerrainStreamingSystem.statsLines()`: no editor panel (the Profiler shows draw calls and physics step only), no
runtime overlay, and the script API has no stats access. Either a built-in debug overlay that a scene can switch on, or
a read-only `ctx.stats` in the script API (then the sample fills a `UITextComponent` from a script, as the showcase
seed label does).

**B. Prefab scatter entities record their state (REN with ECS; REN-28 §15.10.3, task 24).** `ScatterStateStore` has
`destroy`, `take`, `move` and `change`, and the instanced renderer hides items with a record, but
`TerrainScatterEntitySystem` never writes or reads a record. Destroying a spawned crate entity, removing it or moving it
records nothing, so the crate is back when its chunk reloads ("stays gone until its chunk changes"). The `ScatterItem`
component of §15.10.3 (key, `detach()`, destroy hook) does not exist, and task 24 has no tracker task.

**C. Save and load of a running game with the terrain sections (AST with REN, GUI for the UI).** `SaveGameStore` and
`TerrainStateSnapshot.snapshot/restore` exist, but nothing calls them: there is no in-game save or load (no pause-menu
entry, no script API), so "save, quit, load" cannot be done in Play or in an export.

**D. Breaking and throwing a prop from the free-fly camera (SCR).** The script API's `raycast` returns a distance only,
so a script cannot tell which crate it hit, and scripts cannot destroy an entity. A raycast that returns the hit
entity, plus destroying an entity from a script, would let the sample break the crate under the crosshair; throwing one
already works by setting `ScriptRigidBody.linearVelocity`.

## Slice 3 design

- **Crates.** `Assets/Prefabs/BreakableCrate.prefab` (root `BreakableCrate` at the ground point, a 1 m wooden cube
  child). Every biome gets a rule `breakableCrates<N>` (0.4 per 100 m², 4 m spacing, height 11.7 to 12.3 m, slope up
  to 2°, `avoidStamps = false`, at most 16), so the crates show on the plateau whatever biome the climate puts there.
- **Aim.** The script takes the nearest `BreakableCrate` whose centre is within 1.5 m of the camera's view line and
  60 m ahead. It does not use `raycastHit` because the crates have no collider in the physics world (gap E).
- **Break.** `ctx.scene.destroy(crate)`: the `ScatterItem` destroy hook records `DESTROYED`.
- **Throw.** A scripted ballistic arc (16 m/s along the view's heading, 6 m/s up, gravity 9.81) that lands where
  `ctx.physics.raycast` down hits the ground. The move is recorded when the chunk unloads (`CHANGED` or `MOVED_OUT`).
- **Save and load.** `ctx.saves.save/load("bigisland")` on F6 / F9 (F5 is the editor's Play toggle). In Play and in the
  exported game this needs EDT-148, which opens the game's save folder.
- **Test.** `BigIslandSampleTest` (`tools:cli`): the generated project from disk, `TerrainSystem`,
  `TerrainStreamingSystem` (inline builds, 256 m detail ring), `TerrainScatterEntitySystem` with `PrefabFileResolver`,
  the real script in `ScriptRuntime`, ground rays against the height field. Break, throw, take (engine call), 2 km away
  and back, F6, a second session from disk, F9.

## Remaining gaps

**E. Prefab scatter entities get no physics body (PHY with REN).** `TerrainScatterEntitySystem` spawns items under
the terrain object, and `PhysicsSystem` builds bodies for top-level objects only (`topLevelOnly = true`). A
`RigidBody3D` on a scatter prefab is ignored: crates cannot be pushed, knocked over or hit by `raycastHit`. The sample
throws by script instead.

**F. Taking a scatter item from a script (SCR).** No script facade reaches `ScatterItem.detach()`, so the sample has no
pick-up key; the headless test calls it directly.

## Questions for the human

None. The lead decides who owns E and F; recommended: E to PHY (bodies for nested objects, also the city colliders gap
of TLG-42), F to SCR.
