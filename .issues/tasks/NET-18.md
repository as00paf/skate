id: NET-18
title: PlatformServices provider through ServiceLoader (no default SteamPlatformServices)
status: doing
priority: P2
assignee: skate-online
deps: 
note: 
created: 2026-12-13
updated: 2026-12-13
---
- Do: (TLG-61 design Q1a, approved by the lead 2026-12-13; docs/design/TLG-61.md §1.2 on agents/tooling, on master after round 60b-14a) platform/NoOpPlatformServices.kt:84 defaults to SteamPlatformServices.tryCreate(). Make PlatformServices a ServiceLoader provider registered by desktop; runtime falls back to NoOp.
- Done when: no runtime-home file references SteamPlatformServices/SteamPeerNetwork; Steam still works on desktop; tests.
