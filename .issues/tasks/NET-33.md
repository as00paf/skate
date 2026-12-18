id: NET-33
title: JoinCodeService factory over Online for Engine.newNetSession (join codes without Steam)
status: doing
priority: P2
assignee: skate-online
deps: SCR-47
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (SCR-47) a JoinCodeService factory built from the project's Online settings (install token, HTTP client, coroutine scope) that Engine.newNetSession uses, so hosting with visibility='code' works without Steam lobbies (NET-22 join-code path).
- Done when: a test hosts with visibility code over the fake service and a second session joins by code.
