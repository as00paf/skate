id: AST-99
title: Scene asset references store GUIDs: design and first slice
status: done
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/audit/engine-norms.md (agents/qa 55071c2f9) §9.2 (human 2026-12-21: GUIDs) and §8.2: @AssetRef fields (model, material, texture, script) store the asset GUID and the inspector shows the path, finishing AST-01 §4.1. Start with a repro test of the rename-breaks-scene suspicion (§8.2), then a short design note listing the fields and owners, then the serialization change. Rule 8: no migration of old scenes.
- Done when: renaming a model used in the Feature Showcase keeps the scene working, with a test; remaining slices filed.
- Result: slice 1 done (models). Slices 2-10: REN-131 SCR-66 AUD-37 ANI-76 GUI-58 PHY-86 GPL-114 EDT-276 AST-101. Lead approves the root-engine-tests.txt allowlist line for ModelRenameShowcaseTest (needs root templates).
