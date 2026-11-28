id: REN-41
title: WaterPass honours `useFbo`
status: todo
priority: P3
assignee: 
deps: REN-35
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from VK-08): `WaterPass` always calls `beginPass(frameBuffer.target)`, so with `useFbo = false` the water would draw into a target that is never presented. Latent: nothing passes `useFbo = false` today.
- Done when: Water draws to the right target in both modes; test.
