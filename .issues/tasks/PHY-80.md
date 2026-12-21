id: PHY-80
title: AUD-32e: WheelState contact point and surface
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/AUD-32.md slice AUD-32e: WheelState.contactPoint and contactSurface (mesh material surface, terrain via contactSurfaces, null when airborne) on Raycast, Bullet and Jolt.
- Done when: all three backends fill both fields, parity tests green.
