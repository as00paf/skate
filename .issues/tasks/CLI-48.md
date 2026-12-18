id: CLI-48
title: editor.menu <entry id> runs a menu entry through its command
status: todo
priority: P3
assignee: 
deps: EDT-240
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CLI-20 split) editor.menu reads EDT-240's table and runs the entry's command (undoable), CLI/MCP parity.
- Done when: op test creates an object through editor.menu and undoes it.
