id: PHY-35
title: IK world probes: ground normal, edge finder, hand-plant point (ANI-28 slice g)
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-12-06
---
- Do: (ANI-28 §6 slice g): ground-normal probe (raycast under a point, returns hit normal), edge-finder probe (finds the nearest ledge edge over `IPhysics3D.overlap`), and hand-plant probe (sphere cast to wall/ground); all pure over `IPhysics3D`; tests with a fake backend.
- Done when: All three probes have passing tests on a fake backend.
