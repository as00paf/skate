# SMP-19: Feature Showcase "Co-op" station (local co-op, one gamepad per player)

Needs two gamepads for steps 3 to 7. The agent ran steps 1, 2 and 8 (headless scenario, a Play screenshot); steps 3 to 7 need two physical pads and were not run by the agent.

## Setup

1. Create a new project from the **Feature Showcase** template (or `skate sample --dir <folder>`), open it. In Scene Hierarchy: `[Co-op] Area`, `[Co-op] Station`, `[Co-op] Cube: player 1 (red)`, `[Co-op] Cube: player 2 (blue)`, `[Co-op] Sign post` and `[Co-op] Sign: needs two gamepads (one cube each)`. Select a cube: its **Input State** shows **Player** 0 (red) or 1 (blue).
2. **Key Bindings**, category *Showcase*: **Co-op move X** (Left Stick Right) and **Co-op move Y** (Left Stick Up), no keyboard key.

## In Play

3. Press **Play**, click **Co-op: between Shadows and Nature** in the area list (the camera flies to the pad). With no pad plugged, both cubes are grey and the toolbar (top right, under **Reroll island**) reads **Co-op: 0 / 2 gamepads**. WASD and the arrow keys move neither cube.
4. Plug in gamepad 1: the red cube turns red, the label reads **1 / 2**; its left stick moves the red cube (stick up moves it away from the camera). The blue cube stays still and grey.
5. Plug in gamepad 2: the blue cube turns blue, **2 / 2**; each stick moves only its own cube, both at once. The cubes stop at the pad's edges.
6. Unplug gamepad 1: the red cube stops and turns grey, **1 / 2**; the blue cube keeps moving with gamepad 2 (it does not switch to the red cube).
7. Plug gamepad 1 back in: the red cube turns red and moves with it again. The keyboard still moves neither cube; **Esc** still opens the pause menu.

## Headless (no pads)

8. `skate test <project> Scenarios/areas/coop.scenario.json` passes: a two-player timeline pushes player 1 left and player 2 up; a single-player push to the right moves neither cube.
