id: INP-30
title: Input backend seam: detach hook on engine shutdown
status: doing
priority: P2
assignee: skate-input
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (AND-19 NEEDS INP) the InputBackend seam has no detach hook, so a released engine leaves the backend attached; add one and call it from the engine's shutdown.
- Done when: a test shows shutdown detaches the input backend once.
