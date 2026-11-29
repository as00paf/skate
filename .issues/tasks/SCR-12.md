id: SCR-12
title: Scripts drive VehicleComponent (throttle, steering, brake) and run overlap queries
status: done
priority: P2
assignee: skate-scripting
deps: 
note: 
created: 2026-11-28
updated: 2026-11-29
---
- Do: (NEEDS from skate-tooling, round 44, TLG-24) expose VehicleComponent throttle/steering/brake to scripts and an overlap query in ScriptPhysics (PHY-09, PHY-22), so showcase samples can drive the car and run overlap queries.
- Done when: a .kts script drives the showcase vehicle and runs an overlap query; script API tests; the showcase Vehicle area uses it.
- Round 45a (PR group: round-44 follow-ups) dispatched 2026-11-28.
