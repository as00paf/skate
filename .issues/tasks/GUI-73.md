id: GUI-73
title: The left stick moves the highlight over HUD buttons while no menu is open
status: doing
priority: P3
assignee: skate-gameui
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in GPL-141, Feature Showcase, button Reroll island) while the player flies or walks with the left stick, the focus moves across the buttons on the screen, and A then presses one. Without an open menu (no modal canvas) the left stick must leave the focus alone; the D-pad still reaches the buttons, because the Showcase's area list is used with it. In a menu both work as today.
- Done when: a test shows that the left stick moves no focus without a modal canvas and moves it inside one, and that the D-pad works in both.
