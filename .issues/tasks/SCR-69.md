id: SCR-69
title: Player settings from scripts: saved volume, frame rate and display mode
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-7 (CrashBang 754decf). ctx.game.masterVolume set by a script is lost at the next start while the pause menu's slider is kept, and does nothing in headless runs; scripts cannot read or set the frame rate limit and the display mode. Both go through the same saved player settings as the pause menu.
- Done when: a script can read and set volume, frame rate and display, the values survive a restart, headless runs keep the value; tests and docs/scripting-api.md updated.
