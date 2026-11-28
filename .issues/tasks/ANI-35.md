id: ANI-35
title: Runtime state saved to scenes: Animator, SkeletonComponent, RagdollComponent
status: doing
priority: P1
assignee: skate-animation
deps: ECS-29
note: 
created: 2026-11-28
updated: 2026-11-28
---
- Do: (QA-20 gap, docs/design/QA-20.md) `Animator` currentTime/previousTime/blendTime/blendDuration/isPlaying, `SkeletonComponent.pose` and `RagdollComponent.state` are runtime state serialized to scene files: mark `@Transient` or show read-only (rule 8: no migration).
- Done when: Scenes no longer store that runtime state or the inspector shows it read-only; tests.
