id: SMP-30
title: Kit skate-online skill: sync-boards (human runs it) and testing leaderboards without the live service
status: doing
priority: P3
assignee: skate-samples
deps: SCR-55
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CB-4) the skate-online skill must say boards reach the service with skate online sync-boards, run by the human with his own SKATE_ONLINE_ADMIN_TOKEN (never by an agent), and how scenarios test ctx.leaderboards headless (the approach SCR-55 documents); update the Testing section once CLI-46 gives each peer its own ctx.net.
- Done when: AiKitSyncTest green; the skill names sync-boards and the headless leaderboard test approach.
