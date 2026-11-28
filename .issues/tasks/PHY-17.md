id: PHY-17
title: REWRITE Jolt physics backend — slices a–e done; slice f (per-project selection) waits for EDT-59
status: doing
priority: P2
assignee: skate-physics
deps: 
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: Implement the approved slices in order: a) preparation (`BodyDescription`, per-spec native loader, `ShapeWireframe` move, test helper), b) Jolt core (bodies, shapes, layers, queries, factory + fallback), c) contacts and triggers, d) joints/ragdoll/vehicle parity, e) debug draw, stats, leak/determinism tests, benchmark, f) per-project selection plumbing with EDT/AST/TLG. Decisions: physical centre of mass, ship both natives now (AST-15 strips the unused one), Bullet stays the default.
- Done when: The physics test suite passes on Jolt as well as Bullet; the showcase runs on Jolt.
