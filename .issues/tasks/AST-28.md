id: AST-28
title: Asset store imports go to their type folder (owner: skate-online)
status: todo
priority: P1
assignee: 
deps: AST-27, AST-16
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: Per AST-26: Poly Haven, ambientCG and Kenney/Quaternius imports land in `Models`/`Textures`/`Materials`/`Sounds`… instead of `Assets/Store`; undo, re-import in place, the attribution ledger and `.meta` store keys keep working.
- Done when: Each provider's import lands in the right type folders and loads textured; tests on fixtures.
