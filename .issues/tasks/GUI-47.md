id: GUI-47
title: Pause Menu kind: strings shipped with the UI kit, no stray Frame rate row
status: doing
priority: P2
assignee: skate-gameui
deps: GUI-44
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-3) create_ui --kind PAUSE_MENU rows use pause.* / frameRate.* keys a project lacks (shows !!pause.title!!): create the keys in the project's string tables when the menu is created (EN, FR), or document them; drop the Frame rate row or document it; check a game button in the pause panel gets ui.clicked while paused (SCR-49 lets scripts receive events while paused; confirm with a test). entity.createUi --dry-run printing null: NEEDS CLI if it is in the op.
- Done when: a new project's created Pause Menu shows real text in en and fr; a test clicks a game button in the open pause menu and its script handler runs before Resume.
