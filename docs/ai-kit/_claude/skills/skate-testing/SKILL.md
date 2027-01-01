---
name: skate-testing
description: "Testing a game headless: validate, `scene.run` with frames and a fixed time step, the project seed for repeatable runs, `logs.list`, a smoke run per scene, screenshots with `scene.capture`, clips and contact sheets with `scene.record`, playing the real game with `project.play` (crashes, screenshots, frame rate), input timelines, test scripts that log PASS or FAIL, and proving a check can fail. Use for checking that a change works, smoke runs, seeing what the player sees, game tests and reading the logs. Not for fixing what a test finds (read the skill of that area)."
---

# Skate Testing

Nothing is done until it is checked. A Skate project has no unit-test runner; you check it with three tools that
work headless and exit non-zero on failure: `skate validate`, `skate run` (the `scene.run` operation) and the log
(`logs.list`). Never report work done on the strength of "it should work".

## After every change

1. `skate validate .`: the project file, every scene and the assets folder. Errors must be zero. Read every warning:
   `Missing asset: ...` is a broken reference the game will hit.
2. For scenes and gameplay: run the scene and read the log in the **same session**, with `skate batch . check.jsonl`:
   ```jsonl
   {"op": "scene.run", "args": {"scene": "MainScene", "frames": 300}}
   {"op": "logs.list", "args": {"limit": 200}}
   ```

   Each `skate op` call is a new session with an empty log, so `skate run .` followed by `skate op logs.list .`
   shows nothing of the run. Use `skate batch`, or the MCP tools (one long session), or read the engine log lines
   that `skate run` prints on stderr.
3. Zero entries with `"level": "ERROR"`. Warnings are allowed only when you know why each one is there.

## What `scene.run` does

`scene.run` copies a scene (unsaved edits of the session included) and plays the copy as the game does: physics,
the gameplay systems (characters, vehicles, animation, AI, game UI logic) and scripts, `--frames` times with a fixed
`--dt` (default 1/60 s). Then it throws the copy away: the project is never changed, so it is safe to run at any
time. It reports `frames`, `simulatedSeconds`, `wallMillis`, `gameObjects` and `components`. A scene that fails to
load, a component that throws, or a script that does not compile or throws fails the run (non-zero exit), with the
script's path and line. What the run logs goes to the session's log (`logs.list`).

There is no window, rendering or sound in a headless run. `--track Ball,Level/Door` reports each entity's world position
after the last frame under `tracked` (`null` when destroyed): did it fall, move or break? `--input` plays an input timeline (see below); the result lists the actions it names that the project does not define under `unknownActions`.

## Seeing the game: `scene.capture`

`scene.capture` plays a copy of the scene like `scene.run`, then renders it as the game draws it (game camera, game
UI, no editor overlays) and writes PNGs to `Captures/capture/<scene>-<time>/`. It needs a GPU and a desktop
session, so it does not run in CI. Use it to check what the player sees: a camera that frames the player, a UI that
fits the screen, a level that looks right.

```
skate op scene.capture . --at 0,60,120 --width 1920 --height 1080 --view 0,20,20 --lookAt Player --ui false
```

`--at` takes several shots in one run and writes `sheet.png`, a contact sheet of them: open that one image instead
of each shot. The MCP tool `scene_capture` returns the image in its result. Errors logged during the run are listed
under `errors` and fail the call, so a capture is a smoke test too. What the scripts log is in `logs.list` of the same session.

A capture, a `scene.record` and a `replay.export` run what `scene.run` runs: scene scripts, project scripts and the game module
of `Code/` (its systems, event handlers and options). `Code/` that does not compile or load fails the call before anything is
drawn, and an error in it is listed under `errors`. Frame 0 shows the loaded scene, before any of that code runs. In a session that
stays open (MCP), run `code.build` after you change the module, or the old one plays.

## Watching motion: `scene.record`

`scene.record` renders a clip of a scene copy offline, at a fixed step, so it is the same on any machine (no
audio). It writes a numbered PNG sequence, `sheet.png` (12 frames spread over the clip, each labelled with its frame
and time) and, when `ffmpeg` is on the PATH, `video.mp4`. Without ffmpeg the frames and the sheet are kept and
`videoNote` says the mp4 needs ffmpeg. Read the sheet: you cannot watch the mp4, it is for people.

```
skate op scene.record . --seconds 3 --fps 60 --input jump.jsonl --sheet 16 --view 0,10,15 --lookAt Player
```

