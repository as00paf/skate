# CLI-81: a run uses the project settings set before it

In a project with a ball (dynamic) above a ground (static) in the default scene, save this as `layers.jsonl` in the
project folder. `[-2]` makes the Default layer pass through itself, `[-1]` is the normal table.

```jsonl
{"op": "project.setCollisionLayers", "args": {"table": {"rows": [-2]}}}
{"op": "scene.run", "args": {"frames": 120, "track": "Ball"}}
{"op": "project.setCollisionLayers", "args": {"table": {"rows": [-1]}}}
{"op": "scene.run", "args": {"frames": 120, "track": "Ball"}}
```

1. `skate batch . layers.jsonl --dry-run`: in the first run the ball ends below the ground, in the second it rests on
   it. The `.skateproject` file has not changed.
2. `skate batch . layers.jsonl`: the same.
3. Through the MCP tools, call `scene_run`, then rebind an action with `input_editBindings` and call `scene_run` again
   with a timeline that presses the new key: the game reacts to the new key.
4. Call `postprocess_setDefaults` with `{"profile": {"sceneExposure": 0.05}}`, then `scene_capture`: the picture is dark.
   `project_save` keeps the exposure in the project.

`project.setPhysicsRate` and the mixer levels had no effect on runs before, even when saved: a project whose physics
rate is not 60 now steps at its own rate in `scene.run`, as the exported game does.

Not changed: a capture uses graphics settings (quality, shadows, MSAA) that were set in its session, but not the ones a
project already had when the session opened. Scripts' `onFixedUpdate` still runs 60 times a second whatever the
physics rate, in the game too.

Checked by the agent: steps 1 and 2 by `OperationCommandsTest`, runs in a long session and online by
`RunProjectSettingsTest`, step 4 by `SceneCaptureOpGpuTest`. Step 3 was run through the session the MCP server uses, not
through the server.
