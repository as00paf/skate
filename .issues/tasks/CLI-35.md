id: CLI-35
title: Test-scene flag in project.addScene / scene.saveAs, export honours it
status: doing
priority: P2
assignee: skate-cli
deps: EDT-218
note: 
created: 2026-12-17
updated: 2026-12-19
---
- Do: rule 15 parity for EDT-195i through the same project code; export excludes flagged scenes by default (AST review if the pack does it).
- Done when: op tests cover the flag and an export without --excludedScenes skips test scenes.
