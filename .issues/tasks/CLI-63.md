id: CLI-63
title: SampleExportTest exports all samples in parallel in a 1 GB heap
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: From the 66e integration: check the memory use of SampleExportTest.CliExportedSamples_LoadFromAnotherFolder and bound it (fewer exports at once, or release each before the next).
- Done when: the peak heap before and after is in the DONE line, clearly below 1 GB.
