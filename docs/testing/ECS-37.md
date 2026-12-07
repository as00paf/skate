# ECS-37 — Saving a scattered prefab leaves the terrain's scatter items in place: how to test

Review fix for REN-68. Before, saving a prefab that a terrain scatter rule uses moved every crate the terrain had
spawned to the prefab's own position (often the world origin), and the crates stayed there until their chunk
streamed out. Rebuilding a terrain that is itself a prefab instance also deleted its crates.

1. Open a scene whose terrain has a prefab scatter rule (for example a crate prefab). Note where a few crates stand.
2. In the Project window, double-click that crate's `.prefab` to open it in a prefab stage. Change something visible,
   such as the lid's scale, and save with Ctrl+S.
3. Switch back to the scene tab. **Expected:** the crates are still where they were. They keep the old look until
   their chunk reloads; that part is unchanged (the scatter system caches each prefab once).
4. The scene tab is not marked dirty (no `*`) by the save in step 2 unless the scene holds ordinary instances of the
   same prefab.

Automated: `.\gradlew.bat :test --tests "com.pafoid.skate.engine.ecs.SceneManagerPrefabTest"`
(`SaveStage_LeavesRuntimeOnlyInstancesAlone`).
