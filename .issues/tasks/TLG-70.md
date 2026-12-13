id: TLG-70
title: TLG-62 s1: operation framework, headless EditorSession, generated MCP tools and CLI op/ops/batch, CliMcpParityGuardTest
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-10
updated: 2026-12-13
---
- Do: (TLG-62 slice, docs/design/TLG-62.md, approved 2026-12-10 by the lead: Q1a TLG owns the framework, area op files belong to the command owner (EDT); Q2a generic skate op/ops/batch, old commands as aliases; Q3a save on success, --dry-run; Q4a stateful MCP session with undo/redo; Q5a VCS exempt) §4-§5 slice 1.
- Done when: query operations work from both tools; MCP tools/list and CLI ops generated from EditorOperations.all; guard green with exempt/pending lists, each pending entry naming its slice task; tools:cli and tools:mcp tests.
- Note (AST-78): build the headless session's AssetsManager with referenceOnly = true and report missingReferences in results (TLG-62 design §4.2).
