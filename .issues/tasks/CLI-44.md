id: CLI-44
title: project.setDisplay operation (fullscreen, vsync) and kit docs for shipping fullscreen
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-5) no operation sets the project's fullscreen or vsync (editor-only via ProjectEvents.SetFullscreenRequested); add project.setDisplay --fullscreen/--vsync through the shared operation code (CLI/MCP parity), and name it in the kit skills skate-project/skate-ship and docs/cli.md.
- Done when: op test toggles fullscreen and vsync and round-trips the .skateproject; skate ops --grep fullscreen finds it; AiKitSyncTest green.
