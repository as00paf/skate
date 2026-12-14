id: REN-93
title: GlTexture: a region upload into a texture without level-0 storage is dropped silently
status: doing
priority: P3
assignee: skate-render
deps: 
note: 
created: 2026-12-13
updated: 2026-12-14
---
- Do: verify whether createTexture allocates level 0; if not, allocate it on the first uploadRegion (or fail loudly).
- Done when: a GPU test uploads a region into a fresh texture and reads it back.
