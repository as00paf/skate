# INP-34: per-player input, one gamepad per player: how to test

Local multiplayer is gamepads only. Each local player (0-based: player 0 = first gamepad, player 1 = second) reads
only their own pad; the keyboard and mouse stay with the single-player input. An entity picks its player with
**Input State › Player** (`-1` = single player: keyboard or gamepad, the default; `0`..`3` = that player's pad).
Scripts read `ctx.input.player(n)` (INP-34b). Design: [docs/design/INP-34.md](../design/INP-34.md).

## Automated (run by the agent)

- `PlayerSlotsTest`: pads take the lowest free slot; unplugging player 0 does not move player 1; replug fills the
  lost slot; a third pad takes slot 2; extra pads wait; `assign` and `swap`.
- `PlayerRawInputTest`: each player reads only their pad; keys and mouse always released for a player; an unplugged
  player is neutral; the single-player pad 0 falls back to the remaining pad.
- `InputTimelinePlayersTest`: the timeline `player` key parses, round-trips, is range checked and reaches the right
  player only.
- `InputSystemPlayersTest`: in one scene, two fake pads drive two entities (`player` 0 and 1) while the keyboard
  drives only the `player = -1` entity; edges per player; unplug publishes `PlayerDeviceLost`, that player goes
  neutral, replug gives the seat back; **a two-player timeline drives two entities with no pads at all**.

## Headless with the CLI (no gamepads needed)

An input timeline event takes `"player": n`:

```
{"frame": 0, "player": 0, "action": "moveX", "value": -1}
{"frame": 0, "player": 1, "action": "moveX", "value": 1}
```

In a scene with two characters whose Input State › Player is 0 and 1, `skate op scene.run . --scene <scene> --frames 60 --input <file> --track <first>,<second>`
moves the first to the left and the second to the right; a character left at `-1` does not move.

## Manual (needs two gamepads: not run by the agent)

1. In any project, add two characters (or two objects with Input State and a character controller). Set the first's
   **Input State › Player** to `0` and the second's to `1`.
2. Plug in two gamepads and press Play. The first pad moves the first character, the second pad the second one.
3. Press W A S D: neither character moves (the keyboard belongs to no player). Esc still opens the pause menu.
4. Unplug the first pad: the first character stops; the second keeps moving with the second pad.
5. Plug it back in: it drives the first character again.
6. Set both back to `-1`: single player works as before with the keyboard or either pad.

The Feature Showcase station for this is a separate SMP task.
