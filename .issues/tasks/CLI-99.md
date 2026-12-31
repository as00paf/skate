id: CLI-99
title: A reused headless session misses edits to scenes other than the start scene
status: doing
priority: P2
assignee: skate-cli
deps: ECS-98
note: 
created: 2026-12-30
updated: 2026-12-31
---
- Do: suspected in ECS-98, not proven: a HeadlessPlayEngine reads the scenes other than the start scene once, so edits made to them later in an MCP or batch session are missed by its next runs. Prove it with a test, then have each run use the current scenes.
- Done when: a test edits a second scene between two runs of one session and the second run sees the edit.
