id: ECS-75
title: ECS cleanup: GameObject.components read-only
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-74
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.5: make the public mutable components list read-only; mutations go through addComponent/removeComponent.
- Done when: list is read-only, tests green.
