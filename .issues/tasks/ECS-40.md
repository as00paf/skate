id: ECS-40
title: Register DestructionSystem in Engine.kt (PHY-29)
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from PHY-29 29a/29d) register DestructionSystem in Engine.kt with the prefab resolver and queries = { physicsSystem.queries }; merge agents/physics.
- Done when: a test plays a scene where an impact breaks a destructible and an explosion damages one; ECS tests green.
