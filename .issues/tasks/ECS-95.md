id: ECS-95
title: Reordering a prefab's own children inside an instance is lost when the prefab changes
status: doing
priority: P2
assignee: skate-ecs
deps: EDT-339
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found by skate-cli in EDT-339. The Hierarchy and entity.reorder can now change the order of an instance's children, but PrefabService.diff and PrefabMerge do not record it, so the order goes back at the next rebuild (prefab save, Apply, scene open after a change) without a message. Record the order of the prefab's own children as an override of the instance (also with children the instance added, and children the prefab adds, removes or reorders later), show it in the override list, and let Revert and Apply handle it.
- Done when: an instance keeps its own order after the prefab changes and after save and open; Revert gives the prefab's order back and Apply writes it to the prefab; undo and redo; by test
