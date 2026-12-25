id: SCR-86
title: onFixedUpdate ignores the project's physics rate
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-25
updated: 2026-12-25
---
- Do: found by skate-cli in CLI-81 by reading the code. ScriptRuntime steps onFixedUpdate at a constant 1/60 s and ignores project.physicsFPS, in headless runs and in the exported game. Prove it first, then step it with the physics.
- Done when: in a project at 120 Hz onFixedUpdate runs 120 times per second with dt 1/120, in a run and in the player, by test; the script docs say so.
