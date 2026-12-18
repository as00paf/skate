id: ECS-63
title: New projects start fullscreen (Project.fullscreen defaults to true)
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (human, 2026-12-18: exported game not fullscreen at launch) Project.fullscreen defaults to true, so new projects and templates export fullscreen; editor Play and automation runs with a window size stay windowed (GameAutomation.fullscreen already does this); check an exported game can leave fullscreen (Alt+Enter or F11, or the pause menu Display option) and report NEEDS for the owner if not.
- Done when: a new project's .skateproject has fullscreen true; a test shows play automation with --width stays windowed; DONE line says how a player leaves fullscreen.
