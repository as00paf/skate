id: ECS-31
title: Cache the parent Transform in TransformSystem.updateTransform
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-05
updated: 2026-12-06
---
- Do: avoid the per-frame parent lookup in TransformSystem.updateTransform by caching the parent Transform (follow-up from ECS-30).
- Done when: a test proves the cache is invalidated when the parent changes or is removed; ECS tests pass; no behaviour change.
