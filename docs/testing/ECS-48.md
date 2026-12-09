# ECS-48: runtime code imports no editor package (TLG-12 §6, Android slice 1)

A refactor: nothing should look or behave differently in the editor or the exported game.

## What moved

| Was (editor) | Now (engine) |
|---|---|
| `editor.project.Project`, `GameplaySettings` | `engine.project` |
| `editor.settings.GraphicsQuality`, `ShadowQuality`, `TextureQuality`, `GraphicsSettings`, `AudioSettings` | `engine.settings` |
| `editor.systems.ScenePlaySnapshot` | `engine.ecs` |
| `editor.data.FileType`, the file-type detection and `FbxClassifier` | `engine.assets.project` (`FileTypes.resolve`; the editor's `FileTypeResolver` keeps the icons) |
| `editor.assetstore.AttributionLedger` and its entries | `engine.assets.attribution` (the `.skate` folder helper is now `ProjectLayout.ensureHiddenDir`) |
| what `GameMain` used from `ProjectManager` | `engine.project.ProjectRuntime`, which `ProjectManager` now delegates to |

The old editor names remain as typealiases (`editor/*/MovedToEngine.kt`) so branches written before the move still
compile; remove them once those branches have merged. Saved files are unchanged: no class name is serialized.

## Automated checks

- `RuntimeEditorIndependenceGuardTest`: no file under `engine/` or `game/` names `com.pafoid.skate.editor` in code.
- `ProjectRuntimeTest`: opening applies the project's physics, post-processing, saves and asset root; closing resets them.
- The existing ProjectManager, export (`tools:cli` `SampleExportTest`) and pack-loading (`GameFoliageMasksTest`) tests.

## Manual check

1. In the editor, open a project (for example the Feature Showcase), press Play, stop, and close the project.
   - Expected: as before: the scene loads, Play and Stop work, and closing asks to save only if something changed.
2. Open Project Settings: change the graphics quality and the physics backend, then save and reopen the project.
   - Expected: both values are kept.
3. Export the project (File > Export) and run the exported game.
   - Expected: the game starts on its default scene with the project's graphics quality; the pause menu's Save and
     Load work; the credits file lists the store assets as before.
