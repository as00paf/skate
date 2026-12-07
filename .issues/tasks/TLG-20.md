id: TLG-20
title: Big Island sample and stateful props check (REN-37 tasks 22, 27)
status: doing
priority: P2
assignee: skate-tooling
deps: REN-67, REN-68, AST-60, SCR-14
note: slice 1 done (c1b7dd9ed); overlay and stateful props wait on REN-67, REN-68, AST-60, SCR-14
created: 2026-11-28
updated: 2026-12-07
---
- Do: (NEEDS from REN-37): a 4 km streamed island sample (flattened plateau, free-fly camera, streaming stats overlay from the `EngineStats.terrain*` counters), budget and hitch measurements; and the stateful props check (task 27).
- Done when: *Big Island* streams within the budgets; destroyed or taken props stay that way across unload, save and load; tests.
- REN-67 done: set EnvironmentComponent(streamingStatsOverlay = true) on the Big Island scene for the overlay.
