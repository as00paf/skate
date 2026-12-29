id: CLI-85
title: An error in a batch does not say which line failed
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-25
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A14.md A14-5) skate batch gives file:line only for bad JSON. Give it for every failing operation, and refuse an unknown operation before any line has run.
- Done when: tests show file:line for a failing and for an unknown operation, and that nothing ran in the second case; same in the MCP batch where it applies.
