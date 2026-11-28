id: AST-51
title: Register PostProcessComponent for scene serialization
status: doing
priority: P1
assignee: skate-assets
deps: REN-45
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (NEEDS from REN-45) register PostProcessComponent (engine/render/post/) as a Component subclass in engine/assets/serialization/Serializer.kt so scenes with a post-processing override save and load.
- Done when: a scene with a PostProcessComponent and per-field overrides round-trips through save and load; ComponentRegistrationGuardTest passes; tests.
