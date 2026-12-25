# ECS-93: a prefab instance keeps its own asset after a rename

Before, an asset set on a prefab instance was saved by its file name. If you renamed the file while the scene was closed
and changed the prefab too, the instance lost the asset.

1. Create a project from the **Feature Showcase** template and open its scene.
2. Select `[Prefabs] Instance` (the orange crate). In the material section of its **RenderComponent**, click
   **Save As...** and save the file as `Crate.skmat` in `Assets/Materials`. **Material Asset** shows `Crate.skmat`.
3. Save the scene (Ctrl+S). In the **Project** window, double-click `Assets/Prefabs/ShowcaseCrate.prefab`: it opens in
   its own tab. Close the tab of the Feature Showcase scene.
4. In the **Project** window, rename `Assets/Materials/Crate.skmat` to `Orange.skmat`.
5. In the prefab's tab, change the scale of the crate and press **Ctrl+S**.
6. In the **Project** window, open the Feature Showcase scene again and select `[Prefabs] Instance`: it has the new
   scale, it is still orange, and **Material Asset** shows `Orange.skmat`.
