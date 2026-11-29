id: GUI-19
title: Prefetch streamed terrain behind the loading screen (REN-37 task 21)
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from REN-37): Play and the exported game call `TerrainStreamingSystem.streamer(terrain)?.prefetch(spawnX, spawnZ, rings)` behind the loading screen, with radii scaled by the graphics quality.
- Done when: Play starts with the spawn area loaded, no pop-in; tests.
- Deps: none (needs the REN-37 checkpoint, round 38)
