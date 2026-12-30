id: SMP-65
title: Racing 102i: test list and scenarios
status: doing
priority: P3
assignee: skate-samples
deps: SMP-64, SCR-75
note: 
created: 2026-12-23
updated: 2026-12-30
---
- Do: docs/design/GPL-102.md (approved; human 2026-12-23: arcade with weight, Quaternius Cars with Modular Streets, generated engine loops now, one 900 to 1200 m circuit replaces the small one) slice 102i: docs/testing/GPL-102.md, sounds on every surface.
- Done when: input timelines for straight, corner, drift, jump and gravel are scenario files that pass.
- From round 70b: RacingCarFiguresTest is deleted (QA-87), but docs/design/GPL-102.md, docs/testing/GPL-122.md, GPL-135.md and SMP-63.md still name it: fix them and say what still covers the hand brake, the drifts and the 100-0 distance. The Racing template has no scenario files: a launch-and-brake one would cover the car presets.
