id: SCR-29
title: TLG-93 S2: engine/modules GameModule, GameHooks, EngineHooks, HookLedger
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S2 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted): the module API, HookLedger with owners, release in reverse order, refused duplicates naming both owners, rollback on a failing owner; unregister on PredictionModels and GameOptions (ECS review).
- Done when: ledger tests cover register, release, duplicate refusal and rollback.
