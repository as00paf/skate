# Editor Settings

Editor Settings holds your personal preferences: how the editor looks and behaves on your computer. They do not change the game, and they are not shared with other people who work on the project.

## What it is

The window has a list of categories on the left and their settings on the right:

- **General**: the editor language, and whether the last project opens on startup.
- **Interface**: theme (dark, light or high contrast), UI scale, tooltips, unit system (metric or imperial), the gamepad overlay, and where **Maximize** puts a tool window (the full editor or over the Game Viewport).
- **Display**: V-Sync, fullscreen and anti-aliasing (MSAA) for the editor window. Some of these need a restart.
- **Graphics**: overall quality, shadows, textures and MSAA of the editor's 3D view.
- **Scene view**: gizmo snapping steps, editor camera speed and mouse sensitivity.
- **Script Editor**: when code completion appears.
- **Auto Save**: save your settings automatically every few minutes.
- **Import Cache**: how much disk space each project may use for its imported models, textures and fonts (2 GB by default), the size of the open project's cache, and **Clear import cache**. Clearing never changes your files; the next open or export is slower because it imports them again. To import one asset again, use **Reimport** in the [Project](project.md) window.
- **Version Control**: Git settings. The author name and email of your commits (empty uses Git's own `user.name` and `user.email`), the first branch of new repositories (`main` by default), the line endings Initialize Repository writes in `.gitattributes`, and **Auto-fetch**, which fetches `origin` in the background every few minutes (0 = off).

A search box at the top finds a setting by name. Each setting has a short description below it.

## How to use it

1. Open it from **Settings > Editor Settings...**.
2. Click a category on the left, or type in the search box.
3. Change values. A star and **Unsaved changes** show that something is not saved yet.
4. Click **Apply** to save and keep the window open, **OK** to save and close, or **Cancel** to throw your changes away.
5. Use **Restore to default** to put a setting back as it was.

Keyboard shortcuts are not changed here: the **Key Bindings** button opens the [Key Bindings](keybindings.md) window.

## Related windows

- [Key Bindings](keybindings.md): editor shortcuts and game controls.
- [Project Settings](project_settings.md): settings saved with the project and used by the game.
