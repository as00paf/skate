id: PHY-55
title: PHY-29 29i: destruction in saves
status: doing
priority: P3
assignee: skate-physics
deps: PHY-51
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (PHY-29.md 29i) saves: remains on load; scatter DESTROYED/CHANGED through the ScatterItem hook (REN/AST parts as NEEDS).
- Done when: a save/load test keeps broken props broken; tests green.
- Also (NEEDS from NET-15): a DestructionService way to show a broken prop's remains without debris or effects (late joiners and loads), and breakNow impulse + seed arguments so remote breaks report the server's impulse; then NET uses it for late joiners.
