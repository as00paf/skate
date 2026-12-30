# Render Graph

The Render Graph shows how the engine draws one image of your scene. It is an advanced window: you do not need it to make a game, but it helps you understand and speed up the picture.

## What it is

The engine does not draw a frame in one go. It runs several **passes**, one after the other, and each pass adds something:

- **Shadows**: computes where the lights cast shadows.
- **Picking**: finds which object is under the mouse when you click.
- **Geometry**: draws the sky, the 3D objects and the sprites.
- **Particles**: draws smoke, sparks and other particle effects.
- **Post-Processing**: applies effects such as bloom or colour grading to the whole image.
- **Debug**: draws the grid, physics shapes, gizmos and editor icons.
- **Runtime UI**: draws the game's menus and HUD on top.

The window draws the passes as boxes linked by the **resources** (images and buffers) they read and write. Each box shows how long the pass takes on the graphics card (GPU) and on the processor (CPU).

## How to use it

1. Open a scene. The graph is empty until the renderer has built its passes.
2. Click a pass to see its details and a graph of its time over the last frames.
3. Untick the checkbox of a pass to switch it off for this editor session and see what it adds. A padlock marks passes that must always run. Exported games always run every pass. **Enable all** switches everything back on. Undo (Ctrl+Z) brings a pass back too.
4. Expand **Post-Processing** to switch single effects on or off. Unlike a whole pass, an effect's box is saved: it changes the project's post-processing (or the scene's, when the scene overrides that effect), it applies in the exported game, and you can undo it. The quality preset can still switch an expensive effect off: its box then stays ticked. See [Post-Processing](post_process.md).
5. Drag with the middle or right mouse button to pan, use the wheel to zoom, and click **Fit** to see the whole graph again. The graph opens fitted, in as many rows as suit the window: read it from left to right, then down. When the boxes are small, they show only the name of the pass. **1:1** shows it at its real size.
6. Click a resource to highlight the passes linked to it.

A pass marked **Skipped** is ticked but does not run, because nothing in the frame needs what it writes. When passes declare their resources wrongly, a red **Problems in the render graph** list above the boxes names each pass to fix.

If clicking objects in the viewport stops working, check that **Picking** is on.

## Related windows

- [Post-Processing](post_process.md): every effect's settings, for the project and the scene.
- [Profiler](profiler.md): the total time of a frame.
- [Editor Settings](editor_settings.md): the graphics quality of the editor.
- [Game Viewport](game_viewport.md): the image the passes produce.
