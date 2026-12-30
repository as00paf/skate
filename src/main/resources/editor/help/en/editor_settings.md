# Editor Settings

Editor Settings holds your personal preferences: how the editor looks and behaves on your computer. They do not change the game, and they are not shared with other people who work on the project.

## What it is

The window has a list of categories on the left and their settings on the right:

- **General**: the editor language, the unit system (metric or imperial), whether the last project opens on startup, and the default folder of new projects.
- **Key Bindings**: a button that opens the [Key Bindings](keybindings.md) window, where shortcuts are changed.
- **Gamepad Overlay**: show the gamepad on screen, and its size.
- **Game Viewport**: show the frames per second and the frame time in the corner of the view.
- **Interface**: theme, tooltips, UI scale, density, spacing and corner rounding, and where **Maximize** puts a tool window (the full editor or over the Game Viewport).
- **Scene view**: gizmo snapping steps, editor camera speed and mouse sensitivity, and the outline of selected objects.
- **Auto Save**: save changed scenes on a timer, never during Play.
- **Script Editor**: when code completion appears, and parameter hints.
- **Blender**: the Blender program that imports `.blend` files, a test of it, the import timeout, and whether changed files are imported when a project opens.
- **Map**: the map tiles and the server used to import a city, and **Clear Map Cache**.
- **Import Cache**: how much disk space each project may use for its imported models, textures and fonts (2 GB by default), the size of the open project's cache, and **Clear import cache**. Clearing never changes your files; the next open or export is slower because it imports them again. To import one asset again, use **Reimport** in the [Project](project.md) window.
- **Version Control**: Git settings. The author name and email of your commits (empty uses Git's own `user.name` and `user.email`), the first branch of new repositories (`main` by default), the line endings Initialize Repository writes in `.gitattributes`, and **Auto-fetch**, which fetches `origin` in the background every few minutes (0 = off).

A search box at the top finds a setting by name. Each setting has a short description below it.

## How to use it

1. Open it from **Settings > Editor Settings...**.
2. Click a category on the left, or type in the search box.
3. Change values. A star and **Unsaved changes** show that something is not saved yet.
4. Click **Apply** to save and keep the window open, **OK** to save and close, or **Cancel** to throw your changes away.
5. Use **Restore to default** to put a setting back as it was.

The display and graphics quality of the game (fullscreen, V-Sync, shadows, MSAA) are in [Project Settings](project_settings.md) > **Graphics**.

Keyboard shortcuts are not changed here: the **Key Bindings** button opens the [Key Bindings](keybindings.md) window.

## Related windows

- [Key Bindings](keybindings.md): editor shortcuts and game controls.
- [Project Settings](project_settings.md): settings saved with the project and used by the game.
