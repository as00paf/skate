# CLI-80: a run uses the seed set before it

Use a project with a script that logs `ctx.random.nextInt(1000000)` in its `onCreate`, on an object of the default
scene. Save this as `seeds.jsonl` in the project folder:

```jsonl
{"op": "project.setRandomSeed", "args": {"seed": "1"}}
{"op": "scene.run", "args": {"frames": 1}}
{"op": "project.setRandomSeed", "args": {"seed": "2"}}
{"op": "scene.run", "args": {"frames": 1}}
{"op": "project.setRandomSeed", "args": {"seed": "1"}}
{"op": "scene.run", "args": {"frames": 1}}
{"op": "logs.list", "args": {}}
```

1. `skate batch . seeds.jsonl --dry-run`: in the last line, the first and third numbers are the same and the second is
   different. The `.skateproject` file has not changed.
2. `skate batch . seeds.jsonl`: the same three numbers. The project now has seed 1.
3. The same calls through the MCP tools (`project_setRandomSeed`, `scene_run`, `logs_list`) give the same numbers, before
   and after a save.

Checked by the agent: steps 1 and 2 by `OperationCommandsTest`, and the session the MCP server uses, online runs
included, by `SceneRunOpTest`. `scene.capture`, `scene.record` and the replay export take the same seed; they were
changed the same way but not run.
