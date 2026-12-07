id: ECS-39
title: @AssetRef optional file-name filter
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from EDT-147) add an optional file-name filter to @AssetRef (e.g. endsWith = ".character.json") and use it on SkateTrickInputComponent.controlsPath so the reflected picker offers only character configs. skate-editor's picker reads the filter if needed (report NEEDS EDT).
- Done when: a test shows the annotation carries the filter and the picker's candidate list honours it; ECS tests green.
