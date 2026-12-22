# GUI-58: Manual test steps (renaming a UI image or font keeps the scene working)

Scenes and prefabs now save the texture of a **UI Image** and the font of a **UI Text** by the file's GUID (from its
`.meta` file), not by its path. Renaming or moving the image or font in the Project window no longer breaks the
scenes that use it. The Inspector still shows the path.

This covers every project image (`.png`, `.jpg`, `.jpeg`, `.webp`, `.tga`, `.bmp`, `.psd`, `.gif`, `.hdr`, `.pic`,
`.pnm`) and font (`.ttf`, `.otf`) named by a scene, so material textures, the sky texture and particle textures are
saved by GUID too. Engine fonts and textures (`engine:...`) are saved as before.

**Scenes and prefabs saved before AST-99 no longer open** (GameEngine.md rule 8). Create a new project for these steps.

## 0. Prepare

1. Start the editor and create a new empty project (any template).
2. In Windows Explorer, copy any `.png` into the project's `Assets/Textures` folder, and any `.ttf` font (for
   example one from `C:\Windows\Fonts`) into `Assets/Fonts` (create the folder if needed). The Project window shows
   them after a moment.

## 1. Rename an image and a font used by the open scene

1. In the Hierarchy, right-click an empty spot and pick **UI > Canvas**. Right-click the new canvas and pick
   **UI > Image**, then right-click the canvas again and pick **UI > Text**.
2. Select the image. In the Inspector, set the UI Image's texture field to your `.png` (pick it, or drag it from
   the Project window). The image shows in the Game view.
3. Select the text. Set the UI Text's font field to your `.ttf`. The text draws in that font.
4. Save the scene (**Ctrl+S**).
5. In the Project window, select the `.png`, press **F2** and rename it (for example `renamed.png`). Do the same for
   the `.ttf` (for example `renamed.ttf`).
6. Close the project without saving, then reopen it (or restart the editor and open it again).
7. The image still shows its texture and the text still uses your font (no "Failed to load" line in the Console).
   Select each: the texture and font fields show the new names.

## 2. Optional: look at the scene file

Open the scene file under `Scenes/` in a text editor. Search for the image's and the font's names: there is no
match. The UI Image's `texturePath` and the UI Text's `fontPath` are 32-character hex strings, the same as the
`guid` in the files' `.meta` sidecars.

## Covered by tests (no window)

- `UiAssetRenameTest` (`engine-runtime`, `engine.ui`): a menu scene saves the image and font GUIDs and keeps the
  engine font as `engine:`; the image and font renamed the way the Project window does it (`AssetRegistry.move`,
  file and `.meta`), the scene reopened at their new paths; an exported game resolves both GUIDs through the pack's
  table and packs both files.
- `AssetPathsTest`, `ModelRenameShowcaseTest` and the packing tests (`ExportedReferencesTest`,
  `PackedImportSettingsTest`, `PackedGuidsTest`) still pass with images and fonts saved by GUID.

Not run by the agent: steps 0 to 2 in a window (the headless test covers save, rename and reopen with real files).
