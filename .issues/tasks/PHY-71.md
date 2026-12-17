id: PHY-71
title: VehicleComponent.maxPitchRollAngle has no effect on Bullet (BUG-040)
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-16
updated: 2026-12-16
---
- Do: (QA-53 G9, docs/audit/CLI-5-kit-eval.md (agents/qa 972aba721 until merged; bugs in docs/bugs.md)) the limit is ignored by the Bullet vehicle; also review the player-character recipe gap G10.
- Done when: a test shows the pitch/roll limit applied on Bullet.
