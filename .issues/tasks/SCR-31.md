id: SCR-31
title: TLG-93 S4: ProjectModuleHost (load at open, Play install/release, hot reload)
status: doing
priority: P1
assignee: skate-scripting
deps: SCR-28, SCR-29, AST-86
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S4 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §5: shared JarBytesClassLoader, ModuleLoader, load at project open, install/release around Play, hot reload with the JSON round trip, guarded systems, leak test (ECS review).
- Done when: tests cover load, reload keeping field values, a failing compile keeping the old module, a throwing system disabled, and no old-loader references after reload.
- SCR-29 (agents/ecs c64490c2c) NEEDS SCR: use one process-wide HookLedger, call destroy() on released systems if needed, and HookLedger.track for cleanup registered outside the hooks.
