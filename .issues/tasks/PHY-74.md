id: PHY-74
title: Velocity set on a RigidBody3D before its body exists is kept until creation
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (SCR-43 NEEDS PHY) a velocity/angular velocity set on the frame an entity is spawned, before its physics body exists, is silently lost; store it and apply it when the body is created (both backends).
- Done when: a test spawns a body, sets its velocity the same frame and sees it move with that velocity after the first step.
