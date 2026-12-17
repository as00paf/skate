id: SCR-45
title: Collision and contact events for scripts
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-2 skate-gamedev report, crashbang 764eafa) scripts get no collision or contact information; CrashBang guesses obstacle hits from speed loss. Add ctx events (collision begin/end with the other entity, impulse, point/normal) and a per-entity callback, in Kotlin/Lua/TS, from the physics contact events (PHY reviews).
- Done when: a script reacts to a collision with the other entity's name and impulse, with tests in each language; script-api.md regenerated.
