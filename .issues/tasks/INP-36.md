id: INP-36
title: INP-34 review fixes: AI kit golden copy and isConnected default
status: doing
priority: P1
assignee: skate-input
deps: SCR-48
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (SCR-48) on agents/input: run AiKitSyncTest and commit the regenerated docs/ai-kit files; ScriptLocalPlayers.isConnected defaults to true, InertPlayerInput overrides it to false, with a test.
- Done when: AiKitSyncTest passes on agents/input and the isConnected test passes.
