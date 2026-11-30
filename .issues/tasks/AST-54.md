id: AST-54
title: Support WebP textures (asset store thumbnails fail to decode)
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-11-29
updated: 2026-11-29
---
- Do: (human 2026-11-29): opening the asset store logs 'Failed to load texture ...assetstore-cache/thumbs/<hash>.webp: Could not decode texture'. Add WebP decoding (loader or decode-on-cache) for textures and thumbnails.
- Done when: Asset store thumbnails in WebP show; WebP can be imported as a texture; test with a small .webp fixture.
