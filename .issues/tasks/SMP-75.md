id: SMP-75
title: Parkour: falling off the side restarts the whole course
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-25
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A9-1.md U1) running off the side sends the runner back to the start from any station; only the pits after the pool put him back nearby. Put him back at the last station reached. Same template: the 14 hints that name keyboard keys use {action:...} (A9-5), and the gamepad line does not name the stick twice (U2).
- Done when: a test shows a fall from the shimmy wall ends at the last station; the hints name the buttons of the device in use and follow a changed key.
