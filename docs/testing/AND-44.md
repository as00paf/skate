# AND-44: the first scene starts with the player's saved settings on Android

The Android player attached the saved settings after the first scene had opened, so that scene could start with the
defaults. They are now attached before the scene opens, and again after the project's audio levels are applied.

## Run by the agent

`FirstSceneTest` (`tools/herdr/build.sh android test --tests "com.pafoid.skate.android.game.FirstSceneTest"`): opens a
packed scene and reads `ctx.game` as the scene opens. It gives the saved language, master volume and frame rate.

## On a phone (not run by the agent)

1. Export a game that has a pause menu in its first scene, install the APK and start it.
2. Open the pause menu. Change **Language**, **Frame rate** and **Volume**.
3. Quit from the menu and start the game again. The pause menu is in the language you chose, and shows the frame rate
   and volume you chose.
