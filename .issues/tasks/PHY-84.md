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
