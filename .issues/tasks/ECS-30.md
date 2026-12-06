id: ECS-30
title: CQ: shared world-up constant, SceneAction to editor, ECS TODOs
status: doing
priority: P1
assignee: skate-ecs
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: (code-quality round 49, human Discord 2026-12-05; GameEngine.md rules 13-14) define the world up vector (and other repeated axis constants) once in an engine constants location and replace the ~55 Vector3f(0,1,0)-style redefinitions across the engine and game (FootIkSystem included); move engine/events/SceneAction.kt to the editor if only the editor uses it (else state why); resolve the TODOs in Component.kt, RenderComponent.kt, TransformSystem.kt and core/WindowController.kt; convert the clear companion-object cases in engine/ecs and engine/core.
- Done when: one up-vector definition; SceneAction placed; no TODO in engine/ecs or engine/core; tests green.
