id: SCR-17
title: Wire ctx.saves in Engine.kt with the shared GameSaves
status: doing
priority: P2
assignee: skate-scripting
deps: SCR-15
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from SCR-15; Engine.kt has no domain owner, lead assigns it to SCR) create one GameSaves(SaveGameStore(defaultSaveDirectory(project/game name))) in Engine.kt, the same directory GUI-27's pause menu uses, and pass it as ScriptServices(saves = ...) so ctx.saves works in the editor and exported games. Share the instance with the pause menu if GUI-27 has landed; otherwise expose it for GUI-27 to use.
- Done when: an engine test shows scripts get the GameSaves for the project's save folder; scripting and architecture tests green.
