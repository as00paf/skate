id: GPL-60
title: PHY-23 19f: gameplay on CharacterBody3D
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-07
updated: 2026-12-08
---
- Do: (PHY-19.md rev 3, NEEDS from PHY-23 19e) wire GroundProbeSystem and PlayerMotionSystem to CharacterBody3D: set linearVelocity/crouching, read groundState/groundNormal/isCrouched, exclude the character in probes via excludeBody; merge agents/physics.
- Done when: the walker and skater move on CharacterBody3D in MainScene on every backend; gameplay tests green.
