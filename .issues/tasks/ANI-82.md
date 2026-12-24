id: ANI-82
title: FPS 105k: first-person arms by IK, rifle aim, reload, throw, unarmed set
status: doing
priority: P2
assignee: skate-animation
deps: GPL-130, GPL-129
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-105.md (approved, read its Decisions first) slice 105k and decision 1: first-person arms hold the gun with arm IK on grip points; gun in hand on the third-person body.
- Done when: both hands stay within 2 cm of the grip points through aim, recoil and reload; switching weapon class changes the pose; no weapon plays the unarmed set.
