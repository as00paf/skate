id: SCR-76
title: TypeScript scripts get plain objects from every raw gameplay event
status: doing
priority: P2
assignee: skate-scripting
deps: SCR-74
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from SCR-74 (read in the code, not reproduced): ctx.events.on for raw gameplay events such as weapon.hit or currency.changed hands a TypeScript script the unconverted host map; only a few events are converted in ts-prelude.js. Reproduce, then convert every gameplay event the same way for all, as Lua does.
- Done when: one test sends every bound gameplay event to the same script in Kotlin, Lua and TypeScript and the payloads are equal; a new event without a conversion fails the test.
