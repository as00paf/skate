id: ECS-36
title: Move SceneManager.openScenes reference resolution off the main thread
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from EDT-111) move the main-thread cost of SceneManager.openScenes (resolveSceneReferences: component setup, prefab instance refresh, reference resolution) into a background step; main thread keeps GPU uploads and the scene swap. About 57-127 ms warm and 220 ms cold today, on Create Project and Open Project.
- Done when: a test shows the resolve step runs off the main thread and the opened scene is identical; ECS and ProjectManager tests green.
