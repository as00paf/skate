id: PHY-97
title: Racing template uses the chase camera's speed view, corner look and distance limit
status: doing
priority: P2
assignee: skate-samples
deps: GPL-122, GPL-123
note: 
created: 2026-12-23
updated: 2026-12-24
---
- Do: on RacingTemplate's FollowCameraComponent set maxTrail 0.5, speedFov 13, lookAhead 0.6; keep distance 8, pivot height 1.2, pitch 12, autoAlignDelay 0, autoAlignSharpness 4 (the values GPL-123 measured). Racing's pause menu has no Camera page, so its player cannot pick a field of view: register those options for Racing too.
- Done when: a generated Racing project carries the values and one window run at speed looks right.
