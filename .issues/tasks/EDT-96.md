id: EDT-96
title: Terrain biome, layer-rule, scatter-rule and climate inspectors (split from EDT-92)
status: doing
priority: P2
assignee: skate-editor
deps: EDT-92
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: (EDT-92 design answer, 2026-11-17): inspectors for biomes, layer rules, scatter rules, layers and climate; a toggle for `TerrainDebug.showBiomes`.
- Done when: Every biome, layer, scatter and climate setting is editable with undo and saved in the terrain asset; tests.
- Also (REN-37): generate a unique `ScatterRule.id` when a rule is created (keys and seeds depend on it).
