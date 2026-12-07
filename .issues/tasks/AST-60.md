id: AST-60
title: In-game save and load of a running game with terrain sections (API)
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (TLG-20 missing feature C) a runtime API that saves and loads a running game through SaveGameStore, including TerrainStateSnapshot.snapshot/restore sections, callable from the pause menu and scripts.
- Done when: a test saves, reloads and gets the same terrain state; asset tests green.
