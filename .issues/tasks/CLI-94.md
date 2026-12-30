id: CLI-94
title: scene.delete leaves the scene's .meta file behind
status: doing
priority: P3
assignee: skate-cli
deps: 
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: (found in CB-29) skate op scene.create . --name Scratch, then scene.delete . --scene Scratch: Scratch.scene.meta stays. Delete it with the scene, and bring it back on undo.
- Done when: a test deletes a scene and undoes it, and the .meta file goes and comes back with the same guid.
