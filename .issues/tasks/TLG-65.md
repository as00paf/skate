id: TLG-65
title: Marble Run template: missing text
status: blocked
priority: P1
assignee: skate-tooling
deps: GUI-33
note: waits on GUI-33 (engine never loads project strings)
created: 2026-12-10
updated: 2026-12-11
---
- Do: (human, Discord 2026-12-10) text is missing in the Marble Run template's game. Find which texts do not render (HUD, level names, instructions) and why (template content, strings, font, or the engine UI text path). Fix template causes; report NEEDS GUI with a repro if it is the engine.
- Done when: every text element of Marble Run renders in Play and in the exported game; a test (GPU screenshot or UI snapshot) covers it.
