id: ECS-73
title: ECS cleanup: merge ExecutionPriority into SystemPhase
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-72
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.5 and ECS-01 §3.5: merge the ExecutionPriority enum into phase ordering.
- Done when: one ordering concept, tests green.
