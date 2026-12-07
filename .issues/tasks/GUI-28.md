id: GUI-28
title: Pause menu Save/Load uses the engine's shared GameSaves
status: doing
priority: P2
assignee: skate-gameui
deps: GUI-27
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (integrator round 51 finding) GUI-27's pause menu builds its own GameSaves; use engine.gameSaves (opened by ProjectManager since EDT-148, SCR-17) so scripts and the pause menu share one save store.
- Done when: a test saves from a script and loads it from the pause menu; game UI tests green.
