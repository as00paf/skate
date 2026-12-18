# ECS-63: new projects start fullscreen

1. In the editor, File > New Project, any template, create it.
2. Open the project's `.skateproject` in a text editor: it holds `"fullscreen": true`.
3. Project Settings > Display: Fullscreen Mode shows **On**.
4. Export the game and run it: it opens fullscreen at the monitor's resolution.
5. Leaving fullscreen: the exported game has no in-game way to leave it yet (no F11/Alt+Enter, no pause-menu
   Display row). The pause menu's Quit (or Alt+F4) closes it. For a windowed game, set Project Settings >
   Display > Fullscreen Mode to Off and export again.
6. Editor Play is unchanged (it plays in the viewport). `skate project.play --width 1280` (CLI/MCP) still opens a
   1280-wide window, not fullscreen.

Existing projects keep the value saved in their `.skateproject`.
