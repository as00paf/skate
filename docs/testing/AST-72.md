# AST-72: exported games load cooked models and animations

The export now writes a `<file>.skmodel` next to every packed model and animation file (OBJ, FBX, glTF, GLB, DAE).
The exported game reads those instead of running Assimp. Design: `docs/design/AST-72.md`.

## Human test

1. Open a project with a scene that shows a skinned, animated character (the default character with its idle, walk
   and jump clips), a textured glTF or GLB prop, and an OBJ prop.
2. Export it (File > Export) and check that the log reports no `Could not cook` warning.
3. Run the exported game. The character, its textures and its animations look and play as in the editor. The props
   have their textures, and their scale and rotation match the editor (a model's import settings now apply in the
   game too).
4. Optional: open the export's `manifest.json`. Each model and animation entry has a matching `….skmodel` entry.

Automated:

- `CookedModelFormatTest`: round trip, refused files, stale-companion check.
- `CookedModelEquivalenceTest`: Assimp versus cooked for `james.glb`, a tree GLB, `bench.obj` and `jump.fbx`.
- `ExportedCookedModelTest`: a packed project loads through the codec with strict Assimp mocks, and through
  `AssetsManager.resolveModel/resolveAnimation`.
- `CookedRuntimeOffAssimpTest`: the `cooked` package does not import Assimp.
