id: GUI-69
title: Exported games forget the Windowed choice: they always start in full screen
status: doing
priority: P1
assignee: skate-gameui
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: docs/audit/ux/qa-51/A4-1.md (agents/ux-reviewer ca90da79a) A4-2. Likely: GameMain loads the first scene before installGameUi attaches the saved settings, so PauseMenu.init() applies and saves defaults. Verify, fix; NEEDS TLG if the start order in GameMain must change.
- Done when: Windowed survives a restart of an exported game, and no other saved option is overwritten by its default at start.
