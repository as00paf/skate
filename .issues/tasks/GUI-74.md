id: GUI-74
title: The pause menu shows the Save / Load row a game hides, in headless runs and captures
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in CB-29) game.settings.json hides SaveLoad and the exported game hides the row, but skate test, skate run and scene.capture show it. Read the hidden rows there too. Repro in ../crashbang: skate op scene.capture . --scene Test_Menus --frames 100 --input <timeline that taps pad.start at frame 60>.
- Do also: the pause menu's Camera page (distance, height, field of view, invert) now shows in every race with a follow camera, but docs/camera.md describes it only for first-person cameras. Document it, and how a game hides the page or some of its rows; add that when it is missing.
- Done when: a test hides SaveLoad in the settings file and a headless scenario does not show the row; the docs and the kit say when the Camera page shows and how to hide it.
