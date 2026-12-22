id: PHY-89
title: A disabled entity's rigid body keeps moving and colliding
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6. Setting active = false on an entity with a rigid body on a slope leaves the body in the simulation. Remove it (and its children's bodies) from the simulation while inactive and restore it at its transform on activation. Check characters, joints and triggers too.
- Done when: tests show that an inactive body neither moves, collides nor answers queries, and works again after activation, also when a parent is disabled.
