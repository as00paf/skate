id: REN-56
title: RHI sRGB and compressed texture formats for texture import settings
status: doing
priority: P2
assignee: skate-render
deps: AST-45
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (NEEDS from skate-assets, AST-45) add PixelFormat.SRGBA8 (GL_SRGB8_ALPHA8, VK_FORMAT_R8G8B8A8_SRGB) and a compressed RGBA format to the RHI (GL and Vulkan); then TextureLoader.desc() picks the format from settings.srgb / settings.compression (assets one-liner).
- Done when: a texture with sRGB on renders gamma-correct and one with compression uses the compressed format on both backends; parity/GPU tests; showcase Materials area shows an sRGB texture.
- Round 47c dispatched 2026-11-29.
- 2026-11-29: never started (prompt lost behind a usage panel); paused at usage credits cap. Re-dispatch on restart.
- 2026-11-29: skate-render committed the format plumbing on agents/render (loader, RHI GL mapping, tests). Remaining: Vulkan block compression (BC3 encoder?), GPU/parity tests, showcase sRGB texture. Not integrated yet; decide at the next round.
