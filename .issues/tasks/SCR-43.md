id: SCR-43
title: Scripts spawn entities and prefabs at runtime; enable, disable and reparent entities
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G1, ../crashbang docs/design.md e36a862 §4.3) ScriptScene has only find/findAll/destroy/load/restart. Add spawn (prefab by asset or engine prefab id, primitive), setActive/visible and reparent, in Kotlin/Lua/TS, with operation-free tests; script-api.md regenerated.
- Done when: a script spawns a prefab, disables, re-enables and reparents it, with tests in each language; AiKitSyncTest green.
