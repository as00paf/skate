id: ECS-93
title: A prefab instance's override of a plain path field is saved as a path, so a rename may break it
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-92, AST-125
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: read in the code during AST-125, not tested: an override of a path field such as materialPath is saved in the scene as a path, not as an asset ID. If the file is renamed while that scene is closed and the prefab changed too, the instance may lose the asset. Reproduce with a failing test first, for a closed scene; if it does not fail, close the task with that result. Else save such overrides like the same field on a normal object.
- Done when: rename an asset used by an override in a closed scene, change the prefab, open the scene: the instance still uses the asset, by test; or the report says why it was not a defect.
