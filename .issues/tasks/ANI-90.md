id: ANI-90
title: Parkour moves flow into each other
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: human, 2026-12-31: his reference video (https://www.instagram.com/reel/DfGFY35k5ZM/; two screenshots in /home/alex/skate-refs/parkour, look only) shows how fluid the movements should be. Study first, no code: record the Parkour runner through every move and every pair of moves that can follow each other (picture strips and numbers), and list what breaks the flow: stops and speed lost at the start and end of a move, pops between clips, blend times, feet or hands sliding, input that has to wait for a clip to end, camera jerks, moves that always start from the same foot. Say for each whether it is animation, IK, controller or camera, and what fixes it. Clips stay the ones we have; what they lack is done with blending, warping, IK or early exits. Then docs/design/<this task>.md with tasks for ANI and GPL, ordered by what a player feels most.
- Done when: the note is approved, with a number for each fault (speed curve, pop in degrees or cm, wait in ms) that a later test can check.
