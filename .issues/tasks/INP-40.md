id: INP-40
title: Players rebind controls at run time
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-7 (CrashBang 754decf). ActionMap.rebind and its overrides exist, but a game cannot reach them: give scripts a way to list actions and bindings, listen for the next key or button, rebind, reset, detect a conflict, and keep the player's overrides between runs in the player's settings, not in the project.
- Done when: a script rebinds an action for keyboard and gamepad, the binding survives a restart, tests green, docs/scripting-api.md updated.
