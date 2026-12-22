id: ANI-81
title: Size the replay pose track from the scene's characters
status: todo
priority: P2
assignee: 
deps: GPL-113
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from CLI-58: PoseTrack's ring is sized for 4 characters, so a scene with more (the Feature Showcase) drops its oldest frames and an export was 0.7 s of 4 s. Size it from the characters in the scene, within a stated memory limit, growing when one spawns; then remove the CLI's play-again workaround (ReplayBufferSize) if it is no longer needed. GPL-113 changes PoseTrack.kt too: start after it.
- Done when: a scene with 12 characters keeps the full requested time, no per-frame allocation, tests green.
