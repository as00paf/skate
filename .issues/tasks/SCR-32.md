id: SCR-32
title: TLG-93 S7: project scripts and ScriptHooks (Kotlin, Lua, TS); ScriptDataComponent
status: doing
priority: P1
assignee: skate-ecs
deps: SCR-29, AST-86
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S7 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §6: Code/ .kts/.lua/.ts project scripts with ScriptHooks, ScriptDataComponent and entity.data(), release on reload, API reference regenerated.
- Done when: a script in each language registers a data component, a system, a preset and an option; reload releases them; tests.
- SCR-29 (agents/ecs c64490c2c) NEEDS SCR: use one process-wide HookLedger, call destroy() on released systems if needed, and HookLedger.track for cleanup registered outside the hooks.
