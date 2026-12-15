id: CLI-9
title: CLI-5c: pixel framework and scene.capture
status: doing
priority: P1
assignee: skate-cli
deps: INP-31, REN-102
note: 
created: 2026-12-14
updated: 2026-12-15
---
- Do: slice CLI-5c of docs/design/CLI-5.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/cli/docs/design/CLI-5.md).
- Done when: scene.capture writes a PNG through CLI and MCP (image content); tests.
- INP-31 NEEDS CLI: ScenePlayer must call InputSystem.playTimeline(InputTimeline.parse(text)) for --input, report unknown actions and InputTimelineException messages, and run InputSystem.update(dt) before each copy.update(dt).
