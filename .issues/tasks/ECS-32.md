id: ECS-32
title: Public cross-domain ECS companions to top level (rule 14c)
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: convert companions used by other domains (GameObject.LAYER_COUNT/layerBit, TerrainComponent, InventorySystem, DayNightCycleSystem, ...) to top-level declarations; update callers mechanically and list them.
- Done when: no companion in engine/ecs remains without class-private access or an interface need; full compile and ECS + architecture tests pass.
