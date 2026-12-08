id: REN-72
title: PHY-29 29n: upload an in-memory mesh as a MeshPart
status: doing
priority: P2
assignee: skate-render
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (PHY-29.md 29n) upload an in-memory mesh as a MeshPart for a RenderComponent and release it, with pooled buffers (GL; Vulkan parity parked with VK).
- Done when: a test uploads, draws and releases a runtime mesh without leaks; render tests green.
