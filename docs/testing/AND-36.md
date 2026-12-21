# AND-36: the Android player honours the project's FIXED aspect (letterbox bars)

With `display.aspectMode = FIXED` (REN-121, `project.setDisplayAspect`), the exported Android game now renders into the
largest centred rect of the fixed ratio. The rest of the screen shows the project's bar colour, as the desktop game
does (TLG-141). Touches on the bars fall outside the game's view: the UI pointer rect is the letterbox rect. ADAPTIVE
projects (the default, and the Feature Showcase) present as before: one blit to the whole surface.

## Automated

- `tools/herdr/build.sh android test --tests com.pafoid.skate.android.game.FramePresenterTest`: one frame of the
  player's `GameLoop` presenting through `FramePresenter`, as `EngineGame` does:
  - FIXED 16:9, bars `#204060`, on a 2400x1080 surface: a clear of the whole 2400x1080 back buffer to the bar colour,
    then the 1920x1080 frame blitted into `(240, 0, 1920, 1080)`; the pointer rect is the same rect.
  - FIXED 16:9 on a 1080x1080 surface: bars above and below, the frame in `(0, 236, 1080, 608)`.
  - ADAPTIVE, a 16:9 surface with FIXED 16:9, and an empty surface: a single full-surface blit, no clear.

## Manual (phone or emulator; not run by the agent)

1. In the editor, open a project with a scene that fills the screen (the Feature Showcase works). Run
   `skate op project.setDisplayAspect <project dir> --mode FIXED --aspect 16:9 --barColor "#FF00FF"`.
2. Export the Android APK and install it on a phone with a screen wider than 16:9 (most phones in landscape are
   about 20:9).
3. Start the game. Expected: magenta bars on the left and right, the same width on both sides. The game is not
   stretched (circles stay round).
4. Tap a menu button near the left edge of the game view (open the pause menu with the back button). Expected: the
   button responds. A tap on a magenta bar does nothing.
5. Put the app in the background and bring it back. Expected: the bars and the view come back unchanged.
6. Run the same command with `--mode ADAPTIVE`, export and run. Expected: the game fills the screen with no bars.
