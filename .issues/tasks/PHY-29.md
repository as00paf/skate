id: PHY-29
title: Destruction system design
status: done
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: (human, Discord 2026-11-17): plan a destruction system (fractured meshes, pre-fractured vs runtime, debris pooling and lifetime, damage thresholds, effects and audio hooks, network and save-state concerns with REN-37's remembered props). Design note `docs/design/PHY-29.md` with sliced tasks; ask for approval before code.
- Done when: The note is approved and its slices are in the backlog.
- Decisions (human, 2026-11-18): runtime fracture is IN SCOPE (changed from the recommendation), alongside pre-fractured pieces; debris is cosmetic, expires and is never saved (`persistent` pieces for gameplay); each client simulates its own debris; budgets 256 pieces High / 96 Low, 10 s, 4 breaks per step; any body's impact can break a prop (`impactThreshold`); structural destruction later; HealthComponent (GPL-24) where present, `integrity` otherwise. The note gets a rev 2 for runtime fracture.
- Runtime-fracture decisions (human, 2026-11-18, rev 2 §16.2): Q9 pieces computed on a worker (1–3 steps late, remove with effects after 100 ms); Q10 CHANGED: runtime fracture keeps an anchored base piece; Q11 CHANGED: pieces may break again (re-fracture allowed, needs depth and budget limits); Q12 unsuitable meshes fall back to remove with effects, logged once per model.
- 29b done 2026-12-07 (dafaa24ba): FractureData, FractureFormat, PrefracturedImport (PHY half).
- 29d done 2026-12-07 (adebd2f20): DestructionService.explode.
- 29l done 2026-12-07 (04e82b633): RuntimeFracture; lead decision: accept the measured cost on the worker for now, speed pass filed as a P3 task.
- 29g done 2026-12-08 (735ca8c21): HealthComponent bridge.
- Remaining slices filed 2026-12-08: 29c PHY-51, 29e AUD-21/REN-73, 29f PHY-52, 29h PHY-53, 29i PHY-55, 29j NET-15, 29k TLG-46, 29m AST-63, 29n REN-72, 29o PHY-54. PHY-50 (speed pass) done: median 2.7-3.4 ms.
- All slices done 2026-12-08 (29a-29o, plus PHY-50, PHY-56).
