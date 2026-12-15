id: AND-21
title: Drop EngineGame's explicit input detach (Engine.destroy does it)
status: doing
priority: P3
assignee: skate-android
deps: INP-30
note: 
created: 2026-12-14
updated: 2026-12-14
---
- Do: (INP-30 NEEDS AND) remove (engine.inputProvider.backend as? AndroidInputBackend)?.detach() from EngineGame.Session.close(); Engine.destroy() now detaches the input backend. Merge agents/input first.
- Done when: the call is gone and the android input and release tests pass.
