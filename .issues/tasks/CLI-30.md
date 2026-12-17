id: CLI-30
title: expect.images: camera position/look-at option per shot
status: done
priority: P2
assignee: skate-cli
deps: CLI-19
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: let expect.images name a camera (free position or look-at, as scene.capture already supports) so each Feature Showcase area gets its own image (SMP-12).
- Done when: a scenario image shot with a look-at camera matches its baseline; documented in the skate-testing skill.
- Integrator: run ScenarioImagesGpuTest (look-at acceptance) in the round's GPU tests.
