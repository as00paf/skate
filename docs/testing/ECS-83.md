# ECS-83: a saved scene is announced to the rest of the engine

What changed: when a scene, a prefab stage or a Save As file is written, `SceneAction.Saved` is published once. The
Version Control status refreshes after the file is complete, and the scene's scripts are compiled ahead of Play. A
failed save publishes nothing.

| Case | `SceneAction.Saved` |
|---|---|
| Save, rename, save on project close | once per scene file, on the main thread, after the write |
| Prefab stage save, Save As | once, right after the write |
| Failed save | none (`SaveFailed` when the write failed) |
| Play, Stop, Reset | none: the copy of the scene stays in memory |
| Autosave | none today: the Autosave settings are stored, but nothing saves scenes on a timer. An autosave through `SceneManager.saveScene` will publish it |

The terrain service no longer listens to it. The save commands write changed terrain assets before the scene, and now
also retry chunks whose own save failed.

## A. Version Control

1. Open a project that is a git repository, with every change committed.
2. Move an object in the scene and press **Ctrl+S**.
   - Expected: within a few seconds the branch button counts the scene as changed, without a click on another window.

## B. Scripts

1. Add a Script component with a new `.kts` file to an object and save the scene.
   - Expected: the status bar shows "Compiling scripts…" for a few seconds.
2. When it is gone, press **Play**.
   - Expected: the script runs at once, with no "Compiling..." line in the console.

## C. Terrain

1. In a scene with a terrain that has an asset, change a layer's tiling in the inspector and save the scene.
2. Reopen the project: the new tiling is kept.
3. Save again without a change: the files in the `.skterrain` folder keep their modification times.

## Not run by the agent

- Parts A to C by hand in the editor.
