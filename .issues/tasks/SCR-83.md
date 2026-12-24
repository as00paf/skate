id: SCR-83
title: Scripts cannot change the clouds
status: doing
priority: P2
assignee: skate-scripting
deps: REN-139
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: From REN-139 (agents/render afa6738b0): CloudLayerComponent.applyPreset and transitionTo have no script wrapper, so a game cannot change the weather from a script. Add them to the script API of every language, with the kit docs.
- Done when: a .kts, .lua and .ts script each ease the clouds to a preset, covered by a test
