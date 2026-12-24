id: PHY-98
title: Skater, board and Marble Run misbehave after the fix for bodies locked to yaw
status: done
priority: P1
assignee: skate-physics
deps: SMP-63
note: 
created: 2026-12-23
updated: 2026-12-24
---
- Do: PR #287 (round 68r) fails in CI: WarehouseWallsTest (skater on foot and on the board pass the hall's north wall by a few cm, z 24.05 to 24.07; the skater tilts or rises 0.148 at the door's threshold) and MarbleRunPlayTest (the bot gets 8 of 9 gems). Suspect: d75fd1519 removed the lock that bodies had once they were in the world; whatever needs it sets it explicitly.
- Done when: both classes pass without loosened limits unless the test's expectation is shown to be wrong.
- 81d7989ac, e5f14b798 on integration/68r (#287), together with GPL-122.
