id: PHY-77
title: Jolt: setContinuousCollision(0, 0) switches a live body back to Discrete
status: doing
priority: P3
assignee: skate-physics
deps: SCR-51
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (SCR-51) JoltRigidBodyHandle.setContinuousCollision(0f, 0f) sets EMotionQuality.Discrete instead of always LinearCast, so scripts can turn CCD off on a live Jolt body.
- Done when: a Jolt test turns CCD on then off and reads Discrete.
