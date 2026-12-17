# INP-34 — Per-player input, one gamepad per player

Status: **approved** (lead, 2026-12-17). Design by skate-input.

Answers: Q1 (a) 0-based; Q2 (a) shared context stack; Q3 (a) neutral input plus `PlayerDeviceLost`, the game decides.

Origin: CrashBang! gap G2 (`../crashbang/docs/design.md` §4.3): Doubles puts two players on one GT (pilot + gunner),
each with their own gamepad. Human rule (2026-12-17): local multiplayer is **gamepads only**, one gamepad per player
(player 1 = first gamepad, player 2 = second). The keyboard and mouse stay a single-player device and never belong to
a player slot.

## 1. Problem

- `InputSystem` has one `ActionInputReader`. It reads the keyboard/mouse **or** a gamepad (`InputSchemeTracker`), and
  every gamepad read goes to `pad = 0`. Nothing reads "player 2's pad".
- `ctx.input` (`ScriptInput`) has no player index. `InputStateComponent` (what `InputSampleSystem` fills for a
  character) has no player either: every `LOCAL` state reads the same reader.
- Pad indices are **positional**: `GamepadRegistry.joystickForPad(n)` is the n-th connected joystick id. Unplugging
  the first pad turns the second pad into pad 0, so player 2 would suddenly drive player 1's entity. Player slots must
  not shift on hot-plug.

## 2. Design

### 2.1 Player slots (`engine/input/PlayerSlots.kt`, new)

`PlayerSlots(maxPlayers = 4)` holds, per player index, the joystick id of their pad or none.

- **Assignment:** a pad that connects takes the **lowest slot with no connected pad**. At startup the pads already
  connected are assigned in joystick-id order. So with two pads, player 0 = first pad, player 1 = second pad.
- **Hot-plug:** a pad that disconnects leaves its slot **empty**; no other slot moves. That player's input goes
  neutral (all actions 0, no edges). A pad that connects later fills the lowest empty slot, which is the lost player's
  slot when only one was lost (unplug and replug the same pad: you get your seat back).
- **Game control:** `assign(player, jid)` (swaps if the pad sits in another slot) and `swap(a, b)`, for a later
  "press Start to join" lobby or "swap seats" menu. Not needed by Doubles; small and tested, so included.
- Fed by `GamepadRegistry` listeners (the one place hot-plug is detected today), pure logic, unit tested without a
  backend.
- Events (`engine/events/InputEvents.kt`): `PlayerDeviceConnected(player, jid, name)` and
  `PlayerDeviceLost(player, jid)`, published by `InputSystem` next to the existing `GamepadConnected/Disconnected`.
  A game shows "Player 2: reconnect your controller" from them.

The single-player pad follows the slots too: `ProviderRawInput`'s `pad` n reads slot n's pad, and pad 0 falls back to
the lowest occupied slot when slot 0 is empty. Single player with one pad is unchanged; single player after unplugging
pad A of two keeps working on pad B.

### 2.2 Per-player readers

- `ProviderRawInput(provider, player)` (as built: a `player` parameter instead of a new `RawInput` class): for a
  player >= 0, gamepad calls read the player's pad (the `pad` argument is ignored) and **every key, mouse and cursor
  call returns false/0**. That is the human rule in code: a player reader cannot see the keyboard.
- `InputSystem.players.reader(index): InputReader` (`LocalPlayers`, as built) gives an `ActionInputReader` over that
  view, created on first use and then updated every frame with the others (edges per player). Same `ActionMap` (definitions and bindings: only
  the gamepad bindings can ever fire), same dead zones, **same context stack**, no scheme tracker (always gamepad).
- `InputSystem.reader` stays exactly what it is: the **single-player reader** (keyboard/mouse or the first pad, with
  scheme switching). Single-player games, UI navigation and the pause menu keep reading it, so in Doubles the first
  pad and the keyboard still open and drive the pause menu.
- Shared context stack: a pause menu or a modal UI context silences every player at once, which is what a shared
  screen needs. Per-player contexts (one player in a menu while the other races) are not in scope (Q2).
- Rumble: `InputSystem.playRumble(pad, id)` keeps its signature; a player's pad is `players.joystick(player)`
  (as built, instead of a `playerRumble` member).

### 2.3 Entities: `InputStateComponent.player`

New serialized field `player: Int = -1`:

- `-1` (default): the single-player reader, as today (keyboard or gamepad).
- `0..3`: that player's gamepad only (`InputSampleSystem` samples it from `InputSystem.players.reader(n)`; `digitalMove` is
  false, since the source is always a stick).

Two entities with `player = 0` and `player = 1` in one scene are driven by two pads. `InputSampleSystem` gets a
`playerReader: (Int) -> InputReader` parameter next to its `reader` (wired in `Engine`). Editor: the generic
inspector shows the field; labels `component.InputStateComponent.player` (+ tooltip, EN/FR) go in the INP-owned
string file. CLI/MCP set it with the existing generic component-field operations (no new operation, rule 15
satisfied without new code; checked in the slice).

### 2.4 Script API

