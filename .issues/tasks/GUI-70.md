id: GUI-70
title: Menus: the selection follows the mouse pointer, and scripts can read hover
status: doing
priority: P2
assignee: skate-gameui
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: from CB-22 (rule 15 gap): a resting pointer lights a second button beside the focused one, and scripts get no pointer position or hover event. Let the focus move to a button when the pointer moves onto it (a resting pointer must not steal it from keyboard or gamepad), as an engine option games can turn off, and give scripts a hover event. The Frame rate and Display rows the engine adds to PAUSE_MENU follow the same rule.
- Done when: with mouse, keyboard and gamepad mixed, one button at most is lit in the pause menu and in a script-driven menu.
