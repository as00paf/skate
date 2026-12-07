# PHY-32: Vehicle wheel handles in the viewport (manual test)

Any project made from the **Feature Showcase** template works. Open `FeatureShowcase` and use the legend to fly to the **Vehicle** area. Stay in edit mode (do not press Play).

## Handles

1. In the Hierarchy, select **`[Vehicle] Car`**. In the viewport, each of its four wheels shows in light blue: a short vertical line down from the wheel's mount (the suspension at rest, 0.25 m), a circle for the wheel (radius 0.2 m), and a small light-blue cube at the mount.
2. Move the pointer over a cube: it turns **yellow**.

## Drag a wheel

1. With the **Move** tool active, drag the front-left wheel's cube sideways and release. The wheel's line and circle follow the pointer, and the car itself does not move (the Move arrows do not take the drag).
2. In the Inspector, under **Vehicle › Wheels › Wheel 1**, **Mount Offset** shows the new values. The other three wheels have not changed.
3. Press **Ctrl+Z** once: the wheel goes back to where it was (Mount Offset −0.4, −0.1, 0.55). **Ctrl+Y** moves it again.
4. Drag the same cube twice, then press Ctrl+Z twice: the first Ctrl+Z puts the wheel back after the second drag, the second puts it back at the start.
5. Click a cube without moving the mouse: nothing changes. Press Ctrl+Y: the first drag of step 4 comes back, so the click recorded nothing (a new undo step would have cleared redo).

## Turned car

1. With the car selected, rotate it 90° around Y with the **Rotate** tool. The wheels and their cubes turn with the car.
2. Switch back to **Move**, drag a cube towards the car's front, and release: in the Inspector the wheel's Mount Offset **Z** grows (the offset is in the car's own axes, not the world's). Ctrl+Z twice undoes the drag, then the rotation.

## Play

1. Drag the two rear wheels' cubes 0.3 m further back, then press **Play**: the car settles on its moved wheels, and its rear wheels now sit behind the body. Stop. No handles show while playing.
2. Press Ctrl+Z twice to put the wheels back.
