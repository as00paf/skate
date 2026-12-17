id: AST-93
title: Windows export warns that Smart App Control blocks the unsigned EXE
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: TLG-138 decision (human, 2026-12-17: no paid signing for now): Windows EXE exports add an export warning 'unsigned: Smart App Control will block this EXE on PCs where it is on; run-game.bat (JAR target) is the workaround', shown in the editor export result and CLI/MCP output. See docs/design/TLG-138.md.
- Done when: an export test asserts the warning on the EXE target and not on JAR/Android.
