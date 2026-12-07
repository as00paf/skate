# ECS-38 — Moved or changed scatter crates keep their component state: how to test

Prefab scatter items (crates spawned by a terrain's scatter rules) already remembered being destroyed, taken or moved
(REN-68). They now also remember changed component values, for example a pickup's count or a child's state, when
their chunk streams out and back in while the game runs.

There is no way yet to change a crate's components by hand in Play: the script side (raycast to an entity, editing
it from a script) is TLG-20 feature D, owned by SCR. Until then, check the automated tests.

1. **Nothing changes in the editor.** Open a scene whose terrain has a prefab scatter rule and fly around in edit mode
   and in Play: the crates appear as before, and none goes missing or changes when you fly away and back.
2. **Automated.** `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.systems.ScatterItemStateTest"` loads a
   real `crate.prefab` (Transform and a pickup with count 1) and runs the scene in Play mode:
   - a crate pushed within its chunk with its pickup count set to 5 comes back at the new position with count 5;
   - a crate whose count changed without moving records only the count, and keeps it on later reloads;
   - an untouched crate records nothing.
   `--tests "com.pafoid.skate.engine.ecs.prefab.PrefabServiceTest"` checks that reading a crate's changes leaves the
   crate and its prefab unchanged.
