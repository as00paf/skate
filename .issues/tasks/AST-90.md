id: AST-90
title: MCP project.play writes .meta files beside non-asset root files (verify)
status: doing
priority: P3
assignee: skate-assets
deps: 
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: (QA-53 G15, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) .meta files appeared beside AGENTS.md, GAME.md and the .skateproject; verify and stop meta generation for non-asset files.
- Done when: a test shows no .meta for project root files after project.play.
