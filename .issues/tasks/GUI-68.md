id: GUI-68
title: Skill tree: put an unlocked skill into a slot
status: doing
priority: P3
assignee: skate-gameui
deps: GUI-64
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from GUI-64: a player cannot choose which active skill sits in which slot; slots come from the component or from code. Add an Assign action in the skill tree (gamepad and mouse) and save the choice with the skill progress.
- Done when: a gamepad-only test assigns a skill to a slot and it survives save and load.
