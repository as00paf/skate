id: CLI-27
title: Headless ctx.scene.restart() works (BUG-037); test runs use their own save folder
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (QA-53 G4, G16, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) restart() is a no-op headless, so 'R restarts' can't be checked; test/scenario runs share the player's real save folder.
- Done when: a headless test restarts a scene; test runs write saves under their job/temp folder.
