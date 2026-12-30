id: GUI-75
title: Exported games load the scene before the game strings, so keys are reported missing
status: doing
priority: P3
assignee: skate-gameui
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: GameMain.runGame loads the game's string tables after the scene, so an export of the Feature Showcase reports shop.price and showcase.currency.coins as missing (from the code in SMP-84, not reproduced). Reproduce it, then load the strings first. Check the Android player too.
- Done when: an export of the Feature Showcase starts without a missing-key line, and the texts show in both languages.
