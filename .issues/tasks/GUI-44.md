id: GUI-44
title: Engine stops injecting PauseMenu, InventoryScreen and ContainerScreen into every game
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: human, 2026-12-17: Engine.kt registers PauseMenuSystem, InventoryScreenSystem and ContainerScreenSystem for every game, so every scene gains those entities in Play (a racing game gets an inventory). They belong to the games. Design note first: how a game opts in (prefabs/components it adds, templates that ship them, e.g. Skate and Feature Showcase), what GameMain's pause hook does when a game has no pause menu, the CLI/kit side; Engine.kt wiring under rule 1 or a NEEDS ECS.
- Done when: the design is approved; a scene without those components gets no such entities in Play; templates and samples that used them still show them.
