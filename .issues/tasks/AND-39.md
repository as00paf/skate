id: AND-39
title: Replay E: Android loopback audio and MediaCodec encoder
status: doing
priority: P3
assignee: skate-android
deps: REN-133, AUD-38, AST-107
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130e: ALC_SOFT_loopback in OpenAlNatives, MediaCodecEncoder (input surface), MediaStore output.
- Done when: an Android export writes a playable MP4 to Movies/<Game>/
