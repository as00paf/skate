id: AST-76
title: Export cooks ETC2 textures alongside ASTC (GL ES 3.0 devices)
status: doing
priority: P2
assignee: skate-assets
deps: AST-73
note: 
created: 2026-12-09
updated: 2026-12-10
---
- Do: (human 2026-12-09, GL ES 3.0 fallback) Android export also cooks each texture to ETC2 (RGB8/RGBA8 EAC) in KTX2 with mips, next to the ASTC 4x4 file; the runtime picks ASTC when supported, else ETC2; desktop decode fallback for both.
- Done when: round-trip and decode tests for ETC2; an exported pack carries both and loads on desktop; asset tests green.
