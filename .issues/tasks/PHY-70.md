id: PHY-70
title: Mobile CPU: PhysicsSystem 5.2 ms + GroundProbeSystem 1.0 ms per frame in the Showcase on the Pixel 8 Pro
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-110 NEEDS PHY; docs/testing/REN-110.md) profile and cut: shape casts 4%, Bullet step 4%, water/buoyancy 4%, raycastAll 2% of the frame. A/B in one device session (alternating rounds, thermal 0).
- Done when: PhysicsSystem CPU per frame drops measurably in a same-session A/B; physics tests green.
