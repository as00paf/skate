id: CLI-1
title: Headless navigation.bake operation
status: doing
priority: P2
assignee: skate-cli
deps: PHY-65
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (EDT-183 follow-up) navigation.bake as an operation usable from the editor, CLI and MCP: bake on the headless session's physics world (PHY-65) and set the scene's navData without the editor's event handler; remove its pending guard entry.
- Done when: skate op navigation.bake writes Scenes/<scene>.nav and sets navData; editor Bake uses the same operation; tools:cli/tools:mcp tests.
