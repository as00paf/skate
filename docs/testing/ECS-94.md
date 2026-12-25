# ECS-94: a prefab instance keeps the children and components you add or remove

Create a new project from the **Feature Showcase** template and open its scene.

1. Select `[Prefabs] Instance` (the orange crate) and press Ctrl+C, then Ctrl+V. Move the copy next to the first: call
   them A (the first) and B (the copy).
2. On A, use **Add Component** to add a **Point Light**. Create an empty object and drag it onto A in the
   **Hierarchy**.
3. Select A. The overrides of its **PrefabInstance** section list the light and the object, each marked *Added*.
4. Select B, change its scale, and click **Apply** next to `Transform › scale`. A takes the new scale and still has its light and its child.
5. Press **Ctrl+Z**: the scale of A goes back, and A still has its light and its child.
6. In the **Project** window, double-click `Assets/Prefabs/ShowcaseCrate.prefab`. Change the scale of the crate, press
   **Ctrl+S** and go back to the scene: A still has its light and its child.
7. Save the scene (Ctrl+S), close the project and open it again: A still has both.
8. Select A and click **Revert** next to the light: it is gone. Press **Ctrl+Z**: it is back.
9. On B, remove a component, then press **Ctrl+Z**: it is back, and the other components are still there.
