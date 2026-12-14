id: TLG-59
title: TLG-13a: FPS arena demo with enemies
status: blocked
priority: P2
assignee: skate-gameplay
deps: GPL-77, ANI-57, SCR-20, GPL-73, SCR-24
note: arena committed (d1eb80cf5); losing needs SCR-24
created: 2026-12-08
updated: 2026-12-14
---
- Do: (docs/design/TLG-13.md, decisions 2026-12-08: human Q2 mouse look, Q3 arena with enemies, Q4 wheel visuals; lead Q1 split §3, scope changed to an arena with enemies) FPS template: arena, enemies using the GPL-74 AI and navigation slices, crosshair, health, score and timer, restart; registry entry, EN/FR strings, tests, docs.
- Done when: the demo is selectable in New Project, enemies chase and attack, the player can win and lose; plays in the editor and exports; template tests green.
- Owner: skate-samples (TLG split, 2026-12-13).
