id: SCR-91
title: Scripts can set an entity's model and material
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-30
updated: 2026-12-31
---
- Do: found in CB-15. A script can change an entity's colour (ScriptMaterial: color, emissive) but not its model or material, so CrashBang! gives each sled 32 part entities to show 8 to 10 of them. Let a script set the model (by asset path or GUID) and the material (.skmat path) of an entity with a RenderComponent, in every script language; loading must not stall a frame, a wrong path gives a clear error and keeps the old look, and an export packs what a script names the way it does for prefabs. Check first whether something close exists.
- Done when: tests in Kotlin, Lua and TypeScript swap model and material; an exported game finds them; docs/scripting-api.md and the AI kit describe it.
