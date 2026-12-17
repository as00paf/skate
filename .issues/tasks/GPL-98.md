id: GPL-98
title: SkateLandingLookSystem reads linearVelocity on a kinematic skater during swim climb-out (Bullet assertion under -ea)
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (SMP-16 NEEDS GPL) SkateLandingLookSystem.update (SkateLandingLook.kt:70) reads RigidBody3D.linearVelocity while a swim climb-out has made the skater's body kinematic; libbulletjme's PhysicsRigidBody.getLinearVelocity asserts dynamic under -ea (test JVMs), so any full-engine test of the climb-out crashes at the climb start. Skip or use a kinematic-safe velocity while kinematic.
- Done when: a full-engine test runs a swim climb-out under -ea without the assertion; landing look unchanged on normal landings.
