id: SMP-1
title: BigIslandScreenshotGpuTest fails on master
status: done
priority: P1
assignee: skate-samples
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (round 60b-16) BigIslandScreenshotGpuTest fails on master (owner was TLG-67, now samples). Find whether the template or the test expectation is wrong after TLG-67/TLG-72 and fix it; add it to docs/bugs.md only if it cannot be fixed now.
- Done when: build.sh gpu --tests '*BigIslandScreenshotGpuTest' green on master.
