id: GUI-50
title: Pause Menu panel fits its rows; game string keys override engine ones without a warning
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-5) (1) the stock PAUSE_MENU panel is a fixed 760 px but runtime rows (Display, Frame rate) push Volume below it: size the panel to its rows (layout) or reserve room; (2) a game's own pause.* / frameRate.* keys in strings.properties warn 'defined in several tables' on every run although the kit says the game's key wins: a game table overriding an engine table is not a duplicate warning.
- Done when: a test with every row shown keeps all rows inside the panel; a test with a game override logs no duplicate warning.
