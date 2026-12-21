id: ECS-76
title: Repro: destroyed nested child stays in its parent's children
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §8.1: repro test: add a child to a cube, destroy() the child in Play, check cube.children after a frame; same in edit mode followed by a save. Fix if it reproduces (GameObjectManager.update sweeps only scene.children).
- Done when: test proves it either way; fixed if it reproduced.
