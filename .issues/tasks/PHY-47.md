id: PHY-47
title: PhysicsSystem owns SurfaceQueries and refreshes it each fixed step
status: doing
priority: P2
assignee: skate-physics
deps: REN-60
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from REN-60) own a SurfaceQueries in PhysicsSystem next to waterQueries and call surfaceQueries.refresh(terrains, waterQueries, time) after the water refresh each fixed step, so gameplay and audio can query it.
- Done when: a unit test shows a body over a terrain layer gets that layer's surface from PhysicsSystem's SurfaceQueries; physics tests green.
