id: ECS-65
title: Systems with top-level-only queries handle nested objects (triage and split)
status: doing
priority: P2
assignee: skate-ecs
deps: 
note: 
created: 2026-12-18
updated: 2026-12-18
---
- Do: (SMP-31) AnimationSystem, InputSampleSystem, CharacterMotion, Locomotion, Traversal, Swim, Ragdoll, vehicles, Skate systems, Mount/MountFollow, IkSetup, FootIk, CharacterAnimation, TrailStamp, Respawn, AudioSystem's top-level scans and findMountObject skip nested objects (topLevelOnly). Write a short design note: why each is top-level-only, the shared query change, and one task per owner (ANI, GPL, AUD, PHY, ECS); then SMP drops ROOT_ONLY_COMPONENTS in the Feature Showcase (~30 top-level rows).
- Done when: docs/design/ECS-65.md lists every system with its owner and the change; follow-up tasks filed by the lead.
