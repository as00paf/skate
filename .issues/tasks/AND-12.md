id: AND-12
title: GL ES texture path picks ASTC or ETC2 cooked files
status: doing
priority: P1
assignee: skate-android
deps: AST-76, AND-2
note: 
created: 2026-12-11
updated: 2026-12-11
---
- Do: (NEEDS from AST-76) in the GL ES texture path choose the cooked file with TextureCooker.cookedPathFor(path, supportsAstc) (ASTC via GL_KHR_texture_compression_astc_ldr) and upload each level with glCompressedTexImage2D using Ktx2.glInternalFormat(image.vkFormat).
- Done when: emulator/device test compares uploads against Etc2.decode and Astc.decode; GL ES GPU tests green.
