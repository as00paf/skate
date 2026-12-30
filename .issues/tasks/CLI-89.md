id: CLI-89
title: skate online clear-board: delete the times of one leaderboard
status: doing
priority: P2
assignee: skate-cli
deps: NET-43
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (human, 2026-12-29) an operation online.clearBoard beside online.syncBoards, with the alias skate online clear-board <project> <board>, that calls the admin route of NET-43. It takes the token only from SKATE_ONLINE_ADMIN_TOKEN, needs an explicit confirmation argument, and says how many scores went. The kit skill skate-online says that the human runs it, never an agent.
- Done when: a test against a fake service shows the request, the refusal without the confirmation and the refusal without the token; docs/cli.md names it.
