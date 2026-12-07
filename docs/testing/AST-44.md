# AST-44: mesh downscaling tool

The Blender importer has no decimation option, so the engine now has its own:

- `MeshSimplifier` (`com.pafoid.skate.engine.assets.simplify`): quadric-error edge collapse onto existing
  vertices. Kept vertices keep their exact UVs, normals, colours and skin weights. UV and normal seams, open borders
  and non-manifold edges keep their shape, and no triangle flips. `maxRelativeError` stops before the shape changes.
- `ModelReducer`: `preview(source, ratio)` (numbers only, writes nothing), `reduce(source, target, ratio)`
  (writes `<name>_<percent>pct.glb` beside the source) and `generateLods(source)` (`<name>_lod1..3.glb` at 50%, 25%
  and 12.5%). It works on the Assimp scene, so materials, texture paths, the node hierarchy and skin weights are kept.
  Meshes with blend shapes are copied unchanged. The new file's `.meta` gets the source's import settings and its own
  GUID. It runs on the CPU and takes seconds on a large character, so callers run it off the UI thread.

## Human test

Not testable from the editor yet: the "Reduce mesh..." dialog (ratio slider, preview, Save, Generate LODs) is an
editor task (`NEEDS EDT` in the AST-44 result). Its steps go here when that lands:

1. In the Project window, right-click `Assets/Models/bowl.obj` > Reduce mesh...
2. Move the ratio slider to 50%: the dialog shows the triangle counts before and after, and the error.
3. Click Save: `bowl_50pct.glb` appears next to it. Drag it into the scene beside the original bowl: same shape,
   same material, about half the triangles (Stats overlay).
4. Click Generate LODs: `bowl_lod1.glb`, `bowl_lod2.glb` and `bowl_lod3.glb` appear.

Automated: `MeshSimplifierTest` (ratio, sphere shape and orientation, error bound, UV seams, plane without
error) and `ModelReducerTest` (written `.glb` triangle count and sidecar, LOD levels, skinned `james.glb` keeps
valid weights, target checks).
