# AST-89: glTF colour factors are linear in files, sRGB in Material

Since REN-108, a Material's base and emissive colours are sRGB, and the shaders convert them to linear before
lighting. glTF stores `baseColorFactor` and `emissiveFactor` as linear values. The importer now converts both from linear
to sRGB when it reads a `.gltf`/`.glb`, and `GlbWriter` converts the material colour back to linear when it writes
one. Alpha is not converted. OBJ and FBX colours are still ignored.

The engine-written GLBs were regenerated so they look the same as before REN-108: the foliage trees and bush
(`tools/scripts/foliage_models.py`) and the skater jacket (`skate_jacket.glb`, its factor patched in place because
`skate_jacket.py` no longer runs against the current `james.glb`). The scripts keep their colours in sRGB and write
them linear.

The cooked `.skmodel` format is now version 2. It stores the emissive factor, and its colours are sRGB. A version 1
`.skmodel` fails with `OutdatedSchemaException`, so pack the game again.

Covered headlessly by `GltfBaseColorTest`:
- a GLB written with sRGB 0.2/0.5/0.1/0.8 reads back the same;
- the file holds linear values (sRGB 0.5 is written as 0.214) with alpha unchanged;
- read, write, read of Quaternius `M_Main` keeps its sRGB colour;
- `M_Main`'s linear 0.80/0.40/0.04 reads as sRGB 0.906/0.667/0.228;
- a glTF `emissiveFactor` reads as sRGB;
- the bundled round tree is still green with brown bark.

`CookedModelFormatTest` checks that the emissive factor survives the cooked round trip and that a version 1 file
fails with `OutdatedSchemaException`.

## Steps

1. Open the editor on a project that uses the bundled foliage (for example the Feature Showcase, or a terrain with
   the default tree and bush foliage).
2. Look at the trees and bushes in the viewport. The leaves are a medium green and the bark is brown, as they were
   before REN-108. They are not washed out or pastel.
3. Open the Skate game template and look at the skater's jacket. It is dark blue (or the item's orange override,
   when one is set), not light blue.
4. Drag a Quaternius-based model or `Animations/Combat/QuaterniusCombat.glb` into the scene. The `M_Main` parts are
   a saturated orange, the colour the asset shows in Blender or any glTF viewer, not a dark brown.
5. Export the project and run the exported game. The colours match the editor (the pack's `.skmodel` files are
   version 2).

Not run by the agent: steps 1 to 5 need the running editor and GPU. The headless tests above cover the values the
renderer gets.
