id: INP-25
title: GPL-74 INP: AI input source
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) InputSource.AI (the sampler skips it), a world-axes move flag read by LocomotionSystem / CharacterInputs, TakeControl's release source.
- Done when: input tests: an AI state is not overwritten; a world-axes move walks the same way whatever the camera.
