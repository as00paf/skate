id: GUI-43
title: Game UI from scripts: show/hide panels and buttons, initial focus, kit focus actions, component field docs
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-2 skate-gamedev report, crashbang 764eafa) (1) scripts can hide only text (ScriptUiText.visible), not a panel or button; (2) a menu opened with keyboard/gamepad has no focused button (needs a direction press before confirm); add an initial-focus field and script call; (3) ui.up/ui.down etc. are not in the kit; (4) UIText/UIButton/UIImage/UICanvas field descriptions are empty in components.md.
- Done when: a script shows/hides a panel with buttons; a menu opens focused and ui.confirm alone activates; kit lists the UI actions and field docs; tests.
