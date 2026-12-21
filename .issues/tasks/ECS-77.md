id: ECS-77
title: ECS-69a: Transform orientation quaternion, EulerMath, TransformSystem
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice ECS-69a: Transform.orientation/setOrientation/rotate/rotateWorld/setEulerDegrees with sync, EulerMath (closestEulerDegrees), TransformSystem, GameObject world-pose API, lookAt, CameraManager.
- Done when: the slice's tests (round trip, last write wins, continuity through ±90° pitch, gimbal lock, copyFrom/reset exactness, scene JSON golden unchanged) green.
