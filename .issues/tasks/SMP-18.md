id: SMP-18
title: AI kit: list TerrainComponent.layers[].surface values (snow, ice, ...)
status: doing
priority: P3
assignee: skate-samples
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G3, ../crashbang docs/design.md e36a862 §4.3) the kit's component catalog shows layers[].surface but not its allowed values; list them (generated from the enum if possible: NEEDS CLI for the generator).
- Done when: the kit lists the surface values; AiKitSyncTest green.
