id: SCR-33
title: TLG-93 S9: .kts scripts compile against the game module
status: doing
priority: P1
assignee: skate-scripting
deps: SCR-31
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: slice S9 of docs/design/TLG-93.md (approved 2026-12-15: Q1 A whole public :engine-runtime API, Q2 A live reload in Play; §13 lead decisions accepted): module jar on the script classpath, module loader as parent, module key in the script cache key.
- Done when: an entity .kts using a module component compiles and recompiles after a module change; tests.
