# AUD-37: Manual test steps (renaming a sound keeps the scene working)

Scenes and prefabs now save the project sounds of an **Audio** component (Sound File and Random Clips) and of a
**Water** component (ambience and splash clips) by their GUID (from the sound's `.meta` file), not by their path.
Renaming or moving the sound in the Project window no longer breaks the scenes and prefabs that use it. The inspector
still shows the path. Engine sounds (`engine:Sounds/...`) are saved as before.

This is slice 4 of `docs/design/AST-99.md` (slice 1, models, is `docs/testing/AST-99.md`). Scenes saved before AST-99
no longer open (rule 8): use a new project.

You need two short sound files of your own (`.wav`, `.ogg` or `.mp3`), for example `beep.wav` and `boop.ogg`.

## 1. Rename a sound used by the open scene

1. Start the editor and create a new project (any template).
2. Copy `beep.wav` and `boop.ogg` into the project's `Assets/Sounds` folder (or drop them on the Project window).
3. Right-click the scene view, choose **Create Empty**, and add an **Audio** component in the Inspector.
4. Drag `beep.wav` from the Project window onto the **Sound file** field. Open **Random clips** and drag `boop.ogg` onto
   **Drop sounds here**. Tick **Loop** and **Play on awake** so you can hear it.
5. Save the scene (**Ctrl+S**).
6. In the Project window, select `beep.wav`, press **F2** and rename it to `chirp.wav`. Rename `boop.ogg` to
   `bloop.ogg` the same way.
7. Save the scene again (**Ctrl+S**), then close the project and reopen it.
8. Select the object. **Sound file** shows `Assets/Sounds/chirp.wav` and Random clips lists `bloop.ogg`. Press
   **Play**: the sound plays, and the Console has no "not found" line for a sound.

## 2. Rename without saving the scene

1. In the same project, rename `chirp.wav` back to `beep.wav` (F2).
2. Close the project without saving (answer **Don't save** if asked) and reopen it.
3. Sound file shows `Assets/Sounds/beep.wav` and the sound plays.

## 3. Water sounds (optional)

1. Add a **Water** component to an object. Tick the box on the **Ambience Clip** row (custom ambience), then pick one
   of your sounds in the list under it (or drag it there from the Project window).
2. Save, rename that sound (F2), save, reopen: the Ambience Clip field shows the new name and the water still sounds.

## 4. Optional: look at the scene file

Open the scene file under `Scenes/` in a text editor and search for `beep`: no match. `soundFilePath` is a
32-character hex string, the same as the `guid` in `Assets/Sounds/beep.wav.meta`.

## Covered by tests (no window)

`SoundGuidReferencesTest` (engine-runtime, `engine.audio`): every sound of the Audio and Water components is saved as
its GUID and engine sounds keep `engine:`; a rename on disk is followed on reopen; a sound renamed while the scene is
open saves its GUID again; save, load and save gives the same file; a prefab follows the rename; an exported game
resolves the GUIDs through the pack and packs sounds that are named only by GUID.
