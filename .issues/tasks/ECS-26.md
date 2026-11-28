id: ECS-26
title: Engine passes project text loading to InputSystem
status: done
priority: P0
assignee: skate-ecs
deps: INP-11
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from INP-11): `Engine` passes `assetsManager::readText` to `InputSystem` so project actions load in the editor and the exported game.
- Done when: Project actions load in both hosts; test.
- Human test of PR #75 (2026-11-28): the Feature Showcase ping action (P / gamepad Y) never counts. Cause: Engine.kt:172 builds InputSystem(inputProvider, eventSystem) without readText, so ProjectActions.load gets null and no project action exists at runtime (editor Play and exported game). Unit tests faked InputReader and missed it.
