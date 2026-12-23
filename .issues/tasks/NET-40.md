id: NET-40
title: Host view of OWNER objects flickers; loadScene of the current scene deletes objects; pause stops the match clock
status: doing
priority: P2
assignee: skate-online
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6. (1) On the host, another player's OWNER object shows its new position one frame in three, then snaps back; (2) net.loadScene of the scene that is already loaded deletes the networked objects on clients; (3) pausing the host freezes the match clock for everyone.
- Done when: each of the three has a test that failed before.
- From NET-39 (agents/online 4ed06fe69; reading only, not tested): reloading the current scene removes the host's objects, clients destroy their copies, then the game switches to the same scene without rebuilding it; a paused host runs no fixed steps, so the whole session stops; the flicker of one frame in three matches the default upload every third step; a scene restart while hosting likely loses replication, as it bypasses the session.
