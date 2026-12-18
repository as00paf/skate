# INP-37: scenarios accept ui.pause (and the other engine ui.* actions)

## What changed

`ui.pause`, `ui.next` and `ui.prev` are now built in to every input system (`UiNavigationActions.register`, next to
`ui.confirm`, `ui.cancel` and the four directions). Before, only the game engine's UI systems defined them, so the
CLI session that checks a timeline (`project.play`, scenario files) reported `unknown input actions: ui.pause` even
though the game opened its pause menu. Defaults are unchanged: `ui.pause` is Esc / gamepad Start, `ui.next` Tab / RB,
`ui.prev` LB. A game that defines its own `ui.pause` keeps it.

## Checked by the agent

- `UiPauseTimelineTest` (engine-runtime): a fresh `InputSystem` knows every `ui.*` action the runtime UI reads; a
  timeline tapping `ui.pause` on frame 2 and frame 10 opens the real `PauseMenuSystem` on frame 2 and closes it on
  frame 10 (input system -> `ReaderUiInputSource` -> `UiInputSystem` -> pause menu), with no unknown actions.
- Input, UI, Key Bindings, headless-session and scenario tests stay green.

## Steps for the human

1. In a project with a scene that has a pause menu (any template: a running scene gets the engine pause menu), add
   `Scenarios/pause.scenario.json` (format: `docs/scenarios.md`) with an inline input:
   ```json
   {
     "scene": "<your scene>",
     "frames": 30,
     "input": [
       {"frame": 5,  "action": "ui.pause", "tap": true},
       {"frame": 20, "action": "ui.pause", "tap": true}
     ],
     "expect": {"noErrors": true}
   }
   ```
2. Run it: `skate test . Scenarios/pause.scenario.json` (or `skate op scenario.run . --scenarios pause.scenario.json`,
   or the MCP tool `scenario_run`).
   Expected: no `input` check line saying `unknown input actions: ui.pause`; the scenario passes.
3. `skate op project.play . --input <a timeline tapping ui.pause> --seconds 5`: the result's `unknownActions` is empty,
   and a screenshot taken between the two taps shows the pause menu.
4. Window › Key Bindings still lists Pause, Next tab and Previous tab under Navigation, with Esc / Start, Tab / RB, LB.

Not run by the agent: steps 1-3 through the installed `skate` CLI (it runs master, not this branch) and gamepad
Start/RB/LB on real hardware.
