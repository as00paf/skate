# AST-99: Manual test steps (renaming a model keeps the scene working)

Scenes and prefabs now save a project model by its GUID (from the model's `.meta` file), not by its path. Renaming or
moving the model in the Project window no longer breaks the scenes that use it. The inspector still shows the path.

This slice covers **models** only (`.obj`, `.glb`, `.gltf`, `.dae`, `.fbx`). Textures, materials, scripts, sounds
and the other references still store paths; renaming those can still break a scene (later slices, see
`docs/design/AST-99.md`).

**Scenes and prefabs saved before this change no longer open** (scene format 4, prefab format 3; GameEngine.md
rule 8). Create a new project for these steps.

## 1. Rename a model used by the open scene

1. Start the editor and create a new project from the **Feature Showcase** template.
2. In the Scene view, go to the **Destruction** area and find **[Destruction] Statue (runtime fracture)** (the stone statue on a
   plinth). Select it: in the Inspector, the Render component's model field shows
   `Assets/Models/ShowcaseStatue.obj`.
3. In the Project window, open `Assets/Models`, select `ShowcaseStatue.obj`, press **F2** and rename it to
   `RenamedStatue.obj`.
4. Save the scene (**Ctrl+S**).
5. Close the project, then reopen it (or restart the editor and open it again).
6. Go back to the Destruction area. The statue is still a statue (not a cube, no "Failed to load model" line in the
   Console). Select it: the model field now shows `Assets/Models/RenamedStatue.obj`.

## 2. Rename a model, then reopen without saving

1. In the same project, rename `RenamedStatue.obj` back to `ShowcaseStatue.obj` (F2).
2. Close the project without saving the scene (answer **Don't save** if asked), and reopen it.
3. The statue is still there, and its model field shows `Assets/Models/ShowcaseStatue.obj`.

## 3. Optional: look at the scene file

Open `Scenes/FeatureShowcase.scene` in a text editor. Search for `ShowcaseStatue`: there is no match. The statue's
model `path` is a 32-character hex string, the same as the `guid` in `Assets/Models/ShowcaseStatue.obj.meta`. Engine
models still read `engine:Models/...`.

## Covered by tests (no window)

- `ModelRenameShowcaseTest` (root module): the Feature Showcase scene saved, the statue renamed the way the Project
  window does it, the scene reopened; and the same through the editor's own operations (`file.rename`,
  `scene.save`, reopen) with the scene open during the rename.
- `AssetPathsTest`: the GUID is saved, a missing `.meta` is created, engine models stay `engine:` references, a stale
  path in memory saves its GUID again, and an exported game resolves the GUID through the pack.
- `SchemaMigrationsTest`: a scene at format 3 and a prefab at format 2 fail with the "Recreate" message.
