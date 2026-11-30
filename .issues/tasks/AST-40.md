id: AST-40
title: Random-access pack reads for streamed terrain (REN-37 task 19)
status: doing
priority: P2
assignee: skate-assets
deps: AST-38
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (NEEDS from REN-37): read pack entries through a `FileChannel` (uncompressed region entries) so streamed chunks don't load all of `game.bin`; confirm `TerrainAssets.chunk` is safe from worker threads (streamed chunks call it from the common pool).
- Done when: An exported streamed terrain loads chunks without reading the whole pack; thread-safety test.
- Deps: AST-38 (needs the REN-37 checkpoint, round 38)
