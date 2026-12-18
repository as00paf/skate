id: CLI-42
title: online.syncBoards creates the game when the project declares no boards
status: doing
priority: P3
assignee: skate-cli
deps: CLI-33
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (NET-31) a project with a service URL and game id but no boards (join codes only) makes online.syncBoards create the game on the service (PUT /v1/admin/games/<id>) instead of failing, so that case needs no admin curl; docs/online-service.md updated.
- Done when: an op test against a fake service creates a board-less game; doc names the case.
