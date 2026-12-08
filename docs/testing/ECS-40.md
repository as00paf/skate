# ECS-40 — Breakable props work in Play and in the exported game: how to test

The destruction system (PHY-29) was written but never started by the engine, so destructible props never took damage
outside tests. It now runs right after physics in every game: impacts damage and break props, explosions damage them,
and a Swap prop's broken prefab loads from its file.

1. Open the Feature Showcase and select **[Physics] Destructible** (the brown crate in the physics area).
2. In the Inspector, set its Transform **Position Y** to `5`, and in **Destructible** set **Impact Threshold** to `20`.
3. Press Play. **Expected:** the crate falls, and when it hits the floor it breaks: it shatters (or disappears, if
   shattering is not in this build yet). Before this change it landed intact.
4. Stop. The crate is back, unbroken, with the values you set.
5. Optional, Swap mode: set **Mode** to Swap and drag any `.prefab` from the Project window onto **Broken Prefab**,
   then Play again. **Expected:** the crate is replaced by that prefab where it landed. With an empty Broken Prefab
   it disappears, and the Console shows one warning that it has no broken prefab.
6. Undo your edits (or close the showcase without saving).

There is no button that sets off an explosion yet (scripts call `explode`), so check that part with the automated test:
`.\gradlew.bat :test --tests "com.pafoid.skate.engine.core.DestructionWiringTest"`.
