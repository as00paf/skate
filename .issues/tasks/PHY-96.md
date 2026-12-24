id: PHY-96
title: Car preset tyres grip from zero slip, so traction control and ABS work on it
status: doing
priority: P2
assignee: skate-physics
deps: GPL-121
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from GPL-121: the default tyre curve gives no grip at zero slip, so wheel speed swings and the assists leave such tyres alone. Lead's decision: keep VehicleComponent's default (saved vehicles drive as before) and give the Car preset a curve that starts near peak grip.
- Done when: a Car preset with Vehicle Assists meets under 10% launch slip on Bullet and Jolt; vehicles that did not reapply the preset are unchanged.
