id: SCR-19
title: Android 9: Kotlin scripts precompiled at export (ScriptLoader seam)
status: todo
priority: P2
assignee: 
deps: TLG-55
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) compile Kotlin scripts to class files at export behind a ScriptLoader seam; desktop keeps runtime compile for the editor and hot reload; TypeScript projects get a clear Android export error; Lua stays interpreted.
- Done when: an exported Showcase runs its scripts from precompiled classes on desktop; scripting tests green.
