id: SMP-21
title: AI kit skate-physics: wheel surface friction and runner wheels for sleds (PHY-72)
status: doing
priority: P2
assignee: skate-samples
deps: PHY-72
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: (PHY-72 NEEDS SMP) add to the Vehicles section of skate-physics/SKILL.md (templates and docs/ai-kit copies): wheels on terrain take the surface's friction and rolling resistance (splat layer, snow cover, water; SurfaceTypes); Jolt's native car uses the terrain's fixed friction 0.6, Bullet (default) follows the surface; for a sled set "runner": true per wheel (radius 0.1, suspensionMinLength 0.05, suspensionMaxLength 0.2): runners never spin, ignore throttle and brakes, slide with the ground's friction (snow 0.12, ice 0.03), grip sideways with lateralFriction x ground friction; push or steer from a script with forces.
- Done when: kit text added; AiKitSyncTest green.
