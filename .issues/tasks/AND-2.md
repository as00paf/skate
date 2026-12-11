id: AND-2
title: GL ES 3.2 RHI backend
status: doing
priority: P2
assignee: skate-android
deps: ECS-50, REN-82
note: 
created: 2026-12-08
updated: 2026-12-10
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) GL ES 3.2 RHI over GlesApi; GLSL 330 to #version 320 es translation; the §2 fallbacks; context-loss rebuild of every GPU resource. Tested in testGpu on desktop through LWJGL opengles (REN reviews).
- Done when: GPU tests pass on the GLES backend on desktop, with a context-loss test; desktop GL unchanged.
