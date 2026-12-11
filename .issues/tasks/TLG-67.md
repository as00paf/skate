id: TLG-67
title: Big Island template: realistic island shape
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-10
updated: 2026-12-11
---
- Do: (human, Discord 2026-12-10) the Big Island terrain is very weirdly shaped and unrealistic. Rework its generation (heightmap/noise, coast falloff, beaches, mountains, rivers if available) into a believable island.
- Done when: GPU screenshot from a few viewpoints shows a believable island; generation test (coastline closed, heights in range); docs/testing steps.
- (NEEDS from REN-84) Big Island's start view (BigIslandTemplate.startView) and its plateau sit among high peaks, and the biome rules shade the plateau and most of the island as grey rock: fix both with the reshape.
