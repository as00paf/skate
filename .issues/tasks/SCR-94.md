id: SCR-94
title: A scene loaded again is as saved, and scripts can ask where a bone is
status: doing
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-12-31
updated: 2026-12-31
---
- Do: from CB-16: ctx.scene.load of a scene visited before keeps entities a script spawned under its entities, though the docs say 'as saved' (riders doubled in CrashBang!; repro: remove the destroy line in onCreate of Assets/Scripts/Riders.kts, then Scenarios/title-looks.scenario.json). Also a script cannot read the world position of an entity on a bone, or of a bone.
- Done when: a test loads a scene, spawns under an entity, leaves and comes back and finds the saved entities only; the script API gives the world position of an attached entity and of a named bone, with docs.
