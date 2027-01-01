id: SMP-98
title: Music and Effects rows in the Feature Showcase settings
status: blocked
priority: P3
assignee: 
deps: SCR-95
note: polish list (docs/polish.md): waits until the human picks it
created: 2026-12-31
updated: 2027-01-01
---
- Do: ShowcaseSettings.kts has only a master volume: add Music and Effects with ctx.game.musicVolume and effectsVolume, as an example for users.
- Done when: both rows work with keyboard and gamepad, survive a restart, EN and FR.
