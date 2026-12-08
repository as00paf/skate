id: REN-76
title: Runtime LodSettings read by TerrainLod and WaterLod (REN-53)
status: doing
priority: P3
assignee: skate-render
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from REN-53, docs/design/REN-53.md) a runtime LOD setting in engine/render/lod (e.g. LodSettings { pixelErrorScale = 1f; bias = 0 }) that TerrainLod and WaterLod read instead of their constants, with quality-tier defaults.
- Done when: tests show the setting changes terrain and water LOD choice; render tests green.
