id: NET-38
title: ECS-69 NET: quaternion replication
status: doing
priority: P2
assignee: skate-online
deps: ECS-77
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice for NET: smallest-three quaternion replication, slerp, protocol bump, NetBodies, exact snapshots.
- Done when: those sites use orientation, no Euler round trip, owner tests green.
