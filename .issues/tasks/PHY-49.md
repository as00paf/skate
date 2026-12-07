id: PHY-49
title: PhysicsSystem builds bodies for child objects, not only top-level ones
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from TLG-42) PhysicsSystem queries RigidBody3D with topLevelOnly = true, so static colliders on child objects (generated city Chunk_* children, AST-34 city prefabs) never enter the world. Build bodies for children too, using world transforms; keep parented dynamic bodies sensible (document the rule).
- Done when: a test with a static collider on a child object collides in Play; the Feature Showcase City area is solid; physics tests green.
