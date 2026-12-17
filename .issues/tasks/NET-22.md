id: NET-22
title: Online play for game makers: user doc and script API (host, join, lobby, replicated script state), online leaderboard
status: doing
priority: P1
assignee: skate-online
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-1 G5, ../crashbang docs/design.md e36a862 §4.3) skate-ship documents only net settings; no hosting/joining/lobby/script-state sync docs or API, no online leaderboard. Design note first; relate to NET-20 (join codes).
- Done when: design approved and split into slices.
- Human answers 2026-12-17: Q1 owner-authoritative movement (opt-in per entity, host checks). Q2 leaderboards on our own web service hosted on the human's render.com account (not Steam-first). Q3 two ways to join without Steam: IP with a default port, and our own simple join code (resolved by our service). Q4 the human tests by hand on a second machine; no Launch-client button; headless harness for agents.
