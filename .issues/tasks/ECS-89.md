id: ECS-89
title: A prefab's layer change does not reach its instances
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from EDT-288 (d039a902a fixed the tag the same way): PrefabService.update does not copy layer to a rebuilt instance, so a prefab's layer change, or a reverted layer override, does not reach it. Check every other GameObject field for the same gap.
- Done when: tests change and revert the layer of a prefab and see it on its instances.
