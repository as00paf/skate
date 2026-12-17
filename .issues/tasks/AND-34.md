id: AND-34
title: Move the engine.render.rhi.gles tests to :engine-runtime (TLG-106 A11 remainder)
status: doing
priority: P2
assignee: skate-android
deps: AND-32
note: 
created: 2026-12-17
updated: 2026-12-17
---
- Do: TLG-123 skipped engine.render.rhi.gles while AND-32 changed them; move them with tools/herdr/skate-move.py as TLG-115 (c2a609063), baseline entries and ratchet lines included.
- Done when: same gles test totals before and after; architecture guards green.
- Also (AST-91 NEEDS AND): drop the PackCaches ProjectSurfaces.sync(AssetPaths()) workaround now that ProjectRuntime.reset() resets ProjectSurfaces.
