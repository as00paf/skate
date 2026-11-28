id: EDT-59
title: REWRITE New Project wizard and templates — design approved by the human 2026-11-10 (`docs/design/EDT-59.md` rev 2); implementation after AST-27
status: doing
priority: P1
assignee: skate-tooling
deps: EDT-56, AST-14, AST-27
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: Design note first. Templates (Empty, Skate game, Feature Showcase, Tetris, Marble Run, later demos), which separates the skate game from the showcase. Settings: target FPS/uncapped, physics backend (Bullet, Simple, Jolt once PHY-17 lands), graphics backend (exists), include AI agent/skill files, splash screen image. Templates come from skate-tooling.
- Done when: The human approves the design; each template creates a project that opens and runs; tests for the template registry and settings.
