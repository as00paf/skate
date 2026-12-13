# Skate MCP server

Model Context Protocol server (stdio, newline-delimited JSON-RPC 2.0) that exposes the Skate CLI services
(`tools/cli`) plus project introspection. It is headless and never opens a window.

Build: `gradlew.bat :tools:mcp:installDist`, then run `tools/mcp/build/install/skate-mcp/bin/skate-mcp.bat`.

Client config example:

```json
{ "mcpServers": { "skate": { "command": "C:/path/to/tools/mcp/build/install/skate-mcp/bin/skate-mcp.bat" } } }
```

One project stays open at a time, in a headless editor session (the editor's own `ProjectManager` and undo
history, assets kept as path references). Edits stay in memory until `save`, as in the editor.

The operation tools are generated from the editor's operation registry (`EditorOperations.all`): one tool per
operation, named after its id with `.` as `_` (`scene.entities` → `scene_entities`), with a JSON schema built from
its parameters. Each also takes an optional `project` (a `.skateproject` file or its folder), opened first when it is
not the open project. `tools/list` shows the current set; today they are the reads:

| Tool | Purpose |
|------|---------|
| `project_info` | Name, file, scenes and missing asset references |
| `project_validate` | Validate the project file, its scenes and assets folders |
| `project_pack` | Pack assets into `Builds/game.bin` (`stats`: index size and decode time) |
| `scene_list` | Scenes of the project |
| `scene_entities` | Scene tree with component types (entity `path` = names joined by `/`) |
| `entity_get` | Full serialized components of an entity |
| `logs_list` | Engine log entries from the session |

Session tools:

| Tool | Purpose |
|------|---------|
| `project_open` | Open a project for the operation tools |
| `project_close` | Close it; unsaved edits are refused unless `discard` is true |
| `undo`, `redo` | Undo or redo the last edit |
| `save` | Write the open project's scenes and project file |

Kept until their operations exist:

| Tool | Purpose |
|------|---------|
| `create_project`, `create_sample` | Create a project / a sample (`name`: feature-showcase, marble-run, tetris, big-island, parkour, racing) |
| `export_project` | Validate, pack and export `game.bin` |
| `run_scene` | Run a scene headless, return engine stats |
