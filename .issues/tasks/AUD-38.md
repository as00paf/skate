id: AUD-38
title: Replay D: audio track and offline loopback mix
status: doing
priority: P2
assignee: skate-audio
deps: ECS-79
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130d: audio event and music track, desktop SOFT loopback rendering, pass-1 audio to WAV, live device muted during export.
- Done when: exported audio length matches video within one frame; tests green
