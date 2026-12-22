id: PHY-88
title: Cloth: body capsules for SkinnedClothDriver
status: doing
priority: P2
assignee: skate-physics
deps: ANI-75
note: 
created: 2026-12-22
updated: 2026-12-22
---
- Do: docs/design/PHY-83.md §6.4 (from ANI-75, agents/animation 4ccecedc7: SkinnedClothDriver has no body capsules yet): capsules from the wearer's RagdollComponent profile, else RagdollProfile.MIXAMO or autoProfile, filtered by ClothProfile.colliderBones, following the animated bones every sub-step. RagdollBuilder's bone and radius resolution is private today: share it, do not copy it.
- Done when: headless tests show the jacket's cloth pushed out of the hips and upper legs, on a wearer with and without a RagdollComponent, with no per-frame allocation.
