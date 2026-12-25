# CLI-79: a save that cannot write its file says so

Use a saved project whose scene is `Scenes/MainScene.scene`. Make that file read-only: right-click it in Windows
Explorer > **Properties** > **Read-only**.

1. In the editor, move an object and save the scene. The **Could not save the scene** dialog names the file and says
   that access is denied. The scene is still marked as changed.
2. Right-click the scene's tab, or use the scene menu, to duplicate it as a test scene. The same error appears and no
   `MainScene_Test.scene` is made.
3. Command line: `skate op scene.save <project> --scene MainScene` fails, prints the file and the reason, and exits
   with code 1. The MCP tools `scene.save` and `save` answer with the same error.
4. Clear **Read-only** and save again. It works, and the scene is no longer marked as changed.
5. Make the `.skateproject` file read-only, change a project setting and save the project. **Could not save the
   project** names the file and the reason. The old file is intact.

Checked by the agent: the operations behind steps 2 to 5 and `EditorSession.save` with read-only files by
`SessionSaveTest`; the editor's dialog and changed mark of step 1 by `SceneSaveFailedDialogTest` (a write that fails,
without a window). Not seen in a window.
