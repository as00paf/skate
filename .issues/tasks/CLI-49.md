id: CLI-49
title: editor.play and editor.shot operations; CLI-20 acceptance script
status: doing
priority: P3
assignee: skate-cli
deps: CLI-20
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (CLI-20 split) editor.play enters Play from the session (headless: scene.run on the session's scenes; windowed: the editor's Play) and returns with the edit state restored; editor.shot writes the viewport or game view as PNG through RenderHost (skipped headless); an acceptance script using select, inspector.set, menu, play, shot.
- Done when: op tests for play (state restored) and shot (PNG written in a windowed run); the acceptance script passes.
