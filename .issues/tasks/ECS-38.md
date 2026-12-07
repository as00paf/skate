id: ECS-38
title: PrefabService.diff without side effects so moved scatter crates keep their component state
status: doing
priority: P3
assignee: skate-ecs
deps: REN-68
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (NEEDS from REN-68) a side-effect-free PrefabService.diff so a moved scatter entity can record its component overrides, not just its transform.
- Done when: a test diffs an edited instance without changing it, and a moved scatter crate keeps its changed component after reload.
