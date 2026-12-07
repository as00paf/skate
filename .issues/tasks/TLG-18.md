id: TLG-18
title: Showcase Terrain area (REN-28 task 11)
status: blocked
priority: P2
assignee: skate-tooling
deps: REN-36, PHY-26, ECS-17, TLG-17
note: island+ramp done (0c04c8c2e); Reroll button waits on REN rerollButton field
created: 2026-11-28
updated: 2026-12-06
---
- Do: (NEEDS from REN-36): a 96 m procedural island, a stamp under a ramp, a reroll button (`seedOffset`). Best after REN-36 tasks 5–7 (biomes, scatter).
- Done when: The Showcase Terrain area plays in the editor and an export; tests.
- API (REN-36): place `TerrainComponent.showcaseIsland()` with a ramp on its pad (default local (-18, 10), height 3), and a "Reroll seed" button calling `reroll()`.
