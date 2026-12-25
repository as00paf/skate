# ECS-96: Reset to Default works on every component

Create a new project from the **Empty** template and open its scene.

1. Create a cube and select it. In **Rigid Body** (add one if the cube has none), set Mass to 7 and Friction to 0.9.
   Right-click the section's header and choose **Reset to Default**. Mass is 1 and Friction 0.5. Press **Ctrl+Z**: 7
   and 0.9 are back. Press **Ctrl+Y**: 1 and 0.5 again.
2. Add an **Audio Source** and a **Point Light**. Change several of their numbers and tick boxes and the light's
   colour, then reset each one: every property has the value of a new component. **Ctrl+Z** brings back all of them in one
   step.
3. Untick the Point Light's own on/off box and reset it. It stays off: the name and the on/off box of a component are
   not reset.
4. Move, turn and scale the cube, then reset its **Transform**. It is at 0, 0, 0 with no rotation and scale 1.
   **Ctrl+Z** puts it back.
5. Reset the cube's **Mesh Renderer**. Its model and material are empty, as in a new component, and the cube is no longer
   drawn. **Ctrl+Z** brings the cube back with its material.
6. Make a prefab of the cube (right-click it in the **Scene Hierarchy** > **Create Prefab**), select the instance, and
   right-click the header of its prefab section: **Reset to Default** is greyed out, because a prefab link has no
   default.
