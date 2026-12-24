id: CLI-66
title: Skills 97k: CLI and MCP tests, empty skill progress in headless runs
status: doing
priority: P2
assignee: skate-cli
deps: EDT-287, CLI-64
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: docs/design/GPL-97.md (approved by the lead 2026-12-23 with all seven recommendations) slice 97k.
- Done when: a tree is defined, unlocked and listed through the CLI and MCP; the parity guard passes.
- From SCR-73: refusal reasons are lowercase in scripts (locked_by_skill), like quest states; use the same spelling.
- Lead 2026-12-23 (GameEngine.md rule 5): no test per operation in the CLI and MCP; one CLI test that defines, unlocks and lists a tree is enough, plus the empty progress of headless runs.
