id: PHY-54
title: PHY-29 29o: runtime break path
status: doing
priority: P2
assignee: skate-physics
deps: PHY-51, AST-63, REN-72, EDT-156
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (PHY-29.md 29o) runtime break path in DestructionSystem/DebrisSystem: fractureSource, worker jobs, 100 ms fallback, result cache, seeds from ECS-14, anchored base piece rebuilt on load, re-fracture with depth and budget limits.
- Done when: a runtime-fractured prop breaks in Play on every backend; physics tests green.
