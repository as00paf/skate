id: CLI-46
title: scene.run --clients gives each engine its own ctx.net session
status: doing
priority: P2
assignee: skate-cli
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (SMP-20) in NetSceneRun each peer engine's scripts read the global Platform.session, so every peer sees offline and online script logic can't be tested headless; give each engine its own NetSession for ctx.net (host and each client).
- Done when: a scene.run --clients 2 test shows ctx.net.isHost true on the host and false on both clients, and a shared field set by the host reaches the clients' scripts.
