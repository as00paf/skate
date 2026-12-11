# ANI-58: clothing joint remap in an exported game, without Assimp

Skinned clothing (the jacket) has its joints remapped onto the wearer's skeleton by bone name (ANI-19). In an exported
game the jacket and the body now come from the pack's cooked `.skmodel` files (AST-72), so the remap runs with no
Assimp. `JointRemap` can also work on a cooked model's data directly (`JointRemap.remap(ModelData, skeleton)`).

Nothing changes on screen: the jacket must look the same in the exported game as in the editor.

## Steps

1. Open the **FeatureShowcase** sample, go to the **Items** area and press **Play**.
   - Expected: **[Items] Mannequin** wears the orange jacket, which bends with its idle animation (as in GPL-28).
2. Stop, export the FeatureShowcase for Windows (**File › Export**) and run the exported game. Go to the Items area.
   - Expected: the Mannequin wears the same orange jacket, bending with the body exactly as in the editor. The game's
     log has no "Cannot wear" line.

## Headless checks

- `JointRemapExportTest`: a project with James and the jacket is packed as an exported game; the game loads both from
  their cooked entries with a strict (failing) Assimp mock, remaps the jacket onto James, and gets the same joints as
  the editor's Assimp load; remapping the cooked model data alone gives the same joints.
