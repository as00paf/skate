id: PHY-93
title: Racing 102d: per-surface grip on meshes
status: doing
priority: P2
assignee: skate-physics
deps: PHY-92
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-102.md (approved; human 2026-12-23: arcade with weight, Quaternius Cars with Modular Streets, generated engine loops now, one 900 to 1200 m circuit replaces the small one) slice 102d; opt-in per vehicle.
- Done when: from 80 km/h off throttle gravel stops the car in under half the asphalt distance; grass corners at 50 to 70% of asphalt g; other scenes unchanged.
- Lead: also check WheelState.longitudinalSlip on Bullet (AUD-41): it often read 0 while a wheel span 8 m/s faster than the ground, where Jolt read about 0.4.
