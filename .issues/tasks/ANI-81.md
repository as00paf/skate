id: ANI-81
title: Size the replay pose track from the scene's characters
status: doing
priority: P2
assignee: skate-animation
deps: GPL-113
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: from CLI-58: PoseTrack's ring is sized for 4 characters, so a scene with more (the Feature Showcase) drops its oldest frames and an export was 0.7 s of 4 s. Size it from the characters in the scene, within a stated memory limit, growing when one spawns; then remove the CLI's play-again workaround (ReplayBufferSize) if it is no longer needed. GPL-113 changes PoseTrack.kt too: start after it.
- Done when: a scene with 12 characters keeps the full requested time, no per-frame allocation, tests green.
- Lead 2026-12-22: ECS-84 (the replay buffer kept less than 3 s in the showcase with a 4 s setting, seen in AND-39) is probably the same cause: confirm and close it with this task.
