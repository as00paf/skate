id: SCR-49
title: ctx.game.paused (get/set) and the pauseRequested event for scripts
status: doing
priority: P2
assignee: skate-scripting
deps: GUI-44
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: GUI-44 Q3 (human approved 2026-12-17): ctx.game.paused get/set over Engine.setPaused, and pauseRequested (key/back/background) via ctx.hooks.on, in Kotlin, Lua and TypeScript; script-api.md regenerated.
- Done when: a script test pauses and resumes the game on pauseRequested in each language.
