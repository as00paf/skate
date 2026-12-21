id: ANI-68
title: Characters glide when the joystick is only slightly moved (animation not playing while the model moves)
status: todo
priority: P1
assignee: 
deps: 
note: 
created: 2026-12-20
updated: 2026-12-20
---
- Do: in all templates the locomotion blend must play walk at low speed: blend by actual speed with a minimum walk threshold and speed-matched playback; no foot sliding.
- Done when: slight joystick shows a slow walk in Parkour, FPS and Skate characters; test covers the blend.
