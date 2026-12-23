id: PHY-91
title: TerrainStrokeRunTest fails now and then
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-22
updated: 2026-12-23
---
- Do: from CLI-65: 1 failure in 60 runs on the old engine code (job 20261222-234203-cli-f3d1): the terrain raycast hits about 1 m above the played height field. Find the cause (collider rebuilt on another thread, or the ray cast against the old field) and fix it; do not retry or widen the tolerance.
- Done when: the cause is named and a test that failed before passes 60 runs in one job.
