id: PHY-99
title: Convex hulls are padded by 4 cm, so boards and feet float above every ramp
status: doing
priority: P1
assignee: skate-physics
deps: GPL-137
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from GPL-137 (agents/gameplay dc6d7d96b): the board's wheels and the skater's feet stand about 4 cm above every visible hull ramp. Suspected, not proven: BulletPhysics3D.hullShape leaves Bullet's default 0.04 m margin on HullCollisionShape. Measure first, on every backend, then remove the gap: a smaller margin, or a hull shrunk by its margin. Check stacks, dynamic debris, fast thin objects and vehicles on hull ramps for jitter or tunnelling.
- Done when: a test puts a sphere and a box on a hull ramp and finds the contact within 1 cm of the mesh on each backend; the Skate, Showcase and Racing scenarios and the destruction tests still pass.
