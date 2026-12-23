id: SMP-66
title: Showcase online scene: player-name field and failure cause
status: doing
priority: P3
assignee: skate-samples
deps: SCR-71
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: rule 9 demo for SCR-71 (agents/scripting aaaaceba3): add a player-name field to the Feature Showcase online scene (ShowcaseOnline.kts), pass it as the name option to host, join and joinAddress, and show ctx.net.failureCause on failure.
- Done when: the name reaches the host and a failed join shows its cause; tests green; docs/samples.md updated; EN and FR.
