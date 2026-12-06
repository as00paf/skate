id: AST-58
title: Engine-wide shared Json in engine/assets/serialization
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from skate-input, INP-23; rule 14e) add one top-level shared Json (prettyPrint, encodeDefaults, ignoreUnknownKeys) in engine/assets/serialization so engine code can take it as a default parameter instead of holding companion Json instances. AST-55 only added the editor-only storeJson.
- Done when: the shared value exists with a unit test of its three settings; asset and architecture tests green.
