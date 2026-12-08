id: PHY-51
title: PHY-29 29c: SHATTER and DebrisSystem
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (docs/design/PHY-29.md §slices 29c) SHATTER mode and DebrisSystem: pool, budget (256 High / 96 Low), lifetime 10 s, freeze, distance cull, Debris layer, shrink-out; uses the 29b .skfracture pieces (REN-32 per-part visibility or one model per piece).
- Done when: a shattered prop spawns its pieces within budget, they expire and shrink out; physics tests green.
