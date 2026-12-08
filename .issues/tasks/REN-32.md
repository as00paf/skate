id: REN-32
title: Skinned child meshes, per-part visibility, skin texture compositing (GPL-24)
status: doing
priority: P3
assignee: skate-render
deps: GPL-24, AST-33
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: Per (`docs/design/GPL-24.md` §8): (1) skin a child mesh with the nearest ancestor's `SkeletonComponent` in the Geometry, Shadow and Picking passes; (2) per-part visibility and per-material overrides; (3) composite tattoo layers into a per-character texture on request. Vulkan parity with skate-vulkan.
- Done when: A skinned jacket follows the skater, hidden parts don't render, a composited tattoo shows; tests.
