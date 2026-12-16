id: ECS-58
title: Shared particle-burst pool (DestructionDustSystem / SkateSurfaceParticles duplicate)
status: doing
priority: P3
assignee: skate-ecs
deps: 
note: 
created: 2026-12-15
updated: 2026-12-16
---
- Do: (GPL-95 NEEDS ECS) DestructionDustSystem and SkateSurfaceParticles share 34 lines of burst pooling (expire, drop all, destroy). Add one burst pool in ECS code and have both use it (the gameplay call site may be done by skate-gameplay as a follow-up NEEDS GPL).
- Done when: a unit test for the pool; neither system keeps its own copy; CPD no longer reports the clone.
