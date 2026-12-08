id: PHY-56
title: Explode on break: explosion fields on DestructibleComponent (TLG-46)
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from TLG-46, PHY-29) explosion settings on DestructibleComponent (radius, damage, impulse) that call DestructionService.explode when the prop breaks; expose explode to scripts if cheap, otherwise NEEDS SCR.
- Done when: a test breaks an explosive prop and nearby destructibles take damage and bodies get pushed; physics tests green.
