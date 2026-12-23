id: CLI-65
title: Two-client scenario test fails now and then on CI
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: ScenarioCliTest.Test_TwoClients_PassesTheSample_AndNamesThePeersThatMissALine failed on CI at line 191 (skate test exit code not 0) in run 51232486718 on 7cbe29b31, a commit that changed only tracker files; the same code passed in run 51232298184. Find why the lobby scenario (2 clients, 40 ms latency, 2% loss, 240 frames) can miss its line on a slow machine: wall-clock time against frame count, an unseeded loss, or a peer joining late. Fix the cause in the scenario runner so a user's scenario gives the same result each run; do not only raise the frame count or retry.
- Done when: the cause is named with evidence, a test reproduces it (for example with a slowed or loaded host) and fails before the fix, and the class passes 20 runs in a row.
