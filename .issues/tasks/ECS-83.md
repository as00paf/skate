id: ECS-83
title: Publish SceneAction.Saved when a scene save succeeds
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from EDT-270 (agents/editor 6732805b8): SceneAction.Saved has three subscribers (ScriptingSystem precompile, TerrainService, the editor's VCS refresh) and no publisher, so none of them runs. Publish it from SceneManager.onSceneWritten on success only, on the main thread; check that each subscriber behaves now that it really fires (terrain files, precompile cost, git refresh), and that autosave and Play-mode copies do not trigger them wrongly.
- Done when: a test saves a scene and each subscriber runs once; a failed save publishes nothing.
