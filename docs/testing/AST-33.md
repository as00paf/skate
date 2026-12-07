# AST-33: mesh part and material names kept on import

`MeshPart.name` and `Material.name` now hold the mesh and material names from the model file (Assimp), for every
load path: from a file, decoded on a worker then built, from memory (packed exported games) and from an exported
game's extracted model. Parts and materials built in code are unnamed (`""`).

## Human test

Nothing visible yet: no panel shows part or material names, and no feature uses them. The first users are GPL-24's
`hidesParts` and per-material overrides (REN), which bring their own demos. No scene content in this task.

Automated: `AssimpLoaderNamesTest` (file, decode-then-build, from memory) and `ExportedGltfModelTest`
(exported game).
