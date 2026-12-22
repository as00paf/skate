id: NET-39
title: Exported game: networked scene objects do not replicate after net.loadScene
status: doing
priority: P1
assignee: skate-online
deps: 
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: Reported by CB-6 (CrashBang 7ee5f52). In an exported game, objects with NetworkIdentity never replicate after ctx.net.loadScene (setOwner refused: 'Cube_1' is not replicated), though --clients runs do replicate them. Repro: export two scenes with OWNER cubes, host in the first, load the second. Find why the export differs and fix it.
- Done when: a test that failed before loads a second scene the way an exported game does and sees its objects replicate and change owner.
