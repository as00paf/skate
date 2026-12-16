id: NET-21
title: LoopbackPredictionSystem runs every fixed step in single-player (1.0 ms/frame on the Pixel 8 Pro)
status: doing
priority: P2
assignee: skate-online
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (REN-110 NEEDS NET) the system costs 1 ms per frame in the single-player Showcase. It should not run (or not be installed) without a networked session.
- Done when: a test shows it does no work in single-player; multiplayer tests green.
