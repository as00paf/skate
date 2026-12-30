id: NET-43
title: Online service: clear the scores of a board
status: doing
priority: P2
assignee: skate-online
deps: 
note: 
created: 2026-12-29
updated: 2026-12-29
---
- Do: (human, 2026-12-29, CrashBang! GAME.md question 10) after the bends the five <mountain>.time boards keep their names and their old times are deleted. The service has no route for it. Add an admin route that deletes every score of one declared board of one game (board declaration, installs and bans stay), in both stores, with the same token check and limits as the other admin routes; it answers how many scores went. Document it in docs/online-service.md: it cannot be undone, back up the database first, and clear only when the new game version is out, because an old version still sends its times.
- Done when: service tests show that only the scores of that board go, that a new score is accepted afterwards, and that a missing or wrong token and an unknown board are refused.
