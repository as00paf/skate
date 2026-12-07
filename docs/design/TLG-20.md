# TLG-20: Big Island sample and stateful props check (REN-28 tasks 22 and 27)

Status (2026-12-07): slice 1 done; slices 2 and 3 wait on engine features that are not public yet.

## Slices

| Slice | What | State |
|---|---|---|
| 1 | *Big Island* template (`BigIslandTemplate`): `bigIslandTerrain()` with its plateau, a six-piece skatepark on it, a free-fly camera at 15 m/s (60 m/s with Shift). Headless budget check `BigIslandStreamingTest`: 2 km at 60 m/s on the worker pool; CPU memory, resident chunks, detail under the camera, queue drain. CLI test (`skate sample big-island`, validate, reload, run). | done |
| 2 | Streaming stats overlay in Play and in the exported game (resident, queued, upload time, GPU and CPU memory, frozen focus, state bytes, worst frame). | blocked: engine feature A |
| 3 | Stateful props: a `breakableCrates` scatter rule on the island, a way for the human to break, take and throw a crate, then fly 2 km away and back, save, quit, load. Headless test of the same round trip. | blocked: engine features B and C (and D for the human's break/throw controls) |

## Measurements (slice 1)

`BigIslandStreamingTest`, headless, `TerrainSystem` + `TerrainStreamingSystem` on the common pool, default rings
(128 m / 512 m / 4 km), 256 MB CPU budget, 2000 frames at 1/60 s flying 2 km at 60 m/s from the start view:

- worst main-thread time of the two terrain systems after the first second: 5.3 to 6.3 ms over two runs;
- peak resident detail memory 3 MB (budget 256 MB); peak 56 to 71 chunks (the detail ring with hysteresis allows 114);
- ground under the camera detailed on every frame after the first second (52 frames of far field during the first fill);
- queue and in-flight loads drained 16 to 32 frames after stopping.

Not measured headless: GPU upload time, GPU memory (`terrainGpuBytes`) and the full frame time. Those need the overlay
(slice 2) or a GPU test, and the human's check on the real machine.

## Missing engine features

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

## Questions for the human

None for slice 1. The lead decides who owns A to D; recommended: A to REN (built-in overlay, usable by every game), B to
REN with ECS, C to AST with GUI, D to SCR.
