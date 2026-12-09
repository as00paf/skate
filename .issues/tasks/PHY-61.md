id: PHY-61
title: Wheel visual sync and ScriptVehicle handBrake + per-wheel state
status: done
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (docs/design/TLG-13.md, decisions 2026-12-08: human Q2 mouse look, Q3 arena with enemies, Q4 wheel visuals; lead Q1 split) a system places wheel child objects from VehicleComponent.wheelStates (steer angle, suspension compression, spin) on Bullet/Simple and Jolt; ScriptVehicle exposes handBrake and per-wheel state (SCR reviews the facade).
- Done when: tests show wheel objects steer, compress and spin with the simulation on each backend, and a script reads per-wheel state and sets handBrake; physics and scripting tests green.
