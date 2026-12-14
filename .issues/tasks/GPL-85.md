id: GPL-85
title: AiSystem drives the humanoid controller's combat parameters
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (TLG-60 NEEDS GPL) AiSystem sets aim/aimPitch while a ranged attack aims, fires the fire, melee and hit triggers, and death when there is no ragdoll, so enemies use ANI-57's clips; Showcase enemies then set controllerPath = HUMANOID_CONTROLLER (ask SMP via NEEDS).
- Done when: an AiSystem test checks each parameter and trigger against the attack state.
