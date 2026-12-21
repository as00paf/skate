id: ANI-71
title: ECS-69 ANI: animation uses orientation
status: doing
priority: P2
assignee: skate-animation
deps: ECS-77
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice for ANI: root-motion yaw, SocketMath decompose to quaternion, IK target placement.
- Done when: those sites use orientation, no Euler round trip, owner tests green.
