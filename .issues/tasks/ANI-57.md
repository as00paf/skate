id: ANI-57
title: GPL-74 ANI: enemy clips (aim/fire layer, melee, hit, death)
status: doing
priority: P2
assignee: skate-animation
deps: 
note: waits for the human: Quaternius Universal Animation Library [Standard] zip in ~/quaternius/ (or Mixamo fallback clips in ~/mixamo/combat/)
created: 2026-12-08
updated: 2026-12-14
---
- Do: (GPL-74 slice, docs/design/GPL-74.md §8, approved 2026-12-08 (lead Q1 own grid, Q2 editor bake + .nav, Q3 character controller via AI input; human Q4 tinted humanoid + new clips, Q5 ragdoll then gone after 5 s)) aim-and-fire upper-body layer, melee swing, hit reaction and death clip on the default humanoid, mapped in the character controller (death used only if the ragdoll is off).
- Done when: clip import tests; a controller test for the layer and the additive hit.
- Lead 2026-12-14: pack in ~/quaternius/Universal Animation Library[Standard].zip (CC0 1.0; Unity/UAL1_Standard.fbx, Unreal-Godot/UAL1_Standard.glb, _RM = root motion variants).
