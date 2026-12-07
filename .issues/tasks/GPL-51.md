id: GPL-51
title: LocomotionComponent: @Range limits and per-component animations map
status: doing
priority: P2
assignee: skate-gameplay
deps: 
note: 
created: 2026-12-06
updated: 2026-12-06
---
- Do: (NEEDS from EDT-121) add @Range limits to LocomotionComponent (speeds, acceleration, rotation speed, jump impulse and times >= 0; moveDeadZone, runInputThreshold, airControl 0..1); default animations and applyPreset copy the map (LinkedHashMap) so components never share one.
- Done when: unit test proves two components never share the animations map and ranges are declared; gameplay and architecture tests green.
