id: TLG-62
title: CLI and MCP parity with the editor: audit and design note
status: doing
priority: P1
assignee: skate-tooling
deps: 
note: 
created: 2026-12-10
updated: 2026-12-10
---
- Do: (human, Discord 2026-12-10) GameEngine.md rule 15. Audit what the editor can do with project data (editor Commands, window actions, import, bake, export, settings) against tools/cli and tools/mcp (today: create, validate, export, run_scene, list/get entities, logs). Write docs/design/<ID>.md: gap table, the shared layer both use (the editor's own commands/services run headless, no second implementation), a guard test idea that fails when an editor command has no CLI/MCP route, and the slices per owning domain.
- Done when: design note with gap table, architecture and slices, BLOCKED awaiting design approval.
