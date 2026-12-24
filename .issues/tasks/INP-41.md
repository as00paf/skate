id: INP-41
title: Typing in a game text field does not trigger the game's key actions
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from SMP-66 (read in the code, not reproduced): while a UI text input has focus, typed keys still fire action maps (in the Showcase O starts the race, W A S D move the camera). First reproduce it with a test, then hold back key-bound actions while a text field has focus; gamepad actions, Escape and UI navigation keep working; keys held when the focus leaves do not fire.
- Done when: a test types O and WASD in the Showcase name field and nothing else happens; after the focus leaves, the keys work again.
