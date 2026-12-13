id: REN-89
title: Review AND-12's RHI additions for compressed block uploads
status: doing
priority: P2
assignee: skate-render
deps: AND-12
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (AND-12 result) review the RHI additions AND-12 made on agents/android (caps.blockFormats, TextureDesc.blocks, uploadBlocks, GL ES glCompressedTexImage2D path, ASTC probe upload) against the RHI design; check the GL desktop and Vulkan backends report caps correctly and refuse uploadBlocks cleanly.
- Done when: findings written to docs/design/AND-12-review.md and fixed or filed; RHI unit tests green.
