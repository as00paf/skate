id: SMP-23
title: AI kit skate-game-ui: UI navigation actions, UiElement show/hide/focus, initialFocus (GUI-43)
status: doing
priority: P2
assignee: skate-samples
deps: GUI-43
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (GUI-43 NEEDS SMP) in templates/ai/skills/skate-game-ui/SKILL.md (and docs/ai-kit copy): (1) list ui.up/down/left/right (arrows, d-pad, left stick), ui.confirm (Enter, A), ui.cancel (Esc, B), ui.next/ui.prev (Tab/RB, LB), ui.pause (Esc, Start); (2) in 'Making UI react' and 'Menus' show getComponent(ScriptUiElement::class) ('UiElement' in Lua/TS) with visible = true/false on a panel and focus(), and say to tick UIElementComponent.initialFocus on a menu's first button so ui.confirm alone works; rerun AiKitSyncTest.
- Done when: kit text added; AiKitSyncTest green.
