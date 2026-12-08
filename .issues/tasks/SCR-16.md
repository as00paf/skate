id: SCR-16
title: ScriptRigidBody.teleport(position, rotation?)
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from TLG-29, docs/design/TLG-29.md on agents/tooling) a script way to teleport a rigid body: moves it, clears velocities and restarts interpolation like PhysicsSystem.teleport; Kotlin, Lua and TypeScript. skate-physics reviews the physics side.
- Done when: script API tests teleport a moving body and it rests at the target with zero velocity; scripting tests green.
