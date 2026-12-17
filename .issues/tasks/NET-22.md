id: NET-22
title: Online play for game makers: user doc and script API (host, join, lobby, replicated script state), online leaderboard
status: done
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
- Lead 2026-12-17: design approved with human answers Q1 owner authority, Q2 own service on render.com (free tier for a trial), Q3 IP default port + service codes, Q4 human tests on a 2nd machine, Q5 keep Steam boards as a low-priority option (NET-30), Q6 free tier, Q7 manual port forwarding only. Slices: 22e NET-23 (after TLG-140), 22f NET-24 + CLI-33 ops, 22h SCR-46 (leaderboards) and SCR-47 (net), 22a NET-26, 22g NET-25, 22c NET-28, 22d NET-29, 22b NET-27, 22i CLI-34, EDT panel EDT-207, 22j SMP-20.
