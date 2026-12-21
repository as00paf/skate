id: SCR-65
title: ECS-69 SCR: ScriptTransform.orientation
status: doing
priority: P2
assignee: skate-scripting
deps: ECS-77
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice for SCR: ScriptTransform.orientation (Kotlin, Lua, API index), ScriptSpawning, PhysicsBindings.
- Done when: those sites use orientation, no Euler round trip, owner tests green.
