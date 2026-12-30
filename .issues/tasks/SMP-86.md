id: SMP-86
title: The surfaces shot of the Showcase differs from its baseline
status: doing
priority: P2
assignee: skate-samples
deps: 
note: 
created: 2026-12-29
updated: 2026-12-30
---
- Do: (found in CLI-90) CaptureThenHeadlessGpuTest is red on Scenarios/shots/surfaces: 390 pixels, 0.301 % against a limit of 0.200 %, also without CLI-90. The skater's pose and a distant object differ. Find the change that moved them, and take the baseline again only when it is intended.
- Done when: CaptureThenHeadlessGpuTest passes and the commit message names the cause.
