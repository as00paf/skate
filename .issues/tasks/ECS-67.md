id: ECS-67
title: Scene mutation off the main thread: find and fix the worker-thread addComponent/addChild on MainScene
status: todo
priority: P0
assignee: 
deps: 
note: 
created: 2026-12-20
updated: 2026-12-20
---
- Do: console shows '[ERROR] Scene mutation (addComponent/addChild on MainScene) must run on the main thread (was DefaultDispatcher-worker-1)'. Find the code path that mutates the scene from a coroutine worker (editor load, import, project open) and move it to the main thread (or the sanctioned queue).
- Done when: the errors no longer appear when opening a project and pressing Play; a regression test covers the path.
