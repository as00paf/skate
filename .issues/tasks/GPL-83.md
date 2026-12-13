id: GPL-83
title: Speed up ExportedGameModelsTest
status: doing
priority: P2
assignee: skate-gameplay
deps: QA-38
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (QA-38) ExportedGameModelsTest takes 43 s. Avoid a full export per case.
- Done when: under 20 s with the same assertions.
