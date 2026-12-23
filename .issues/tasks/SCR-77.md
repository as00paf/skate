id: SCR-77
title: getComponent wrappers for AudioSource and Material in Lua and TypeScript
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: getComponent("AudioSource") and getComponent("Material") return no wrapper in Lua and TypeScript (found in SCR-75). Add them like the other component wrappers, and check which other script-facing components in the Kotlin API lack one.
- Done when: tests in Kotlin, Lua and TypeScript read and set a field of each; a guard or test fails when a component of the script API has no wrapper in one language; docs/scripting and the AI kit updated.
