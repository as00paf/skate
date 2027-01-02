# Skateboarding controls

**On the board only a gamepad plays**, with one scheme: the controls of EA's Skate (INP-44, moves and sources in
[design/INP-44.md](design/INP-44.md)). Walking, the menus and the camera take the keyboard and the mouse, or the gamepad:
the game follows the device used last. On the board the gamepad is always read, so touching the mouse changes nothing.

A player who steps on the board with no gamepad plugged in reads a message that says to plug one in (Skate template and
Feature Showcase).

Letter keys are physical positions named after the US layout (on AZERTY, **W A S D** are the keys labelled
**Z Q S D**). Gamepad buttons use Xbox names (A bottom, B right, X left, Y top).

## On foot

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

## On the board (gamepad)

Left and right are for a regular rider. **For a goofy rider left and right swap on the right stick**, so a kickflip is
always flicked over the toes.

| Action | Gamepad |
|---|---|
| Push | **A** (hold): left foot, **X** (hold): right foot. For a regular rider A is mongo; for a goofy one X is |
| Steer | Left stick |
| Brake | **B** |
| Crouch, ready to pop | Right stick back (hold) |
| Ollie | Right stick back, then up |
| Kickflip | Right stick back, then up-right |
| Heelflip | Right stick back, then up-left |
| Pop shove-it / frontside shove-it | Right stick back, then along the rim to the right / to the left |
| 360 shove-it / frontside 360 shove-it | Right stick to the left / to the right, then along the bottom to the other side |
| Manual / nose manual | Right stick held half back / half forward; let go to stop |
| Manual balance | Move the right stick a little inside that half |
| Spin (at the pop) | Left stick left / right |
| Grind | Land on a rail; right stick half back / half forward while landing: 5-0 / nosegrind; land across: boardslide |
| Leave a grind | A flick pops out; **B** drops off, to the side of the left stick, else in front of the rider |
| Pop out of a manual | A flick |
| Grab, in the air | **LT** (hold): left hand, **RT** (hold): right hand, both: double grab. Let go before landing |
| Grab the nose / the tail | Right stick up / down while grabbing |
| Get off, or call the board from afar | **Y** |
| Camera | Mouse; the right stick is the trick stick |

**Pop height** follows the speed of the flick: 75 % of the full pop for a slow one, all of it from 10 stick units per
second, which a normal thumb flick reaches.

**A flick to a corner or along the rim:** a shove-it follows the rim of the stick; a flick to an upper corner crosses
the middle nearer the centre and is a flip. A half pull manuals once it stays between 0.25 and 0.6 of the way for
0.12 s, so a fast pull to the pop does not.

Not in the game: nollie tricks, the 360 flip, powerslides, the bail on purpose.

## Tricks

A flip or shove-it needs air time to finish: land before the board is round (0.4 s flip, 0.3 s shove-it, 0.5 s 360
shove-it) and you bail. Landed tricks score points (ollie 100, shove-it 300, flip 500, 360 shove-it 800), and each landed
trick publishes a `TrickCompleted` event (the engine shows no skate HUD: a game builds its own, GPL-92). A grab scores 100, and 500 more for
each second it is held, once you land. Still holding at the landing is a bail. After a trick the stick must come back to the centre before the next one. Times and points are in the
skater config under `tricks`: `Assets/Data/skater.character.json` in a project (edit it in the Properties window),
else the engine default `engine:Data/skater.character.json`. The gestures (window, manual band, the rim's
radius, the speeds of a slow and a full pop) are under `controls.flick_it`, the crouch is a clip (`CROUCH` under `animations`), the
push that drops off a grind under `grind.dropOffImpulse`.

## How it works

On the board, the riding input context (`skate`, above `gameplay`) takes the sticks and buttons it binds, so they ride
instead of walking, looking around and jumping. Menus keep their keys and buttons (`ui` sits above it). The skate
actions belong to the gamepad (`ActionDefinition.device`): a key bound to one, in an older project or a saved
profile, does nothing, and Key Bindings offers only gamepad inputs for them. Key Bindings → Skate changes the
buttons and names the moves of the stick.

The actions `skate.ollie`, `skate.flip`, `skate.manual` and `skate.lean` have no button: scripts and scenario tests can
still drive them. A rider driven without the skate actions (an AI, a script) steers, pushes (forward) and brakes (back)
with the character's own move; the walking keys of the player do not.

Two choices sit in one place each, in `ControlSchemes.kt`: which button pushes with which foot (`pushFeet`), and that
the stick mirrors for a goofy rider (`mirrorGoofy` of `FLICK_IT`). Two older schemes, Feet and Buttons, are still in
the code but no longer offered; a skater can name one in its **Skate Trick Input** component.

Code: `engine/gameplay/skate/input/ControlSchemes.kt` (bindings), `FlickItReader.kt` (the path of the stick),
`SkateTrickInput.kt` (manual, crouch, pop height), `SkateIntent.kt`.
Tests: `FlickItPathsTest` (every path is its own trick, slow and fast, regular and goofy), `SkateTricksTest`,
`SkateInputContextTest`, `SkateNewPlayerTest` (a kickflip by the panel's text alone).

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
