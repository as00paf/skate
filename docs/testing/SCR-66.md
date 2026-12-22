# SCR-66: Manual test steps (renaming a script keeps the scene working)

AST-99 slice 3. Scenes and prefabs now save a script (`ScriptComponent.path`: `.kts`, `.kt`, `.lua`, `.ts`, `.js`) by
its GUID (from the script's `.meta` file), not by its path, as AST-99 slice 1 did for models. Renaming or moving the
script in the Project window no longer breaks the scenes that use it. The inspector still shows the path.

Scenes saved before AST-99 no longer open (scene format 4; GameEngine.md rule 8). Create a new project for these steps.

## 1. Rename a script used by the open scene

1. Start the editor and create a new project from the **Feature Showcase** template.
2. In the Hierarchy, select **[Physics] Ball** (the sphere in the Physics area). In the Inspector, its Script
   component shows `Assets/Scripts/ShowcaseContacts.lua`.
3. In the Project window, open `Assets/Scripts`, select `ShowcaseContacts.lua`, press **F2** and rename it to
   `BallContacts.lua`.
4. Save the scene (**Ctrl+S**).
5. Close the project, then reopen it (or restart the editor and open it again).
6. Select **[Physics] Ball** again: the Script component now shows `Assets/Scripts/BallContacts.lua`.
7. Press **Play**. When the ball lands, the Console shows `Ball hit <entity> (impulse N)`, and no
   "Script file not found" error. Stop Play.

## 2. Move a script to another folder

1. In the Project window, drag `Assets/Scripts/BallContacts.lua` into another folder under `Assets` (for example
   `Assets/Prefabs`).
2. Save the scene, close the project and reopen it.
3. **[Physics] Ball**'s Script component shows the new folder, and Play logs `Ball hit ...` as before.

## 3. Optional: look at the scene file

Open `Scenes/FeatureShowcase.scene` in a text editor. Search for `ShowcaseContacts` or `BallContacts`: there is no
match. The ball's script `path` is a 32-character hex string, the same as the `guid` in the script's `.meta` file.

## Covered by tests (no window)

- `ScriptRenameTest` (`engine-runtime`, `engine.scripting`): for `.kts`, `.kt`, `.lua`, `.ts` and `.js` the scene
  saves the GUID, not the path, and follows a rename (`AssetRegistry.move`, as the Project window does) with the
  script's properties untouched; a Lua script moved to another folder still runs in the reopened scene; save, load,
  save is stable; an exported game resolves the script's GUID through the pack and reads the script.
- `AssetPathsTest`: the saved scene stores the script's GUID, other references stay relative.

Not run by the agent: steps 1 to 3 in the editor window (the steps use only the Project window rename, which the
tests drive through `AssetRegistry.move`, and Play).
