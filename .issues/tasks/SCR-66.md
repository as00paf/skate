id: SCR-66
title: Asset GUID references slice 3: ScriptComponent.path (.kts
status: doing
priority: P2
assignee: skate-scripting
deps: AST-99
note: 
created: 2026-12-21
updated: 2026-12-21
---
- Do: docs/design/AST-99.md (agents/assets 530dddfa8) slice 3: ScriptComponent.path (.kts, .lua, .kt). Merge agents/assets 530dddfa8 first (slice 1: AssetPaths.GUID_REFERENCED, ReferenceResolver); widen GUID_REFERENCED for your file kinds after checking their readers; rule 8, no migration.
- Done when: renaming such a file keeps the scene (or project) working, with a test.
