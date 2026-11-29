id: AST-31
title: Native launcher with bundled runtime (jpackage)
status: doing
priority: P2
assignee: skate-assets
deps: AST-29
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: From AST-15 Q5 (human, 2026-11-10): replace `run-game.bat` by a jpackage `.exe` with the project icon and a bundled Java runtime, so players need no Java install.
- Done when: The exported `.exe` shows the icon and starts on a machine without Java; tests for the packaging step.
- Priority raised to P2 (human, 2026-11-18): Steam publishing (NET-07) waits for the native launcher.
