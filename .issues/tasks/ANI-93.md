id: ANI-93
title: Foot IK never fades out when a CharacterBody3D runs
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: SMP-94 plan, section 5, read in the code, not proven: foot IK takes the speed only from a RigidBody3D, so for a character with a CharacterBody3D it is always 0. Prove it with a test, fix it, and look at running feet on flat ground, stairs and a slope before and after.
- Done when: a test shows the weight falling with speed for both body kinds; picture strips before and after.
- 2026-12-31: 343e0a828 reviewed: weight fades right for both bodies, but a running foot now sinks into a 35 degree ramp and toes cut stairs. Not landed alone: same task gets the second half, a faded foot is still lifted out of the ground, never pulled down.
