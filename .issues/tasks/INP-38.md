id: INP-38
title: Alt+Enter and F11 toggle fullscreen in exported games, saved in GameSettings
status: doing
priority: P1
assignee: skate-tooling
deps: ECS-63
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (human report 2026-12-18, ECS-63) an exported fullscreen game has no way back to windowed except quitting: Alt+Enter and F11 call WindowController.setFullscreen in the game launcher, the choice is saved in GameSettings and restored at next launch (project default when unset); not in editor Play. If the launcher is outside your paths, keep the binding + test in yours and report NEEDS with the hunk.
- Done when: a test toggles fullscreen with each key and reads the saved setting back; docs/testing names the keys.
- Assigned to skate-tooling (owner of engine/launcher/**) by the lead 2026-12-18.
