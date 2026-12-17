id: SMP-16
title: Three scenarios for QA-69: vehicle brake, vehicle steer, MainScene swim
status: doing
priority: P3
assignee: skate-samples
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (QA-69 NEEDS SMP) add templates/showcase/scenarios/areas/vehicle-brake.scenario.json (showcase.drive 1 s, then showcase.brake 1 s; the car stops short of where the assist would stop it), vehicle-steer.scenario.json (reverse, then showcase.drive + showcase.steer right 2 s; the car ends off its straight line towards -X), and templates/skate/scenarios/swim.scenario.json (ride into the basin, swim, recall the board, climb out; skater on the floor past BASIN_NORTH_Z, board beside him). Details: docs/design/QA-69.md §4 (git show 9e3d4fcfa:docs/design/QA-69.md until merged).
- Done when: the three scenarios pass under skate test on fresh projects and fail when the behaviour breaks (show one deliberate break).
