id: REN-55
title: Showcase terrain mound casts a shadow but is invisible in the colour pass (no grass, no grey rocks)
status: doing
priority: P1
assignee: skate-render
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: human report testing PR 43a (TLG-23): the Feature Showcase Terrain area shows only the island-shaped shadow of [Terrain] Hills on the pad; the mound surface and the rock scatter are not drawn (editor viewport, OpenGL). Screenshot: /tmp/claude-1000/-mnt-c-workspace-kotlin-skate/d1a65b3e-0bd1-44b5-9742-c5fdbe7f07dc/scratchpad/dm/image.png. The shadow proves chunks are generated and synced (TerrainPass.shadowCaster draws them), so the fault is in the TerrainPass main draw, terrain shader or splat material, or the rock scatter draw, not in the TLG-23 values. Also check why the inspector shows Sample Spacing 1.4 / Height Scale 8.6 when FeatureShowcase.terrain() sets 0.5 / 2.5 (the human may have edited them; if not, report it). Reproduce on FeatureShowcase, find the root cause, fix, add a regression test (GPU test if needed). Base the fix on integration/43a; it ships in PR 43a.
- Done when: a fresh Feature Showcase shows a grassy mound with grey rocks in the Terrain area, in the editor and in Play; a regression test covers the cause; existing terrain tests green.
