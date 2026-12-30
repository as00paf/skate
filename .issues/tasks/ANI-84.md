id: ANI-84
title: A character's first frame shows the T-pose, then blends for 0.4 s
status: doing
priority: P1
assignee: skate-animation
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: found by skate-tooling in TLG-191 (exported skate-game, right after the splash): the first simulated frame shows the bind pose, which then blends into the first state for about 0.4 s. Since TLG-191 this is the first thing a player sees. Start in the pose of the first state, without a blend, at scene start, after Restart and for a character spawned later.
- Done when: a test shows the first evaluated pose is the first state's, in all three cases; seen in a window right after the splash.
