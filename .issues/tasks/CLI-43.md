id: CLI-43
title: Kit skill skate-game-ui: no built-in pause menu; template .gitignore ignores .skate/play
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-3) the AI kit skill skate-game-ui still says every game has a built-in pause menu (false since GUI-44): say the game adds its own (Create > UI > Pause Menu / create_ui --kind PAUSE_MENU); new-project .gitignore ignores .skate/ build output written by project.play (.skate/play/build).
- Done when: AiKitSyncTest green with the new text; a new project's git status is clean after project.play.
