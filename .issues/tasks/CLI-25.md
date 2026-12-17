id: CLI-25
title: A session saves only the scenes it changed (BUG-035)
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (QA-53 G2, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) every save rewrites all open scenes, so two agents editing different scenes overwrite each other. Save only dirty scenes touched by this session.
- Done when: a test with two sessions editing different scenes keeps both edits.
