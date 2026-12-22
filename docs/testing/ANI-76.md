# ANI-76: Manual test steps (renaming an animator controller or a clip keeps the scene working)

Scenes and prefabs save an Animator's controller and its `.skanim` clips by GUID (from the file's `.meta`), not by
path. Engine controllers and clips (`engine:Animations/...`) are saved as before. Projects made before this change are
not migrated: use a new project.

## 1. Rename the controller and the clip

1. Start the editor and create a new project from the **Feature Showcase** template.
2. In the Project window, open `Assets/Animations`. Select `ShowcaseBlend.controller.json`, press **F2** and rename it
   to `Renamed.controller.json`.
3. Rename `ShowcaseIkWeights.skanim` to `RenamedWeights.skanim` the same way.
4. Close the project (you do not need to save the scene) and reopen it.
5. In the Hierarchy, select `[Animation] Blend tree`. In the Inspector, the Animator's **Controller** shows `Renamed`.
6. Select `[Animation] IK weight curve (Play: left foot reaches mid-step)`. Its Animator lists its clip, as before the rename.
7. Press **Play**: both characters are animated. The Console has no "Controller file not found" and no "Animation clip
   not found, dropped" line.

## 2. Rename while the scene is open, then save

1. In the same project, rename the two files again, then save the scene (**Ctrl+S**).
2. Close and reopen the project: steps 5 to 7 above still hold, with the new names.

## 3. Exported game

1. Export the project (**File > Export Project**) and start the game.
2. Both characters are animated.

## Known limit

A clip added to a controller from the project's files in the Animator window is listed by path inside the controller
file. Renaming that clip still breaks the controller (see `docs/design/AST-99.md`, slice 5).

## Covered by tests (no window)

`AnimatorAssetRenameTest`: the saved GUIDs, a rename of each file, a rename while the scene is open, a prefab, and an
exported pack whose files were renamed. `AnimatorRenameShowcaseTest`: section 1 on the real showcase project, in a
headless editor session. `AnimationAudioScriptOpsTest`: `animation.setController` with a path and a GUID.
