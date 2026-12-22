id: ANI-78
title: Replay B: pose track
status: doing
priority: P2
assignee: skate-animation
deps: ECS-79
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/REN-130.md (agents/render fce74b6a8; approved 2026-12-21: state ring buffer, own minimal LGPL FFmpeg as a separate program using OS encoders, opt-in Build Settings option on in Skate, Videos/<Game>/, no .skreplay in the first cut, 1080p30 HUD hidden with audio) slice REN-130b: Pose track (final local pose after IK) applied in replay mode without the animator.
- Done when: pose track round-trip test green
