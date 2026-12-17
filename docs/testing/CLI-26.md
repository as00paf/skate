# CLI-26: scenes join the project's scene list; validate reports orphan scene files (BUG-036)

The project opens only the scenes its `.skateproject` lists (`scenesPath`). `scene.create`, `scene.rename` and
`scene.delete` now keep that list (and the default scene) in step with the files, `scene.saveAs` adds a file it writes
into `Scenes/`, and the new `project.addScene` lists an existing scene file. `skate validate` warns about a `.scene`
file under `Scenes/` that the list leaves out. The same operations are MCP tools (`scene_create`, `project_addScene`,
...), and the editor's scene menu runs them too.

`skate <args>` means `.\gradlew.bat :tools:cli:run --args="<args>"` from the repository root (see
`docs/testing/TLG-70.md`), or the installed `skate`. Use a scratch folder for `<tmp>`.

## CLI

1. `skate create Probe --dir <tmp> --template empty` creates `<tmp>/Probe` with one scene (`MainScene`).
2. `skate op scene.create <tmp>/Probe --name Second` prints the scene and `{"saved":...}`. Open
   `<tmp>/Probe/Probe.skateproject`: `scenesPath` lists `Scenes/MainScene.scene` and `Scenes/Second.scene`.
3. `skate op scene.delete <tmp>/Probe --scene Second` (a new session) succeeds: `Scenes/Second.scene` is gone and
   `scenesPath` lists only `MainScene` again. (Before the fix: `Scene 'Second' not found`.)
4. `skate op scene.rename <tmp>/Probe --scene MainScene --newName Level1`: `Scenes/Level1.scene` exists,
   `Scenes/MainScene.scene` is gone, and both `scenesPath` and `defaultScene` name `Scenes/Level1.scene`.
   `skate validate <tmp>/Probe` reports the project valid with no warning.
5. Copy `Scenes/Level1.scene` to `Scenes/Orphan.scene`. `skate validate <tmp>/Probe` warns:
   `Scene file Scenes/Orphan.scene is not in the project's scene list, so the project never opens it: add it with
   project.addScene or delete it` (shown with backticks around the operation).
6. `skate op project.addScene <tmp>/Probe --scene Orphan` prints `{"changed":true}`; `skate validate` no longer warns.
   Running it again prints `{"changed":false}`. `--scene Missing` fails with `Scene file not found`.

## Editor

7. Open `<tmp>/Probe`, create a scene from the scene menu, then save (Ctrl+S). The new scene is in the project
   settings' scene list, and it opens again after you close and reopen the project.
8. Rename it from its tab: the file in `Scenes/` is renamed and the list follows. Ctrl+Z renames it back.

Covered by `ProjectSceneListOpsTest` (headless, on a generated project). The editor steps (7, 8) were not run by the agent.
