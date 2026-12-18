id: NET-24
title: NET-22f: engine online client: OnlineServiceClient, leaderboards with local fallback, OnlineSettings
status: doing
priority: P1
assignee: skate-online
deps: NET-23
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: slice 22f of docs/design/NET-22.md §9 (approved 2026-12-17). Cold start on the free tier: requests tolerate a ~60 s wake (timeouts, retry, pending queue, local fallback). project.setOnlineSettings and skate online sync-boards are CLI's operation code: NEEDS CLI (CLI task filed).
- Done when: client unit tests over a fake service and the golden JSON fixtures; offline fallback persists.
