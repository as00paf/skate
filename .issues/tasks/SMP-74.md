id: SMP-74
title: FpsArenaGameTest.StandingBeginner_ClearsTheFirstWave fails now and then in CI
status: doing
priority: P1
assignee: skate-samples
deps: 
note: 
created: 2026-12-24
updated: 2026-12-24
---
- Do: failed on master (079fc5f34, CI run 51605458711: 25.0 health left) and in round 70b (30.0 left, against a 30 % limit; 100f * 0.3f rounds just above 30, so exactly 30 fails too), and passes on a rerun and locally. Find what differs between two runs with the same seed (script load time, real time, unseeded random, physics order) and make the run repeatable; only then judge the limit. A game that plays differently with the same seed is a bug to report, not a margin to widen.
- Done when: the test gives the same health in 20 runs in a row, also with the CPU loaded, and the cause is named.
