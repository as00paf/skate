# AST-66: james.glb split into named body parts

The default skater, `assets/Models/james.glb`, is now 15 mesh parts named after body regions:

- `head`, `torso`, `hips`
- `upper_arm_left`, `forearm_left`, `hand_left`, `upper_arm_right`, `forearm_right`, `hand_right`
- `thigh_left`, `shin_left`, `foot_left`, `thigh_right`, `shin_right`, `foot_right`

Clothing can hide a part by listing it in its item's `hidesParts`. The skeleton, the skin and the texture are
unchanged. Before the split, the converted model drew the same body three times, once with each of three materials.
It now draws it once.

## What to check

1. Open the Feature Showcase, or any scene with the skater, and press Play.
2. The skater looks as before, with the same texture and no holes or seams at the shoulders, elbows, wrists, hips,
   knees or ankles.
3. The skater animates as before: idle, push, a trick and a bail with its ragdoll. No part lags behind or stays
   in place while the rest moves.

No item uses `hidesParts` yet, so hiding a part in play comes with GPL's clothing items. `JamesBodyPartsTest` checks
it headlessly: hiding `torso` hides only the torso.

## Reproducing the model

`tools/scripts/split_james.py` rebuilt the committed file byte for byte from the original in git history. AST-85
deleted the script in commit `fc66a5af8` (it was a one-time split, docs/design/TLG-86.md §3.4). To reproduce, take it
from the commit before:

    git show fc66a5af8^:tools/scripts/split_james.py > split_james.py
    git show 9377ecfb1:assets/Models/james.glb > james_original.glb
    python3 -I split_james.py james_original.glb assets/Models/james.glb
