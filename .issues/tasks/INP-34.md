id: INP-34
title: Per-player input with one gamepad per player (keyboard stays single-player)
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G2, ../crashbang docs/design.md e36a862 §4.3) ctx.input has no player index and the game reads keyboard or gamepad, never both. Design note first (docs/design/<ID>.md): player slots, device assignment, action maps per player, script API.
- Done when: design approved; two players drive two entities from keyboard and gamepad in one scene, with tests.
- Human 2026-12-17: local multiplayer is gamepads only: each player gets their own gamepad (player 1 = first gamepad, player 2 = second); the keyboard (and mouse) stays a single-player device, not assigned to a player slot in multiplayer. Scope the design note to that: player slots bound to gamepad indices, hot-plug, per-player action reads in the script API (ctx.input.player(n) or similar). Done when: two players drive two entities from two gamepads in one scene, with tests; single player still works with keyboard or gamepad.
- Lead 2026-12-17: design docs/design/INP-34.md approved; Q1 0-based, Q2 shared context stack, Q3 neutral input + PlayerDeviceLost (game decides). Slices: INP-34a, INP-34b (SCR reviews), SMP showcase station follow-up.
