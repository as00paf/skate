id: PHY-28
title: Streamed terrain physics (REN-37 task 17, PHY part)
status: doing
priority: P2
assignee: skate-physics
deps: PHY-27
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from REN-37): freeze and unfreeze bodies on Bullet, Jolt and Simple, keeping and restoring velocities; `HeightfieldCollider3D` and `ScatterCollider3D` follow only physics-ring chunks (planner `physicsWanted`), at most 2 adds/removes per fixed step, with a "collider present" bitset. Bodies over a chunk without a collider freeze until it arrives; nothing outside the terrain bounds freezes. Off-thread shape building per backend.
- Done when: Bodies on a streamed terrain never fall through a missing chunk and resume with their velocity; tests on every backend.
- Deps: PHY-27 (needs the REN-37 checkpoint, round 38)
