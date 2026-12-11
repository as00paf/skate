# PHY-63: mesh colliders from cooked models in exported games

Since AST-72, an export cooks each packed model into a `.skmodel` beside it. A Mesh Collider whose Mesh Ref points to
a model now reads that cooked file in the game, so an exported game builds mesh colliders without Assimp, as Android
needs. Assimp is used only in the editor, and for packs exported before AST-72.

It also fixes a mismatch: the editor's collider ignored the model's import settings (Scale, Up Axis in the model's
Properties panel), while the rendered model applied them. The collider now applies them too, so it lines up with what
you see, in the editor and in the game.

## Steps

1. In a project, select a model file (for example a ramp `.glb`), set Scale to 2 in its import settings and save.
2. Add it to a scene and add a Mesh Collider with Mesh Ref set to the same model (drag the file onto the field), and a
   static RigidBody3D. Turn on the physics debug draw. Expected: the collider wireframe matches the rendered model,
   at twice its original size. Before this change, the wireframe stayed at the original size.
3. Drop a dynamic box on it in Play. Expected: the box lands on the visible surface.
4. Export the game and run the exported build. Expected: the box lands on the same surface, and the log has no
   "CollisionMeshUnavailable" warning.

## Covered headlessly

- `CookedCollisionMeshTest`:
  - `ExportedPack_BuildsMeshCollidersWithoutAssimp`: packs a project with a scaled model, deletes the project, and
    builds the collider from the pack through `PackedGuids.collisionMeshSource`, with Assimp mocked to fail;
  - `Cooked_MatchesTheAssimpTriangles_ImportTransformIncluded`, `Assimp_AppliesTheMetaImportTransformLikeTheRenderPath`;
  - `Cooked_NoCompanionOrAStaleOne_IsNull`, `ReadModel_PrefersTheCookedModel_AndFallsBackToAssimp`,
    `ReadModel_NoCookedFileWhereAssimpIsMissing_FailsWithAReason`;
  - `Triangles_JoinsEveryPart_AndDropsFacesWithoutArea`, `CookedReader_ImportsNoAssimp`.
- `MeshColliderMeshRefTest` (unchanged) still passes.
