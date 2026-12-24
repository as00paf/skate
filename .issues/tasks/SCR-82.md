id: SCR-82
title: Correct Lua and TypeScript scripts show Kotlin compile errors in the Script Editor
status: doing
priority: P1
assignee: skate-scripting
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: QA-51 A8-4, docs/audit/ux/qa-51/A8.md (agents/qa 1e46c5c4a). ScriptLanguage.of (ScriptSyntax.kt) returns KOTLIN for every file that is not a shader: check and colour each script in its own language, and list its real errors.
- Done when: a correct .lua and .ts script show no errors, a wrong one shows its own message at its line, and colours fit the language
