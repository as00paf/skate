id: EDT-89
title: F12 viewport full screen becomes view state, not an undoable Command
status: todo
priority: P3
assignee: 
deps: EDT-88
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (EDT-88 design answer, 2026-11-17): `ToggleFullScreenCommand` changes no project data but adds Undo entries. Make viewport full screen plain view state (like EDT-88's maximize) and remove it from the undo stack.
- Done when: F12 toggles full screen without adding Undo entries; tests.
