id: ECS-35
title: Undo of prefab Apply catches write errors instead of throwing
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (EDT-140 review) undo of ApplyPrefabOverridesCommand writes the .prefab back without catching errors, so a read-only file throws inside undo; catch, log and show the same error dialog as Apply.
- Done when: a test with an unwritable .prefab shows undo reports the error and does not throw; ECS and editor command tests green.
