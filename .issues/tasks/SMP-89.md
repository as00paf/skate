id: SMP-89
title: FPS arena: drop the kept-scene workarounds
status: doing
priority: P3
assignee: skate-samples
deps: ECS-98, SMP-69
note: 
created: 2026-12-30
updated: 2026-12-31
---
- Do: since ECS-98 ctx.scene.load always enters a scene as saved. In range.kts remove the loop that puts the props back before ctx.scene.load(ARENA), with its comment. In arena.kts the comment above the RANGE check is wrong now and the wave 1 limit is no longer needed: allow T at any time (coming back starts the arena over), and update the header, the in-game help if it names the limit, docs/samples.md and docs/testing/GPL-105.md.
- Done when: the scripts hold no workaround; a scenario goes to the range in mid-fight and back to a fresh arena; the FPS scenarios pass.
- From INP-43: docs/testing/GPL-105.md still says the stick turns the view per frame; since INP-43 it turns per second at any frame rate, correct it.
