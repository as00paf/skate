id: GPL-57
title: Picked-up scatter items are TAKEN, and gameplay reparents through detach()
status: doing
priority: P3
assignee: skate-gameplay
deps: REN-68
note: 
created: 2026-12-07
updated: 2026-12-08
---
- Do: (ECS-37 review points 3 and 5; lead decision: an item the player picked up is TAKEN, it does not respawn) the pickup system records picked-up scatter items as TAKEN, and gameplay code that reparents a scatter item calls ScatterItem.detach() first.
- Done when: a test picks up a scatter item, reloads its chunk past the respawn time, and it stays gone; gameplay tests green.
