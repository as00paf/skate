id: REN-53
title: Mesh LOD bias and thresholds in the editor
status: todo
priority: P3
assignee: skate-editor
deps: REN-76
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: (QA-20 gap, docs/design/QA-20.md) `render/lod/ScreenErrorLod.kt` has no editor surface: LOD bias and thresholds in render settings and per model.
- Done when: Editable and saved; tests.
- Lead decision 2026-12-08 on docs/design/REN-53.md Q1: (a) drop 'per model' (no mesh LODs; foliage has per-type LOD sizes). REN-53 = the project-wide bias and threshold for terrain and water, editor side, after REN-76.
