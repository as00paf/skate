id: NET-42
title: Hosting a game drops the frame rate from 64 to 7
status: doing
priority: P1
assignee: skate-online
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (docs/audit/ux/qa-51/A10.md A10-1) in the Feature Showcase, Play, Systems > Online, click Host with nobody joining: 64 frames per second before, 5 to 7 until Leave, 74 after (2 of 2, in the editor; not tried in the exported game). Find the cause by measuring (a wait on the main thread, the discovery or relay, replication every frame), and check the exported game too.
- Done when: hosting alone costs under 10 percent of the frame rate, measured before and after in a window, and a test catches the cause.
