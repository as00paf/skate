id: SMP-71
title: Showcase overview picture differs from its baseline
status: doing
priority: P1
assignee: skate-samples
deps: 
note: 
created: 2026-12-23
updated: 2026-12-23
---
- Do: from TLG-175: CaptureThenHeadlessGpuTest fails on merged code: the showcase overview shot (Scenarios/shots/overview) differs from its baseline by 0.48 % (limit 0.2 %). It last passed on 2026-12-23 at 13:43; SMP-60 moved the area floor labels at 13:55 (main suspect, not confirmed). Compare both pictures, find the cause, and re-take the baseline only if the change is intended.
- Done when: CaptureThenHeadlessGpuTest passes and the commit message names the cause.
