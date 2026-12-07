# ECS-23: prefab Apply / Revert all, prefab edit mode

Uses the Feature Showcase's prefab crate (`[Prefabs] Instance`, an orange crate in the Prefabs area; its prefab is
`Assets/Prefabs/ShowcaseCrate.prefab`, a grey crate). Create a new project from the **Feature Showcase** template.

**Apply / Revert all (inspector)**

1. Select `[Prefabs] Instance` in the hierarchy. In the inspector, the **PrefabInstance** section lists three overrides
   (name, `Transform › translation`, `RenderComponent › material`), each with **Apply** and **Revert**, and
   **Apply all** / **Revert all** above the list.
2. Click **Apply** on `RenderComponent › material`. The crate stays orange; the material row disappears from the list
   (the prefab now holds the orange colour). Open `Assets/Prefabs/ShowcaseCrate.prefab` in a text editor if you want to
   check: its `baseColor` is now orange.
3. Press **Ctrl+Z**. The material row is back in the list and the prefab file is grey again; the crate stays orange.
4. Click **Revert all**. The crate turns grey, is renamed `Crate` and moves to the prefab's place; the list says
   "No overrides". Press **Ctrl+Z**: name, colour and place come back in one step.

**Prefab edit mode**

5. In the **Project** window, open `Assets/Prefabs` and double-click `ShowcaseCrate.prefab`. A new tab
   `ShowcaseCrate (Prefab)` opens with only the grey crate, lit by a neutral sky and sun (no sun in the hierarchy). The
   hierarchy says "Editing prefab ShowcaseCrate.prefab…", and has no scene rename button. Double-clicking the file
   again switches to the same tab.
6. The **Play** button is greyed on this tab; its tooltip says Play is not available while editing a prefab.
7. Select the crate and press **Delete**: nothing is deleted (the console says the prefab's root cannot be deleted).
   Create an empty object from the hierarchy: it appears under the crate, not at top level. Undo it.
8. Set the crate's **scale** to 2 and press **Ctrl+S**. The console says "Prefab saved to …ShowcaseCrate.prefab"; no
   `.scene` file is written for the tab.
9. Switch back to the Showcase scene tab. `[Prefabs] Instance` is twice as big and still orange, named and placed as
   before; the scene tab shows unsaved changes.
10. Save the Showcase scene (Ctrl+S) and close its tab. In the prefab tab set the scale to 3, Ctrl+S, close the prefab
    tab. Reopen the Showcase scene from `Scenes/` in the Project window: the crate is 3× big and still orange (a scene
    follows its prefabs when it opens).

Known limit (ECS-34): after Apply, Revert or a prefab save rebuilds an instance, older undo steps about that instance
(e.g. a transform drag made before) do nothing.
