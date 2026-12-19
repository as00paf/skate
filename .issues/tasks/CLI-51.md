id: CLI-51
title: editor.play drives the editor's own Play, and a menu operation
status: doing
priority: P3
assignee: skate-cli
deps: CLI-49
note: 
created: 2026-12-18
updated: 2026-12-19
---
- Do: CLI-49 left two gaps: windowed editor.play should use the editor's Play (not the session's play engine), and the menu op named in CLI-20 does not exist. Add both; run the CLI-20 acceptance script windowed with a real editor.shot.
- Done when: windowed op tests for play and menu; the acceptance script passes in a windowed run.
