id: ECS-79
title: Replay A: ReplayRecorder, ring buffer, tracks API, replay mode
status: doing
priority: P2
assignee: skate-ecs
deps: REN-130
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130a: ReplayRecorder, ring buffer, ReplayTrack API, Transform and Lifecycle tracks, replay mode in SystemManager (runsInReplay, save/restore live state), ReplayPlayback (time, speed, scrub), memory stat in EngineStats.
- Done when: ring buffer, interpolation and replay-mode tests green; 60 s of the Skate MainScene under 64 MB
