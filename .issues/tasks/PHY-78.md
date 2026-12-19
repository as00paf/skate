id: PHY-78
title: ECS-65d: RagdollSystem and PhysicsSystem ragdoll/vehicle queries act on nested objects
status: doing
priority: P2
assignee: skate-physics
deps: ECS-66
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: Design: docs/design/ECS-65.md (on agents/ecs until merged); migrate the systems your domain owns in its System table (PHY rows): OUTERMOST nesting, world pose for bone bodies, nested body write-back rule.
- Done when: nested-one-group-deep tests for ragdoll and vehicle.
