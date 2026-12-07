# ECS-35: undo of prefab Apply reports a read-only prefab

Create a new project from the **Feature Showcase** template.

1. Select `[Prefabs] Instance`. In the inspector's **PrefabInstance** section, click **Apply** on
   `RenderComponent › material`.
2. Outside the editor, make `Assets/Prefabs/ShowcaseCrate.prefab` read-only (Windows Explorer: Properties › Read-only).
3. Press **Ctrl+Z**. An error dialog "Could not apply to the prefab" opens (the same as a failed Apply) and names the file. The editor
   does not crash, the material row is still missing from the overrides list, and the Undo history still lists
   "Apply to Prefab".
4. Clear the read-only flag and press **Ctrl+Z** again. The material row comes back and the prefab file is grey again.
