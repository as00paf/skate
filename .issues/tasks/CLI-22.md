id: CLI-22
title: project.play --track: report tracked entities' end positions from the game process
status: doing
priority: P3
assignee: skate-editor
deps: EDT-204
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (EDT-204 NEEDS CLI) project.play gains a track option like scene.run: the game child process reports the tracked entities' end world positions in the result, so a recorded take (EDT-204) can be checked in the real game window.
- Done when: a project.play run with --input and --track returns end positions; EDT-204's 10 s take replays to the same end position within tolerance in the windowed run.
