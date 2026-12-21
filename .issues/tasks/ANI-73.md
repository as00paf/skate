id: ANI-73
title: AnimationLoader drops the hips translation of every FBX clip
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: found in GPL-106: AnimationLoader drops the hips translation of every FBX clip (AiAnimationInfo.scale = 0). Find why, keep hips translation (root motion and in-place clips both still right, ANI-69's In Place jump test stays green), check the skate, parkour and showcase clips.
- Done when: FBX clips keep their hips translation, with a loader test.
