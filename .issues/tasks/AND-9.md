id: AND-9
title: Android AudioDecoder: Ogg Vorbis via MediaCodec; KTX2 ASTC upload emulator test
status: doing
priority: P2
assignee: skate-android
deps: AST-73, AND-1
note: 
created: 2026-12-08
updated: 2026-12-13
---
- Do: (AST-73 Q1, lead decision 2026-12-08) Android AudioDecoder decodes Ogg Vorbis with MediaExtractor + MediaCodec (no JOrbis). Add an emulator test that uploads a cooked .ktx2 (ASTC 4x4) and compares it with Astc.decode.
- Done when: device lane tests: an Ogg clip decodes to the same length and rate as stb_vorbis on desktop; the KTX2 upload matches Astc.decode.
