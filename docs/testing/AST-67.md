# AST-67: glTF base colour

`AssimpLoader` now applies a glTF or GLB material's `baseColorFactor` as the material colour, which multiplies its
texture as glTF specifies. OBJ and FBX diffuse colours are still ignored, so existing models look the same.

## What to check

1. Add a Foliage patch with a layer set to `engine:Data/Foliage/tree_round.skfoliage` (or
   `tree_pine.skfoliage`), or drop `engine:Models/Foliage/tree_round_lod0.glb` into a scene as a model.
2. The leaves are green and the trunk is brown, not white.
3. The skater (`james.glb`, whose factor is white) and the OBJ props look as before.

Until REN stops tinting `TREE` models with their wind vertex colours (the NEEDS REN from AST-65), the trunk of a tree
in a Foliage patch can still look dark. A tree dropped in as a plain model shows the true colours.

`GltfBaseColorTest` covers this headlessly: a GLB's factor reaches the material, the bundled tree's leaves are green
and its bark brown, and an OBJ's `Kd` is still ignored.
