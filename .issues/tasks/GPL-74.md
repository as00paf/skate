id: GPL-74
title: Enemy AI and navigation: design note
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (docs/design/TLG-13.md, decisions 2026-12-08: human Q2 mouse look, Q3 arena with enemies, Q4 wheel visuals; lead Q1 split) design note docs/design/GPL-74.md for enemy AI and navigation usable by the FPS arena and later games: navigation (navmesh bake or grid, path queries, agents avoiding each other), an AI component (perception: sight/hearing; states: idle, patrol, chase, attack, flee; uses AttackComponent and HealthComponent), editor support, debug drawing; sliced per domain with owners.
- Done when: the note is approved by the lead (and the human for its questions); slices are filed.
- Approved 2026-12-08; slices GPL-75 AST-74 INP-25 GPL-76 GPL-77 ANI-57 EDT-167 SCR-20 TLG-60; FPS arena TLG-59 depends on them. Close GPL-74 when TLG-60 is done.
