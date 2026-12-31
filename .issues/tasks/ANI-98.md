id: ANI-98
title: Skate clips lead the trick: marks, stretch to the landing, feet on slopes, mirrored board
status: doing
priority: P2
assignee: skate-animation
deps: ANI-91
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: docs/design/ANI-91.md, proposed task 1. The engine reads the marks pop, flick, catch, land, plant and toe_off from the clip; the time between catch and land stretches to the real landing; feet follow a tilted board; the Mount track mirrors with the clip for goofy. The pop comes at the flick of the stick (INP task for EA Skate controls): the crouch is played while the stick is pulled back, so there is no fixed delay after a button.
- Done when: tests for each mark, a tapped and a full kickflip land without a jump in the pose, feet within 2 cm of the deck on 15 and 30 degree slopes, goofy strips are the mirror of regular.
- 2026-12-31, from ANI-91: the crouch is not playable until ANI-98 plays it while the stick is back; standing up from the crouch takes 0.2 s in the sample and must be quicker. tools/scripts/skate_clips_overlap.py must pass (0.5 cm) for each new clip.
- From INP-44 (06d60ae76): how far the stick is pulled back is trickInput.frame.crouch (0..1) in SkateCharacter; today it only sinks the hips by IK (FootIkComponent.deckCrouch, tricks.crouchDepth). The crouch clip takes its place: play it from that value and delete the IK crouch.
