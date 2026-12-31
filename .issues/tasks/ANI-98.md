id: ANI-98
title: Skate clips lead the trick: marks, stretch to the landing, feet on slopes, mirrored board
status: todo
priority: P2
assignee: 
deps: ANI-91
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: docs/design/ANI-91.md, proposed task 1. The engine reads the marks pop, flick, catch, land, plant and toe_off from the clip; the time between catch and land stretches to the real landing; feet follow a tilted board; the Mount track mirrors with the clip for goofy. The pop comes at the flick of the stick (INP task for EA Skate controls): the crouch is played while the stick is pulled back, so there is no fixed delay after a button.
- Done when: tests for each mark, a tapped and a full kickflip land without a jump in the pose, feet within 2 cm of the deck on 15 and 30 degree slopes, goofy strips are the mirror of regular.
