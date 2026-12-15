id: SCR-34
title: SceneScripts services parameter: scene.run input reaches scripts
status: doing
priority: P2
assignee: skate-scripting
deps: CLI-9
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (CLI-9 NEEDS SCR) SceneScripts takes a services parameter so scene.run can give scripts the session input system's reader, and a headless --input timeline reaches scripts.
- Done when: a scene.run test with --input shows a script reading the scripted action.
