id: TLG-74
title: Headless EditorSession gets an InputSystem with the built-in actions
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (EDT-175 result) a headless EditorSession has no InputSystem (only created in Engine.initializeSystems() after a window exists), so input.editBindings / input.editProjectActions fail from the CLI and MCP. Give the headless session an input system with the engine's built-in actions registered (no window, no devices).
- Done when: input.editBindings and input.editProjectActions work from skate op and the MCP tool; tools:cli and tools:mcp tests.
- Owner: skate-cli (TLG split, 2026-12-13).
