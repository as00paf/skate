id: ANI-88
title: IK targets per character, and importing clips for a custom skeleton
status: doing
priority: P1
assignee: skate-animation
deps: ANI-77
note: 
created: 2026-12-30
updated: 2026-12-30
---
- Do: found by skate-modeler in CB-33 with a 30-bone rig made in Blender. 1) An IK chain finds its target by name in the whole scene: of two riders whose grips are both named GripL, the second reaches for the first one's. Look near the character first (own children, then the parent's subtree), then in the scene. 2) Every animation of a .glb gets the file's name: with clips wave and look, animation.apply --name wave says 'has: tiny_plain, tiny_plain'. Keep the names in the file. 3) animation.apply refuses a clip that moves bones the skeleton lacks without naming them (a .skanim only says 'Apply Animation failed'); repro: running.fbx on the 30-bone rig. Say which bones, and offer to leave their tracks out. 4) The kit skill skate-animation does not say that sideways and forward hip movement is dropped with root motion off. The CLI operation itself is skate-cli's: hand it over with a NEEDS line if the fix is there.
- Done when: two characters with the same target names each use their own; both clips of one .glb can be applied by name; the refusal names the bones, and a clip can be applied without them; the kit says what happens to the hips; tests for 1 to 3.
