id: PHY-82
title: ECS-69 PHY: physics writes orientation
status: doing
priority: P2
assignee: skate-physics
deps: ECS-77
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/ECS-69.md (agents/ecs, approved 2026-12-21: keep rotation as live Euler view + orientation quaternion) slice for PHY: PhysicsSystem write-back, WorldPose, CharacterSync, wheel visuals, RigidBody3D/CharacterBody3D, Destruction/Debris/RuntimeBreaker; test: a body pitched 89-91° keeps a continuous pose.
- Done when: those sites use orientation, no Euler round trip, owner tests green.
- Merge agents/tooling 1820db685 (TLG-151 deleted the comments in PHY files) before starting.
