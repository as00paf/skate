# ECS-95: a prefab instance keeps the order of its children

Create a new project from the **Empty** template and open its scene.

1. Create a cube, call it `Crate`, and give it three child cubes: `Lid`, `Post` and `Lock`, in that order and at different
   places. Right-click `Crate` in the **Scene Hierarchy** and choose **Create Prefab**.
2. In the **Project** window, drag `Assets/Prefabs/Crate.prefab` onto the floor twice, at two places. Call the first one
   A and the second one B.
3. Expand A and drag `Lock` to the upper edge of the `Lid` row: the order is `Lock`, `Lid`, `Post`. Create an empty
   object `Lamp` and drag it to the edge between `Lid` and `Post` of A.
4. Select A. Its **PrefabInstance** section lists `children`, marked *Reordered*, and `Lamp`, marked *Added*. (`name`
   and `Transform › translation` are there too: you changed them.)
5. In the **Project** window, double-click `Crate.prefab`. Add a cube `Foot` as the last child of the crate, change the
   scale of `Lid`, press **Ctrl+S** and go back to the scene. A is now `Lock`, `Lid`, `Lamp`, `Post`, `Foot`, with the
   new scale; B is `Lid`, `Post`, `Lock`, `Foot`.
6. Press **Ctrl+S**, close the project and open it again: A still has its order.
7. Select A and click **Revert** next to `children`. A is `Lid`, `Lamp`, `Post`, `Lock`, `Foot`. Press **Ctrl+Z**: its own
   order is back.
8. Click **Apply** next to `children`. B is now `Lock`, `Lid`, `Post`, `Foot`, without `Lamp`, and A no longer lists
   `children`. Press **Ctrl+Z**: B has its first order again, and A lists `children`.

A child that the prefab gets later goes after the one it follows in the prefab, so it can be in the middle of an instance
that has its own order.
