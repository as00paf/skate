# AND-47: Restart restores the current scene on Android

On Android, Restart (the pause menu's, and `ctx.scene.restart()`) always restored the scene the game started with, even
after a script had switched scenes. It now restores the current scene, as it was when it first became current, as on
desktop.

## Run by the agent

- `GameSceneRestartTest` (`tools/herdr/build.sh test --tests "com.pafoid.skate.engine.launcher.GameSceneRestartTest"`; the
  player uses the desktop game's `GameSceneRestart`): switches scene, plays, and restarts twice; then goes back to a
  scene that stayed open and restarts that one.
- `FallingBlocksDeviceTest#restart_afterPlaySwitchedScenes_staysInTheGameScene` on the emulator (`tools/herdr/build.sh android
  device --tests ...`): the real player goes from Falling Blocks' menu to its game, runs the pause menu's Restart action, and is
  still in a freshly restored game scene.

## On a phone (not run by the agent)

1. Export a game whose first scene loads another one, and whose second scene has a pause menu. Install the APK and
   start it.
2. Go to the second scene and move something.
3. Open the pause menu and choose **Restart**. The second scene starts again; the game does not go back to the first.
