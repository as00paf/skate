id: GUI-33
title: Load project string tables into the game strings (editor Play and export)
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-11
updated: 2026-12-11
---
- Do: (NEEDS from TLG-65) load each project's Assets/strings.properties and its _<locale> variants into engine.gameStrings when a project opens, and ship them in the export pack next to the engine tables. Repro: create a Marble Run or Tetris project, press Play: the HUD shows !!marble.level!! placeholders; the exported game too. If the export pack part is AST code, report NEEDS AST.
- Done when: Marble Run and Tetris HUD text shows in Play and in an exported game; tests for load, locale fallback and packing.
