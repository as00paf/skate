id: AND-31
title: REN-107c: GL ES classes use the glcommon helpers
status: doing
priority: P3
assignee: skate-android
deps: REN-117
note: 
created: 2026-12-16
updated: 2026-12-17
---
- Do: slice 107c of docs/design/REN-107.md (approved by the lead 2026-12-16; on agents/render until merged) (REN reviews): GL ES classes switch to the helpers; GlesStateOps and GlesPrograms deleted. AND agrees to the note first.
- Done when: rhi.gles.* unit tests, GlesBackendGpuTest, GlesShowcaseParityGpuTest, Android instrumented tests green.
