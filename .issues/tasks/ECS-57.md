id: ECS-57
title: Cleanup: ECS dead code, EngineExtensions getComponent(ComponentType), engine/utils and core rows
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: item 10 and the ECS rows of docs/audit/cleanup-report.md and docs/audit/cleanup-candidates.tsv (QA-50; agents/qa at 39cea81e8 until merged), plus the unmapped engine/utils, skate/engine, engine/core and engine/events rows. Keep every feature (owner goal): delete only dead or test-only code; wire, don't delete, unfinished features named in the report. Fix your unused imports too (detekt UnusedImports, no baseline).
- Done when: each row is deleted or kept with a reason; ecs, core and architecture tests green.
