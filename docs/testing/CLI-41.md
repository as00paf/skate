# CLI-41: `prefab.create`, and scenario tracks for scenes loaded mid-run (CB-3 gaps)

What changed:

- New operation `prefab.create` (CLI `skate op prefab.create`, MCP tool `prefab_create`): writes an entity and its
  children as a `.prefab` file under `Assets/`. Its result's `path` is what a script passes to `ctx.scene.spawn`.
  It refuses a path outside `Assets/`, an existing file (unless `--overwrite`), an id another prefab already uses, and
  the scene itself. `scene.saveAs` now refuses a `.prefab` path and points to `prefab.create` (it used to write
  `X.prefab.scene`).
- `scene.run --track`, and a scenario's `track` / `expect.positions`: a path no longer has to be in the start scene.
  It may name an entity a script spawns, or one in a scene a script loads (`ctx.scene.load`). The run fails only when
  no scene current during the run held it; the end position is read in the scene current when the run ends.

## Steps (Git Bash or WSL, with the `skate` CLI installed)

1. Create a throwaway project: `skate create Cb3 --dir /tmp/skate-cli41`, then `P=/tmp/skate-cli41/Cb3`.
2. Add an entity to save as a prefab:
   `skate op entity.createPrimitive $P --scene MainScene --type sphere --name Snowball`.
3. Make it a prefab: `skate op prefab.create $P --scene MainScene --entity Snowball --path Assets/Prefabs/Snowball`.
   Expected: `{"path":"Assets/Prefabs/Snowball.prefab","id":"Snowball"}` and the file
   `$P/Assets/Prefabs/Snowball.prefab` (not `Snowball.prefab.scene`).
4. Refusals: run step 3 again. Expected: exit 1, `... exists; pass overwrite to replace it`. With
   `--path Prefabs/Snowball`: exit 1, `A prefab goes in the project's Assets folder`. And
   `skate op scene.saveAs $P --scene MainScene --path Assets/Prefabs/X.prefab`: exit 1, `prefab.create writes ...`.
5. Spawn it from a script: write `$P/Assets/Scripts/Spawner.lua` with
   `function onCreate(ctx) ctx.scene.spawn('Assets/Prefabs/Snowball.prefab', {x = 0, y = 3, z = 0}) end`, then
   delete the scene's `Snowball` entity (`skate op entity.delete $P --scene MainScene --entity Snowball`) and attach the
   script to a new entity (in the editor: an empty entity with a Script component on `Assets/Scripts/Spawner.lua`;
   save). Run `skate run $P --frames 5 --track Snowball`. Expected: exit 0 and `tracked.Snowball` near `[0, 3, 0]`
   (a dynamic sphere may have started to fall).
6. A scene loaded mid-run: create `skate op scene.create $P --name Level`, add
   `skate op entity.createPrimitive $P --scene Level --type cube --name Player` and move it
   (`skate op entity.transform $P --scene Level --entity Player --position 5,0,0`). Change `Spawner.lua` to
   `function onUpdate(ctx, dt) ctx.scene.load('Level') end`. Run
   `skate run $P --scene MainScene --frames 5 --track Player`. Expected: exit 0, `tracked.Player` = `[5, 0, 0]`
   (before CLI-41: an immediate failure, Player is not in MainScene).
7. The same as a scenario: `$P/Scenarios/load-level.scenario.json` with
   `{"scene": "MainScene", "frames": 5, "track": ["Player"], "expect": {"positions": {"Player": {"min": [4, -1, -1], "max": [6, 1, 1]}}}}`
   (the box syntax is in docs/scenarios.md), then `skate test $P`. Expected: the scenario passes.
8. A typo still fails: `skate run $P --scene MainScene --frames 5 --track Nobody`. Expected: exit 1,
   `Tracked entities not found in scene 'MainScene' nor in any scene current during the run: Nobody`.
9. MCP: `prefab_create` and `scene_run` with `track` behave as steps 3-8.

## Run by the agent

Headless on a real project created from the Empty template (`PrefabCreateTrackOpsTest`): steps 3, 4, the spawn of
step 5 (a Lua `ctx.scene.spawn` of the created prefab, tracked with its child), 6 and 8. `SceneRunOpTest` still passes
(including its unknown-track refusal); `CliDocsTest` / `McpDocsTest` regenerated the references. Steps 7 and 9 were not
run through the installed CLI or an MCP client (no installed build on the agent's machine); they go through the same
`scene.run` the tests drive.
