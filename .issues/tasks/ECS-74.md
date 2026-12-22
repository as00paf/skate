id: ECS-74
title: ECS cleanup: ComponentRegistry with a completeness test
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-73
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.5: replace the three hand-kept component registrations with one ComponentRegistry and a test that every Component subclass is registered.
- Done when: one registry, completeness test green.
- Lead: also merge origin/master and fix the !! that ECS-79 added in ReplayTestScenes.kt and SystemManagerReplayTest.kt (found by AUD-38; your branch lacked the QA-78 ratchet when you ran guards).
