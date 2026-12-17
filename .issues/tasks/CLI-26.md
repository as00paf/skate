id: CLI-26
title: Operation to add a scene to the project; validate reports orphan scene files (BUG-036)
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (QA-53 G3, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) no operation adds a scene to the project's scene list (agents hand-edited the project file); skate validate stays silent on scene files not in the list.
- Done when: scene.create (or project.addScene) registers the scene, with CLI/MCP parity; validate warns on orphan scene files; tests.
