id: ECS-41
title: Register DebrisSystem and pass it to DestructionSystem (PHY-51)
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from PHY-51) in Engine.kt register DebrisSystem (cameraPosition from cameraManager.camera, maxActiveDebris from graphics quality: Low 96 / Medium 192 / High 256) and pass debris = debrisSystem plus an asset-manager models lookup to DestructionSystem; merge agents/physics.
- Done when: a test plays a scene where a SHATTER prop breaks into debris within the budget; ECS tests green.
