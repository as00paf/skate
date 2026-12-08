id: REN-75
title: GameSaves.capture records resident scatter item changes (PHY-55)
status: todo
priority: P3
assignee: 
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from PHY-55) GameSaves.capture records resident scatter items' changes (or exposes record CHANGED now), so a broken scatter item still on screen at save time keeps its state.
- Done when: a test breaks a resident scatter item, saves, loads and finds it broken; tests green.
