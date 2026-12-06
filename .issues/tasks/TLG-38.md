id: TLG-38
title: Hotfix: false 'builder down' (exit 69) while skate-builder is alive
status: done
priority: P0
assignee: skate-tooling
deps: 
note: 
created: 2026-12-05
updated: 2026-12-05
---
- Do: builder.py: the heartbeat in state.json goes stale (>HEARTBEAT_STALE_S=15) while tick() is slow (tree_state = git status on /mnt/c worktrees, run inside the scheduling loop), so wait_for() exits 69 although the builder pid is alive and the job later runs (observations 0042, 0043). Keep the heartbeat fresh independently of tick (heartbeat thread or git work off the loop), make the client treat 'pid alive + stale heartbeat' as still waiting (only report down when the pid is gone or the heartbeat is very old, e.g. >300 s), and make status/wait report a job as lost when the builder is really dead (0042). Small change, on top of master; no behaviour change otherwise.
- Done when: builder.test.sh covers a slow tick (heartbeat stays fresh / client keeps waiting) and a dead pid (exit 69, job reported lost); tools/herdr tests pass; commit is a single cherry-pickable commit.