`ScriptInput` (scripting API, SCR-owned file; changed by INP under rule 1 and listed for SCR review):

```kotlin
ctx.input.player(1).action("cb.steer")       // player 2's pad
ctx.input.player(1).wasActionPressed("cb.throw")
ctx.input.player(1).isConnected               // false while their pad is unplugged
ctx.input.playerCount                         // players with a connected pad
```

- `player(index): ScriptInput` returns that player's view: `action`, `isActionDown`, `wasActionPressed` read the
  player's reader; `isKeyDown`/`isMouseButtonDown` are always false; `pushContext`/`popContext` go to the same script
  scope as `ctx.input` (shared stack, popped with the script).
- `ctx.input` itself is unchanged (the single-player reader).
- Default members keep other `ScriptInput` implementations compiling (inert player: never connected, all 0).
- As built: `playerCount` and `isConnected` are read-only properties (live in Lua and TypeScript too, like
  `Health.current`), and the three members sit in `ScriptLocalPlayers`, which `ScriptInput` extends (they are still
  `ctx.input` members; the split keeps the interface under detekt's function limit). Lua and TypeScript expose them
  with the same names.
- The kit's `script-api.md` is regenerated from the API (`NEEDS CLI` only if the generator does not pick the members up).

### 2.5 Headless input: `player` in timelines

`InputTimeline` events take an optional `"player": n` key; without it the event drives the single-player reader as
today. Each player reader has its own `ScriptedActions`, which the timeline player fills by event. So
`skate scene run --input doubles.jsonl` and scenario tests can drive two players without two physical pads, which is
how the "two players drive two entities" acceptance is tested headless and how CrashBang! tests Doubles.

```
{"frame": 0, "player": 0, "action": "cb.steer", "value": -1}
{"frame": 0, "player": 1, "action": "cb.throw", "tap": true}
```

The `ActionRecording` (`recording`) stays single-player in this task.

## 3. Out of scope

- Keyboard as a player device, split keyboard (two players on one keyboard): excluded by the human rule.
- Per-player binding profiles and per-player dead zones (all players share the project's bindings).
- Per-player context stacks (Q2), split-screen cameras (REN/GPL), online per-player input (NET, G5).
- A "press Start to join" lobby UI (GUI/SMP; `assign`/`swap` are the API it would use).

## 4. Slices

| Slice | Owner | Files (about) | Content |
|---|---|---|---|
| INP-34a | INP | ~12 | `PlayerSlots`, slot-aware `ProviderRawInput`, `PlayerRawInput`, `InputSystem.player(n)`, player events, `playerRumble`, timeline `player` key, `InputStateComponent.player` + strings, `InputSampleSystem` + `Engine` wiring; tests (below) |
| INP-34b | INP (SCR files, rule 1) | ~4 | `ScriptInput.player(n)`, `playerCount`, `isConnected`; `ReaderScriptInput`/`ScriptInputScope` wiring; tests |
| SMP follow-up | SMP | — | Feature Showcase "Local co-op" station: two cubes with `player = 0/1`, a sign "needs two gamepads", and a timeline that drives both headless |

Tests (unit, no GPU):
- `PlayerSlots`: startup assignment order; unplug of player 0 does not move player 1; replug fills the lost slot;
  third pad takes slot 2; `assign` and `swap`; more pads than slots stay unassigned.
- `PlayerRawInput`: reads only its slot's pad; keys and mouse always false/0; empty slot is neutral.
- `InputSystem` with `FakeInputBackend` and two pads: `player(0)` and `player(1)` read different pads; edges are per
  player; unplug publishes `PlayerDeviceLost` and the player's actions go to 0; single-player `reader` still reads
  the keyboard and pad 0.
- `InputSampleSystem`: one scene, two entities (`player = 0`, `player = 1`), two fake pads with different sticks: each
  entity's `moveDirection` follows its own pad; `player = -1` still reads the keyboard.
- `InputTimeline`: parse/serialize `player`; a two-player timeline drives two entities in a scene with no pads.
- Script view (34b): `ctx.input.player(1)` reads pad 2, keys always false, inert when the pad is gone.

Human test (docs/testing/INP-34.md, needs two gamepads; the agent covers it headless with the timeline):
open the showcase station, plug two pads, each moves its own cube; unplug pad 1: cube 1 stops, cube 2 keeps moving;
replug: cube 1 moves again; the keyboard moves neither cube but opens the pause menu.

## 5. Questions for the human

**Q1. Player numbering in the API.** (a) **0-based** (`player(0)` = player 1 = first gamepad), like pads, rumble and
the rest of the engine (recommended); (b) 1-based (`player(1)` = player 1), closer to what players see on screen.

**Q2. Context stack per player?** (a) **Shared** (recommended): a pause menu or UI context silences every player;
right for a shared screen and for Doubles. (b) Per-player stacks, so one player can be in a menu while the other
plays; more work, and nothing needs it yet.

**Q3. Pad lost mid-race.** (a) **Neutral input plus a `PlayerDeviceLost` event; the game decides** (pause, show a
prompt) (recommended); (b) the engine pauses the game automatically and shows "reconnect controller" in the pause
menu.
