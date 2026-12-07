id: GPL-52
title: Publish SurfaceContact and SurfaceLanded events for the board
status: doing
priority: P2
assignee: skate-gameplay
deps: AUD-19
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from AUD-19, agents/audio) publish SurfaceContact(board, contactPoint, rollSpeed, slideSpeed, grounded, surface = surfaceOf(hit)?.id for meshes) every fixed step for the board, and SurfaceLanded(body, point, impactSpeed, surface?) on landings, using the event types AUD-19 added.
- Done when: unit tests show both events are published with the right surface; skating in MainScene plays surface roll and landing sounds; gameplay tests green.
