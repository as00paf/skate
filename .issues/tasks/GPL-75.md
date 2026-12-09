id: GPL-75
title: GPL-74a: nav grid core
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) engine/gameplay/navigation: span grid, baker over ScenePhysicsQueries (static only, headroom, erosion, step and slope), A* with smoothing and partial paths, per-frame budget, NavigationData interface; Navigation component and runtime NavigationSystem that bakes at Play if missing or stale.
- Done when: unit tests on fake worlds: floor, wall, ramp, platform with a step, unreachable goal, budget spread over frames.
