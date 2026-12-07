id: GUI-27
title: Pause menu Save and Load entries (GameSaves)
status: doing
priority: P2
assignee: skate-gameui
deps: AST-60
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from AST-60) Save/Load entries in the pause menu (PauseMenuActions save/load hooks) calling GameSaves.save/load(slot, currentScene) with SaveGameStore(defaultSaveDirectory(project.name)); EN/FR; works with gamepad.
- Done when: a test saves from the pause menu and loads it back; the Feature Showcase pause menu offers Save and Load; game UI tests green.
