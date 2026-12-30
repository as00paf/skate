id: SMP-79
title: Skate: the instructions miss the board, tricks on a gamepad, and the hat
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A9-2.md A9-12, A9-13, A9-14, U4, U5) (1) the skater starts on foot and no line names E (gamepad Y) to get on the board or R to call it; (2) with a gamepad three tricks show keyboard keys, because Flick-it has no button for them: name the stick moves, also in the other control schemes; (3) the two cubes with hat and glasses have no prompt (prompt.pickup has no text) and no visible result; (4) hide the panel while a menu such as Customize is open; (5) show the name of a landed trick.
- Done when: a new player can follow the panel from the start to a trick and the hat, with keys and with a gamepad: tests for the texts and the prompt, seen in the exported game with both.
