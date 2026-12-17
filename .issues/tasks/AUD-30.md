id: AUD-30
title: Master volume kept between runs (game.settings.json), like the language
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (SCR-40 NEEDS AUD) store the master volume in GameSettings / game.settings.json and apply it at startup, so ctx.game.masterVolume and the pause menu slider are remembered between runs like the language already is.
- Done when: a test sets the volume, restarts the game settings load, and the AudioSystem master volume is restored; the pause menu slider shows it.
