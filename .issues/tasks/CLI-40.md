id: CLI-40
title: Scenario.DIR uses AssetRegistry.SCENARIOS_DIR
status: doing
priority: P3
assignee: skate-cli
deps: AST-94
note: 
created: 2026-12-17
updated: 2026-12-18
---
- Do: (AST-94) point Scenario.DIR (editor/operations/Scenario.kt:100) at AssetRegistry.SCENARIOS_DIR so the folder name lives in one place.
- Done when: Scenario.DIR references the constant; scenario op tests pass.
