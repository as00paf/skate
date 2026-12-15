id: AST-87
title: TLG-93 S10: desktop export packs the game module and project scripts
status: doing
priority: P1
assignee: skate-assets
deps: SCR-31
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S10 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted) §7: skate/code/module.jar + module.json in the pack, a module compile error stops the export, project scripts cooked; the engine/launcher loads the module (TLG review for the launcher).
- Done when: an exported game with a module component runs it; an export with a module error fails with path:line; tests.
