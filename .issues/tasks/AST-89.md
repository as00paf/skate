id: AST-89
title: glTF colour factors: linear in files, sRGB in Material; regenerate engine-written GLBs
status: doing
priority: P1
assignee: skate-assets
deps: 
note: 
created: 2026-12-15
updated: 2026-12-15
---
- Do: (REN-108 NEEDS AST; Material base/emissive colours now mean sRGB) AssimpModelReader converts glTF baseColorFactor/emissiveFactor from linear to sRGB into Material; GlbWriter converts sRGB to linear when writing; regenerate the engine-written GLBs (skate_jacket.glb, Foliage/bush.glb, tree_pine_*, tree_round_*) with it.
- Done when: a round-trip test (read, write, read) keeps the sRGB value; the Quaternius M_Main 0.80/0.40/0.04 reads as sRGB ~0.91/0.67/0.22; the regenerated GLBs are committed.
