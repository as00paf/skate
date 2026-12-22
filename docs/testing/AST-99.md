# AST-99: Manual test steps (renaming an asset keeps the scene and the project working)

Scenes and prefabs save a project asset by its GUID (from the asset's `.meta` file), not by its path. Renaming or
moving the asset in the Project window no longer breaks the scenes that use it. The inspector still shows the path.

The GUID is saved for every asset reference a scene or prefab holds: models (`.obj`, `.glb`, `.gltf`, `.dae`,
`.fbx`, and Animator clips in model files), materials (`.skmat`) and their textures, sounds, scripts, UI images and
fonts, mesh colliders, prefabs (a destructible's broken prefab) and the trick controls file. The project file saves
its default scene, its scene list, its icon and its splash image by GUID too (AST-101), so renaming the default scene
keeps the project opening it and the exported game starting in it. Engine assets stay `engine:` references
everywhere. Sections 1 to 3 use a model; the other kinds behave the same way. Section 4 covers the project file.

**Scenes, prefabs and project files saved before these changes no longer open** (scene format 4, prefab format 3,
project format 2; GameEngine.md rule 8). Create a new project for these steps.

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

## 4. Rename the default scene (project file, AST-101)

1. Create a new project from the **Empty** template, named `RenameTest`. Its default scene is `MainScene`.
2. Add a cube to the scene (so you can recognise it later) and save the scene (**Ctrl+S**).
3. Close the editor.
4. In your file explorer, open the project folder, then `Scenes`. Rename `MainScene.scene` to `StartScene.scene`, and
   `MainScene.scene.meta` to `StartScene.scene.meta` (rename both: the `.meta` carries the GUID).
5. Start the editor and open `RenameTest`. It opens on the scene with your cube, with no "default scene missing"
   error. In **Project Settings**, the default scene is `StartScene`.
6. Optional: open `RenameTest.skateproject` in a text editor. `defaultScene` and `scenesPath` hold the 32-character
   hex `guid` of `Scenes/StartScene.scene.meta`, not a path; `iconPath` still reads `engine:Textures/app_icon.png`.
7. **File > Export**, export the game, then run it from the build folder. The game starts in the scene with your cube
   (no "default scene did not load" error).

## Covered by tests (no window)

- `ModelRenameShowcaseTest` (root module): the Feature Showcase scene saved, the statue renamed the way the Project
  window does it, the scene reopened; and the same through the editor's own operations (`file.rename`,
  `scene.save`, reopen) with the scene open during the rename.
- `AssetPathsTest`: the GUID is saved, a missing `.meta` is created, engine models stay `engine:` references, a stale
  path in memory saves its GUID again, and an exported game resolves the GUID through the pack.
- `ProjectFileReaderRenameTest` (root module, `editor.project`): the project file saves the scenes and the icon by
  GUID and the engine splash as its reference; the default scene and the icon renamed the way the Project window does
  it, the project reopened through `ProjectFileReader`; a stale path in memory saves its GUID again; and the exported
  pack's project names the renamed scene, which the pack holds.
- `SchemaMigrationsTest`: a scene at format 3, a prefab at format 2 and a project file at format 1 fail with the
  "Recreate" message.
