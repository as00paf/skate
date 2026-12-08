id: PHY-23
title: Jolt ragdolls, vehicle drivetrain and character body (PHY-19 slices a–g)
status: doing
priority: P3
assignee: skate-physics
deps: PHY-19
note: 
created: 2026-11-28
updated: 2026-12-08
---
- Do: Per `docs/design/PHY-19.md` rev 3 §8: 19a joint motors (all backends; Bullet on New6Dof always), 19b POWERED ragdoll, then the bind-pose ragdoll frames task, 19c vehicle drivetrain on all backends (no migration of old fields), 19d inspector sections (EDT), 19e `CharacterBody3D` with inner body, 19f gameplay on the character body (GPL), 19g showcase walker with "Take control" only (TLG). Each project uses only its own backend.
- Done when: Each slice's tests pass; cross-backend vehicle tests within the note's tolerances.
- 19a done 2026-12-07 (joint motors on Bullet and Jolt; Simple reports unsupported).
- 19b done 2026-12-07 (POWERED ragdoll on Bullet and Jolt; Simple stays limp).
- Ragdoll frames slice done 2026-12-07 (capsule sizes from bone lengths; frames/pivots were already done by PHY-43). Next: 19c vehicle drivetrain.
- 19c done 2026-12-07 (7105b8628): drivetrain on Jolt, Bullet, Simple. 19d next: differential and anti-roll-bar list editors, curve editors, per-wheel suspension/brake/tyre fields. Showcase toyCar() retuned.
- 19d vehicle sections moved to EDT (new task); 19e dispatched to physics 2026-12-07.
- 19e done 2026-12-07 (CharacterBody3D, Jolt character + inner body, Bullet/Simple capsule). 19f filed as a GPL task.
- 19d done via EDT-152 (2026-12-07).
- 19f done via GPL-60 (2026-12-08); skater stays RigidBody3D per PHY-19 decision 6. 19g is TLG-44.
- 19g done via TLG-44 (2026-12-08). Take control is GPL-62/TLG-45.
