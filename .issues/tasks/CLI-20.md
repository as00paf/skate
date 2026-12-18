id: CLI-20
title: Editor automation operations (editor.select, inspector.set, menu, play, shot)
status: doing
priority: P3
assignee: skate-cli
deps: EDT-205
note: 
created: 2026-12-16
updated: 2026-12-18
---
- Do: (docs/audit/2026-12-16-testing-load.md §3 CLI-c) ops backed by EditorSession commands so undo/redo/save behave as for a user, headless and windowed.
- Done when: a JSONL script creates a cube from the menu, moves it in the inspector, enters Play and saves a shot; the same script runs headless (minus shots).
