id: TLG-93
title: TLG-85 S8: design note: project Code/ modules and script bindings for engine hooks
status: doing
priority: P1
assignee: skate-scripting
deps: GPL-91
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice S8 of docs/design/TLG-85.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/tooling/docs/design/TLG-85.md) §3 with skate-scripting: Code/ folder compiled by the embedded Kotlin compiler into the project's GameModule (Play class loader, hot reload, export jar/dex, errors, CLI/MCP parity) and script bindings for component/system registration, presets, item sets, options; no JDK or Gradle for users.
- Done when: the note is approved and its slices are filed.
