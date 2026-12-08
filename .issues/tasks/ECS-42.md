id: ECS-42
title: Register DestructionSystem as a save participant (PHY-55)
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from PHY-55) register DestructionSystem as a save participant with Engine.gameSaves each time it is opened or replaced (openGameSaves), unregister on close, so the pause menu's Save and Load keep broken props; merge agents/physics.
- Done when: a test saves after a break and loads with the prop still broken; ECS tests green.
