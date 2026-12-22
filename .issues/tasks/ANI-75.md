id: ANI-75
title: Cloth S2: ClothRig (proxy, pins on bones, cloth bones palette)
status: doing
priority: P2
assignee: skate-animation
deps: PHY-84
note: 
created: 2026-12-21
updated: 2026-12-22
---
- Do: docs/design/PHY-83.md (agents/physics cd2ec0830; approved 2026-12-21: own XPBD solver, cloth bones, body-only collision, on for Android with LOD) slice S2: ClothRig: free region, proxy layout, pins on bones, reweighting, synthetic skeleton and palette writer; JointRemap onto it.
- Done when: S2 headless tests on skate_jacket.glb and the James rig green (weights sum 1, max 4 influences, collar unchanged, palette <= 56, bind pose identical).
