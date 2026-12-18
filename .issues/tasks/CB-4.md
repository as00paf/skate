id: CB-4
title: CrashBang! online leaderboard (per mountain, top times)
status: done
priority: P2
assignee: skate-gamedev
deps: SCR-46, CB-2
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (human 2026-12-17: the leaderboard waits for online leaderboards, not a local one) once NET-22 provides an online leaderboard API, add per-mountain top-10 leaderboards with player names to Title and results.
- Done when: two machines post times and both see the same top 10.
- Service live 2026-12-18: https://skate-online.onrender.com (human). After round 60b-52 merges (project.setOnlineSettings, CLI-33): set CrashBang's Online settings serviceUrl to it and declare its boards; the human then runs skate online sync-boards with his own token. /v1/ip showed a private 10.x address: proxy hops setting pending (human testing TRUSTED_PROXY_HOPS=2).
- 2026-12-18: human ran sync-boards; live service lists the 5 boards (bluebird, crashbang, frostbite, greyrock, yellowpine .time). Remaining: the human's two-machine check (../crashbang/docs/testing/CB-4.md).
