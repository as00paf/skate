id: INP-34
title: Per-player input: player/device index on actions; keyboard and gamepad at once
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G2, ../crashbang docs/design.md e36a862 §4.3) ctx.input has no player index and the game reads keyboard or gamepad, never both. Design note first (docs/design/<ID>.md): player slots, device assignment, action maps per player, script API.
- Done when: design approved; two players drive two entities from keyboard and gamepad in one scene, with tests.
