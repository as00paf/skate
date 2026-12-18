id: GUI-42
title: Game UI text-input widget
status: doing
priority: P3
assignee: skate-gameui
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G7, ../crashbang docs/design.md e36a862 §4.3) no text input in game UI (entity.createUi kinds CANVAS..MAP_MARKER). Add a TEXT_INPUT kind with keyboard and gamepad (on-screen letters) entry.
- Done when: entity.createUi TEXT_INPUT exists, a script reads its value, gamepad entry works, with tests; kit skate-game-ui updated.
