id: REN-87
title: Prefab scatter caps prefer items near the camera
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: TerrainScatterEntitySystem's maxEntities cap keeps the lowest-random items among resident chunks, so loading a chunk can despawn a crate next to the player. Rank by distance to the camera (with stable tie-break) so nearby items are never evicted.
- Done when: a test shows loading a far chunk at the cap never despawns an item within the near radius.
