id: SMP-69
title: FPS 105m: full arena
status: doing
priority: P3
assignee: skate-samples
deps: GPL-127, GPL-128, AUD-42, GPL-129, GUI-66, GPL-130, EDT-289, ANI-82, SMP-68
note: 
created: 2026-12-23
updated: 2026-12-30
---
- Do: docs/design/GPL-105.md (approved, read its Decisions first) slice 105m.
- Done when: one scenario file per row of section 3 of the note; export runs; docs/testing/GPL-105.md; frame time of three smokes and two fires measured.
- From SMP-68's picture (docs/testing/SMP-68/arena.jpg): a yellow tint covers part of the minimap and of the ammo corner; the help panel names the stick instead of the mouse for looking and says E reloads (decision: R reloads, so restart needs another key); the pistol points up and to the left instead of at the crosshair. Enemies hold no gun and are not on the minimap (GUI-66 markers follow objects). The rifle model is bolt-action but the weapon is automatic: make it semi-automatic or bolt, or pick another model.
- From SCR-78: also a small scripted C4 demo in the Weapons lane of the Feature Showcase (docs/testing/SCR-78.md has the script).
