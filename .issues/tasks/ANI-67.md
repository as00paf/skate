id: ANI-67
title: ECS-65b: AnimationSystem, CharacterAnimationSystem, FootIkSystem, IkSetupSystem, SkateLandingLook act on nested objects
status: doing
priority: P2
assignee: skate-animation
deps: ECS-66
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: Design: docs/design/ECS-65.md (on agents/ecs until merged); migrate the systems your domain owns in its System table (ANI rows): OUTERMOST nesting, world pose via the accessors, mount via the indexed findMountObject.
- Done when: each system has a test that it acts on the same object nested one group deep and moved.
