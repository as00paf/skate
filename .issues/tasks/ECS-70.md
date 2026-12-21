id: ECS-70
title: System.runsInEditMode: SystemManager skips play-only systems outside Play
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.3 (human 2026-12-21): add System.runsInEditMode (default false); SystemManager runs only opted-in systems in edit mode; opt in the systems that must run in the editor today (find them from their missing scene.isRunning checks).
- Done when: API and SystemManager behaviour tested; edit-mode behaviour unchanged for the editor (tests green).
