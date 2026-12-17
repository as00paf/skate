id: NET-28
title: NET-22d: networked per-player input (netActions, ctx.net.input on the host)
status: doing
priority: P2
assignee: skate-online
deps: NET-25, INP-34
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: slice 22d of docs/design/NET-22.md §9 (approved 2026-12-17), matching INP-34's per-player API.
- Done when: host reads each client's sampled actions in tests.
