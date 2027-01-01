id: SMP-96
title: Racing: race against other cars
status: doing
priority: P3
assignee: skate-samples
deps: GPL-151, SMP-92
note: 
created: 2026-12-31
updated: 2027-01-01
---
- Do: human, 2026-12-31. The race against the clock stays; the player chooses at the start between time trial and a race against three to five computer-driven cars (GPL-151) with their own colours, a start grid, positions on the HUD and a result at the end. EN and FR, gamepad too.
- Done when: scenarios cover both modes on Bullet and Jolt; the race can be won and lost; 60 fps at 1080p with all cars; docs/samples.md and the instructions are right.
- Lead, 2027-01-01: GPL-151 found that four cars cost about 3.1 ms per physics step on Jolt, 0.15 ms on Bullet (the tyre callback per wheel is suspected). Measure 60 fps on both; if Jolt misses it, report NEEDS PHY.
