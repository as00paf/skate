# REN-68 — Scatter entities remember being destroyed, taken or moved: how to test

Prefab scatter items (crates and other props spawned by a terrain's scatter rules) now remember what gameplay did to
them while the game runs. A destroyed crate stays destroyed, a taken one stays gone, and a pushed or thrown one comes
back where it was left, even after its chunk streams out and back in. This is TLG-20 missing feature B.

There is no way yet to break or pick up a crate by hand in Play: the script side (a raycast that returns the hit
entity, destroying an entity from a script) is TLG-20 feature D, owned by SCR. Until then, check the automated tests.

1. **Nothing changes in the editor.** Open a scene whose terrain has a prefab scatter rule and fly around in edit mode
   and in Play: the crates appear as before, and none goes missing when you fly away and back.
2. **Automated.**
   `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.systems.ScatterItemStateTest"` runs the scene in Play
   mode:
   - a destroyed crate stays gone after its chunk unloads and reloads, and every other crate of that chunk comes back;
   - `ScatterItem.detach()` records the crate as taken and turns it into a saved scene object at the same world
     position;
   - a crate pushed within its chunk comes back at the new position and turn;
   - a crate thrown into another chunk rests there, and destroying it there removes it for good;
   - in edit mode nothing is recorded, and streaming's own unloads record nothing;
   - loading a save in Play removes a destroyed crate from a chunk that is already loaded (AST-60: chunk versions now
     always grow).
   `--tests "com.pafoid.skate.engine.ecs.systems.TerrainScatterEntitySystemTest"` checks that the existing behaviour
   (caps, spawn budget, nothing saved in the scene) is unchanged.

## REN-70 follow-ups (ECS-37 review)

Run the same `ScatterItemStateTest`. It now also checks:
- **A save that destroyed a crate.** Loading it while that crate has been pushed in the current run keeps it
  destroyed. Before, unloading the pushed crate wrote its new position over the loaded record. Every other crate goes
  back to where the save had it.
- **Detach under a moved terrain.** `detach()` keeps the crate exactly where it is in the world, even under a terrain
  that is rotated or scaled.
