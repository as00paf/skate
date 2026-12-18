id: SCR-47
title: NET-22h part 2: ctx.net facade and replicated component fields
status: doing
priority: P2
assignee: skate-scripting
deps: NET-25, NET-27, NET-28
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: net half of slice 22h of docs/design/NET-22.md §9 (approved 2026-12-17).
- Done when: a script hosts, joins, shares state and reads per-player input in each language over the harness; script-api.md regenerated.
- Also (NET-29): map ctx.net.findGames/joinGame/invite to NetSession.games.find/join/invite, document the net.inviteAccepted {id, joined} event, and at game start call session.games.joinLobby(id) when PlatformLaunch.connectLobby(args) returns an id (invite launches).
