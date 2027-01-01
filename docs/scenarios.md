# Scenario files and `skate test`

A scenario is one user-like check of a game, kept in the project as a file: a scene played with an input timeline,
then what must hold at the end. `skate test <project>` runs every scenario of the project and exits non-zero when any
expectation fails, printing each failure as `file:line: message`. The same runner is the operation `scenario.run`
(`skate op scenario.run`, the MCP tool `scenario_run`). Design: docs/design/CLI-18.md.

## Where they live

`<project>/Scenarios/**/*.scenario.json`. They sit outside `Assets/`, so they are never packed or exported. Input
timelines a scenario names are found next to it.

## A scenario

```json
{
  "name": "Ball lands on the ground",
  "scene": "MainScene",
  "frames": 180,
  "dt": 0.0166667,
  "input": "jump.jsonl",
  "track": ["Player"],
  "expect": {
    "positions": {
      "Ball": { "min": [-1, 1.6, -1], "max": [1, 2.2, 1] },
      "Player": { "at": [0, 0, 5], "within": 0.5 }
    },
    "noErrors": true,
    "pass": ["TEST BallFalls"]
  }
}
```

| Key | Meaning |
|---|---|
| `name` | Shown in the report (default: the file name) |
| `scene` | Scene name (default: the project's default scene) |
| `frames` | **Headless**: play a copy of the scene this many fixed frames with `scene.run` (default 60). Runs anywhere, CI included |
| `seconds` | **Windowed**: play the real game in a window this long with `project.play` (exported, real time). Skipped unless `skate test --windowed` |
| `dt` | Seconds per frame, headless only (default 1/60) |
| `input` | Input timeline: a JSONL file next to the scenario, or the events inline as an array. Headless timelines use `frame`, windowed ones `t` (seconds); actions are project input action ids (skate-testing skill, "Input timelines"), or raw keys and buttons (below); `{"frame": 95, "text": "127.0.0.1"}` types into the focused UI text input. An action the project does not define fails the scenario |
| `track` | More entity paths to report end positions for (every entity under `expect.positions` is tracked anyway). A path may name an entity the start scene does not hold yet: one a script spawns, or one in a scene a script loads (`ctx.scene.load`). The run fails only when no scene current during the run held it |
| `clients` | **Online**, headless only: this many clients (1-8, within the project's max players) join a host of the scene (below) |
| `latencyMs`, `loss` | With `clients`: one-way delay of every datagram in milliseconds, and share of datagrams dropped, 0-1 (default 0; seeded, so a run repeats) |
| `expect` | What must hold at the end (below). Without it, only `noErrors` is checked |

`frames` and `seconds` exclude each other: one scenario is either headless or windowed.

## Raw keys and buttons

An event with `code` instead of `action` presses a key, a mouse button, a gamepad button or a stick or trigger, as the
player's own device does: the bindings, `ctx.controls.listen`, the menus and `ctx.input.isKeyPressed` all see it. Use it
to answer a rebinding screen and to press a rebound key; press actions everywhere else, so the check survives a change of
bindings. The codes are those of `ctx.controls` (docs/scripting-api.md); an unknown one fails the scenario by name.

```json
"input": [
  {"frame": 10, "action": "menu.rebind_jump", "tap": true},
  {"frame": 20, "code": "key.t", "tap": true},
  {"frame": 40, "code": "key.t", "press": true},
  {"frame": 50, "code": "key.t", "press": false},
  {"frame": 60, "code": "axis.left_x.neg", "value": 0.5},
  {"frame": 70, "code": "pad.a", "tap": true, "player": 1}
]
```

- `press` and `tap` work for every code. `value` is for an axis only: how far it is pushed the way the code names, 0 to
  1. A stick at half push goes through the project's dead zones, as a real one does.
- Gamepad codes press the first gamepad, or that of `player` (0-3); those gamepads count as connected during the run,
  with or without a real one. Keyboard and mouse codes take no `player`.
- A mouse button is pressed where the pointer is; a timeline does not move the pointer. A key types no text: use `text`.
- `ctx.controls.listen` never takes `key.escape` and `pad.start`, which cancel it, nor `key.f11`.
- Bindings the player changes in one scenario are gone in the next, headless or windowed.

## Expectations

| Expectation | Passes when |
|---|---|
| `positions` | Each entity path's world position after the last frame is in its box: `{"min": [x, y, z], "max": [x, y, z]}` (a `null` bound is open, so `"min": [null, 1.6, null]` means "y at least 1.6"; either key may be left out) or `{"at": [x, y, z], "within": r}` (`r` a distance or `[rx, ry, rz]`). A destroyed entity fails. Headless only |
| `noErrors` | Default `true`: no `ERROR` log line and no log line holding the word `FAIL` during the run. `false` turns it off |
| `pass` | For each text: a log line holds the word `PASS` and the text, such as a test script's `TEST BallFalls: PASS` for `"TEST BallFalls"` |
| `passEveryPeer` | As `pass`, but the host and every client must each log the line; a failure names those that did not. Needs `clients` |
| `fpsLow1` | The 1% low frame rate (`project.play`'s `fps.low1`) is at least this. Windowed only |
| `images` | Shots of the scene match their baseline images (below). Headless only; needs a display |

A script or module error, a missing scene or entity, a crash or a timeout fails the scenario at its `scene` line
(else `frames` or `seconds`); its expectations are then reported as skipped. A file that is not a valid scenario
fails at the line of the bad key.

## Online scenarios

`clients` plays the scene as `scene.run` does with it: a host and its clients, each on its own engine, in one process
over an in-process network (no sockets). Every game's scripts have their own `ctx.net`, already hosting or joined.

```json
{
  "scene": "Test_Lobby",
  "clients": 2,
  "latencyMs": 40,
  "loss": 0.02,
  "frames": 240,
  "expect": { "passEveryPeer": ["TEST Lobby"] }
}
```

```lua
-- Assets/Scripts/Tests/LobbyTest.lua, on an entity of Test_Lobby
local logged = false
function onUpdate(ctx, dt)
  local net = ctx.net
  if not net.isOnline then return end
  if net.isHost and #net.players == 3 then net.shared.phase = 'race' end
  if not logged and net.shared.phase == 'race' then
    logged = true
    ctx.log.info('TEST Lobby: PASS')
  end
end
```

The run fails when a client did not connect, does not see every player or did not load the host's scene. `input` plays
on the host, and `track` and `expect.positions` read the host's game. `noErrors` covers every game; its log lines
start with `[Host] ` or `[Client 1] `. The session keeps the last 2000 log lines of all games together, so log a
result once, not every frame. `images` and `replay.export` play one game and refuse `clients`.

## Image expectations

`expect.images` captures the scene with `scene.capture` (a second fixed-step play of the same scene, input and `dt`,
in deterministic capture mode) and holds each shot against a baseline PNG. Each shot is its own check,
`images[<frame>]` (`images[<name>]` for a named shot), reported at the `images` line.

```json
"images": {
  "at": [0, 180],
  "camera": "ShotCam",
  "width": 640, "height": 360,
  "tolerance": 2,
  "perceptual": 0,
  "maxDiff": 0,
  "masks": [[0, 0, 200, 40]]
}
```

| Key | Meaning |
|---|---|
| `at` | Shots: frame numbers from 0 (the loaded state) to the scenario's `frames`, and shot objects (below); default: the last frame |
| `camera` | Entity path of a camera to draw from (default: the game camera) |
| `view` | `[x, y, z]`: draw from a free camera at this position instead (not with `camera`) |
| `lookAt` | With `view`: entity path the free camera keeps looking at |
| `yaw`, `pitch` | With `view` and no `lookAt`: the free camera's angles in degrees (yaw 0 looks along -Z, pitch above 0 looks down) |
| `fov` | With `view`: vertical field of view in degrees (default 60) |
| `width`, `height` | Shot size in pixels (default 640 x 360) |
| `ui` | Draw the game UI (default `true`) |
| `quality` | `medium` (default) draws with the same graphics whatever the project's settings, so a changed setting breaks no baseline; `project` draws with the project's own graphics quality, shadows, textures and LOD |
| `tolerance` | Levels (0-255) a pixel's channel may be off and still match (default 2) |
| `perceptual` | 0-1: when above 0, a pixel over `tolerance` still matches if its perceived colour distance (YIQ, as pixelmatch; about 0.97 black to white, 0.01 a barely visible tint) is at most this (default 0, off) |
| `maxDiff` | Share (0-1) of the compared pixels allowed to differ (default 0) |
| `masks` | Regions left out, `[x, y, width, height]` in pixels from the top-left (a clock, a frame counter) |
| `baselines` | Baseline folder, relative to the scenario (default `<scenario file name>.baselines` next to it, such as `Scenarios/jump.baselines/frame-0180.png`) |

The view keys (`camera`, `view`, `lookAt`, `yaw`, `pitch`, `fov`, the same as `scene.capture`'s) are every shot's
view. A shot object in `at` gives one shot its own view, so one scenario can hold an image of each area of a scene:

```json
"images": {
  "at": [
    180,
    {"frame": 180, "name": "ramp", "view": [4, 3, 4], "lookAt": "Ramp"},
    {"frame": 60, "name": "rails", "view": [-6, 2, 0], "yaw": 90, "pitch": 10, "fov": 50},
    {"name": "finish", "camera": "FinishCam"}
  ]
}
```

| Shot key | Meaning |
|---|---|
| `frame` | Frame to shoot (default: the last frame) |
| `name` | The shot's check (`images[ramp]`) and baseline (`ramp.png`) instead of the frame's; starts with a letter, then letters, digits, `-`, `_`. Two shots of one frame need different names |
| `camera`, `view`, `lookAt`, `yaw`, `pitch`, `fov` | The shot's view; when it gives any of them, they replace the `images` view keys for this shot |

Each view is a separate capture of the same scene, input and step (`view-<n>/` in the run's folder when there are
several), so frame 180 is the same state in every view.

A shot that differs fails with the count (`5321 of 230400 pixels differ (2.310%), largest channel difference 120`)
and leaves two images in the run's folder `Captures/scenarios/<name>-<time>/`: `diff-<frame>.png` or `diff-<name>.png` (differing pixels
red on the faded baseline, masks blue) and `compare.png` (baseline, shot and diff side by side, one row per failed
shot; the MCP tool returns it as an image). A missing baseline fails too, naming the shot to look at.

`skate test . --update-baselines` (operation option `updateBaselines`) writes this run's shots as the baselines
instead of comparing them; look at them, then commit them with the scenario. Run it after an intended visual change.

Scenes that stream terrain are not yet repeatable to the pixel (chunks draw in load order until REN-115): keep image
expectations to scenes without streamed terrain, or give them a `maxDiff`.

## Running

```
skate test .                                   # every Scenarios/**/*.scenario.json, headless; windowed ones skipped
skate test . Scenarios/jump.scenario.json      # some scenarios (relative to the working directory or the project)
skate test . --windowed                        # windowed ones too (a desktop session and a GPU)
skate test . --update-baselines                # write expect.images shots as the new baselines
skate op scenario.run . --scenarios a.scenario.json,b.scenario.json
```

The result is one JSON value: `passed`, `failed` and `skipped` scenario counts, `scenarios` (per scenario: `path`,
`name`, `mode` (`headless`, `windowed`, `invalid`), `status` (`pass`, `fail`, `skipped`), and `checks`, each with
its `line`, `expect` label, `status` and `detail`), and `errors`, one per failed check. On a failure stderr also
lists each as `Scenarios/fall.scenario.json:9: positions.Ball: Ball at [0.000, 5.900, 0.000] is outside min ... on y`,
and the exit code is 1.

Headless scenarios run in one editor session, one after the other; each plays a fresh copy of its scene and starts
as a new player: no save slot, no achievement, quest or skill progress, currencies at their initial balance, full shop stock,
the project's own bindings and an empty local leaderboard. None sees another's end state, and the player's own data is never read or changed. With
`SKATE_ONLINE_URL` set, the test service keeps its scores and the player's name between scenarios.

Scenarios with `images` need a GPU and a desktop session (the capture opens a hidden window); without one their shots fail with the capture's error. A windowed scenario writes the game's logs under `Captures/scenarios/<name>-<time>/`.
