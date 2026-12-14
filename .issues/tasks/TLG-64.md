id: TLG-64
title: Brief instructions (controls, goal) in every template's game UI
status: doing
priority: P2
assignee: skate-samples
deps: GUI-35, TLG-75
note: 
created: 2026-12-10
updated: 2026-12-13
---
- Do: (human, Discord 2026-12-10) every game template shows brief instructions in its game UI: the controls and the goal. Build the control lines from the project's action bindings for the active scheme (keyboard or gamepad) so they stay correct when bindings change; strings EN+FR; can be hidden (e.g. a key or fade after some seconds).
- Done when: every template (Skate, Feature Showcase, Marble Run, Tetris, Big Island, Parkour, Racing) shows instructions on Play; test asserts each template's scene has the instructions UI with non-empty text matching its bindings.
- Owner: skate-samples (TLG split, 2026-12-13).