`--fps` is at most 1/`--dt`: at 30 fps and dt 1/60 every 2nd frame is rendered. The MCP tool `scene_record`
returns the sheet as an image. For a video with sound to show people: `replay.export` (`--from`, `--to`, `--out`).

## Playing the real game: `project.play`

The scene operations play one scene copy at a fixed step. `project.play` plays the real game in a window, in real
time, as an exported game runs: scene changes, menus, pause, saves, audio, the real frame loop. It exports the
project as saved on disk (save first) to `.skate/play/build`, or plays an exported build with `--build`, and runs
it as a child process, so a crash or a hang never takes your tool down.

```
skate op project.play . --seconds 10 --input run.jsonl --shotEvery 2 --window hidden
skate op project.play . --build Builds --seconds 30 --record true
```

The result says how the game ended (`exit`: `ok`, `crash` with the stack in `crash`, or `timeout` when it did not
quit), the `errors` and `warnings` it logged, the frame rate (`fps.avg`, `fps.low1`), the screenshots and their
`sheet.png` (the MCP tool `project_play` returns it as an image) and, with `--record`, `video.mp4` (ffmpeg on the
PATH, no audio). A crash, a timeout or a logged error fails the call. Its timeline uses `t` (seconds), not `frame`.

## Input timelines

`--input` (on `scene.run`, `scene.capture`, `scene.record`) presses the project's input actions by simulated frame.
A JSONL file, or the same events inline as a JSON array (`project.play` takes `t` in seconds):

```
{"frame": 0,  "action": "Steer", "value": -0.5}
{"frame": 60, "action": "Jump",  "press": true}
{"frame": 64, "action": "Jump",  "press": false}
{"frame": 90, "action": "Pause", "tap": true, "player": 1}
{"frame": 95, "text": "127.0.0.1"}
```

Each event has `action`, `frame` and one of `value`, `press` or `tap`; `text` alone types into the focused text input
(submit: tap `ui.confirm`). `"player"` (0-3) drives that local player's gamepad. A bad line fails with its number.
`"code": "key.t"` (`mouse.left`, `pad.a`, any `ctx.controls` code) for `action` presses a raw key: only to test rebinding.

## Scenario files: `skate test`

Keep a check as `Scenarios/<name>.scenario.json` (scene, frames or seconds, input, clients for an online run, expect:
positions, pass, passEveryPeer, noErrors, images). `skate test .` runs all, exits 1 naming each failure `<file>:<line>: <why>`. Images match
baselines (diff and compare sheet on failure); after an intended change: `--update-baselines`, look, commit. Per area,
an `at` `{"frame": 120, "name": "ramp", "view": [4, 3, 4], "lookAt": "Ramp"}` (or `camera`, `fov`) checks `ramp.png`.

## Prove the check can fail

A check that cannot fail proves nothing. Once per new kind of check, and whenever one passes suspiciously easily:
(1) break the thing it checks on purpose (wrong value, deleted entity, a script that throws); (2) run the check and see
it fail, with the error you expect; (3) undo the break and see it pass again.
`ctx.properties` already holds the `@param` default: to break or tune a value change that default, not the `?:` fallback.

## Game tests: scripts that log PASS or FAIL

A test is a script on an entity of a **test scene** that watches the game and logs the result. Errors in the log
are the failure signal, so a test logs `ctx.log.error` for a failure and `ctx.log.info` for progress.

```kotlin
// Assets/Scripts/Tests/BallFallsTest.kts: the ball must fall below y = 1 within 2 seconds.
var done = false

onCreate { ctx -> ctx.log.info("TEST BallFalls: started") }

onUpdate { ctx, dt ->
    if (done) return@onUpdate
    val ball = ctx.scene.find("Ball")
    if (ball == null) { ctx.log.error("TEST BallFalls: FAIL no Ball"); done = true; return@onUpdate }
    if (ball.transform.position.y < 1f) { ctx.log.info("TEST BallFalls: PASS"); done = true }
    else if (ctx.time.elapsed > 2f) { ctx.log.error("TEST BallFalls: FAIL y=${ball.transform.position.y}"); done = true }
}
```

Rules:

- Every test logs `started` in `onCreate` and ends with exactly one `PASS` or `FAIL`. **No `PASS` line in the log
  is a failure**, even with zero errors: it means the test never ran or never finished (too few frames, or a
  test entity left out of the scene). Report that instead of a pass.
- Put tests in their own scenes (`Scenes/Test_*.scene`), never in a shipped scene, and leave them out of exports
  with `project.export --excludedScenes`.
