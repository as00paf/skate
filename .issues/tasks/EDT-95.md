id: EDT-95
title: Pin edited terrain chunks (REN-37 task 20, EDT part)
status: done
priority: P2
assignee: skate-editor
deps: EDT-92
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: (NEEDS from REN-37): add a chunk to `runtime.pinned` on its first edit and remove it on save, with an inspector note when the detail radius was reduced.
- Done when: Edited chunks never unload before save; tests.
- Also (REN-37): warn before a reroll when `runtime.hasEdits`, offering `discardEdits()`.
- Deps: EDT-92 (needs the REN-37 checkpoint, round 38)
