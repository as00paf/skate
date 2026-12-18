id: NET-32
title: docs/online-service.md: sync-boards with no boards creates the game (CLI-42)
status: doing
priority: P2
assignee: skate-online
deps: CLI-42
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: in the sync-boards section, drop 'when it declares no board' from the failure list and add: 'A project that declares no boards (join codes only) still runs online.syncBoards / skate online sync-boards: with no boards to send, it only creates the game id on the service (PUT /v1/admin/games/<id>), so no admin curl is needed. The result's synced list is empty.'
- Done when: the doc names the board-less case and no longer lists it as a failure.
