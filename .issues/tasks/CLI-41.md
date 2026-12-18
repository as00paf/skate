id: CLI-41
title: CB-3 gaps: prefab creation op, scenario tracks for later-loaded scenes
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (CB-3) (1) an operation that creates a project prefab (scene.saveAs --path Assets/Prefabs/X.prefab writes X.prefab.scene, so ctx.scene.spawn('Prefabs/...') is unusable); (2) a scenario track for an entity of a scene loaded during the run fails at once (Scenarios/title-start with track:[Player]): resolve tracks when the scene loads.
- Done when: op test creates a prefab that ctx.scene.spawn loads; a scenario tracks an entity in a scene loaded mid-run.
