# Skateboarding controls

Two pause menu entries (open the menu with **Esc** or gamepad **B**) pick how you play, and both are saved in `game.settings.json` (the
project folder in the editor, next to `game.bin` in the exported game). Both appear only when the scene has a skater
(see [skating.md](skating.md)):

- **Input: …** picks the device. The game reads the keyboard **or** the gamepad, never both. **Auto**
  (default) follows the device you used last and names it in the label (`Input: Auto (gamepad)`); **Keyboard** and
  **Gamepad** pin one (Gamepad falls back to the keyboard while no pad is connected).
- **Controls: …** picks the gamepad scheme: **Flick-it** (EA Skate, default), **Feet** (Session, Skater XL) or
  **Buttons** (THPS). A setting saved under an older scheme (EA Skate, Session, Skater XL, THPS) goes back to the
  default. The keyboard plays the same in every scheme.

Gamepad **B** brakes while riding. Until the pause action moves to Start (GUI-34), B also opens the pause menu.

Letter keys are physical positions named after the US layout (on AZERTY, **W A S D** are the keys labelled
**Z Q S D**). Gamepad buttons use Xbox names (A bottom, B right, X left, Y top).

## On foot (every scheme)

| Action | Keyboard | Gamepad |
|---|---|---|
| Walk | **W A S D** | Left stick (part way) |
| Run | Hold **Left Shift** while walking | Left stick all the way, or hold **LT** |
| Jump | **Space** | **A** |
| Get on / off the board (within 1.5 m) | **E** | **Y** |
| Recall the board into the hand (left hand when regular, right when goofy; getting on throws it down) | **R** (with a weapon in hand, R reloads it instead) | **Y**, away from the board |
| Interact (pickups, doors) | **F** | **D-pad up** |
| Camera | Mouse (while captured) | Right stick |

**R does one thing per press.** *Recall Board* (`mount.recall`) and *Reload* (`weapon.reload`) are both on R in every
game. With a weapon in hand, R reloads and never recalls, even when the magazine is full. With no weapon in hand, R
recalls. Gamepad **Y** recalls in both cases. With the two actions on different keys (Key Bindings), each key does its
own action, whatever is in hand.

## Keyboard (every scheme)

| Action | Keys |
|---|---|
| Push | **W** (hold) |
| Steer | **A** / **D** |
| Brake | **S** |
| Ollie | **Space**: pops on release (a longer hold pops higher, up to 0.35 s) |
| Flips, in the air | **J** + **A** / **D** / **S** / **W**: kickflip, heelflip, shove-it, 360 shove-it (**J** alone: kickflip) |
| Manual (balance **W/S**; **W** held on entry: nose manual) | **Left Ctrl** |
| Spin (at the pop) | Hold **A** / **D** |
| Grind | Land on a rail; **S** / **W** on entry: 5-0 / nosegrind; land across: boardslide |
| Pop out of a grind or manual | **Space** (release) |
| Get off | **E** |

The flip button only works in the air: Space, then J + a direction. Pressed together with the release of Space, the
flip starts at the pop.

## Gamepad, per scheme

| Action | Flick-it (default) | Feet | Buttons |
|---|---|---|---|
| Push | **A** (hold) | **A** (hold) | Left stick forward |
| Steer | Left stick | **LT** / **RT** | Left stick |
| Brake | **B** | **B** | Left stick back |
| Ollie | Right stick back, then up | Right stick down, then left stick up | **A**: pops on release (a longer hold pops higher) |
| Kickflip | Right stick back, then up-left | Right stick down, then left stick up-left | **X** + left, in the air (or **X** alone) |
| Heelflip | Right stick back, then up-right | Right stick down, then left stick up-right | **X** + right, in the air |
| Shove-it | Right stick half circle from the back round to the top | Right stick half circle from down | **X** + down, in the air |
| 360 shove-it | Right stick full circle from the back | Right stick full circle from down | **X** + up, in the air |
| Manual | Right stick held half back (half forward: nose manual); let go to stop | **LB** (left stick forward on entry: nose manual) | **LB** (same) |
| Manual balance | Left stick forward / back | Left stick forward / back | Left stick forward / back |
| Spin (at the pop) | Left stick left / right | Hold **LT** / **RT** | Left stick left / right |
| Grind | Land on a rail; left stick back / forward on entry: 5-0 / nosegrind; land across: boardslide | same | same |
| Pop out of a grind or manual | Right stick back, then up | Right stick down, then left stick up | **A** (release) |
| Get off | **Y** | **Y** | **Y** |

In Feet the sticks are only feet: they never push, steer or brake. In Flick-it the half-pulled right stick manuals
once it stays in the band (between 0.25 and 0.6 of the way) for 0.12 s, so a fast pull to the pop does not.

The camera's right-stick orbit pauses while riding in the stick schemes (Flick-it, Feet), because the right stick is
the trick stick there. Buttons keeps the orbit.

## Tricks

A flip or shove-it needs air time to finish: land before the board is round (0.4 s flip, 0.3 s shove-it, 0.5 s 360
shove-it) and you bail. Landed tricks score points (ollie 100, shove-it 300, flip 500, 360 shove-it 800), and each landed
trick publishes a `TrickCompleted` event (the engine shows no skate HUD: a game builds its own, GPL-92). After a stick trick the sticks must come back to the centre before the next one. The flip
button + a direction in the air turns an ollie (or a fall off a ledge) into that flip. Times and points are in the
skater config under `tricks`: `Assets/Data/skater.character.json` in a project (edit it in the Properties window),
else the engine default `engine:Data/skater.character.json`. The gesture and ollie tuning per scheme (manual band,
ollie charge time, a tap's share of the pop) is under `controls.<scheme id>`.

## How it works

On the board, the riding input context (`skate`, above `gameplay`) takes the keys and buttons the scheme binds, so
W A S D, Space and Ctrl (and the pad's sticks and buttons) ride instead of walking, jumping and crouching. Menus keep
their keys and buttons (`ui` sits above the riding context). Custom bindings (Key Bindings → Skateboard) apply on top
of every scheme. A rider driven without the skate actions (an AI, a script) steers, pushes (forward) and brakes (back)
with the character's own move.

Code: `engine/gameplay/skate/input/ControlSchemes.kt` (bindings per scheme), `SkateTrickInput.kt` (gestures, ollie release, half-stick
manual), `SkateIntent.kt`, `FlickRecognizer.kt`.
Tests: `ControlSchemesTest` (the bindings of each scheme), `SkateTricksTest`.

## On-foot tuning note (GPL-103)

Goal: fast, fluid, weighted movement shared by Parkour and FPS. Values in `LocomotionConfig` and the traversal tunings:

| Setting | Before | Now | Why |
|---|---|---|---|
| `runSpeed` | 7.5 | 8 | more energy |
| `acceleration` | 20 | 32 | a run starts in about a quarter second |
| `deceleration` (new) | none (stopped dead) | 28 | released stick keeps momentum, a 8 m/s run stops in about 0.3 s; also applies when easing run to walk |
| ledge `grabDurationSec` / `climbDurationSec` | 0.35 / 0.9 | 0.25 / 0.7 | quick wall climb |
| vault `durationSec` | 0.7 | 0.55 | quick vault |
| ledge `shimmySpeed` | 1 | 1.5 | |

Lower `deceleration` for a heavier slide, raise it for a snappier stop. Awaiting the human's feel approval.
