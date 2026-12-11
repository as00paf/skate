id: TLG-63
title: Pause menu tailored to each template
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-10
updated: 2026-12-11
---
- Do: (human, Discord 2026-12-10) the same pause menu appears in every template; it should fit each one (no control scheme option in Marble Run, etc.). Each template declares its own pause menu entries and game options (GUI-24 GameOptions / hidden options). If the engine pause menu (engine/ui/PauseMenu.kt) cannot be configured per project, report NEEDS GUI with the API you need.
- Done when: each template's pause menu shows only entries relevant to it (list per template in the result); a test snapshots each template's pause menu.
