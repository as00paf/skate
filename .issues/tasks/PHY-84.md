id: PHY-84
title: Cloth S1: ClothProfile and XPBD ClothSolver
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/PHY-83.md (agents/physics cd2ec0830; approved 2026-12-21: own XPBD solver, cloth bones, body-only collision, on for Android with LOD) slice S1: engine/physics3d/cloth ClothProfile and ClothSolver (XPBD, max distance, capsules, aero with WindField, fixed sub-steps, interpolation, reset); benchmark numbers into §4.
- Done when: S1's unit tests green (rest length, wind vs speed, max distance, capsules, 30 vs 144 fps, teleport reset).
- Lead: after this task, also fix PHY-80 (bddfc5842) for the new guards on agents/qa (QA-78 !!, QA-77 comments): JoltVehicle.kt comments 3 vs baseline 2, WheelContactSurfaceTest.kt comments 2 and !! 2, PhysicsSystemSurfaceTest.kt !! 7 vs 6.
- Lead 2026-12-21: ignore the PHY-80 guard-fix note above; the integrator fixed it on master (970ce220b, PR #256).
