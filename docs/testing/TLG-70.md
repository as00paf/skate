# TLG-70: editor operations from the CLI and the MCP server

The CLI and the MCP server now run the editor's operations (`editor/operations`) on a headless editor session: the
editor's own project loader and undo history, no window, assets kept as path references. This slice adds the
framework and the read operations; edits come with the EDT slices (EDT-175..183). `CliMcpParityGuardTest` lists
every editor command as routed, exempt (with a reason) or pending (with the task that routes it).

Below, `skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root. Use a scratch
folder for `<tmp>`.

## CLI

1. `skate sample --dir <tmp>`: creates `<tmp>/FeatureShowcase`.
2. `skate ops`: lists seven operations (`project.info`, `project.validate`, `project.pack`, `scene.list`,
   `scene.entities`, `entity.get`, `logs.list`), each with its kind and its `--` options. `skate ops --area scene`
   lists only the two `scene.*` ones.
3. `skate op scene.list <tmp>/FeatureShowcase`: prints one JSON line with `"default"` and the scenes, including
   `FeatureShowcase`. Engine log lines go to stderr, not into the JSON.
4. `skate op scene.entities <tmp>/FeatureShowcase --scene FeatureShowcase`: the entity tree; entities such as
   `[Physics] Box_0` with their paths and component types.
5. `skate op entity.get <tmp>/FeatureShowcase --scene FeatureShowcase --path "[Physics] Box_0"`: the entity as saved,
   with its components.
6. `skate op project.pack <tmp>/FeatureShowcase --stats`: `Builds/game.bin` is written; the JSON has `pack`, `bytes`
   and an `index` block.
7. Errors: `skate op scene.entities <tmp>/FeatureShowcase --scene Nope` prints `skate: scene.entities: Scene 'Nope'
   not found (open: ...)` and exits with 1. `skate op scene.entities <tmp>/FeatureShowcase` (no `--scene`) prints the
   usage with `'scene.entities' requires --scene <value>`.
8. Batch: write `<tmp>/calls.jsonl` with the two lines `{"op": "project.info"}` and
   `{"op": "scene.list"}`, then `skate batch <tmp>/FeatureShowcase <tmp>/calls.jsonl`: two JSON lines. Add a line
   `{"op": "scene.entities", "args": {"scene": "Nope"}}` between them: the run stops at it, exit code 1.
9. The old commands work as before: `skate validate <tmp>/FeatureShowcase` prints `Project is valid (...)`.

## MCP

1. `.\gradlew.bat :tools:mcp:installDist`, then point an MCP client at
   `tools/mcp/build/install/skate-mcp/bin/skate-mcp.bat` (see `tools/mcp/README.md`).
2. The tool list shows `project_info`, `project_validate`, `project_pack`, `scene_list`, `scene_entities`,
   `entity_get`, `logs_list`, the session tools `project_open`, `project_close`, `undo`, `redo`, `save`, and
   `create_project`, `create_sample`, `export_project`, `run_scene`.
3. Call `project_open` with `project` = `<tmp>/FeatureShowcase`: it returns the project info. Then `scene_entities`
   with only `scene` = `FeatureShowcase` works without passing the project again.
4. `undo` returns `"undone":false` (nothing to undo yet). `save` returns the project file. `project_close` closes it;
   `scene_list` with no `project` then fails with `No project is open: call project_open`.
