id: INP-37
title: Scenarios accept ui.pause (and the other engine ui.* actions)
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-3) scenario input files reject ui.pause ('unknown input actions: ui.pause') and project.play lists it under unknownActions, though the game opens the menu; the scenario action check must know the engine's built-in ui.* actions.
- Done when: a scenario pressing ui.pause opens and closes a pause menu, test green.
