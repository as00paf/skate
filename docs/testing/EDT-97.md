# EDT-97: Noise and Ramp terrain brushes

The terrain inspector's tool row has two new sculpt brushes, **Noise** and **Ramp**, after **Flatten**. Like the other brushes, each stroke (mouse down to mouse up) is one undo step and saves the terrain asset.

Setup: open a project, add a GameObject with a **Terrain** component (or select an existing terrain), and select only that object.

## A. The tools in the inspector

1. In the Terrain inspector's tools row there are **Noise** and **Ramp** radio buttons, between **Flatten** and **Paint Biome**. Hover each: a tooltip explains it.
2. Choose **Noise**: the rows are **Radius (m)**, **Strength** and a new **Noise Size (m)** (default 8, range 0.5 to 200), with a tooltip.
3. Choose **Ramp**: the rows are **Radius (m)** and **Strength**, with no Noise Size.
4. The **Strength** tooltip now mentions Noise (metres per second) and Ramp (how fast the ground reaches its target).
5. Switch to French (Editor Settings › General): **Bruit**, **Rampe** and **Taille du bruit (m)**.

## B. Noise

1. Choose **Noise** with Radius 10, Strength 2, Noise Size 8. The brush circle in the viewport is teal.
2. Left-drag over flat ground: bumps grow, some up and some down, strongest at the centre and fading to nothing at the circle's edge.
3. Drag over the same spot again: the same bumps grow deeper (the pattern stays put, it does not blur).
4. Set Noise Size to 1 and drag elsewhere: much finer, gravel-like roughness. At 40: broad, rolling mounds.
5. Drag across a chunk border (a big terrain makes this easy): no crack or seam appears along it.

## C. Ramp

1. Choose **Ramp** with Radius 4 and Strength 5. The brush circle is orange.
2. Press the mouse button on low ground and, still holding, drag to the top of a hill, then hold the cursor there for a second or two. A second orange circle stays where the stroke started.
3. The ground along the drag becomes a straight slope from the height where you pressed to the height under the cursor. It is level across its middle (half the radius each side) and blends into the surrounding ground at the circle's edge.
4. With a low Strength (0.5) the slope forms gradually; with a high one it snaps into place.
5. Press and release without moving: the ground under the brush levels to that height, like Flatten.

## D. Undo, saving and streaming

1. After a Noise stroke press **Ctrl+Z**: the ground returns exactly to how it was. **Ctrl+Y** puts the stroke back. Same for a Ramp stroke. The Edit menu names each step **Sculpt Terrain**.
2. Make a stroke with each brush, save the scene, close and reopen the project: both edits are still there.
3. On a streamed terrain, the edited chunks stay loaded during the stroke and are saved at its end, as with the other brushes (EDT-95).

## Covered by tests

`TerrainNoiseRampBrushTest`:
- the noise is deterministic, stays within [-1, 1], has both signs, is continuous, and gets smoother with a larger size;
- the Noise brush moves the ground up and down by at most strength × time, only inside the radius, with seams closed;
- the Ramp brush settles on the exact straight slope, level across its core, clamped past both ends and untouched to the side; it blends at the strength rate and, with no start, acts like Flatten;
- the segment weights (flat core, falloff, position along the segment);
- undo and redo of a Noise stroke and of a Ramp stroke restore the chunks bit for bit;
- Noise Size is clamped.

`TerrainInspectorRenderTest` draws every tool, including both new ones, headless and checks the Noise Size key. `StringTablesTest` checks EN/FR.
