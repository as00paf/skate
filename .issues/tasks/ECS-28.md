id: ECS-28
title: PrefabInstance overrides viewer
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (QA-20 gap, docs/design/QA-20.md) `PrefabInstance.overrides` has no viewer: list the overridden fields with a per-field revert to prefab, through a Command.
- Done when: Overrides are visible and revertable in the inspector; tests.
- Round 47a dispatched 2026-11-29.
- 2026-11-29: agent reported DONE on agents/<domain>; paused (usage credits cap) before review/integration. On restart: reviews (skate-editor for editor files; skate-gameplay for ANI-34 Skater.kt), then integrate round 47.
