id: NET-40
title: Host view of OWNER objects flickers; loadScene of the current scene deletes objects; pause stops the match clock
status: todo
priority: P2
assignee: 
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6. (1) On the host, another player's OWNER object shows its new position one frame in three, then snaps back; (2) net.loadScene of the scene that is already loaded deletes the networked objects on clients; (3) pausing the host freezes the match clock for everyone.
- Done when: each of the three has a test that failed before.
