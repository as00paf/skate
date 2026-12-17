id: GPL-99
title: Parkour template: third-person camera jams against the player's back; check the jump action leaves the ground
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (TLG-135 NEEDS GPL) in the Parkour template, editor Play and exported game, the third-person camera ends up against the player's back ~0.8 s after start, and playing docs/testing/EDT-206-jump.jsonl shows no visible difference from a no-jump baseline. Check that the jump action makes the player leave the ground; fix the camera framing. Notes: docs/testing/TLG-135.md (agents/tooling aa250c6d9 until merged).
- Done when: a test shows the jump timeline lifts the player; build.sh run editor --project <parkour project> --play --input docs/testing/EDT-206-jump.jsonl --shot <t> shows the player in the air, framed by the camera (rule 12: Parkour scene as the human opens it).
