id: GPL-72
title: GPL-29 g6: Skater integration
status: doing
priority: P3
assignee: skate-gameplay
deps: ANI-53, GPL-67, GPL-68, GPL-69, GPL-70, GPL-71
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-29 slice g6, docs/design/GPL-29.md, approved 2026-12-08) The Skater prefab's `waterResponse` defaults to `SWIM` (Bail stays a choice); swim, breath and recall hints on the skater HUD; the skater's `SwimComponent` tuning; `docs/testing/GPL-29.md`.
- Done when: A headless test on the real MainScene or Feature Showcase scene with real physics: the skater rides into deep water, falls off, treads, dives, surfaces, the breath meter drains and refills, recall puts the board in his hand, and he climbs out; gameplay tests green.
