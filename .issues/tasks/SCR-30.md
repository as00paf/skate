id: SCR-30
title: TLG-93 S8: every GameplayEvent reaches scripts
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S8 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §9: GameplayEventBindings table maps every GameplayEvent to an event name and a script-typed payload.
- Done when: a coverage test fails when a GameplayEvent subclass has no mapping; scripts receive TrickCompleted and inventory events in tests.
