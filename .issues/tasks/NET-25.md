id: NET-25
title: NET-22a: NetSession (host, join, leave, scene loads, players, ready, shared, messages, joinAddress default port, offline mode)
status: doing
priority: P2
assignee: skate-online
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: slice 22a of docs/design/NET-22.md §9 (approved 2026-12-17). Joining: IP with default port UDP 27015 and service codes (22g); manual port forwarding only (human).
- Done when: unit tests over InMemoryNetwork with a fake clock; offline mode reports one local host player.
