# ECS-34: undo survives prefab Revert / Apply

Create a new project from the **Feature Showcase** template.

1. Select `[Prefabs] Instance` (the orange crate). Drag it a little with the move gizmo, then untick **Enabled** on
   one of its components in the inspector.
2. In the **PrefabInstance** section click **Revert all**: the crate goes back to the prefab (grey, named `Crate`, at
   the prefab's place).
3. Press **Ctrl+Z** once: the crate is orange again, at the dragged place, with the component unticked.
4. Press **Ctrl+Z** again: the component is ticked again. Press **Ctrl+Z** once more: the crate moves back to where
   it was before the drag. Before ECS-34 these two steps did nothing.
5. Press **Ctrl+Y**: the drag is redone on the crate.
