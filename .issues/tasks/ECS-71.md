id: ECS-71
title: Delete the per-system scene.isRunning checks after runsInEditMode
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-70
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.3: delete the ~60 hand-written scene.isRunning edit-mode checks across domains (allowed: the change is about ECS, human 2026-12-21), one commit per domain.
- Done when: no system checks scene.isRunning only to skip edit mode; domain tests green.
