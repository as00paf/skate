id: CLI-32
title: Kit and CLI bugs from CB-2: ai update skips new script types, batch dry-run writes files, saveAs scenesPath, relative export outputDir, BUG-038 warning still shown
status: doing
priority: P1
assignee: skate-cli
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-2 skate-gamedev report, crashbang 764eafa) (1) skate ai update on a project with the same engine version leaves references/script-api.md without ScriptUiText/ScriptAudioSource/ScriptMaterial although the install (dist head 97aa45568) contains SCR-42: the update must regenerate when the content differs, not only on a version change; (2) skate batch --dry-run still writes files: scene.create leaves Scenes/X.scene, terrain.stroke a .skterrain, material.saveFile a .skmat (BUG-034 regression for file ops); (3) scene.saveAs does not add the scene to scenesPath though the kit says so; (4) project.export with a relative --outputDir doubles the launcher icon path (LAUNCHER_FAILED); (5) project.play still warns 'input timeline names actions this game does not define' for cb.tuck/cb.throw although the game reads them (CLI-28 fix incomplete); (6) input.editProjectActions in a batch printed changed:false (see the gamedev report for the repro).
- Done when: each item has a test or is shown not reproducible with the dist install; skate ai update in ../crashbang brings in the three types.
