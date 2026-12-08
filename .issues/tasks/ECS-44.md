id: ECS-44
title: Game runtime sets FoliageSystem.scenePath when it loads a scene (REN-38)
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-38) when the exported game loads a scene, set FoliageSystem.scenePath so density masks load; merge agents/render.
- Done when: a test loads a scene in game mode and its foliage masks apply; ECS tests green.
