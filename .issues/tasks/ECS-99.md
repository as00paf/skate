id: ECS-99
title: One scene restart for desktop and Android
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-98, AND-47
note: 
created: 2026-12-30
updated: 2026-12-31
---
- Do: move GameSceneRestart and its test from :engine-desktop to :engine-runtime, have Android's EngineGame use it and delete android's SceneRestart (a copy made in AND-47 because :android cannot see :engine-desktop).
- Done when: one class serves both; GameSceneRestartTest, the Android JVM tests and TetrisDeviceTest#restart_afterPlaySwitchedScenes_staysInTheGameScene pass.
