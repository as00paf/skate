id: CLI-37
title: Export op prints warning messages, not ExportNotice(...) objects
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (AST-93 NEEDS CLI) ProjectLifecycleOps.kt:276 prints ExportNotice objects; print each notice's message from the assets strings with its args filled in, in CLI and MCP output.
- Done when: an op test asserts the EXE_UNSIGNED text appears in CLI/MCP export output.
