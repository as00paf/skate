id: CLI-64
title: Headless runs start with no local leaderboard, currency, quest or achievement progress
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: Follow-up of CLI-61 (593146295), which empties the save slots before each headless run. The local leaderboard, currency, quests and achievements still carry over between runs of one engine: reset them the same way, only in the runs' temporary folder.
- Done when: a test with two scenarios shows each starts empty; docs/scenarios.md says so.
