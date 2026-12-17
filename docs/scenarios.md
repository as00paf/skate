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
| `input` | Input timeline: a JSONL file next to the scenario, or the events inline as an array. Headless timelines use `frame`, windowed ones `t` (seconds); actions are project input action ids (skate-testing skill, "Input timelines"). An action the project does not define fails the scenario |
| `track` | More entity paths to report end positions for (every entity under `expect.positions` is tracked anyway) |
| `expect` | What must hold at the end (below). Without it, only `noErrors` is checked |

`frames` and `seconds` exclude each other: one scenario is either headless or windowed.

## Expectations

| Expectation | Passes when |
|---|---|
| `positions` | Each entity path's world position after the last frame is in its box: `{"min": [x, y, z], "max": [x, y, z]}` (a `null` bound is open, so `"min": [null, 1.6, null]` means "y at least 1.6"; either key may be left out) or `{"at": [x, y, z], "within": r}` (`r` a distance or `[rx, ry, rz]`). A destroyed entity fails. Headless only |
| `noErrors` | Default `true`: no `ERROR` log line and no log line holding the word `FAIL` during the run. `false` turns it off |
| `pass` | For each text: a log line holds the word `PASS` and the text, such as a test script's `TEST BallFalls: PASS` for `"TEST BallFalls"` |
| `fpsLow1` | The 1% low frame rate (`project.play`'s `fps.low1`) is at least this. Windowed only |
| `images` | Reported as skipped: image comparison arrives with CLI-b |

A script or module error, a missing scene or entity, a crash or a timeout fails the scenario at its `scene` line
(else `frames` or `seconds`); its expectations are then reported as skipped. A file that is not a valid scenario
fails at the line of the bad key.

## Running

```
skate test .                                   # every Scenarios/**/*.scenario.json, headless; windowed ones skipped
skate test . Scenarios/jump.scenario.json      # some scenarios (relative to the working directory or the project)
skate test . --windowed                        # windowed ones too (a desktop session and a GPU)
skate op scenario.run . --scenarios a.scenario.json,b.scenario.json
```

The result is one JSON value: `passed`, `failed` and `skipped` scenario counts, `scenarios` (per scenario: `path`,
`name`, `mode` (`headless`, `windowed`, `invalid`), `status` (`pass`, `fail`, `skipped`), and `checks`, each with
its `line`, `expect` label, `status` and `detail`), and `errors`, one per failed check. On a failure stderr also
lists each as `Scenarios/fall.scenario.json:9: positions.Ball: Ball at [0.000, 5.900, 0.000] is outside min ... on y`,
and the exit code is 1.

Headless scenarios run in one editor session, one after the other; each plays a fresh copy of its scene, so none
sees another's end state. A windowed scenario writes the game's logs under `Captures/scenarios/<name>-<time>/`.
