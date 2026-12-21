id: ECS-72
title: ECS cleanup: remove Component.update / GameObject.update
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.5 (human 2026-12-21) and ECS-01 §3.1: remove Component.update and GameObject.update (only NativeScriptComponent.onUpdate, unset in main code); rule 8.
- Done when: removed, tests green.
