id: AND-33
title: REN-118 review notes: contentsLost order in GlesCommandList.beginPass; one program name in GlesShader
status: doing
priority: P3
assignee: skate-android
deps: AND-31
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: docs/design/REN-107.md 107c review notes 1-2: move the contentsLost clear below pass.beginPass in GlesCommandList.beginPass; GlesShader.program reads params.program instead of a second copy.
- Done when: both changed; rhi.gles.* unit tests and GlesBackendGpuTest green.
