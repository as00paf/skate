# Skateboarding controls (GPL-21, GPL-47)

Two pause menu entries (open the menu with **Esc** or gamepad **B**) pick how you play, and both are saved in `game.settings.json` (the
project folder in the editor, next to `game.bin` in the exported game):

- **Input: …** picks the device (INP-20). The game reads the keyboard **or** the gamepad, never both. **Auto**
  (default) follows the device you used last and names it in the label (`Input: Auto (gamepad)`); **Keyboard** and
  **Gamepad** pin one (Gamepad falls back to the keyboard while no pad is connected).
- **Controls: …** picks the skateboarding scheme: **EA Skate** (default), **Session**, **Skater XL** or **THPS**.

The on-screen hint under the trick name shows the controls of the current scheme on the current device only
(**Control hints: On/Off** in the pause menu).

Letter keys are physical positions named after the US layout (on AZERTY, **W A S D** are the keys labelled
**Z Q S D**). Gamepad buttons use Xbox names (A bottom, B right, X left, Y top).

## On foot (every scheme)

| Action | Keyboard | Gamepad |
|---|---|---|
| Walk | **W A S D** | Left stick (part way) |
| Run | Hold **Left Shift** while walking | Left stick all the way, or hold **LT** |
| Jump | **Space** | **A** |
| Get on / off the board (within 1.5 m) | **E** | **Y** |
| Interact (pickups, doors) | **F** | **D-pad up** |
| Camera | Mouse (while captured) | Right stick |

## Keyboard, per scheme

The keyboard's "trick stick" is **I J K L** (I up, K down, J left, L right); the "front foot" is **W A S D**. A
flick is a sequence of keys: for example **K, then I** is "pull back, then flick up".

| Action | EA Skate | Session | Skater XL | THPS |
|---|---|---|---|---|
| Push | **Left Shift**, or **W** | **Left Shift**, or **W** | **Left Shift**, or **W** | **Left Shift**, or **W** |
| Steer | **A** / **D** | **A** / **D** | **U** / **O** | **A** / **D** |
| Brake | **S** | **S** | **S** | **S** |
| Manual (balance **W/S**; **W** on entry: nose manual) | **Left Ctrl** | **Left Ctrl** | **Left Ctrl** | **Left Ctrl** |
| Ollie | **Space**, or **K** then **I** | **K** then **W** | **K** then **W** | **Space** |
| Kickflip | **K** then **I+J** | **K** then **W+A** | **K** then **W+A** | **J** + **A** (or **J** alone) |
| Heelflip | **K** then **I+L** | **K** then **W+D** | **K** then **W+D** | **J** + **D** |
| Shove-it | **K**, **J**, **I** (half circle) | **K**, **J**, **I** | **K**, **J**, **I** | **J** + **S** |
| 360 shove-it | **K**, **J**, **I**, **L**, **K** (full circle) | same | same | **J** + **W** |
| Spin (at the pop) | Hold **A** / **D** | Hold **A** / **D** | Hold **U** / **O** | Hold **A** / **D** |
| Grind | Land on a rail; **S** / **W** on entry: 5-0 / nosegrind; land across: boardslide | same | same | same |
| Pop out of a grind or manual | **Space** | **K** then **W** | **K** then **W** | **Space** |
| Get off | **E** | **E** | **E** | **E** |

## Gamepad, per scheme

| Action | EA Skate | Session | Skater XL | THPS |
|---|---|---|---|---|
| Push | **LT**, or left stick up | **LT**, or left stick up | **A**, or left stick up | **LT**, or left stick up |
| Steer | Left stick | Left stick (front foot) | **LT** / **RT** | Left stick |
| Brake | Left stick back | Left stick back | Left stick back | Left stick back |
| Manual (balance: left stick; forward on entry: nose manual) | **LB** | **LB** | **LB** | **LB** |
| Ollie | **A**, or right stick back then up | Right stick down, then left stick up | Right stick down, then left stick up | **A** |
| Kickflip | Right stick back, then up-left | Right stick down, then left stick up-left | same as Session | **X** + left (or **X** alone) |
| Heelflip | Right stick back, then up-right | Right stick down, then left stick up-right | same as Session | **X** + right |
| Shove-it | Right stick half circle from the back round to the top | Right stick half circle from down | same as Session | **X** + down |
| 360 shove-it | Right stick full circle from the back | Right stick full circle from down | same as Session | **X** + up |
| Spin (at the pop) | Left stick left / right | Left stick left / right | Hold **LT** / **RT** | Left stick left / right |
| Grind | Land on a rail; left stick back / forward on entry: 5-0 / nosegrind; land across: boardslide | same | same | same |
| Pop out of a grind or manual | **A** | Right stick down, then left stick up | same as Session | **A** |
| Get off | **Y** | **Y** | **Y** | **Y** |

The camera's right-stick orbit pauses while riding in the stick schemes (EA Skate, Session, Skater XL), because the
right stick is the trick stick there. THPS keeps the orbit.

## Tricks

A flip or shove-it needs air time to finish: land before the board is round (0.4 s flip, 0.3 s shove-it, 0.5 s 360
shove-it) and you bail. Landed tricks score points (ollie 100, shove-it 300, flip 500, 360 shove-it 800), and the HUD
shows the trick's name. After a trick the sticks (or keys) must come back to the centre before the next one. THPS can
also flip after the ollie: the flip button + a direction in the air turns the ollie into that flip. Times and points
are in the skater config under `tricks`: `Assets/Data/skater.character.json` in a project (edit it in the Properties
window), else the engine default `engine:Data/skater.character.json` (GPL-26).

## How it works

On the board, the riding input context (`skate`, above `gameplay`) takes the keys and buttons the scheme binds, so
Shift, Ctrl and Space (LT, LB, A) push, manual and ollie instead of running, crouching and jumping. Menus keep their
keys and buttons (`ui` sits above the riding context, INP-10). Custom bindings (Key Bindings → Skateboard) apply on
top of every scheme.

Code: `game/input/ControlSchemes.kt` (bindings per scheme), `SkateTrickInput.kt` (gestures), `FlickRecognizer.kt`,
`game/ui/ControlHints.kt` (hints, strings `hint.<scheme>.<situation>.<keyboard|gamepad>` in
`assets/Data/strings/game/hud*.properties`). Tests: `MainSceneControlSchemesTest` (every action of every scheme on
both devices, on MainScene through the real input path), `ControlSchemesTest`, `SkateTricksTest`.
