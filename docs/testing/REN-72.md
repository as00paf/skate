# REN-72 — Runtime meshes uploaded as mesh parts: how to test

This is the render side of runtime fracture (PHY-29 29n). Nothing in the editor uses it yet: the break path that
uploads fracture pieces is PHY-29 29o. Until then, check the automated tests and the frames they write.

`RuntimeMeshPool.shared.upload(positions, normals, uvs, indices, material)` turns a mesh built in memory into a
`MeshPart`. `pool.model(parts)` wraps the parts in a model, which a `RenderComponent` draws like an imported one; its
path is empty, so it is never saved. `pool.release(model)` gives the buffers back when the piece expires. A later
mesh of the same size class reuses them, so a row of breaking crates allocates once.

- `tryUpload` keeps to 8192 triangles per frame (PHY-29 §6.4.3); past that it returns null, and the caller tries
  again next frame.
- Vertex colours are white and tangents are computed from the UVs, as for imported models.
- The renderer resets the frame budget each frame and frees every buffer when it shuts down.

## Automated

1. `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.RuntimeMeshPoolTest"`:
   - an upload draws as one indexed call;
   - release pools the buffers, and the next mesh of the same class reuses them;
   - releasing twice is ignored;
   - `clear()` closes every buffer and vertex input;
   - the frame budget defers uploads, and the pool cap frees buffers instead of pooling them.
2. `.\gradlew.bat :test --tests "com.pafoid.skate.engine.render.MeshTangentsTest"`: tangents follow +u and stay valid
   without UVs.
3. GPU: `.\gradlew.bat :testGpu --tests "com.pafoid.skate.engine.render.RuntimeMeshGpuTest"` writes
   `build/ren72/<view>.png`:
   - `without.png`: the main scene;
   - `piece.png`: a red lit cube built in memory, in front of the skater;
   - `reused.png`: a smaller red cube on the left, drawn from the first cube's released buffers.