- Give each test enough frames: `--frames` = seconds x 60 plus a margin.
- One behaviour per test, named after it. Scripts find entities by name (`ctx.scene.find`), so a test also catches
  renamed entities.

## Repeatable runs

- `ctx.random` draws from the project seed, so the same seed gives the same game. Set it before you compare two runs:
  - In one session (`skate batch` or the MCP tools), a `project.setRandomSeed` call applies to every later run,
    capture and recording, saved or not. With `skate batch --dry-run` the project keeps its own seed.
  - `skate op project.setRandomSeed . --seed 12345` (skate-project) saves the seed in the project, for every later
    command. `project.play` always plays the saved seed.
- The other project settings (bindings, collision layers, physics rate, mixer, look) work the same way: a run uses them
  as they are in the session when it starts, saved or not.
- Graphics settings (quality, shadows, textures, LOD) are the exception: captures, recordings, replay videos and
  scenario `images` always draw at medium quality, so a changed setting breaks no baseline. To see the project's own
  quality, pass `--quality project` (`"quality": "project"` in `images`).
- Keep `--dt` the same between runs you compare; physics results change with the step.
- A test that passes only sometimes is a failing test: run it several times before you call it fixed.
- `ctx.leaderboards` never calls the live service in a run: a fresh local board answers, or a fake you run (`/v1`
  routes of `docs/online-service.md`) set in `SKATE_ONLINE_URL`. A callback runs the frame after its call.

## A smoke run of every scene

Before a hand-off or an export, run every scene: `skate op scene.list .` lists them, then one batch line per scene
(`{"op": "scene.run", "args": {"scene": "<name>", "frames": 120}}`) followed by one `logs.list`. Report per scene:
ran or failed, and the errors.

## Reading results

- `skate op`, `skate run` and each `skate batch` line print one JSON value on stdout (`skate validate` prints its
  errors and warnings as text); engine log lines go to stderr. A non-zero exit is a failure even if the JSON looks fine.
- `logs.list` entries have `level` (`INFO`, `ACTION`, `WARN`, `ERROR`), `source` (`engine`, `editor`, `game`) and
  `message`. Script log lines start with the script's path in brackets.
- A script that throws fails the run, but a test's `FAIL` and an engine `ERROR` are only log lines: the run can
  report success with them. Always read the log.
- `entity.get` and `scene.entities` show the saved state, not the state at the end of a run: a run never writes
  back. Use `--track` for end positions, and log other values from a test script.

## Worked example

Adds a smoke test and a falling ball to the default scene, then plays it in one session (`skate batch . test.jsonl`):
the log must hold `TEST Smoke: PASS` and the tracked ball must end below y = 6 (in a real game, use a test scene).

```jsonl
{"op": "script.save", "args": {"path": "Assets/Scripts/Tests/SmokeTest.kts", "text": "onCreate { ctx -> ctx.log.info(\"TEST Smoke: started\") }\nonUpdate { ctx, dt -> if (ctx.time.elapsed > 0.5f) ctx.log.info(\"TEST Smoke: PASS\") }\n"}}
{"op": "entity.create", "args": {"scene": "MainScene", "name": "SmokeTest"}}
{"op": "component.add", "args": {"scene": "MainScene", "entity": "SmokeTest", "type": "ScriptComponent"}}
{"op": "script.setPath", "args": {"scene": "MainScene", "entity": "SmokeTest", "path": "Assets/Scripts/Tests/SmokeTest.kts"}}
{"op": "entity.createPrimitive", "args": {"scene": "MainScene", "type": "SPHERE", "name": "Ball", "halfExtents": "0.5,0.5,0.5", "body": "DYNAMIC"}}
{"op": "entity.transform", "args": {"scene": "MainScene", "entity": "Ball", "position": "0,6,0"}}
{"op": "project.validate", "args": {}}
{"op": "scene.run", "args": {"scene": "MainScene", "frames": 60, "track": "Ball"}}
{"op": "logs.list", "args": {"limit": 100}}
```

Then look for `TEST Smoke: PASS` and no `ERROR` in the last result, and a `tracked` `Ball` y below 6 in the
`scene.run` result. `skate batch` saves the scene at the end; `--dry-run` tries the lines without keeping them.

## Hand-off report

End a testing task with: what was checked (commands, scenes, tests), pass or fail for each, every error message
verbatim, and what could not be checked headless (looks, sound, feel), so the next agent or a human checks it.

## References

- [`references/operations.md`](references/operations.md): Operations
