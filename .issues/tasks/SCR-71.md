id: SCR-71
title: Scripts set the player name when joining and read the failure cause
status: doing
priority: P2
assignee: skate-scripting
deps: NET-41
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: ctx.net.join, joinAddress, joinGame and joinLobby take options (name) and pass them to the session calls, which accept them since NET-41 (agents/online f12bb0ca8); expose ctx.net.failureCause from NetSession.failureCause; add cause to the ScriptNet and ApiIndex docs; Kotlin, TypeScript and Lua alike.
- Done when: a test per call in each language, the script API docs and the skate-online skill name the option and the cause.
