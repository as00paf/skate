id: AUD-20
title: Wire AudioSystem to PhysicsSystem.surfaceQueries in Engine.kt
status: doing
priority: P2
assignee: skate-audio
deps: AUD-19
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (AUD-19 follow-up; engine/core/Engine.kt has no domain owner, lead assigns it to AUD) pass physicsSystem.surfaceQueries as AudioSystem(surfaceQueries = ...) in Engine.kt.
- Done when: an engine test shows AudioSystem gets the physics SurfaceQueries; audio and architecture tests green.
