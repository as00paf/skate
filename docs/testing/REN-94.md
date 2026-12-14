# REN-94: picking without float color buffers

What changed: the picking target is now RGBA8 on every backend. The picking shaders (`picking.glsl`,
`shader_3d_picking.glsl`, and the PICKING variants of `terrain.glsl` and `water.glsl`) write the entity id's three bytes
in R, G and B through `picking_id.glsl`. A GL ES 3.0 device without `EXT_color_buffer_float` now picks the right entity.
On desktop, picking should behave exactly as before.

Automated: `GlesEs30Test.PickingTarget_WithoutAFloatColorBuffer_IsRgba8_AndReadsBackTheExactEntity` (fake GL ES 3.0
with no float extensions), and `GlesBackendGpuTest.PickingId_RoundTripsExactly_WithAndWithoutFloatColorBuffers` (the
real shader function on a GL ES 3.2 context and a bare 3.0 one, ids up to 2^24 - 2).

## Desktop editor (regression check)

1. Open the Feature Showcase project in the editor (OpenGL backend).
2. Click, in the viewport, each of: a mesh, a skinned character, a sprite, a tree or grass patch, the terrain and the
   water. Each click selects that object in the Hierarchy.
3. Click empty sky. Nothing is selected.
4. Switch the graphics backend to Vulkan in the editor settings, restart, and repeat steps 2 and 3. The results match.

## Android (only with a GL ES 3.0 device that lacks `EXT_color_buffer_float`)

1. Export and run a sample that picks on tap (or any game that calls `Renderer.readPixel`).
2. Tap objects. The right object is reported, not entity 0 or a neighbour.

If a project overrides `terrain.glsl` or `water.glsl`, the editor logs that the override's `@skate-contract` is older
(the contract went from 1 to 2) and uses the engine shader. Merge your edits into the engine file and set
`// @skate-contract 2`.
