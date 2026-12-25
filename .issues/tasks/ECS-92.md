id: ECS-92
title: Moving a project folder rebuilds every prefab instance and changes the scene files
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: found in AST-122: PrefabAsset.hash is computed from absolute file paths, so by the code it changes when the project folder moves or is cloned elsewhere; every prefab instance is then rebuilt and the scene file changes. Reproduce it first; compute the hash from references that do not depend on the folder. A model that goes missing inside a prefab changes the hash too: it should not.
- Done when: a project copied to another folder opens, saves and gives byte-identical scene files, by test; existing scenes are not changed by a mere open and save more than once
