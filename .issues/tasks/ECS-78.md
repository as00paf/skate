id: ECS-78
title: ECS-69b: ECS readers and writers use orientation
status: doing
priority: P2
assignee: skate-ecs
deps: ECS-77
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice for ECS: Flick, Mount*, Ai, NavAgent, TerrainScatter, ScatterItem.
- Done when: those sites use orientation, no Euler round trip, owner tests green.
- Lead: also remove the 1 new !! in ECS-77's TransformOrientationTest.kt (QA-78 guard).
