id: CLI-45
title: scene.run --clients runs the game module on every peer (SCR-52 wiring)
status: doing
priority: P2
assignee: skate-cli
deps: SCR-52
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (SCR-52, agents/scripting) in HeadlessPlayEngine.prepare / NetSceneRun call module.startPlay(hostEngine) for the host and module.joinPlay(clientEngine) per client; on close module.stopPlay(engine) per peer; drop 'the game module runs on the host only' from the --clients docs. Merge agents/scripting first.
- Done when: a scene.run --clients 2 test shows a game-module hook firing on host and both clients.
