id: NET-16
title: Late joiners see broken props' remains (PHY-55 showBroken)
status: doing
priority: P3
assignee: skate-online
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NET-15 follow-up) use PHY-55's DestructionService.showBroken for late joiners and pass the server's impulse and seed to breakNow on clients; merge agents/physics.
- Done when: a late-join test shows the remains, not an empty spot; net tests green.
