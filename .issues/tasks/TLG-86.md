id: TLG-86
title: Python audit: keep, port to Kotlin, or delete
status: doing
priority: P2
assignee: skate-tooling
deps: 
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: (phase 61 step 1) list every .py file (18 today: tools/herdr, tools/scripts, src/main, src/test, android/tools, assets, .github/workflows), its purpose, line count, callers and a recommendation (keep, port to Kotlin, delete) with reasons; write docs/design/TLG-86.md; no ports in this task.
- Done when: the note is approved by the lead and its port/delete slices are filed.
