---
name: skate-operations
description: "How to drive the engine headless: `skate op`, `skate ops`, `skate batch`, operation kinds, `--dry-run`, JSONL batches, the MCP tools and reading results and errors. Use for finding the operation for a task and running operations from the shell or through MCP. Not for what a given area's operations mean (read that area's skill)."
---

# Skate Operations

Everything the Skate editor does to project data is an **operation**: an id (`entity.create`), a kind, and named
options. The `skate` command line and the `skate` MCP server run the same operations on the project folder, with
no window. This skill is how to find and run them; what each area's operations mean is in that area's skill (the
index in `references/operation-index.md` names it).

## Kinds

| Kind | What it does | Safe to try? |
|---|---|---|
| `query` | Reads only (`scene.entities`, `entity.get`, `project.info`). | Always. |
| `edit` | Changes the project as one undoable step (`entity.transform`, `component.set`). | With `--dry-run`. |
| `file` | Writes or deletes files and cannot be undone (`scene.save`, `project.export`, `file.delete`). | Think first; `file.delete --onlyUnused true` refuses when a scene or another file uses the file. |
| `async` | Starts work that completes later and waits for it (`navigation.bake`). | As its result says. |

## Finding an operation

1. The index (`references/operation-index.md`) lists every id with a one-line description and its skill.
2. `skate ops --area <area>` prints an area's operations with every option, its type and whether it is required.
3. `skate ops --grep <words>` lists only the operations whose id, description or options contain every word, id
   matches first (`skate ops --grep rigid body`); `--area` narrows it. In MCP: the `operations_search` tool
   (`query`, optional `area`).

Never guess an id or an option name: an unknown one is an error. Option types: `string`, `int`, `float`, `bool`,
`path` (relative to the project), `entity` (a path, `Parent/Child`), `component` (a type such as `BoxCollider3D`),
`json` (a JSON value).

## The command line

```
skate op <id> <project> --<option> <value> ... [--dry-run]
skate batch <project> <file.jsonl> [--dry-run]
```

- `<project>` is the folder (`.`) or its `.skateproject` file.
- A `bool` option alone means `true` (`--directory`); `--directory false` turns it off.
- A `json` option takes one shell argument: quote it (`--fields '{"mass": 2}'` in bash; in PowerShell or cmd, prefer
  a batch file, which needs no shell quoting).
- The result is one JSON value on stdout; engine logs go to stderr. Exit code 0: success; 1: the operation failed
  (the reason is on stderr, starting `skate: <id>:`); 2: the command line itself is wrong.
- A successful `skate op` saves the changed scenes and the project file. `--dry-run` runs it on a temporary
  copy of the project and keeps only new `Captures/` and `Builds/` files: the way to test an edit you are unsure of.
  In a dry run, `--out` and `--outputDir` must be in one of these two folders or outside the project.
  When another program changes one of these files meanwhile, nothing is saved and the message says so: run it again.

## Batches

A batch file has one operation per line, `{"op": "<id>", "args": {...}}`, with the option names without `--`. Blank
lines and lines starting with `#` are skipped. The batch runs in one session, stops at the first failure and then
saves nothing; when every line succeeds it saves once at the end. The editor may save the project meanwhile: a batch
leaves those files alone, and when it changed one of them too it saves nothing and names it (run it again). Use a
batch for any change of more than two operations: it is faster (one project load), atomic, and the file documents
what you did.

## Worked example: put a crate on the ramp

```
skate ops --grep primitive                                 # how to make a box: entity.createPrimitive
skate ops --area entity                                    # its options: --scene, --type, --name, --halfExtents, --body
skate op scene.entities . --scene MainScene                # is there a Level/Ramp? where is it?
skate op entity.get . --scene MainScene --path Level/Ramp  # its Transform, to pick a position
```

`crate.jsonl`:

```
# A 0.8 m crate above the ramp, falling onto it
{"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "CUBE", "name": "Crate", "halfExtents": "0.4,0.4,0.4", "body": "DYNAMIC"}}
{"op": "entity.transform", "args": {"scene": "MainScene", "entity": "Crate", "position": "0,2,6"}}
{"op": "scene.entities", "args": {"scene": "MainScene"}}
```

```
skate batch . crate.jsonl --dry-run    # every line runs; read the new entity in the scene.entities output
skate batch . crate.jsonl
skate op component.set . --scene MainScene --entity Crate --component RigidBody3D --fields '{"mass": 25}'
skate validate .
```

Each line's JSON result is printed in order, so a query after an edit (`scene.entities` above) shows its effect
in the same run.

## MCP

The MCP server (`skate-mcp`, server name `skate`) offers one tool per operation, named after the id with `.` as
`_` (`entity_get`, `component_set`), with the same options as arguments (no `--`), plus session tools:

| Tool | Does |
|---|---|
| `project_open` | Opens a project (`project`: its folder); it stays open for the next calls. |
| `save` | Writes the open project's changed scenes and project file. |
| `undo`, `redo` | Steps through the edits of this session. |
| `project_close` | Closes the project; refuses while edits are unsaved unless `discard` is true. |

Unlike `skate op`, MCP edits stay in memory until you call `save`, and you can `undo` them. When the editor, `skate op`
or Git changed a file since this session read it, saving that file is refused and the message names it. Load the other
version with `scene_reload` or `project_reload` and make your edits again, or replace it on purpose with `scene_save` or
`project_save` and `overwrite` true. Then call `save` again. Every operation tool
also takes a `project` argument that opens that project first. `project_create` and `project_load` work with no
project open.

## Common mistakes

- `Unknown operation`: check the id in the index; ids are case-sensitive (`entity.createPrimitive`).
- `Unknown option '--x'`: run `skate ops --area <area>` and use the listed name.
- `... must be x,y,z`, `... must be an object`: the value's shape is wrong; copy the shape from the option's
  description or from `entity.get`.
- A path that resolves to no entity: list the scene with `scene.entities` and copy the path.
- Running ten `skate op` calls where one batch would do: each call loads the whole project again.
- Forgetting `save` in MCP: the edits are lost when the project closes.
- Retrying the same failing command unchanged: read the message, fix the cause, then run again.

## References

- [`references/operations.md`](references/operations.md): Operations
- [`references/operation-index.md`](references/operation-index.md): Operation index
