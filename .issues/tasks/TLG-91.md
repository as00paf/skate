id: TLG-91
title: TLG-85 S5: launcher package; game jar stops packing the editor
status: doing
priority: P1
assignee: skate-tooling
deps: QA-52
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: slice S5 of docs/design/TLG-85.md (approved 2026-12-14; on master after round 60b-30, meanwhile ../skate-worktrees/tooling/docs/design/TLG-85.md) (engine.launcher, gameJar inputs, jar-diff before/after).
- Done when: an exported game runs from the new jar (checked in a real window) and holds no editor classes.
