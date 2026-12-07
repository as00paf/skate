id: ANI-48
title: Parkour i8: CC0 parkour clips (Quaternius)
status: doing
priority: P2
assignee: skate-animation
deps: ANI-47
note: 
created: 2026-12-07
updated: 2026-12-07
---
- Do: (ANI-33 §7 i8, human 2026-12-07: find clips online) verify the Quaternius Universal Animation Library clips (CC0, free edition) in the viewer; import root-motion exports; retarget to the humanoid; author warp windows and IK curves; THIRD_PARTY_NOTICES.md entries; procedural placeholders where clips are missing. No Mixamo files in the repo.
- Done when: clips load and play in the showcase; notices list source, licence and author; tests cover clip loading and authored windows.
- Also (GPL-55): add a VAULT state and clip to the walker controller with 'plant' and 'land' warp windows, and leftHand/rightHand IK goals in the humanoid IkSetup preset.
