id: REN-44
title: Terrain surface types: sand and snow
status: done
priority: P2
assignee: skate-render
deps: REN-36
note: 
created: 2026-11-28
updated: 2026-12-05
---
- Do: (human, Discord 2026-11-17): plan sand and snow (and other surfaces) as part of TerrainComponent, next to water: material layers, deformation or footprints/trails, physics response (friction, sinking, skate grip), audio, and how biomes assign them. Design note `docs/design/REN-44.md` with sliced tasks across REN, PHY and AUD; ask for approval before code.
- Done when: The note is approved and its slices are in the backlog.
- Decisions (human, 2026-11-18): Q1 CHANGED: add skate-specific surfaces to the built-ins (render proposes: skatepark concrete, coping, plywood ramp, brick, tile, carpet); Q2 CHANGED: trails persist and are saved (per-chunk deltas, REN-28 §15.10); Q3 scene-wide snow cover as a small slice; Q4 built-in surfaces first, `.sksurface` assets later; Q5 shading-only depth first, trail mesh next; Q6 per-contact friction; Q7 sand slows hard and the skater steps off below walking speed (no bail).
- Slices created 2026-12-05 with real IDs (the note's proposed IDs were taken by the code-quality round): AST-56 (material surface), REN-60 (surface types), PHY-46, GPL-49, AUD-19, REN-61 (trails), REN-62 (SKTR save), GPL-50 (stamps), REN-63 (trail mesh), REN-64 (particles), EDT-138, VK-13, TLG-35, REN-65 (snow cover), AST-57 (.sksurface, later).
