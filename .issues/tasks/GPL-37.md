id: GPL-37
title: Prefab and showcase generation without GPU calls
status: blocked
priority: P2
assignee: skate-gameplay
deps: 
note: waits on ECS-33 (skeleton on scene open)
created: 2026-11-28
updated: 2026-12-06
---
- Do: (QA-19 audit, `docs/design/QA-19.md`, rule 10): `PrefabsGenerator.createDefaultScenes`, `spawnDefaultsSync` and `FeatureShowcase.populate` use path-only references resolved when the scene opens, so generation is safe on a worker.
- Done when: Generation runs with an `AssetsManager` that throws on any load call (unit test).
