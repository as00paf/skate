id: AST-72
title: Android 7: model and animation cooking + pure-Kotlin runtime reader
status: todo
priority: P2
assignee: 
deps: AST-71
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) cook models and animations at export (Assimp) into a format read by a pure-Kotlin runtime reader used on every platform (ANI reviews).
- Done when: an exported pack loads models and animations without Assimp at runtime; asset tests green.
