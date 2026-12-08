id: GPL-58
title: controlsPath picker offers only .character.json files
status: todo
priority: P3
assignee: 
deps: ECS-39
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from ECS-39) after round 51 is on master, annotate SkateTrickInputComponent.controlsPath with @AssetRef(AssetFolder.DATA, endsWith = ".character.json"); merge agents/ecs for the filter (58339e9d4).
- Done when: a test shows the picker for controlsPath lists only character configs; gameplay tests green.
