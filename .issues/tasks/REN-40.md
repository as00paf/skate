id: REN-40
title: REN-29 design note: buoyancy drag formula (PHY-16)
status: todo
priority: P3
assignee: 
deps: PHY-16
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from PHY-16): update `docs/design/REN-29.md` §8.2 so drag reads −linearDrag · ρ · V_submerged · (v + ω × r − flow), applied per sample, instead of −linearDrag · m · f · (v − flow) (reasons in the `BuoyancySystem` KDoc).
- Done when: The note matches the implementation.
