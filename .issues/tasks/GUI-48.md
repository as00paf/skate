id: GUI-48
title: Pause Menu Display row: Fullscreen on/off
status: doing
priority: P1
assignee: skate-gameui
deps: GUI-47
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-5) a fullscreen game gives the player no way back to windowed: add a Display/Fullscreen entry to the PAUSE_MENU kind (project.setPauseMenuEntryShown --entry gains Display; the op half is NEEDS CLI if it is outside your paths), strings EN/FR. Coordinate with ECS-63's key toggle finding.
- Done when: a test toggles fullscreen from the pause menu entry; the entry can be hidden.
