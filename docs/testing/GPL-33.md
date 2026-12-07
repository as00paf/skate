# GPL-33: camera components in the editor

Every camera component can now be added from **Add Component** and edited without typing comma-separated text:

- **Camera Focus** (new in the menu): a *Sharpness* slider (0 or more) and a list of viewpoints. Each viewpoint has a
  name, a button picker (the scene's runtime UI buttons), position and rotation, up/down arrows, **Set from camera**
  and **-**. **Add Viewpoint** adds one at the camera object's current position and rotation.
- **Free-Fly Camera** (new in the menu): *Speed*, *Fast Multiplier* (1 or more) and *Look Sensitivity*, with tooltips.
- **Camera Cycle**: *Cameras* is a list. Each row has a camera picker (the scene's objects with a Camera component),
  + adds a row, the arrows reorder, - removes. Saved scenes keep working: the list is stored as before.

All labels and tooltips exist in English and French.

## Steps

1. Open the **Feature Showcase** project and select the **Camera** object in the hierarchy.
   - Expected: its inspector shows **Camera Focus** with *Sharpness* and a *Viewpoints (N)* section. Each viewpoint is
     open, with Name, Button, Position and Rotation. **Free-Fly Camera** shows Speed, Fast Multiplier and Look
     Sensitivity. Hover any label: a tooltip appears.
2. In Camera Focus, drag *Sharpness* below 0.
   - Expected: it stops at 0. Same for Free-Fly *Speed*; *Fast Multiplier* stops at 1.
3. Move the Camera object with the gizmo, then click **Add Viewpoint**.
   - Expected: a new viewpoint "View N" at the end of the list, with the camera's new position and rotation. Press
     Ctrl+Z: it goes away. Ctrl+Y brings it back.
4. On that viewpoint, open the **Button** dropdown and pick one of the showcase's UI buttons; click the up arrow; click
   **-** on another viewpoint.
   - Expected: each change shows at once and each one undoes with Ctrl+Z.
5. Select **[Camera] Cycle**.
   - Expected: *Cameras* lists `Camera` and `[Camera] FirstPerson` as two rows, not a text field. Click **+**, pick
     a camera from the row's **Pick camera** dropdown; reorder with the arrows; remove a row with **-**. Ctrl+Z undoes
     each change. Typing a name that is not a camera shows an orange "No camera named ..." line.
6. Press **Play**, then press **C** (camera.cycle).
   - Expected: the view switches through the cameras in the order of the list.
7. Select any object (e.g. a floor) and open **Add Component**, type `camera`.
   - Expected: Camera, Camera Cycle, Camera Focus, First Person Camera, Follow Camera and Free-Fly Camera are listed.
     Add **Camera Focus**: it shows "No viewpoints yet..." and the Add Viewpoint button.
8. Switch the editor language to French and repeat step 1.
   - Expected: every label and tooltip is in French.
