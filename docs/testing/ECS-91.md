# ECS-91: Manual test steps (a scene is saved to its own file)

A scene now remembers the file it was opened from. Every save writes that file, in any folder, and no save replaces
another scene's file.

**Before you start:** create a new project from the **Empty** template, open it, and press the **+** tab to add a scene.
Rename it to `Race` (right-click its tab, **Rename**) and save it. In the Windows file explorer, make a folder `Extra` in
the project folder and copy `Scenes/Race.scene` into it.

1. In the editor's **Project** window, open `Extra` and double-click `Race.scene`. A second tab `Race` opens.
   Double-click the file again: no third tab opens.
2. In the second tab, add a cube and press **Ctrl+S**. In the file explorer, `Extra/Race.scene` has a new date and
   `Scenes/Race.scene` has not. Close both tabs and open both files: only the one from `Extra` has the cube.
3. In the tab from `Extra`, press **Play**, then **Stop**. Add a sphere and save: again only `Extra/Race.scene` changes.
4. Turn on autosave in the editor settings with an interval of 1 minute. Change both `Race` scenes and wait two minutes:
   each file gets its own change.
5. Copy `Extra/Race.scene` to `Extra/Cup.scene` in the file explorer. Rename the tab from `Extra` to `Cup`: a message
   says the file already exists, and the tab stays `Race`. Rename it to `Final`: `Extra/Race.scene` is now
   `Extra/Final.scene`, and `Scenes/Race.scene` is still there.
6. Right-click the `Final` tab, **Duplicate Scene as Test**. `Extra/Final_Test.scene` appears. Open it: its tab is named
   `Final_Test`, and saving it does not change `Final.scene`.
7. With `Final` open, move `Final.scene` in the Project window to the `Scenes` folder. Change the scene and save: the
   moved file changes, and `Extra/Final.scene` does not come back.
8. **Save As** on `Final`, and choose `Scenes/Race.scene` while that scene is open: a message says it is the file of
   another open scene, and nothing is written.

From the command line: `skate op scene.list <project>` shows each scene's file. With two scenes named `Race`,
`skate op entity.create <project> --scene Race --name Box` fails and names both files; `--scene Extra/Race.scene` works.

A copy of a project works on its own files, also when the project file still holds absolute scene paths. Set `scenesPath`
and `defaultScene` of a test project to full paths, copy its folder, and run
`skate op entity.create <copy> --scene MainScene --name X`: only the copy's scene changes. On the original,
`skate op scene.delete <project> --scene MainScene --dry-run` leaves `MainScene.scene` where it is.
