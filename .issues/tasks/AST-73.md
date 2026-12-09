id: AST-73
title: Android 8: texture cooking (ASTC/KTX2), SDF fonts, WebP/PNG, Ogg pure-Java
status: todo
priority: P2
assignee: 
deps: AST-71
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (TLG-12 Android, docs/design/TLG-12.md §6, approved by the human 2026-12-07) texture cooking to ASTC in KTX2 with mips (uncompressed desktop fallback), baked SDF font atlases (GUI reviews), WebP/PNG via ImageDecoder, Ogg via a pure-Java decoder.
- Done when: an exported pack carries cooked textures and fonts that load on desktop through the fallback; tests green.
