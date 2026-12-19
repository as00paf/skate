id: CB-3
title: CrashBang! full game: mountains, doubles, multiplayer modes, customization, tutorial
status: doing
priority: P2
assignee: skate-gamedev
deps: CB-2
note: 
created: 2026-12-14
updated: 2026-12-18
---
- Do: (phase 61, docs/plans/phase-61.md) grow the game per the CB design note: more mountains unlocked in order, doubles mode, multiplayer time trial and last-one-standing infinite race (solo or duos), player and GT customization, tutorial, leaderboard.
- Done when: every mode in the design note is playable and exported; game repo tests pass.
- GUI-44 (human, 2026-12-17): the engine no longer adds a pause menu; CrashBang! adds its own Pause Menu to its scenes (Create > UI > Pause Menu / create_ui --kind PAUSE_MENU) once GUI-44 is on master. No migration.
- Milestone 2 done 2026-12-18 (crashbang f5340e4): own pause menus, kick/tackle/steal, Bunny Hill tutorial, mountains 3-5 in order, Time Trial with ghost; 15/15 scenarios. Next: online modes + leaderboard (SCR-46/47, NET service), customization rest.
