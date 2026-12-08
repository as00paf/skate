# AST-63: ModelCpuMeshes (PHY-29 slice 29m)

## Nothing to test by hand yet

`ModelCpuMeshes` is an engine API, and its first user is runtime fracture (PHY-29 slice 29o). Until then, nothing in
the editor or the game calls it, so there is nothing to see.

`ModelCpuMeshesTest` covers the behaviour headlessly:

- **Mesh contents:** reading a model gives positions, unit normals, UVs and a material slot for each triangle.
- **Import scale:** the model's import scale is applied, so the mesh matches the rendered model.
- **Watertight flag:** a closed cube is watertight, even with UV seams. An open box, a lone triangle and an edge
  shared by three triangles are not.
- **Cache:** a model is read once, by GUID through the project registry, and failures are remembered with their
  reason. The least recently used meshes are dropped past the 16 MB budget, and a mesh can be invalidated.
