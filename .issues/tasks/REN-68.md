id: REN-68
title: Prefab scatter entities record destroy/take/move in ScatterStateStore (REN-28 §15.10.3 task 24)
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (TLG-20 missing feature B) add the ScatterItem component (key, detach(), destroy hook) and make TerrainScatterEntitySystem write and read ScatterStateStore records, so a destroyed, taken or moved scatter entity stays that way when its chunk reloads. ECS reviews the component.
- Done when: a test destroys a spawned scatter entity, unloads and reloads its chunk, and it stays gone; render and ECS tests green.
- Also (AST-60 report): ScatterStateStore.restore must bump chunk versions instead of resetting them to 1, so loaded chunks rebuild.
