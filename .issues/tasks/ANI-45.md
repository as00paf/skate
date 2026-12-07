id: ANI-45
title: Parkour i1: runtime root motion
status: doing
priority: P2
assignee: skate-animation
deps: 
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (ANI-33 §7 i1) pure RootMotion.extract(clip, rootBone, axes); Animator.rootMotion (off by default, saved) and consumeRootMotion(); root bone = humanoid hips slot unless a name is given.
- Done when: unit tests: pose plays in place and movement goes to gameplay; with root motion off nothing changes; root-bone override works; animation tests pass.
