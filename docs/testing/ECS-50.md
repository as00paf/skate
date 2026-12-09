# ECS-50: PlatformHost seam (TLG-12 §6, Android slice 4)

No visible change on the desktop: the exported game runs through `PlatformHost`, with the same frame as before.

## What it is

- `engine/platform/host/PlatformHost` (pure JVM): the host's clock, the surface size in pixels, the pointer area,
  `run(app)` and `requestClose()`. `HostApp` gets `frame(dt)`, `paused`, `resumed`, `backPressed` and `closing`.
  `FrameClock` turns the host's clock into frame times (a Double clock now: the old Float `Time` lost precision
  after hours of uptime). `engine/core/Time.kt` is gone; `Window`'s loop (editor and game) uses `FrameClock`.
- `engine/core/DesktopPlatformHost`: the GLFW window's loop, `glfwGetTime`, framebuffer and window sizes; Quit sets
  the window's close flag. It sends no lifecycle or back events: a minimized desktop window keeps running, as before.
- `game/GameLoop`: the game's frame (pointer area, framebuffer at the surface's pixel size, update, present, frame
  limiter) as a `HostApp`. Back toggles the pause menu, as Escape does; going to the background opens it. `GameMain`
  runs `GameLoop` through `DesktopPlatformHost` and no longer calls GLFW itself.
- Input callbacks (INP's `InputBackend`) and window creation (`GameGraphics`, `Window`) are not part of this seam.

## Automated checks

`tools/herdr/build.sh test --tests "com.pafoid.skate.game.GameLoopTest" --tests "com.pafoid.skate.engine.platform.host.*"`:
`GameLoop` driven by `FakePlatformHost` (frames, resize, an empty surface, back, pause and resume, Quit) and `FrameClock`.

## Manual check

1. Export the Feature Showcase and run it.
   - Expected: it starts and plays as before; the mouse hits UI buttons where they are drawn.
2. Toggle fullscreen (or resize the window if windowed).
   - Expected: the picture fills the window at its new size, not stretched or blurry.
3. Press Escape, then choose Quit.
   - Expected: the pause menu opens; Quit closes the game cleanly (no error dialog, no process left running).
4. Minimize the game for a few seconds, then restore it.
   - Expected: as before, the game kept running and no pause menu opened on its own.
