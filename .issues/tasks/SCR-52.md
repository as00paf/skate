id: SCR-52
title: ProjectModuleHost plays on several engines at once (client engines of scene.run --clients)
status: doing
priority: P2
assignee: skate-scripting
deps: CLI-34
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (CLI-34) startPlay replaces the single playEngine; let the host keep one play per engine so the game module's systems and hooks also run on the client engines of scene.run --clients.
- Done when: a scene.run --clients 2 test shows a game-module hook firing on host and both clients.
