# ECS-64: leaving fullscreen gives a framed window at the project size, centred

What changed: `WindowController.setFullscreen(false)` now restores a decorated window (title bar and borders) whose
client area is the project's resolution (or the last size you gave the framed window), shrunk only if it does not fit,
and centred in the work area (the monitor minus the taskbar) of the monitor the game is on. Fullscreen uses that
monitor's video mode.

## Steps

1. In the editor, open `../crashbang` (or any project). In Project Settings, set the resolution to 1280 x 720 and
   leave Fullscreen on. Export the game for Windows and start the exported game.
2. The game starts fullscreen and covers the whole monitor.
3. Press **F11** (or **Alt+Enter**, or pause > Display > Fullscreen off).
   - Expected: a normal window with a title bar and borders, client area 1280 x 720, centred on the screen, with
     nothing under the taskbar or off screen. You can drag it by the title bar and resize it from the borders.
4. Press **F11** again: the game covers the whole monitor again, without borders.
5. Press **F11** again: you get the same centred 1280 x 720 framed window as in step 3.
6. Drag a border to resize the window to about 1600 x 900, then press F11 twice: the window comes back at the
   size you gave it (1600 x 900), centred.
7. Set the project's resolution larger than the screen (for example 3840 x 2160), export, start, press F11: the
   window is shrunk so the whole window, frame included, fits the screen above the taskbar.

## Checked by the agent

- `WindowFullscreenGpuTest` (GPU lane): a real window created undecorated like the game's goes fullscreen (size =
  monitor video mode), then windowed (decorated, client 1280 x 800, frame inside the work area and centred), then
  the same round trip again.
- `WindowedPlacementTest`: sizing and centring, frame included, larger-than-screen and a second monitor's work area.

## Not run by the agent

- Steps 1-7 by hand (the run lane cannot press F11) and a second monitor.
