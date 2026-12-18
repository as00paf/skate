id: NET-34
title: NET-22.md Limits: game module runs on every peer of scene.run --clients (CLI-45)
status: doing
priority: P3
assignee: skate-online
deps: CLI-45
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: docs/design/NET-22.md line ~637 'Limits': the game module (Code/) no longer runs on the host only after CLI-45 (agents/cli); only the input timeline and project scripts are host-only.
- Done when: the note matches CLI-45.
- Dispatch after round 60b-52 merges (the Limits bullet came with CLI-34).
