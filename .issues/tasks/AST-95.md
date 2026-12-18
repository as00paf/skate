id: AST-95
title: Export writes .meta files beside non-asset files (docs/*.md, game.settings.json)
status: doing
priority: P2
assignee: skate-assets
deps: 
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (CB-3) project.export leaves .meta beside docs/*.md and game.settings.json in the project (Scenarios/ is fixed by AST-94): scan only asset folders/types.
- Done when: a test exports a project with docs/ and game.settings.json and git status shows no new .meta.
