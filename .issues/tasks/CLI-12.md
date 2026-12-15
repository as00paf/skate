id: CLI-12
title: Kit eval gaps: scene.run physics, headless prefab.spawn, createPrimitive collider/body, Destructible by op, supportedLanguages op
status: doing
priority: P1
assignee: skate-cli
deps: SCR-25
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (SMP-6/SMP-7 NEEDS CLI) scene.run steps physics and systems, not only the root's components (SCR-25 made it run scripts: review that QueryOps change and update the skate run help in CliArguments.kt to say it fails when a script throws); prefab.spawn works headless; entity.createPrimitive adds the collider and body it promises; DestructibleComponent can be added by operation; an operation sets supportedLanguages. Then ask SMP to drop the kit prose workarounds.
- Done when: each gap has a test through CLI and MCP; the kit's worked examples no longer need workarounds.
