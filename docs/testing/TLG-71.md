# TLG-71: the CLI and MCP have no project loader or export of their own; docs generated from the registry

The CLI's own project loader and its pack-and-copy export are gone (`SkateCliService` is deleted). The original
commands are now aliases of editor operations:

| Command | Operation |
|---|---|
| `create`, `sample` | `project.create` (on a session with no project open) |
| `validate` | `project.validate` |
| `pack [--stats]` | `project.pack` |
| `export --out <folder> [--target ...]` | `project.export` (the editor's exporter); default target `pack_only` |
| `run` | `scene.run` (new: plays a copy of the scene, the project is not changed) |

The aliases print the operation's JSON result; `validate` still prints `warning:` / `error:` lines and
`Project is valid (<n> scenes)` or `Project is invalid`. The MCP server lost its `create_project`, `create_sample`,
`export_project` and `run_scene` tools: use `project_create`, `project_export` and `scene_run`. `project_create` works
with no project open. `docs/cli.md` and `tools/mcp/README.md` are generated from the operation registry.

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`). Use a scratch folder for `<tmp>`.

## CLI

1. `skate create Demo --dir <tmp>` prints `{"name":"Demo","projectFile":"<tmp>\\Demo\\Demo.skateproject"}` (first line) and exits 0.
   Running it again fails (exit 1) because the folder exists.
2. `skate validate <tmp>/Demo` prints `Project is valid (1 scenes)` (exit 0). `skate validate <tmp>/Nope` prints
   `error: Project not found: ...` and `Project is invalid` (exit 1).
3. `skate run <tmp>/Demo --frames 5 --dt 0.1` prints
   `{"scene":"MainScene","frames":5,"simulatedSeconds":0.5,"wallMillis":...,"gameObjects":...,"components":...}`.
   `Scenes/MainScene.scene` is not modified (check its timestamp).
4. `skate pack <tmp>/Demo --stats` prints `{"pack":".../Builds/game.bin","bytes":...,"index":{...,"summary":"pack index: ..."}}`.
5. `skate export <tmp>/Demo --out <tmp>/out` prints `{"outputDir":"<tmp>\\out","assets":...,"packedBytes":...,"warnings":[]}`
   and `<tmp>/out/game.bin` exists. With `--target windows` (after `.\gradlew.bat gameJar`), the folder also gets the
   game jar and launcher, as **File › Export** in the editor makes them.
6. `skate sample falling-blocks --dir <tmp>` creates `<tmp>/FallingBlocks`; `skate validate <tmp>/FallingBlocks` is valid.
7. `skate help` shows the aliases note at the end and `--target` on `export`.

## MCP

With the MCP server running (`docs/testing/TLG-70.md`):

8. `tools/list` has no `create_project`, `create_sample`, `export_project` or `run_scene`.
9. With nothing open, `project_create` with `{"name":"Fresh","folder":"<tmp>"}` creates and opens the project;
   `scene_list` then shows `MainScene`.
10. `scene_run` with `{"frames":2}` returns the stats; `undo` then returns `"undone":false` (a run changes nothing).
11. `project_export` with `{"outputDir":"<tmp>/mcp-out","target":"PACK_ONLY"}` writes `<tmp>/mcp-out/game.bin`.

## Docs

12. `docs/cli.md` lists every operation with its options; `tools/mcp/README.md` lists every tool with its arguments.
    Both say they are generated; `CliDocsTest` / `McpDocsTest` rewrite them (and fail once) when an operation changes.

Automated: `CommandAliasesTest`, `CliDocsTest`, `SampleExportTest` (exports every sample through `project.export` and
loads the pack from another folder), `SkateMcpServerTest`, `McpDocsTest`, `SceneRunOpTest`, `CliMcpParityGuardTest`
(`pending` and `migrating` empty).
