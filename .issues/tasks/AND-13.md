id: AND-13
title: Fix the REN-86 and VK-19 review findings on agents/android
status: doing
priority: P0
assignee: skate-android
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: fix findings 1–5 of docs/design/REN-86.md (on agents/render: git show agents/render:docs/design/REN-86.md): GlesBackendGpuTest's context-loss test samples undefined glyph texels (upload zeros first), UniformCache.changed records values for location -1 so relocate replays them (+ relocate unit test), check GL_GPU_DISJOINT_EXT in the GLES timer, drop task-ID references and the GlShaderParams-only wording. Then fix AND-a..AND-h of docs/design/VK-19.md (git show agents/vulkan:docs/design/VK-19.md) in GlesShowcaseParityGpuTest: terrain-state check, exact GL ES tolerances, GL error check, skip without an ES 3.2 context. Do not touch FeatureShowcaseVulkanParityGpuTest.kt (agents/vulkan changes it).
- Done when: build.sh gpu --tests 'com.pafoid.skate.engine.render.*' is green on agents/android, the relocate unit test passes, every listed finding is fixed or answered in the result.
