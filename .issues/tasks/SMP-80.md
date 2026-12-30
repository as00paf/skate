id: SMP-80
title: FPS arena: the first wave kills a player who reads the instructions, and gamepad lines are wrong
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A9-2.md U1, U2, A9-15) (1) the panel stays 12 s, a player who stands still is dead after 9 s: send wave 1 when the panel closes or at the first move; (2) the panel covers the end texts; (3) with a gamepad the lines 'LT run' and '1 / 2 / 3 / 4' are wrong: LT only aims and LB is the next weapon. The look line is in SMP-69. GPL-143 may change what R does: name the actions with {action:...}.
- Done when: a test shows no enemy attacks before the panel closes or the player moves; the gamepad panel names only what a gamepad can do; seen in the exported game.
