id: AST-99
title: Scene asset references store GUIDs: design and first slice
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.2 (human 2026-12-21: GUIDs) and §8.2: @AssetRef fields (model, material, texture, script) store the asset GUID and the inspector shows the path, finishing AST-01 §4.1. Start with a repro test of the rename-breaks-scene suspicion (§8.2), then a short design note listing the fields and owners, then the serialization change. Rule 8: no migration of old scenes.
- Done when: renaming a model used in the Feature Showcase keeps the scene working, with a test; remaining slices filed.
