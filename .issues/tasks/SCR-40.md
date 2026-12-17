id: SCR-40
title: Script API: master volume, language, quit, persistent script state (saves.load restores)
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (QA-53 G6, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) both menu runs decompiled engine jars to reach these; expose them to scripts (AUD: volume, GUI: language switch + settings kept between runs; file NEEDS for their parts).
- Done when: a script sets volume, switches language, quits and restores saved state, with tests; script-api.md regenerated.
