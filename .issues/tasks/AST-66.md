id: AST-66
title: Split james.glb into named body parts (GPL-28)
status: doing
priority: P3
assignee: skate-assets
deps: 
note: 
created: 2026-12-08
updated: 2026-12-08
---
- Do: (NEEDS from GPL-28) split the default skater james.glb into named body-part meshes (at least torso and arms, ideally legs, hands, feet, head) so clothing can hide what it covers; today its three mesh parts are each the full body. Keep the skeleton and skinning unchanged.
- Done when: the model imports with named parts and a test hides the torso; asset tests green.
