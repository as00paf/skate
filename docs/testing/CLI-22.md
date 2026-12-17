# CLI-22: project.play --track: how to test

`project.play` gains `--track` (MCP `track`), like `scene.run`'s: comma-separated entity paths (`Parent/Child`). When
the play time is up, the game writes the tracked entities' world positions (on the frame that asks it to quit) and the
result reports them:

```json
"trackedAt": 10.005,
"tracked": {"Mover": [10.931, 0.0, 7.634]}
```

`trackedAt` is seconds since the game's first frame. A path is `null` when the entity is gone. Both are `null` with a
warning when the game reported nothing: it ended early (crash, window closed) or the build was exported before
CLI-22 (re-export it, or play without `--build`). Without `--build`, a path the project's scene does not have fails
the call before the export.

## Automated (run by the agent)

- `PlayOpsTest`: the automation file asks for the tracked paths (trimmed, duplicates dropped) and the result reports
  them; a game that reports nothing gives nulls and a warning; no `--track`, no request; an unknown entity fails
  before the export.
- `GameAutomationTest`: the game parses `track` and `trackFile`; the positions are written once, on the close frame;
  a position lookup that throws gives null and the game still quits; `worldPosition` follows `Parent/Child`, live
  entities only.
- **Windowed run (the acceptance, done once with a temporary probe):** a project with EDT-204's Lua mover; a 10 s take
  recorded headless at 50 fps through `PlayInputRecorder` (end `(10.90, 0, 7.68)`); the scene saved; then the real
  `project.play --seconds 10 --input <take> --track Mover --width 800 --height 450` (export, game window,
  118 fps). Reported `trackedAt` 10.005, `Mover` `[10.931, 0.0, 7.634]`: within 0.05 of the take, inside EDT-204's
  tolerance (4/60 × 7 input changes = 0.47).

## Manual

Use any project whose player moves with input actions, with a take recorded as in EDT-204 (Game View toolbar,
**Record input**, saved to `Captures/input/<scene>-<time>.jsonl`). Write `skate` for
`tools\cli\build\install\skate\bin\skate.bat`.

1. In the editor, note the player's entity path in the Hierarchy (such as `Player`, or `Level/Player`) and where the
   player ended in the take. Save the scene.
2. Run `skate op project.play <project folder> --scene <scene> --seconds 10 --input <project folder>\Captures\input\<take>.jsonl --track <path>`.
   Expected: the game window plays the take and closes by itself; the JSON has `"trackedAt"` near 10 and
   `"tracked": {"<path>": [x, y, z]}` close to where the player ended in the take (real-time frame steps and
   physics make it close, not exact).
3. Add a path that does not exist: `--track <path>,Nobody`. Expected: the call fails at once, "Entity 'Nobody' not
   found in scene ...", and no window opens.
4. With `--build <an export made before this change>` and `--track <path>`: expected `"tracked": {"<path>": null}`,
   `"trackedAt": null` and a warning saying the game reported no tracked positions.
5. MCP: call the `project_play` tool with `{"seconds": 10, "input": "<take>", "track": "<path>"}`: the same
   `tracked` and `trackedAt` fields.

Not run by the agent: the manual steps (CLI install, MCP client); the windowed replay itself was run by the agent
(above).
