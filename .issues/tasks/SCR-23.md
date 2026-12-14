id: SCR-23
title: Script hosts found through ServiceLoader (no hard-coded TypeScriptHost)
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-61 design Q1a, approved by the lead 2026-12-13; docs/design/TLG-61.md §1.2 on agents/tooling, on master after round 60b-14a) ecs/systems/ScriptingSystem.kt:43 registers TypeScriptHost() directly. Discover script hosts through ServiceLoader; desktop registers TypeScript (Graal).
- Done when: no runtime-home file references TypeScriptHost; .ts scripts still run on desktop; tests.
