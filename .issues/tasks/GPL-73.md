id: GPL-73
title: First-person mouse/stick look and aim pitch for ranged attacks
status: done
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (docs/design/TLG-13.md, decisions 2026-12-08: human Q2 mouse look, Q3 arena with enemies, Q4 wheel visuals; lead Q1 split) FirstPersonCameraComponent gets mouse/stick look (yaw on the body, pitch on the camera, limits, sensitivity, invert; EN/FR inspector rows); AttackComponent RANGED rays use the aim pitch.
- Done when: tests show look input pitches the camera within limits and a ranged ray follows the aim pitch; gameplay tests green.
