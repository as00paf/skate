id: SCR-84
title: TypeScript scripts cannot switch scenes: ctx.scene.load and name are missing
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found in SCR-83 by reading the code: TypeScript has no ctx.scene.load and ctx.scene.name, Lua no ctx.scene.name, although docs/scripting-api.md says load works in every language. Confirm it by running, add them, and add a test that every member of ScriptScene is reachable from every language, so that the next one is not missed.
- Done when: a .ts script switches scenes and reads the scene's name, a .lua script reads the name, and the parity test covers ScriptScene
