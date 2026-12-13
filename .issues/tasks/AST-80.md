id: AST-80
title: Load cooked ASTC/ETC2 textures directly when the RHI supports block formats
status: doing
priority: P2
assignee: skate-assets
deps: AND-12
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (AND-12 result) in TextureLoader and AssetsManager.resolveTexture, when RhiContext.require().caps.blockFormats is not empty, load TextureCooker.cookedPathFor(path, ASTC_4X4 if in caps.blockFormats else ETC2), decode with Ktx2.decode, create TextureDesc(mipLevels = image.levels.size, blocks = ASTC_4X4 | ETC2_RGBA8 | ETC2_RGB8 from vkFormat, SRGBA8/RGBA8 from image.srgb) and uploadBlocks each level instead of decoding to RGBA8. Desktop keeps the decode fallback.
- Done when: with block-format caps the loader uploads cooked levels (unit test with a fake RHI), without them the RGBA8 path is unchanged; AND-12's device test still green.
